package ar.pariz.mivivienda

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Actualización automática desde las Releases de GitHub (github.com/parizeliseo/MI-VIVIENDA).
 *
 * 1. Consulta la última Release; si tiene un APK con versión más nueva, lo baja.
 * 2. Lo instala con el instalador del sistema (PackageInstaller). Android solo acepta la
 *    actualización si el APK está firmado con la misma clave que la app instalada.
 * 3. Desde Android 12, cuando la propia app fue la que instaló la versión anterior, la
 *    actualización se aplica sin preguntar. Si el sistema pide confirmación (la primera vez,
 *    o en versiones anteriores de Android), se muestra el aviso del sistema o una notificación.
 */
object Actualizador {

    const val ACCION_RESULTADO = "ar.pariz.mivivienda.RESULTADO_ACTUALIZACION"
    private const val PREFS = "actualizador"
    private const val NOTIF = 78

    data class Disponible(val version: String, val apk: String, val tamanio: Long, val notas: String, val pagina: String)

    fun automatica(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getBoolean("automatica", true)
    fun setAutomatica(ctx: Context, si: Boolean) = ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("automatica", si).apply()

    fun versionActual(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** Consulta GitHub. Devuelve null si no hay nada más nuevo (o sin conexión). */
    fun buscar(ctx: Context): Disponible? {
        val con = (URL("https://api.github.com/repos/${Avisos.REPO}/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 15000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        if (con.responseCode != 200) return null
        val o = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
        val tag = o.optString("tag_name").removePrefix("v")
        if (!Avisos.esMasNueva(tag, versionActual(ctx))) return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        return Disponible(tag, apk.getString("browser_download_url"), apk.optLong("size"), o.optString("body"), o.optString("html_url"))
    }

    private fun carpeta(ctx: Context) = File(ctx.cacheDir, "actualizacion").apply { mkdirs() }

    /** Baja el APK (se reanuda si ya estaba bajado) y lo devuelve. */
    fun bajar(ctx: Context, d: Disponible): File {
        val destino = File(carpeta(ctx), "MiVivienda-v${d.version}.apk")
        if (destino.exists() && d.tamanio > 0 && destino.length() == d.tamanio) return destino
        carpeta(ctx).listFiles()?.forEach { it.delete() }
        var url = d.apk
        var saltos = 0
        while (true) {
            val con = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 20000; readTimeout = 60000
            }
            if (con.responseCode in 300..399 && saltos < 6) {
                url = URL(URL(url), con.getHeaderField("Location")).toString()
                if (!url.startsWith("https://")) throw IllegalStateException("Descarga no segura")
                saltos++; continue
            }
            if (con.responseCode != 200) throw IllegalStateException("GitHub respondió ${con.responseCode}")
            val tmp = File(carpeta(ctx), "descarga.tmp")
            con.inputStream.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
            if (d.tamanio > 0 && tmp.length() != d.tamanio) { tmp.delete(); throw IllegalStateException("La descarga quedó incompleta") }
            tmp.renameTo(destino)
            return destino
        }
    }

    /** Entrega el APK al instalador del sistema. El resultado llega a [ResultadoInstalacion]. */
    fun instalar(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val intent = Intent(ctx, ResultadoInstalacion::class.java).setAction(ACCION_RESULTADO).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    /** Todo el proceso, fuera del hilo principal. Devuelve la versión que se está instalando o null. */
    fun buscarEInstalar(ctx: Context): String? {
        val d = buscar(ctx) ?: return null
        Avisos.guardarVersion(ctx, Avisos.Version(d.version, d.pagina))
        val apk = bajar(ctx, d)
        ctx.getSharedPreferences(PREFS, 0).edit().putString("instalando", d.version).apply()
        instalar(ctx, apk)
        return d.version
    }

    fun ultimaRevision(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getLong("revisada", 0)
    fun marcarRevision(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).edit().putLong("revisada", System.currentTimeMillis()).apply()

    /** Si el sistema pide confirmar la instalación y la app no está a la vista, se avisa con una notificación. */
    fun notificarConfirmacion(ctx: Context, confirmar: Intent, version: String) {
        if (!Avisos.puedeNotificar(ctx)) return
        val pi = PendingIntent.getActivity(ctx, NOTIF, confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, Avisos.CANAL_APP)
            .setSmallIcon(R.drawable.ic_download).setColor(PRIM)
            .setContentTitle("Mi Vivienda $version lista para instalar")
            .setContentText("Tocá para terminar la actualización.")
            .setAutoCancel(true).setContentIntent(pi).build()
        try { NotificationManagerCompat.from(ctx).notify(NOTIF, n) } catch (_: SecurityException) {}
    }

    fun notificarListo(ctx: Context, version: String) {
        if (!Avisos.puedeNotificar(ctx)) return
        val pi = PendingIntent.getActivity(ctx, NOTIF + 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, Avisos.CANAL_APP)
            .setSmallIcon(R.drawable.ic_check).setColor(PRIM)
            .setContentTitle("Mi Vivienda se actualizó a la versión $version")
            .setAutoCancel(true).setContentIntent(pi).build()
        try { NotificationManagerCompat.from(ctx).notify(NOTIF, n) } catch (_: SecurityException) {}
    }

    /** true mientras alguna pantalla de la app está abierta (para lanzar la confirmación directamente). */
    @Volatile var enPrimerPlano = false
}

/** Recibe el resultado del instalador del sistema. */
class ResultadoInstalacion : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val version = ctx.getSharedPreferences("actualizador", 0).getString("instalando", "") ?: ""
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmar = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                if (Actualizador.enPrimerPlano) {
                    runCatching { ctx.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Actualizador.notificarConfirmacion(ctx, confirmar, version) }
                } else Actualizador.notificarConfirmacion(ctx, confirmar, version)
            }
            PackageInstaller.STATUS_SUCCESS -> Actualizador.notificarListo(ctx, version)
            else -> ctx.getSharedPreferences("actualizador", 0).edit()
                .putString("error", intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Error ${intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)}").apply()
        }
    }
}

/** Después de actualizarse, Android avisa a la app: se reprograman los avisos. */
class AlActualizarse : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Avisos.programar(ctx)
        val p = ctx.getSharedPreferences("actualizador", 0)
        val v = Actualizador.versionActual(ctx)
        if (p.getString("instalando", "") == v) {
            Actualizador.notificarListo(ctx, v)
            p.edit().remove("instalando").remove("error").apply()
        }
    }
}
