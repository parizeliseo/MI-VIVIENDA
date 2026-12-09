package ar.pariz.mivivienda

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Un PDF recibido: el archivo guardado, su huella y si ya estaba registrado en otra boleta. */
data class PdfRecibido(val archivo: File, val hash: String, val existente: Boleta?)

/**
 * Boletas en PDF: se guardan dentro de la app (carpeta "boletas"), sin duplicados, y se
 * copian a Descargas/Mi Vivienda para verlas con cualquier gestor de archivos.
 */
object Archivos {

    const val MAX_BYTES = 25 * 1024 * 1024

    fun carpeta(ctx: Context): File = File(ctx.filesDir, "boletas").apply { mkdirs() }

    fun huella(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun esPdf(bytes: ByteArray) = bytes.size >= 5 && String(bytes, 0, 5, Charsets.ISO_8859_1) == "%PDF-"

    private fun limpio(s: String, max: Int = 24) = sinAcentos(s).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(max)

    /** Guarda un PDF para un servicio. Si es la misma boleta que ya estaba, devuelve la existente. */
    fun guardarPdf(ctx: Context, bytes: ByteArray, servicio: Servicio?): PdfRecibido {
        if (!esPdf(bytes)) throw IllegalStateException("No es un PDF (puede que la página haya devuelto otra cosa o que haya vencido la sesión).")
        if (bytes.size > MAX_BYTES) throw IllegalStateException("El PDF es demasiado grande (más de 25 MB).")
        val hash = huella(bytes)
        Datos.boletaConHash(ctx, hash)?.let { b ->
            val f = File(carpeta(ctx), b.archivo)
            if (f.exists()) return PdfRecibido(f, hash, b)
        }
        // mismo PDF ya bajado pero todavía sin boleta (por ejemplo, se canceló el formulario)
        carpeta(ctx).listFiles()?.firstOrNull { it.name.contains(hash.take(10)) }?.let { return PdfRecibido(it, hash, null) }

        val fecha = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val nombre = listOf(
            servicio?.tipo?.name?.lowercase() ?: "boleta",
            servicio?.numero?.let { limpio(it) }?.ifBlank { null },
            fecha, hash.take(10)
        ).filterNotNull().joinToString("_") + ".pdf"
        val destino = File(carpeta(ctx), nombre)
        val tmp = File(carpeta(ctx), "$nombre.tmp")
        tmp.writeBytes(bytes)
        tmp.renameTo(destino)
        copiarADescargas(ctx, destino, servicio)
        return PdfRecibido(destino, hash, null)
    }

    /** Baja un archivo con las cookies de la sesión del portal. Se llama fuera del hilo principal. */
    fun bajar(url: String, userAgent: String?, referer: String?): ByteArray {
        var actual = url
        var saltos = 0
        val inicioSeguro = url.startsWith("https://")
        while (true) {
            val con = (URL(actual).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20000
                readTimeout = 60000
                CookieManager.getInstance().getCookie(actual)?.let { setRequestProperty("Cookie", it) }
                userAgent?.let { setRequestProperty("User-Agent", it) }
                referer?.let { setRequestProperty("Referer", it) }
            }
            val code = con.responseCode
            if (code in 300..399 && saltos < 6) {
                val loc = con.getHeaderField("Location") ?: throw IllegalStateException("Redirección sin destino")
                actual = URL(URL(actual), loc).toString()
                if (inicioSeguro && !actual.startsWith("https://")) throw IllegalStateException("Redirección no segura")
                saltos++
                continue
            }
            if (code != 200) throw IllegalStateException("El portal respondió $code")
            val largo = con.contentLengthLong
            if (largo > MAX_BYTES) throw IllegalStateException("El archivo es demasiado grande.")
            return con.inputStream.use { it.readBytes() }
        }
    }

    fun nombreSugerido(url: String, disposicion: String?, mime: String?): String =
        URLUtil.guessFileName(url, disposicion, mime ?: "application/pdf")

    /** Lee un archivo que llega de otra app o del selector de archivos. */
    fun leerUri(ctx: Context, uri: Uri, max: Int = MAX_BYTES): ByteArray {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = ins.read(buf); if (n <= 0) break
                total += n
                if (total > max) throw IllegalStateException("El archivo es demasiado grande.")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: throw IllegalStateException("No se pudo abrir el archivo.")
        return bytes
    }

    fun nombreDeUri(ctx: Context, uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    /** Copia a Descargas/Mi Vivienda/<servicio>. Si no se puede, el PDF igual queda en la app. */
    fun copiarADescargas(ctx: Context, f: File, servicio: Servicio?) {
        val sub = "Mi Vivienda" + (servicio?.let { "/" + it.nombre.replace(Regex("[\\\\/:*?\"<>|]"), "-") } ?: "")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + sub)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return
                ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), sub)
                dir.mkdirs()
                f.copyTo(File(dir, f.name), overwrite = true)
            }
        } catch (_: Exception) { }
    }

    /** Borra PDF que no usa ninguna boleta (descargas que se cancelaron), pasado un día. */
    fun limpiar(ctx: Context): Int {
        val enUso = Datos.archivosEnUso(ctx)
        var n = 0
        carpeta(ctx).listFiles()?.forEach { f ->
            if (f.name !in enUso && System.currentTimeMillis() - f.lastModified() > 24 * 3600_000L) { if (f.delete()) n++ }
        }
        return n
    }

    fun uri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    /** Abre el PDF en el visor de la app (no hace falta tener otra app instalada). */
    fun abrir(ctx: Context, f: File, boletaId: String? = null) {
        ctx.startActivity(Intent(ctx, VisorPdfActivity::class.java)
            .putExtra(VisorPdfActivity.EXTRA_ARCHIVO, f.absolutePath)
            .putExtra(VisorPdfActivity.EXTRA_BOLETA, boletaId))
    }

    /** Abre el PDF con otra app del teléfono (lector de PDF, Drive…). */
    fun abrirAfuera(ctx: Context, f: File) {
        val u = uri(ctx, f)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        i.clipData = android.content.ClipData.newRawUri("boleta", u)
        try { ctx.startActivity(Intent.createChooser(i, "Abrir con").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, "No hay otra app para abrir PDF. Usá el visor de Mi Vivienda.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Lanza el menú de compartir del sistema con permiso de lectura para cada archivo
     * (WhatsApp, Gmail, Drive, Telegram, Bluetooth…).
     */
    fun enviar(ctx: Context, intent: Intent, uris: List<Uri>, titulo: String) {
        if (uris.isNotEmpty()) {
            val clip = android.content.ClipData.newRawUri("", uris[0])
            uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val elegir = Intent.createChooser(intent, titulo)
        if (uris.isNotEmpty()) elegir.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { ctx.startActivity(elegir) }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, "No hay ninguna app para compartir.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun compartir(ctx: Context, f: File, tipo: String = "application/pdf", titulo: String = "Compartir boleta") {
        val u = uri(ctx, f)
        enviar(ctx, Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, u), listOf(u), titulo)
    }

    /** Copia un archivo a un destino elegido por el usuario (Guardar como…). */
    fun copiarA(ctx: Context, f: File, destino: Uri) {
        val out = ctx.contentResolver.openOutputStream(destino) ?: throw IllegalStateException("No se pudo crear el archivo.")
        out.use { o -> f.inputStream().use { it.copyTo(o) } }
    }

    /** Archivo temporal para exportar (CSV, respaldo) y compartir. */
    fun exporte(ctx: Context, nombre: String): File = File(File(ctx.cacheDir, "exportes").apply { mkdirs() }, nombre)
}
