package ar.pariz.mivivienda

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** Formas de ordenar las boletas. */
enum class Orden(val titulo: String) {
    RECIENTES("Más recientes primero"),
    ANTIGUAS("Más antiguas primero"),
    VENCIMIENTO("Por vencimiento (próximas primero)"),
    IMPORTE_MAYOR("Por importe (mayor primero)"),
    IMPORTE_MENOR("Por importe (menor primero)"),
    SERVICIO("Por servicio");

    fun aplicar(l: List<Boleta>, nombre: (Boleta) -> String): List<Boleta> = when (this) {
        RECIENTES -> l.sortedWith(compareByDescending<Boleta> { it.periodo }.thenByDescending { Datos.fechaOrdenable(it.vencimiento) })
        ANTIGUAS -> l.sortedWith(compareBy<Boleta> { it.periodo }.thenBy { Datos.fechaOrdenable(it.vencimiento) })
        VENCIMIENTO -> l.sortedWith(compareBy<Boleta>({ it.vencimiento.isBlank() }, { Datos.fechaOrdenable(it.vencimiento) }))
        IMPORTE_MAYOR -> l.sortedByDescending { it.importe }
        IMPORTE_MENOR -> l.sortedBy { it.importe }
        SERVICIO -> l.sortedWith(compareBy<Boleta> { nombre(it) }.thenByDescending { it.periodo })
    }
}

/**
 * Compartir y guardar boletas con nombres que se entienden
 * («2026-11 Luz EPEN $15.230,50.pdf») en lugar del nombre interno del archivo.
 */
object Compartir {

    private fun seguro(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "-").replace(Regex("\\s+"), " ").trim()

    fun nombreArchivo(b: Boleta, s: Servicio?): String {
        val partes = listOfNotNull(b.periodo, s?.nombre, s?.empresa?.takeIf { it.isNotBlank() && it != s.nombre },
            pesos(b.importe).replace(" ", " "))
        return seguro(partes.joinToString(" ")) + ".pdf"
    }

    /** Resumen en texto (para WhatsApp o correo), sirve también para boletas sin PDF. */
    fun resumen(ctx: Context, boletas: List<Boleta>): String = buildString {
        val casa = boletas.firstOrNull()?.let { Datos.servicio(ctx, it.servicioId) }?.let { Datos.casa(ctx, it.casaId) }
        if (casa != null) appendLine("${casa.nombre}${if (casa.direccion.isNotBlank()) " · ${casa.direccion}" else ""}")
        for (b in boletas) {
            val s = Datos.servicio(ctx, b.servicioId)
            append("• ${s?.nombre ?: "Servicio"}")
            if (s != null && s.numero.isNotBlank()) append(" (${s.tipo.rotuloNumero.removePrefix("N° de ").substringBefore(" /")} ${s.numero})")
            append(" — ${periodoLargo(b.periodo)}: ${pesos(b.importe)}")
            if (b.vencimiento.isNotBlank()) append(", vence ${b.vencimiento}")
            append(if (b.pagada) " — pagada${if (b.fechaPago.isNotBlank()) " el ${b.fechaPago}" else ""}" else " — sin pagar")
            appendLine()
        }
        if (boletas.size > 1) appendLine("Total: ${pesos(boletas.sumOf { it.importe })}")
        append("(enviado con Mi Vivienda)")
    }

    /** Comparte una o varias boletas: los PDF con nombre claro y el resumen como texto. */
    fun compartir(ctx: Context, boletas: List<Boleta>) {
        // cada envío en su carpeta: la app que recibe puede leer el archivo un rato después
        val base = Archivos.exporte(ctx, "compartir").apply { mkdirs() }
        base.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 2 * 24 * 3600_000L }?.forEach { it.deleteRecursively() }
        val dir = File(base, System.currentTimeMillis().toString()).apply { mkdirs() }
        val usados = mutableSetOf<String>()
        val uris = ArrayList<Uri>()
        for (b in boletas) {
            if (b.archivo.isBlank()) continue
            val f = File(Archivos.carpeta(ctx), b.archivo).takeIf { it.exists() } ?: continue
            var nombre = nombreArchivo(b, Datos.servicio(ctx, b.servicioId))
            var n = 2
            while (!usados.add(nombre)) nombre = nombre.removeSuffix(".pdf") + " ($n).pdf".also { n++ }
            val copia = File(dir, nombre)
            f.copyTo(copia, overwrite = true)
            uris += Archivos.uri(ctx, copia)
        }
        val texto = resumen(ctx, boletas)
        val i = when {
            uris.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain")
            uris.size == 1 -> Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uris[0])
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/pdf").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }.putExtra(Intent.EXTRA_TEXT, texto).putExtra(Intent.EXTRA_SUBJECT, "Boletas · Mi Vivienda")
        Archivos.enviar(ctx, i, uris, if (boletas.size == 1) "Compartir boleta" else "Compartir ${boletas.size} boletas")
    }

    /**
     * Guarda copias de los PDF en una carpeta elegida por el usuario (del teléfono, una tarjeta
     * o Drive), ordenadas en subcarpetas «Servicio/Año». Devuelve cuántas copió.
     */
    fun guardarEnCarpeta(ctx: Context, arbol: Uri, boletas: List<Boleta>): Int =
        guardarEnCarpeta(ctx, DocumentFile.fromTreeUri(ctx, arbol) ?: throw IllegalStateException("No se puede escribir en esa carpeta."), boletas)

    fun guardarEnCarpeta(ctx: Context, raiz: DocumentFile, boletas: List<Boleta>): Int {
        if (!raiz.canWrite()) throw IllegalStateException("No se puede escribir en esa carpeta. Elegí otra.")
        var n = 0
        for (b in boletas) {
            if (b.archivo.isBlank()) continue
            val f = File(Archivos.carpeta(ctx), b.archivo).takeIf { it.exists() } ?: continue
            val s = Datos.servicio(ctx, b.servicioId)
            val dServ = carpeta(raiz, seguro(s?.nombre ?: "Otros"))
            val dAnio = carpeta(dServ, b.periodo.take(4))
            val nombre = nombreArchivo(b, s)
            if (dAnio.findFile(nombre) != null) { n++; continue }        // ya estaba
            val doc = dAnio.createFile("application/pdf", nombre.removeSuffix(".pdf")) ?: continue
            ctx.contentResolver.openOutputStream(doc.uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            n++
        }
        return n
    }

    private fun carpeta(padre: DocumentFile, nombre: String): DocumentFile =
        padre.findFile(nombre)?.takeIf { it.isDirectory } ?: padre.createDirectory(nombre)
            ?: throw IllegalStateException("No se pudo crear la carpeta $nombre.")
}
