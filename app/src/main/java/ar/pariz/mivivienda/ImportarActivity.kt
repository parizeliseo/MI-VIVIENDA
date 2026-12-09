package ar.pariz.mivivienda

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import org.json.JSONObject

/**
 * Recibe lo que se comparte con Mi Vivienda desde otra app (WhatsApp, correo, Descargas…):
 * una boleta en PDF, la ficha de la vivienda exportada por SIGAV o un respaldo.
 */
class ImportarActivity : Pantalla() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Guardar en Mi Vivienda"
        setContentView(vacio(R.drawable.ic_download, "Recibiendo…", "Un momento."))
        if (savedInstanceState != null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri == null) { finish(); return }
        val tipo = (intent.type ?: contentResolver.getType(uri)).orEmpty()
        val nombre = Archivos.nombreDeUri(this, uri).lowercase()
        when {
            tipo.contains("pdf") || nombre.endsWith(".pdf") -> recibirPdf(uri, cerrar = true)
            tipo.contains("zip") || nombre.endsWith(".zip") -> restaurarArchivoRespaldo(uri) { irAlInicio() }
            else -> importarArchivoFicha(uri) { irAlInicio() }
        }
    }
}

/** Importa la ficha de una vivienda exportada por SIGAV. */
fun Activity.importarArchivoFicha(uri: Uri, despues: () -> Unit) {
    trabajar("Leyendo la ficha…", {
        val o = JSONObject(String(Archivos.leerUri(this, uri, 20 * 1024 * 1024)))
        FichaSigav.importar(this, o)
    }) { r ->
        val m = buildString {
            append(if (r.actualizada) "Se actualizó " else "Se cargó ")
            append("«${r.casa.nombre}»")
            if (r.casa.codigoSigav.isNotBlank()) append(" (legajo ${r.casa.codigoSigav})")
            append(".\n\nServicios nuevos: ${r.serviciosNuevos}\nBoletas nuevas: ${r.boletasNuevas}")
            append("\n\nRevisá los números de cuenta en «Datos de esta casa y servicios».")
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Ficha de SIGAV importada").setMessage(m)
            .setPositiveButton("Listo") { _, _ -> despues() }.setOnCancelListener { despues() }.show()
    }
}

/** Reemplaza todo por un respaldo, después de confirmarlo. */
fun Activity.restaurarArchivoRespaldo(uri: Uri, despues: () -> Unit) {
    val hay = Datos.todasLasBoletas(this).size
    val msg = if (hay > 0 || Datos.casas(this).isNotEmpty())
        "Se reemplaza todo lo que tiene ahora la app ($hay boletas) por el contenido del respaldo." else "Se cargan las casas, servicios y boletas del respaldo."
    com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("¿Restaurar el respaldo?").setMessage(msg)
        .setPositiveButton("Restaurar") { _, _ ->
            trabajar("Restaurando…", { Respaldo.restaurar(this, uri) }) { (c, b) ->
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Respaldo restaurado")
                    .setMessage("Casas: $c\nBoletas: $b").setPositiveButton("Listo") { _, _ -> despues() }
                    .setOnCancelListener { despues() }.show()
            }
        }
        .setNegativeButton("Cancelar") { _, _ -> if (this is ImportarActivity) finish() }
        .setOnCancelListener { if (this is ImportarActivity) finish() }
        .show()
}

/** Guarda un PDF recibido en el servicio que elija el usuario y abre la boleta para revisarla. */
fun Activity.recibirPdf(uri: Uri, cerrar: Boolean, servicioFijo: Servicio? = null) {
    val casa = Datos.casaActual(this)
    if (casa == null) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Primero cargá tu casa")
            .setMessage("Abrí Mi Vivienda, cargá tu casa y sus servicios, y volvé a compartir la boleta.")
            .setPositiveButton("Entendido") { _, _ -> if (cerrar) finish() }.setOnCancelListener { if (cerrar) finish() }.show()
        return
    }
    fun guardarEn(s: Servicio) {
        trabajar("Guardando la boleta…", { Archivos.guardarPdf(this, Archivos.leerUri(this, uri), s) }) { r ->
            if (r.existente != null) {
                aviso("Ya la tenías", "Esa boleta ya está guardada (${periodoLargo(r.existente.periodo)}, ${pesos(r.existente.importe)}).")
                startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, r.existente.id))
            } else {
                startActivity(Intent(this, BoletaActivity::class.java)
                    .putExtra(BoletaActivity.EXTRA_SERVICIO, s.id)
                    .putExtra(BoletaActivity.EXTRA_ARCHIVO, r.archivo.name)
                    .putExtra(BoletaActivity.EXTRA_HASH, r.hash)
                    .putExtra(BoletaActivity.EXTRA_ORIGEN, "pdf"))
            }
            if (cerrar) finish()
        }
    }
    if (servicioFijo != null) guardarEn(servicioFijo)
    else elegirServicio(casa, "¿De qué servicio es esta boleta?", cancelado = { if (cerrar) finish() }) { guardarEn(it) }
}
