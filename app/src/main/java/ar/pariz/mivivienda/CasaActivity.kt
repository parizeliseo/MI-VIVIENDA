package ar.pariz.mivivienda

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Datos de una casa y sus servicios. Al crearla se eligen de una vez los servicios que
 * tiene (con su número de cuenta); la TCI se arma según la localidad.
 */
class CasaActivity : Pantalla() {

    companion object {
        const val EXTRA_CASA = "casa"
        const val EXTRA_AGREGAR = "agregar"   // abrir directo el alta de un servicio
    }

    private var casa: Casa? = null
    private lateinit var nombre: Campo
    private lateinit var direccion: Campo
    private lateinit var barrio: Campo
    private lateinit var otraLocalidad: Campo
    private lateinit var codigo: Campo
    private lateinit var notas: Campo
    private lateinit var localidades: RadioGroup
    private val elegidos = linkedMapOf<TipoServicio, Pair<CheckBox, Campo>>()
    private var filaTci: Pair<CheckBox, Campo>? = null
    private var tituloTci: CheckBox? = null

    /** Servicios que se ofrecen al crear la casa (la TCI se resuelve con la localidad). */
    private val ofrecidos = listOf(TipoServicio.LUZ, TipoServicio.AGUA, TipoServicio.GAS, TipoServicio.TCI_SMA,
        TipoServicio.INMOBILIARIO, TipoServicio.IPVU, TipoServicio.INTERNET, TipoServicio.TELEFONO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        casa = Datos.casa(this, intent.getStringExtra(EXTRA_CASA))
        title = if (casa == null) "Nueva casa" else "Datos de la casa"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        dibujar()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_AGREGAR, false)) casa?.let { agregarServicio(it) { dibujar() } }
    }

    override fun onResume() {
        super.onResume()
        // vuelve de otra pantalla: la lista de servicios pudo cambiar
        if (casa != null && ::nombre.isInitialized) refrescarServicios()
    }

    private var contServicios: LinearLayout? = null

    private fun dibujar() {
        val c = casa
        val cont = vertical(16)
        cont.addView(texto("La casa", 16f, true))
        nombre = Campo(this, "Nombre (para reconocerla)", c?.nombre ?: "Mi casa"); cont.agregarCampo(nombre)
        direccion = Campo(this, "Dirección", c?.direccion.orEmpty(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        cont.agregarCampo(direccion)
        barrio = Campo(this, "Barrio (opcional)", c?.barrio.orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        cont.agregarCampo(barrio)

        cont.addView(texto("Localidad", 14f, true).apply { setPadding(0, dp(16), 0, dp(4)) })
        cont.addView(texto("Define el portal de la TCI: cada municipalidad tiene el suyo.", 12.5f, color = GRIS_TEXTO))
        localidades = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val rSma = RadioButton(this).apply { id = View.generateViewId(); text = SAN_MARTIN }
        val rJunin = RadioButton(this).apply { id = View.generateViewId(); text = JUNIN }
        val rOtra = RadioButton(this).apply { id = View.generateViewId(); text = "Otra" }
        localidades.addView(rSma); localidades.addView(rJunin); localidades.addView(rOtra)
        val loc = c?.localidad ?: SAN_MARTIN
        localidades.check(when { esJunin(loc) -> rJunin.id; sinAcentos(loc).contains("martin") -> rSma.id; else -> rOtra.id })
        cont.addView(localidades)
        otraLocalidad = Campo(this, "¿Cuál?", if (esJunin(loc) || sinAcentos(loc).contains("martin")) "" else loc,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        cont.agregarCampo(otraLocalidad, 4)
        fun localidadElegida(): String = when (localidades.checkedRadioButtonId) {
            rJunin.id -> JUNIN; rOtra.id -> otraLocalidad.texto.ifBlank { "Otra" }; else -> SAN_MARTIN
        }
        otraLocalidad.caja.visibility = if (localidades.checkedRadioButtonId == rOtra.id) View.VISIBLE else View.GONE
        localidades.setOnCheckedChangeListener { _, id ->
            otraLocalidad.caja.visibility = if (id == rOtra.id) View.VISIBLE else View.GONE
            actualizarTci(localidadElegida())
        }

        codigo = Campo(this, "Legajo en SIGAV (opcional)", c?.codigoSigav.orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
            "Si la vivienda está en el sistema de administración (por ejemplo SMA-BM-0001)")
        cont.agregarCampo(codigo, 16)
        notas = Campo(this, "Notas (opcional)", c?.notas.orEmpty(), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        cont.agregarCampo(notas)

        if (c == null) {
            cont.addView(texto("¿Qué servicios e impuestos tiene?", 16f, true).apply { setPadding(0, dp(24), 0, dp(2)) })
            cont.addView(texto("Marcá los que correspondan y, si lo tenés a mano, el número de cuenta (está en cualquier boleta). Lo podés completar después.",
                12.5f, color = GRIS_TEXTO))
            elegidos.clear()
            for (t in ofrecidos) {
                val tipo = if (t == TipoServicio.TCI_SMA) TipoServicio.tciPara(localidadElegida()) else t
                val chk = CheckBox(this).apply {
                    text = "${tipo.titulo} · ${tipo.prestador.ifBlank { "tu proveedor" }}"
                    isChecked = t in setOf(TipoServicio.LUZ, TipoServicio.AGUA, TipoServicio.GAS, TipoServicio.TCI_SMA)
                }
                val num = Campo(this, tipo.rotuloNumero, "", InputType.TYPE_CLASS_TEXT)
                num.caja.visibility = if (chk.isChecked) View.VISIBLE else View.GONE
                chk.setOnCheckedChangeListener { _, si -> num.caja.visibility = if (si) View.VISIBLE else View.GONE }
                cont.addView(chk, cont.lp(8))
                cont.addView(num.caja, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(32) })
                elegidos[t] = chk to num
                if (t == TipoServicio.TCI_SMA) { filaTci = chk to num; tituloTci = chk }
            }
        } else {
            cont.addView(fila().apply {
                setPadding(0, dp(24), 0, dp(4))
                addView(texto("Servicios e impuestos", 16f, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(boton("Agregar", relleno = false) { agregarServicio(c) { refrescarServicios() } })
            })
            contServicios = vertical()
            cont.addView(contServicios)
            refrescarServicios()
        }

        cont.addView(boton("Guardar") { guardar(localidadElegida()) }, cont.lp(24))
        setContentView(ScrollView(this).apply { addView(cont) })
    }

    private fun actualizarTci(localidad: String) {
        val (chk, num) = filaTci ?: return
        val t = TipoServicio.tciPara(localidad)
        chk.text = "${t.titulo} · ${t.prestador}"
        num.caja.hint = t.rotuloNumero
    }

    private fun refrescarServicios() {
        val c = casa ?: return
        val cont = contServicios ?: return
        cont.removeAllViews()
        val lista = Datos.servicios(this, c.id)
        if (lista.isEmpty()) cont.addView(texto("Todavía no hay servicios.", 14f, color = GRIS_TEXTO).apply { setPadding(0, dp(8), 0, dp(8)) })
        val caja = vertical()
        lista.forEachIndexed { i, s ->
            if (i > 0) caja.addView(separador())
            caja.addView(fila().apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isClickable = true; foreground = efectoToque()
                setOnClickListener { editarServicio(s) { refrescarServicios() } }
                addView(iconoServicio(s.tipo, 34))
                addView(vertical().apply {
                    setPadding(dp(12), 0, 0, 0)
                    addView(texto(s.nombre, 14.5f, true))
                    addView(texto(listOf(s.empresa, s.numero.ifBlank { "sin número" }).filter { it.isNotBlank() }.joinToString(" · "), 12.5f, color = GRIS_TEXTO))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(icono(R.drawable.ic_edit, GRIS_TEXTO, 18))
            })
        }
        if (lista.isNotEmpty()) cont.addView(tarjeta(caja).apply {
            (layoutParams as LinearLayout.LayoutParams).setMargins(0, dp(4), 0, 0)
        })
    }

    private fun guardar(localidad: String) {
        if (nombre.texto.isBlank()) { nombre.error("Poné un nombre"); return }
        val nueva = casa == null
        val c = (casa ?: Casa()).copy(
            nombre = nombre.texto, direccion = direccion.texto, localidad = localidad,
            barrio = barrio.texto, codigoSigav = codigo.texto.uppercase(), notas = notas.texto
        )
        Datos.lote(this) {
            Datos.guardarCasa(this, c)
            if (nueva) for ((t, par) in elegidos) {
                val (chk, num) = par
                if (!chk.isChecked) continue
                val tipo = if (t == TipoServicio.TCI_SMA) TipoServicio.tciPara(localidad) else t
                Datos.guardarServicio(this, Servicio(casaId = c.id, tipo = tipo, numero = num.texto))
            }
        }
        Datos.elegirCasa(this, c.id)
        finish()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (casa != null) menu.add(0, 1, 0, "Eliminar esta casa")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            1 -> casa?.let { c ->
                val n = Datos.boletasDeCasa(this, c.id).size
                confirmar("¿Eliminar «${c.nombre}»?", "Se borran sus servicios y sus $n boletas (con los PDF). No se puede deshacer: si querés, guardá antes un respaldo.", "Eliminar") {
                    Datos.borrarCasa(this, c.id); irAlInicio()
                }
            }
        }
        return true
    }
}

/** Alta de un servicio: primero se elige el tipo, después los datos. */
fun Activity.agregarServicio(casa: Casa, listo: () -> Unit) {
    val tipos = TipoServicio.entries.filter { it != TipoServicio.TCI_SMA && it != TipoServicio.TCI_JUNIN } .toMutableList()
    tipos.add(3, TipoServicio.tciPara(casa.localidad))
    MaterialAlertDialogBuilder(this).setTitle("¿Qué querés agregar?")
        .setItems(tipos.map { t -> t.titulo + if (t.prestador.isNotBlank()) " · ${t.prestador}" else "" }.toTypedArray()) { _, i ->
            editarServicio(Servicio(casaId = casa.id, tipo = tipos[i]), nuevo = true, listo = listo)
        }.setNegativeButton("Cancelar", null).show()
}

/** Datos de un servicio: número de cuenta, nombre propio, titular, empresa y portal. */
fun Activity.editarServicio(s: Servicio, nuevo: Boolean = false, listo: () -> Unit) {
    val t = s.tipo
    val cont = vertical(20)
    cont.addView(fila().apply {
        addView(iconoServicio(t, 36))
        addView(vertical().apply {
            setPadding(dp(12), 0, 0, 0)
            addView(texto(t.titulo, 15f, true))
            if (t.prestador.isNotBlank()) addView(texto(t.prestador, 12.5f, color = GRIS_TEXTO))
        })
    })
    val numero = Campo(this, t.rotuloNumero, s.numero, InputType.TYPE_CLASS_TEXT, "Figura en cualquier boleta")
    val alias = Campo(this, "Nombre propio (opcional)", s.alias, ayuda = "Por ejemplo «Luz del quincho»")
    val titular = Campo(this, "Titular (opcional)", s.titular, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
    val empresa = Campo(this, "Empresa", s.prestador, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
    val portal = Campo(this, if (t.url.isBlank()) "Portal para ver y pagar (opcional)" else "Otro portal (opcional)", s.url,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, if (t.url.isBlank()) "Dirección web del portal de clientes" else "Vacío = portal oficial")
    val notas = Campo(this, "Notas (opcional)", s.notas)
    cont.agregarCampo(numero, 16)
    cont.agregarCampo(alias)
    cont.agregarCampo(titular)
    if (t.prestador.isBlank()) cont.agregarCampo(empresa)
    cont.agregarCampo(portal)
    cont.agregarCampo(notas)
    val dlg = MaterialAlertDialogBuilder(this).setTitle(if (nuevo) "Nuevo servicio" else "Editar servicio")
        .setView(ScrollView(this).apply { addView(cont) })
        .setPositiveButton("Guardar", null)
        .setNegativeButton("Cancelar", null)
        .apply { if (!nuevo) setNeutralButton("Eliminar") { _, _ ->
            val n = Datos.boletas(this@editarServicio, s.id).size
            confirmar("¿Eliminar ${s.nombre}?", "Se borran también sus $n boletas y sus PDF.", "Eliminar") {
                Datos.borrarServicio(this@editarServicio, s.id); listo()
            }
        } }
        .show()
    dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        var url = portal.texto
        if (url.isNotBlank() && !url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        if (url.isNotBlank() && android.util.Patterns.WEB_URL.matcher(url).matches().not()) { portal.error("Dirección web no válida"); return@setOnClickListener }
        Datos.guardarServicio(this, s.copy(numero = numero.texto, alias = alias.texto, titular = titular.texto,
            prestador = if (t.prestador.isBlank()) empresa.texto else s.prestador, url = url, notas = notas.texto))
        dlg.dismiss()
        listo()
    }
}
