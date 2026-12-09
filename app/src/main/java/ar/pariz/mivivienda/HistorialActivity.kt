package ar.pariz.mivivienda

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Mis boletas: todas las facturas y boletas de la casa. Se filtran (servicio, sin pagar,
 * con PDF), se ordenan (fecha, vencimiento, importe, servicio) y se pueden elegir varias para
 * compartirlas, guardarlas en una carpeta o marcarlas como pagadas.
 */
class HistorialActivity : Pantalla() {

    companion object {
        const val EXTRA_FILTRO = "filtro"
        private const val PAGINA = 60
    }

    /** "todas", "pendientes", "pdf" o el id de un servicio. */
    private var filtro = "todas"
    private var orden = Orden.RECIENTES
    private var seleccionando = false
    private val elegidas = linkedSetOf<String>()
    private var visibles: List<Boleta> = emptyList()

    private val elegirCarpeta = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val lista = aGuardar
        trabajar("Guardando ${lista.size} boletas…", { Compartir.guardarEnCarpeta(this, uri, lista) }) { n ->
            val sinPdf = lista.count { it.archivo.isBlank() }
            aviso("Listo", "Se guardaron $n PDF en la carpeta elegida, ordenados por servicio y año." +
                if (sinPdf > 0) "\n$sinPdf boletas no tienen PDF (se cargaron a mano)." else "")
            salirDeSeleccion()
        }
    }
    private var aGuardar: List<Boleta> = emptyList()

    override val seccion = Navegacion.BOLETAS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Mis boletas"
                filtro = savedInstanceState?.getString("filtro") ?: intent.getStringExtra(EXTRA_FILTRO) ?: "todas"
        val p = getSharedPreferences("mivivienda", 0)
        orden = runCatching { Orden.valueOf(p.getString("orden", Orden.RECIENTES.name)!!) }.getOrDefault(Orden.RECIENTES)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (seleccionando) salirDeSeleccion() else finish() }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putString("filtro", filtro) }

    override fun onResume() { super.onResume(); dibujar() }

    private fun salirDeSeleccion() { seleccionando = false; elegidas.clear(); dibujar() }

    private fun dibujar() {
        val casa = Datos.casaActual(this) ?: run { finish(); return }
        supportActionBar?.subtitle = if (seleccionando) "${elegidas.size} elegidas" else casa.nombre
        invalidateOptionsMenu()
        val servicios = Datos.servicios(this, casa.id)
        val porId = servicios.associateBy { it.id }
        val todas = Datos.boletasDeCasa(this, casa.id)
        val filtradas = when (filtro) {
            "todas" -> todas
            "pendientes" -> todas.filter { !it.pagada }
            "pdf" -> todas.filter { it.archivo.isNotBlank() }
            else -> todas.filter { it.servicioId == filtro }
        }
        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }
        val chips = ChipGroup(this).apply {
            isSingleLine = true; isSingleSelection = true; isSelectionRequired = true
            setPadding(dp(16), dp(10), dp(16), dp(4))
            fun chip(t: String, f: String) = addView(Chip(context).apply {
                text = t; isCheckable = true; isChecked = filtro == f
                setOnClickListener { filtro = f; limite = PAGINA; dibujar() }
            })
            chip("Todas (${todas.size})", "todas")
            chip("Sin pagar (${todas.count { !it.pagada }})", "pendientes")
            chip("Con PDF (${todas.count { it.archivo.isNotBlank() }})", "pdf")
            servicios.forEach { chip(it.nombre, it.id) }
        }
        raiz.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })

        if (todas.isNotEmpty()) {
            val buscar = Campo(this, "Buscar: servicio, mes, N° o importe", busqueda, android.text.InputType.TYPE_CLASS_TEXT)
            buscar.caja.startIconDrawable = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_search)
            buscar.caja.endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT
            buscar.edit.alCambiar {
                // se espera a que termine de escribir: la lista no se rearma en cada letra
                busqueda = it.trim(); limite = PAGINA
                demora.removeCallbacksAndMessages(null)
                demora.postDelayed({ if (!isFinishing) llenar(filtradas, porId, todas.isEmpty()) }, 250)
            }
            raiz.addView(buscar.caja, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(16), dp(6), dp(16), 0) })
        }
        contLista = vertical()
        raiz.addView(contLista)
        llenar(filtradas, porId, todas.isEmpty())

        val pantalla = vertical()
        pantalla.addView(ScrollView(this).apply { addView(raiz) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        if (seleccionando) pantalla.addView(barraSeleccion())
        setContentView(pantalla)
    }

    private var busqueda = ""
    private val demora = android.os.Handler(android.os.Looper.getMainLooper())
    /** Cuántas boletas se dibujan (con muchas, se muestran de a tandas para que la lista sea ágil). */
    private var limite = PAGINA
    private lateinit var contLista: LinearLayout

    /** ¿La boleta coincide con lo buscado? (servicio, empresa, mes, comprobante, importe, notas) */
    private fun coincide(b: Boleta, s: Servicio?, q: String): Boolean {
        if (q.isBlank()) return true
        val texto = sinAcentos(listOfNotNull(s?.nombre, s?.empresa, s?.numero, b.numero, b.notas, periodoLargo(b.periodo), b.periodo,
            b.vencimiento, pesos(b.importe), numero(b.importe), if (b.pagada) "pagada" else "sin pagar pendiente").joinToString(" "))
        return sinAcentos(q).split(Regex("\\s+")).all { texto.contains(it) }
    }

    private fun llenar(filtradas: List<Boleta>, porId: Map<String, Servicio>, sinNada: Boolean) {
        contLista.removeAllViews()
        visibles = orden.aplicar(filtradas.filter { coincide(it, porId[it.servicioId], busqueda) }) { porId[it.servicioId]?.nombre.orEmpty() }
        elegidas.retainAll(visibles.map { it.id }.toSet())
        if (visibles.isEmpty()) {
            contLista.addView(vacio(R.drawable.ic_history, "No hay boletas", if (sinNada)
                "Cuando cargues o bajes boletas de tus servicios, quedan todas acá." else "Ninguna boleta coincide con el filtro o la búsqueda."))
            return
        }
        contLista.addView(fila().apply {
            setPadding(dp(20), dp(6), dp(12), 0)
            addView(texto("${visibles.size} boletas · ${pesos(visibles.sumOf { it.importe })}", 13f, color = GRIS_TEXTO),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(texto("Orden: ${orden.titulo.substringBefore(" (").lowercase()}", 13f, true, PRIM).apply {
                setPadding(dp(8), dp(6), dp(8), dp(6)); setOnClickListener { elegirOrden() }
            })
        })
        if (!seleccionando) contLista.addView(texto("Mantené apretada una boleta para elegir varias y compartirlas o guardarlas.", 12f, color = GRIS_TEXTO)
            .apply { setPadding(dp(20), dp(2), dp(20), 0) })

        // Agrupado por mes cuando el orden es por fecha; si no, una sola lista
        val porFecha = orden == Orden.RECIENTES || orden == Orden.ANTIGUAS
        val grupos: List<Pair<String?, List<Boleta>>> =
            if (porFecha) visibles.groupBy { it.periodo }.map { (p, l) -> p to l } else listOf(null to visibles)
        var quedan = limite
        for ((p, todasDelGrupo) in grupos) {
            if (quedan <= 0) break
            val grupo = todasDelGrupo.take(quedan)
            quedan -= grupo.size
            if (p != null) contLista.addView(titulo(periodoLargo(p).replaceFirstChar { it.uppercase() }, pesos(todasDelGrupo.sumOf { it.importe })))
            else contLista.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))
            val caja = vertical()
            grupo.forEachIndexed { i, b ->
                if (i > 0) caja.addView(separador())
                caja.addView(renglon(b, porId[b.servicioId]))
            }
            contLista.addView(tarjeta(caja))
        }
        if (visibles.size > limite) contLista.addView(boton("Mostrar ${minOf(PAGINA, visibles.size - limite)} más (quedan ${visibles.size - limite})", relleno = false) {
            limite += PAGINA; llenar(filtradas, porId, sinNada)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(16), dp(12), dp(16), 0) })
    }

    private fun renglon(b: Boleta, s: Servicio?): View {
        val f = filaBoleta(b, s, true) {
            if (seleccionando) alternar(b) else
                startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, b.id))
        }
        f.setOnLongClickListener { if (!seleccionando) { seleccionando = true; elegidas.add(b.id); dibujar() } else alternar(b); true }
        if (seleccionando) f.addView(CheckBox(this).apply {
            isChecked = b.id in elegidas; isClickable = false
        }, 0)
        return f
    }

    private fun alternar(b: Boleta) {
        if (!elegidas.add(b.id)) elegidas.remove(b.id)
        if (elegidas.isEmpty()) seleccionando = false
        dibujar()
    }

    private fun barraSeleccion(): View = vertical(10).apply {
        setBackgroundColor(android.graphics.Color.WHITE)
        addView(separador())
        val sel = visibles.filter { it.id in elegidas }
        addView(texto("${sel.size} elegidas · ${pesos(sel.sumOf { it.importe })}  ·  ${sel.count { it.archivo.isNotBlank() }} con PDF", 13f, color = GRIS_TEXTO)
            .apply { setPadding(dp(6), dp(6), dp(6), dp(6)) })
        addView(fila().apply {
            addView(boton("Compartir") { if (sel.isNotEmpty()) Compartir.compartir(this@HistorialActivity, sel) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(boton("Guardar en…", relleno = false) { guardarEnCarpeta(sel) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(boton("Más", relleno = false) { masAcciones(sel) })
        })
    }

    private fun guardarEnCarpeta(lista: List<Boleta>) {
        if (lista.none { it.archivo.isNotBlank() }) { aviso("Sin PDF", "Las boletas elegidas no tienen PDF. Podés compartirlas como texto."); return }
        aGuardar = lista
        elegirCarpeta.launch(null)
    }

    private fun masAcciones(sel: List<Boleta>) {
        MaterialAlertDialogBuilder(this).setTitle("${sel.size} boletas")
            .setItems(arrayOf("Marcar como pagadas (hoy)", "Marcar como sin pagar", "Elegir todas las de la lista", "Eliminar")) { _, i ->
                when (i) {
                    0 -> { Datos.lote(this) { sel.forEach { Datos.guardarBoleta(this, it.copy(pagada = true, fechaPago = it.fechaPago.ifBlank { hoy() })) } }; salirDeSeleccion() }
                    1 -> { Datos.lote(this) { sel.forEach { Datos.guardarBoleta(this, it.copy(pagada = false, fechaPago = "")) } }; salirDeSeleccion() }
                    2 -> { elegidas.addAll(visibles.map { it.id }); dibujar() }
                    3 -> confirmar("¿Eliminar ${sel.size} boletas?", "También se borran sus PDF de la app (las copias en Descargas quedan).", "Eliminar") {
                        sel.forEach { Datos.borrarBoleta(this, it.id) }; salirDeSeleccion()
                    }
                }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun elegirOrden() {
        MaterialAlertDialogBuilder(this).setTitle("Ordenar")
            .setSingleChoiceItems(Orden.entries.map { it.titulo }.toTypedArray(), orden.ordinal) { d, i ->
                orden = Orden.entries[i]
                getSharedPreferences("mivivienda", 0).edit().putString("orden", orden.name).apply()
                d.dismiss(); dibujar()
            }.setNegativeButton("Cancelar", null).show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        if (seleccionando) {
            menu.add(0, 5, 1, "Elegir todas")
            menu.add(0, 6, 2, "Cancelar selección")
        } else {
            menu.add(0, 1, 1, "Cargar boleta")
            menu.add(0, 2, 2, "Ordenar…")
            menu.add(0, 3, 3, "Elegir varias")
            menu.add(0, 4, 4, "Guardar todos los PDF en una carpeta")
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> if (seleccionando) salirDeSeleccion() else finish()
            MENU_INICIO -> irAlInicio()
            1 -> Datos.casaActual(this)?.let { c -> elegirServicio(c) { s ->
                startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_SERVICIO, s.id)) } }
            2 -> elegirOrden()
            3 -> { seleccionando = true; dibujar() }
            4 -> guardarEnCarpeta(visibles)
            5 -> { elegidas.addAll(visibles.map { it.id }); dibujar() }
            6 -> salirDeSeleccion()
        }
        return true
    }
}
