package ar.pariz.mivivienda

import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File

/**
 * Alta y edición de una boleta. Si llega con un PDF, lo lee y completa importe,
 * vencimiento, período y consumo para que el usuario solo los confirme.
 */
class BoletaActivity : Pantalla() {

    companion object {
        const val EXTRA_BOLETA = "boleta"
        const val EXTRA_SERVICIO = "servicio"
        const val EXTRA_ARCHIVO = "archivo"
        const val EXTRA_HASH = "hash"
        const val EXTRA_ORIGEN = "origen"
    }

    private var original: Boleta? = null
    private lateinit var servicio: Servicio
    private var periodoSel = sumarMeses(periodoActual(), -1)
    private var vencimiento = ""
    private var fechaPago = ""
    private var archivo = ""
    private var hash = ""
    private var origen = "manual"

    private lateinit var importe: Campo
    private lateinit var consumo: Campo
    private lateinit var comprobante: Campo
    private lateinit var notas: Campo
    private lateinit var bServicio: MaterialButton
    private lateinit var bPeriodo: MaterialButton
    private lateinit var bVenc: MaterialButton
    private lateinit var bPago: MaterialButton
    private lateinit var pagada: MaterialSwitch
    private lateinit var zonaPdf: LinearLayout
    private lateinit var lectura: TextView

    private val elegirPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { u -> trabajar("Guardando el PDF…", { Archivos.guardarPdf(this, Archivos.leerUri(this, u), servicio) }) { r ->
            if (r.existente != null && r.existente.id != original?.id) {
                aviso("Ese PDF ya está en otra boleta", "${Datos.servicio(this, r.existente.servicioId)?.nombre.orEmpty()} · ${periodoLargo(r.existente.periodo)} · ${pesos(r.existente.importe)}")
                return@trabajar
            }
            archivo = r.archivo.name; hash = r.hash
            if (origen == "manual") origen = "pdf"
            leerPdf(completarTodo = false)
            dibujarPdf()
        } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        original = Datos.boleta(this, intent.getStringExtra(EXTRA_BOLETA))
        val o = original
        servicio = Datos.servicio(this, o?.servicioId ?: intent.getStringExtra(EXTRA_SERVICIO)) ?: run { finish(); return }
        if (o != null) {
            periodoSel = o.periodo; vencimiento = o.vencimiento; fechaPago = o.fechaPago
            archivo = o.archivo; hash = o.hash; origen = o.origen
        } else {
            archivo = intent.getStringExtra(EXTRA_ARCHIVO).orEmpty()
            hash = intent.getStringExtra(EXTRA_HASH).orEmpty()
            origen = intent.getStringExtra(EXTRA_ORIGEN) ?: "manual"
        }
        savedInstanceState?.let {
            periodoSel = it.getString("periodo", periodoSel); vencimiento = it.getString("venc", vencimiento)
            fechaPago = it.getString("pago", fechaPago); archivo = it.getString("archivo", archivo); hash = it.getString("hash", hash)
            Datos.servicio(this, it.getString("servicio"))?.let { s -> servicio = s }
        }
        title = if (o == null) "Nueva boleta" else "Boleta"
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = salir()
        })
        dibujar()
        if (o == null && archivo.isNotBlank() && savedInstanceState == null) leerPdf(completarTodo = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("periodo", periodoSel); outState.putString("venc", vencimiento); outState.putString("pago", fechaPago)
        outState.putString("archivo", archivo); outState.putString("hash", hash); outState.putString("servicio", servicio.id)
    }

    private fun dibujar() {
        val o = original
        val cont = vertical(16)

        bServicio = boton("", relleno = false) {
            if (original == null) Datos.casa(this, servicio.casaId)?.let { c -> elegirServicio(c) { servicio = it; actualizarBotones(); dibujarConsumo() } }
        }
        cont.addView(texto("Servicio", 12.5f, color = GRIS_TEXTO))
        cont.addView(bServicio, cont.lp(2))

        cont.addView(texto("Mes al que corresponde", 12.5f, color = GRIS_TEXTO).apply { setPadding(0, dp(12), 0, 0) })
        bPeriodo = boton("", relleno = false) { elegirPeriodo(periodoSel) { periodoSel = it; actualizarBotones() } }
        cont.addView(bPeriodo, cont.lp(2))

        importe = Campo(this, "Importe a pagar ($)", o?.importe?.let { numero(it) }.orEmpty(),
            InputType.TYPE_CLASS_TEXT, "Si tiene dos vencimientos, el del primero")
        importe.edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        importe.edit.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        cont.agregarCampo(importe, 14)

        cont.addView(texto("Vencimiento", 12.5f, color = GRIS_TEXTO).apply { setPadding(0, dp(12), 0, 0) })
        bVenc = boton("", relleno = false) { elegirFecha(vencimiento.ifBlank { hoy() }) { vencimiento = it; actualizarBotones() } }
        cont.addView(fila().apply {
            addView(bVenc, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(boton("Sin fecha", relleno = false) { vencimiento = ""; actualizarBotones() }.apply { setTextColor(GRIS_TEXTO) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        }, cont.lp(2))

        consumo = Campo(this, "Consumo", o?.consumo?.let { numero(it) }.orEmpty())
        consumo.edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        consumo.edit.keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        cont.agregarCampo(consumo, 14)

        comprobante = Campo(this, "N° de comprobante (opcional)", o?.numero.orEmpty(), InputType.TYPE_CLASS_TEXT)
        cont.agregarCampo(comprobante)

        pagada = MaterialSwitch(this).apply {
            text = "Ya está pagada"; textSize = 15f
            isChecked = o?.pagada ?: false
            setOnCheckedChangeListener { _, si ->
                if (si && fechaPago.isBlank()) fechaPago = hoy()
                bPago.visibility = if (si) View.VISIBLE else View.GONE
                actualizarBotones()
            }
        }
        cont.addView(pagada, cont.lp(16))
        bPago = boton("", relleno = false) { elegirFecha(fechaPago.ifBlank { hoy() }) { fechaPago = it; actualizarBotones() } }
        bPago.visibility = if (pagada.isChecked) View.VISIBLE else View.GONE
        cont.addView(bPago, cont.lp(2))

        notas = Campo(this, "Notas (opcional)", o?.notas.orEmpty(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            "Por ejemplo: pagada por home banking, plan de pagos…")
        cont.agregarCampo(notas, 14)

        cont.addView(texto("PDF de la boleta", 12.5f, color = GRIS_TEXTO).apply { setPadding(0, dp(16), 0, dp(4)) })
        lectura = nota("").apply { visibility = View.GONE }
        cont.addView(lectura, cont.lp(4))
        zonaPdf = vertical()
        cont.addView(zonaPdf)
        dibujarPdf()

        cont.addView(boton("Guardar") { guardar() }, cont.lp(24))
        setContentView(ScrollView(this).apply { addView(cont) })
        actualizarBotones()
        dibujarConsumo()
    }

    private fun dibujarConsumo() {
        val u = servicio.tipo.unidad
        consumo.caja.visibility = if (u != null) View.VISIBLE else View.GONE
        consumo.caja.hint = "Consumo en $u (opcional)"
    }

    private fun actualizarBotones() {
        bServicio.text = servicio.nombre + (if (servicio.numero.isNotBlank()) " · ${servicio.numero}" else "") + if (original == null) "  ▾" else ""
        bServicio.setIconResource(servicio.tipo.icono)
        bServicio.iconTint = android.content.res.ColorStateList.valueOf(servicio.tipo.color)
        bPeriodo.text = periodoLargo(periodoSel).replaceFirstChar { it.uppercase() }
        bVenc.text = vencimiento.ifBlank { "Elegir fecha" }
        bPago.text = "Pagada el " + fechaPago.ifBlank { hoy() }
    }

    private fun dibujarPdf() {
        zonaPdf.removeAllViews()
        val f = archivo.takeIf { it.isNotBlank() }?.let { File(Archivos.carpeta(this), it) }?.takeIf { it.exists() }
        if (f == null) {
            zonaPdf.addView(boton("Adjuntar PDF", relleno = false) { elegirPdf.launch(arrayOf("application/pdf")) }.apply {
                setIconResource(R.drawable.ic_doc)
            })
            return
        }
        fun compacto(t: String, ic: Int, accion: () -> Unit) = boton(t, relleno = false) { accion() }.apply {
            setIconResource(ic); iconSize = dp(18); iconPadding = dp(6); isSingleLine = true
            setPadding(dp(8), paddingTop, dp(8), paddingBottom)
        }
        zonaPdf.addView(fila().apply {
            addView(compacto("Ver", R.drawable.ic_doc) { Archivos.abrir(this@BoletaActivity, f, original?.id?.takeIf { original?.archivo == archivo }) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(compacto("Enviar", R.drawable.ic_share) { compartirActual(f) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(compacto("Copia", R.drawable.ic_save) { guardarCopia.launch(nombreCopia()) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        })
        zonaPdf.addView(texto("Quitar el PDF de esta boleta", 13f, color = GRIS_TEXTO).apply {
            setPadding(0, dp(10), 0, 0)
            setOnClickListener { archivo = ""; hash = ""; lectura.visibility = View.GONE; dibujarPdf() }
        })
    }

    /** Lee el PDF y completa los campos. Con [completarTodo] pisa lo que haya; si no, solo llena lo vacío. */
    private fun leerPdf(completarTodo: Boolean) {
        val f = File(Archivos.carpeta(this), archivo)
        val tipo = servicio.tipo
        trabajar("Leyendo la boleta…", { Lector.leer(Lector.texto(this, f), tipo) }) { d ->
            if (!d.algo) {
                lectura.text = "No pude leer datos de este PDF (puede ser una imagen escaneada). Completalos mirando la boleta: tocá «Ver»."
                lectura.visibility = View.VISIBLE
                return@trabajar
            }
            if (d.importe != null && (completarTodo || importe.texto.isBlank())) importe.texto = numero(d.importe)
            if (d.vencimiento.isNotBlank() && (completarTodo || vencimiento.isBlank())) vencimiento = d.vencimiento
            if (d.periodo.isNotBlank() && (completarTodo || original == null)) periodoSel = d.periodo
            if (d.consumo != null && tipo.unidad != null && (completarTodo || consumo.texto.isBlank())) consumo.texto = numero(d.consumo)
            if (d.numero.isNotBlank() && (completarTodo || comprobante.texto.isBlank())) comprobante.texto = d.numero
            actualizarBotones()
            val leidos = listOfNotNull(
                d.importe?.let { "importe ${pesos(it)}" }, d.vencimiento.takeIf { it.isNotBlank() }?.let { "vencimiento $it" },
                d.periodo.takeIf { it.isNotBlank() }?.let { "mes ${periodoLargo(it)}" },
                d.consumo?.let { "consumo ${numero(it)} ${tipo.unidad.orEmpty()}" }
            )
            lectura.text = "Leí del PDF: ${leidos.joinToString(", ")}. Revisalo antes de guardar: cada empresa arma la boleta distinto."
            lectura.visibility = View.VISIBLE
        }
    }

    private fun guardar() {
        val imp = leerImporte(importe.texto)
        if (imp == null || imp < 0) { importe.error("Escribí el importe (por ejemplo 15.230,50)"); return }
        importe.error(null)
        val cons = consumo.texto.takeIf { it.isNotBlank() && servicio.tipo.unidad != null }?.let { leerImporte(it) }
        val b = (original ?: Boleta(servicioId = servicio.id, periodo = periodoSel)).copy(
            servicioId = servicio.id, periodo = periodoSel, importe = imp, vencimiento = vencimiento,
            numero = comprobante.texto, consumo = cons, pagada = pagada.isChecked,
            fechaPago = if (pagada.isChecked) fechaPago.ifBlank { hoy() } else "",
            archivo = archivo, hash = hash, notas = notas.texto, origen = origen
        )
        val otra = Datos.mismaBoleta(this, b)
        if (otra != null && original == null) {
            MaterialAlertDialogBuilder(this).setTitle("¿Ya la cargaste?")
                .setMessage("Ya hay una boleta de ${servicio.nombre} de ${periodoLargo(b.periodo)} por ${pesos(otra.importe)}. " +
                    "Si es otra (por ejemplo, una cuota o un segundo bimestre), guardala igual.")
                .setPositiveButton("Guardar igual") { _, _ -> confirmarGuardado(b) }
                .setNegativeButton("Cancelar", null).show()
            return
        }
        confirmarGuardado(b)
    }

    /** Envía la boleta como está en pantalla (aunque todavía no se haya guardado). */
    private fun compartirActual(f: File) {
        val b = original?.takeIf { it.archivo == archivo }
        if (b != null) Compartir.compartir(this, listOf(Datos.boleta(this, b.id) ?: b)) else Archivos.compartir(this, f)
    }

    private fun nombreCopia(): String {
        val imp = leerImporte(importe.texto) ?: original?.importe ?: 0.0
        return Compartir.nombreArchivo(Boleta(servicioId = servicio.id, periodo = periodoSel, importe = imp), servicio)
    }

    private val guardarCopia = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val f = File(Archivos.carpeta(this), archivo)
        if (uri != null && archivo.isNotBlank()) trabajar("Guardando la copia…", { Archivos.copiarA(this, f, uri) }) {
            android.widget.Toast.makeText(this, "Copia guardada", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private var guardada = false

    /** Hay una boleta nueva a medio cargar (sobre todo un PDF recién bajado del portal). */
    private fun hayCambiosSinGuardar(): Boolean =
        !guardada && original == null && (archivo.isNotBlank() || importe.texto.isNotBlank())

    private fun salir() {
        if (!hayCambiosSinGuardar()) { finish(); return }
        MaterialAlertDialogBuilder(this).setTitle("¿Guardar la boleta?")
            .setMessage(if (archivo.isNotBlank()) "El PDF ya está bajado. Si salís sin guardar, la boleta no queda en tu lista."
                else "Si salís sin guardar, se pierden los datos cargados.")
            .setPositiveButton("Guardar") { _, _ -> guardar() }
            .setNegativeButton("Salir sin guardar") { _, _ -> guardada = true; finish() }
            .setNeutralButton("Seguir editando", null).show()
    }

    private fun confirmarGuardado(b: Boleta) {
        guardada = true
        Datos.guardarBoleta(this, b)
        // si se quitó el PDF, el archivo viejo se borra cuando ya no lo usa ninguna boleta
        original?.archivo?.takeIf { it.isNotBlank() && it != b.archivo && it !in Datos.archivosEnUso(this) }
            ?.let { File(Archivos.carpeta(this), it).delete() }
        Avisos.revisarVencimientos(this)
        finish()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        if (original != null) {
            menu.add(0, 2, 1, "Compartir")
            menu.add(0, 3, 1, "Guardar copia del PDF…")
            menu.add(0, 1, 2, "Eliminar boleta")
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> salir()
            MENU_INICIO -> if (hayCambiosSinGuardar()) salir() else irAlInicio()
            3 -> if (archivo.isNotBlank()) guardarCopia.launch(nombreCopia())
            2 -> original?.let { Compartir.compartir(this, listOf(Datos.boleta(this, it.id) ?: it)) }
            1 -> original?.let { b ->
                confirmar("¿Eliminar la boleta?", "${servicio.nombre} · ${periodoLargo(b.periodo)} · ${pesos(b.importe)}" +
                    if (b.archivo.isNotBlank()) "\nTambién se borra su PDF de la app (la copia en Descargas queda)." else "", "Eliminar") {
                    Datos.borrarBoleta(this, b.id); finish()
                }
            }
        }
        return true
    }
}
