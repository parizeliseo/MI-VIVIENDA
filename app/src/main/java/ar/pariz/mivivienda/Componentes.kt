package ar.pariz.mivivienda

import android.app.Activity
import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Calendar

/* ---------- Piezas de pantalla propias de Mi Vivienda ---------- */

/** Estado de una boleta: pagada, vencida, vence hoy / en N días, o sin fecha. */
fun Context.chipEstado(b: Boleta): TextView = when {
    b.pagada -> etiqueta("Pagada", VERDE_CLARO, VERDE)
    b.vencimiento.isBlank() -> etiqueta("Sin pagar", Color.parseColor("#EEF1F5"), GRIS_TEXTO)
    (b.diasParaVencer ?: 1) < 0 -> etiqueta("Venció ${b.vencimiento.take(5)}", ROJO_CLARO, ROJO)
    else -> chipVencimiento(b.vencimiento) ?: etiqueta("Sin pagar", Color.parseColor("#EEF1F5"), GRIS_TEXTO)
}

/** Ícono del servicio dentro de un círculo de su color. */
fun Context.iconoServicio(t: TipoServicio, tam: Int = 40) = iconoCircular(t.icono, t.color, t.colorClaro, tam)

/** Renglón de una boleta para las listas. */
fun Context.filaBoleta(b: Boleta, s: Servicio?, conServicio: Boolean, onClick: () -> Unit): LinearLayout = fila().apply {
    setPadding(dp(16), dp(12), dp(16), dp(12))
    isClickable = true; isFocusable = true
    foreground = efectoToque()
    setOnClickListener { onClick() }
    s?.let { addView(iconoServicio(it.tipo, 38)) }
    val medio = vertical().apply {
        setPadding(dp(12), 0, dp(8), 0)
        val titulo = if (conServicio) (s?.nombre ?: "Servicio borrado") else periodoLargo(b.periodo).replaceFirstChar { it.uppercase() }
        addView(texto(titulo, 15f, true).apply { maxLines = 1 })
        val sub = listOfNotNull(
            if (conServicio) periodoLargo(b.periodo) else null,
            b.consumo?.let { "${numero(it)} ${s?.tipo?.unidad.orEmpty()}".trim() },
            if (b.archivo.isNotBlank()) "PDF" else null
        ).joinToString(" · ")
        if (sub.isNotBlank()) addView(texto(sub, 12.5f, color = GRIS_TEXTO).apply { maxLines = 1 })
    }
    addView(medio, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    addView(vertical().apply {
        gravity = Gravity.END
        // ancho propio (no el de la columna): si no, un chip angosto recorta el importe
        addView(texto(pesos(b.importe), 15f, true).apply { gravity = Gravity.END; isSingleLine = true },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
        addView(chipEstado(b), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3); gravity = Gravity.END })
    })
}

/** 1234.5 → "1.234,5" (sin decimales si es entero). */
fun numero(v: Double): String {
    val f = java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag("es-AR"))
    f.maximumFractionDigits = 2
    return f.format(v)
}

/** Lee importes escritos a mano: "12.345,67", "12345.67", "$ 12 345". */
fun leerImporte(s: String): Double? {
    val t = s.replace("$", "").replace(" ", "").trim()
    if (t.isBlank()) return null
    return when {
        Regex("""^\d{1,3}(\.\d{3})+(,\d+)?$""").matches(t) || t.contains(",") -> t.replace(".", "").replace(",", ".").toDoubleOrNull()
        else -> t.toDoubleOrNull()
    }
}

/** Campo de texto con rótulo flotante (Material). */
class Campo(ctx: Context, rotulo: String, valor: String = "", tipo: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            ayuda: String? = null) {
    val caja = TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        hint = rotulo
        if (ayuda != null) helperText = ayuda
        boxBackgroundColor = Color.WHITE
    }
    val edit: TextInputEditText = TextInputEditText(caja.context).apply { setText(valor); inputType = tipo }
    init { caja.addView(edit) }
    var texto: String
        get() = edit.text?.toString()?.trim().orEmpty()
        set(v) { edit.setText(v) }
    fun error(e: String?) { caja.error = e }
}

/** Contenedor con márgenes para formularios. */
fun LinearLayout.agregarCampo(c: Campo, arriba: Int = 12) =
    addView(c.caja, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(arriba) })

fun Context.copiar(rotulo: String, valor: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(rotulo, valor))
    Toast.makeText(this, "Copiado: $valor", Toast.LENGTH_SHORT).show()
}

/** Selector de fecha; devuelve dd/mm/aaaa. */
fun Activity.elegirFecha(actual: String, listo: (String) -> Unit) {
    val c = Calendar.getInstance()
    Regex("""(\d{2})/(\d{2})/(\d{4})""").find(actual)?.destructured?.let { (d, m, a) -> c.set(a.toInt(), m.toInt() - 1, d.toInt()) }
    DatePickerDialog(this, { _, a, m, d -> listo("%02d/%02d/%04d".format(d, m + 1, a)) },
        c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

/** Selector de mes y año para el período. */
fun Activity.elegirPeriodo(actual: String, listo: (String) -> Unit) {
    val anioHoy = anioDe(periodoActual())
    val anios = (anioHoy + 1 downTo anioHoy - 6).toList()
    val ctx = this
    var mes = mesDe(actual) - 1
    var anio = anioDe(actual).takeIf { it in anios } ?: anioHoy
    val pMes = android.widget.NumberPicker(ctx).apply {
        minValue = 0; maxValue = 11; displayedValues = MESES_LARGOS.map { m -> m.replaceFirstChar { it.uppercase() } }.toTypedArray()
        value = mes; wrapSelectorWheel = true; setOnValueChangedListener { _, _, n -> mes = n }
    }
    val pAnio = android.widget.NumberPicker(ctx).apply {
        minValue = 0; maxValue = anios.size - 1; displayedValues = anios.map { it.toString() }.toTypedArray()
        value = anios.indexOf(anio); wrapSelectorWheel = false; setOnValueChangedListener { _, _, n -> anio = anios[n] }
    }
    val cont = fila().apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(16), dp(16), 0)
        addView(pMes, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
        addView(pAnio, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }
    MaterialAlertDialogBuilder(this).setTitle("Mes de la boleta").setView(cont)
        .setPositiveButton("Listo") { _, _ -> listo(periodo(anio, mes + 1)) }
        .setNegativeButton("Cancelar", null).show()
}

/** Mensaje simple con un botón. */
fun Context.aviso(titulo: String, mensaje: String) {
    MaterialAlertDialogBuilder(this).setTitle(titulo).setMessage(mensaje).setPositiveButton("Entendido", null).show()
}

fun Context.confirmar(titulo: String, mensaje: String, si: String, accion: () -> Unit) {
    MaterialAlertDialogBuilder(this).setTitle(titulo).setMessage(mensaje)
        .setPositiveButton(si) { _, _ -> accion() }.setNegativeButton("Cancelar", null).show()
}

/** Elegir uno de los servicios de la casa actual (para cargar una boleta o un PDF recibido). */
fun Activity.elegirServicio(casa: Casa, titulo: String = "¿De qué servicio es?", listo: (Servicio) -> Unit) {
    val lista = Datos.servicios(this, casa.id)
    if (lista.isEmpty()) {
        confirmar("Primero agregá un servicio", "Esta casa todavía no tiene servicios cargados.", "Agregar") {
            startActivity(Intent(this, CasaActivity::class.java).putExtra(CasaActivity.EXTRA_CASA, casa.id))
        }
        return
    }
    MaterialAlertDialogBuilder(this).setTitle(titulo)
        .setItems(lista.map { s -> s.nombre + (if (s.numero.isNotBlank()) " · ${s.numero}" else "") }.toTypedArray()) { _, i -> listo(lista[i]) }
        .setNegativeButton("Cancelar", null).show()
}

/** Cartel suave de ayuda (fondo amarillo claro). */
fun Context.nota(t: String): TextView = texto(t, 13f, color = Color.parseColor("#6B5300")).apply {
    setPadding(dp(14), dp(10), dp(14), dp(10))
    background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(AMARILLO_CLARO) }
}

/** Pantalla vacía con ícono, texto y botón. */
fun Context.vacio(icono: Int, encabezado: String, mensaje: String, textoBoton: String? = null, accion: (() -> Unit)? = null): View = vertical(32).apply {
    gravity = Gravity.CENTER_HORIZONTAL
    addView(iconoCircular(icono, PRIM, PRIM_CLARO, 64))
    addView(texto(encabezado, 17f, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(4)) })
    addView(texto(mensaje, 14f, color = GRIS_TEXTO).apply { gravity = Gravity.CENTER })
    if (textoBoton != null && accion != null) addView(boton(textoBoton) { accion() }, lp(16))
}

fun EditText.alCambiar(f: (String) -> Unit) = addTextChangedListener(object : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(s: android.text.Editable?) { f(s?.toString().orEmpty()) }
})

/** Hace un trabajo largo fuera del hilo principal con un cartel de espera; los errores se muestran. */
fun <T> Activity.trabajar(mensaje: String, trabajo: () -> T, listo: (T) -> Unit) {
    val dlg = MaterialAlertDialogBuilder(this).setMessage(mensaje).setCancelable(false).show()
    Thread {
        val r = runCatching(trabajo)
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            runCatching { dlg.dismiss() }
            r.fold(listo) { aviso("No se pudo completar", it.message ?: it.toString()) }
        }
    }.start()
}
