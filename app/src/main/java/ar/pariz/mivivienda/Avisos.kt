package ar.pariz.mivivienda

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Avisos de la app:
 *  - boletas sin pagar que vencen en 3 días, mañana u hoy (con sonido);
 *  - nueva versión publicada en GitHub.
 * Un trabajo periódico (cada ~6 h) los revisa.
 */
object Avisos {
    const val CANAL_VENC = "vencimientos"
    const val CANAL_APP = "actualizaciones"
    private const val TRABAJO = "revision"
    private const val PREFS = "avisos"
    const val REPO = "parizeliseo/MI-VIVIENDA"

    fun activos(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getBoolean("activos", true)

    fun activar(ctx: Context, si: Boolean) {
        ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("activos", si).apply()
        programar(ctx)
    }

    fun crearCanales(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val sonido = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        nm.createNotificationChannel(NotificationChannel(CANAL_VENC, "Vencimientos de boletas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Aviso unos días antes, el día anterior y el día del vencimiento de cada boleta sin pagar"
            setSound(sonido, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CANAL_APP, "Nuevas versiones", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Aviso cuando hay una versión nueva de Mi Vivienda"
        })
    }

    fun programar(ctx: Context) {
        runCatching { crearCanales(ctx) }
        runCatching {
            val pedido = PeriodicWorkRequestBuilder<RevisionWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, pedido)
        }
    }

    fun puedeNotificar(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** Boletas por avisar hoy: sin pagar y a 3, 1 o 0 días del vencimiento. */
    fun porAvisar(ctx: Context): List<Pair<Boleta, Long>> =
        Datos.casas(ctx).flatMap { Datos.pendientes(ctx, it.id) }
            .mapNotNull { b -> b.diasParaVencer?.takeIf { it in diasAviso(ctx) }?.let { b to it } }

    fun diasAviso(ctx: Context): Set<Long> = setOf(Preferencias.anticipacion(ctx).toLong(), 1L, 0L)

    /** Muestra los avisos que falten. Devuelve cuántos mostró. */
    fun revisarVencimientos(ctx: Context): Int {
        if (!activos(ctx) || !puedeNotificar(ctx)) return 0
        val prefs = ctx.getSharedPreferences(PREFS, 0)
        val avisados = prefs.getStringSet("avisados", emptySet())!!.toMutableSet()
        var n = 0
        for ((b, dias) in porAvisar(ctx)) {
            val clave = "${b.id}|$dias"
            if (clave in avisados) continue
            val s = Datos.servicio(ctx, b.servicioId) ?: continue
            mostrar(ctx, b, s, dias)
            avisados.add(clave)
            n++
        }
        prefs.edit().putStringSet("avisados", avisados.toList().takeLast(400).toSet()).apply()
        return n
    }

    private fun mostrar(ctx: Context, b: Boleta, s: Servicio, dias: Long) {
        val abrir = PendingIntent.getActivity(ctx, b.id.hashCode(),
            Intent(ctx, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, b.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cuando = when (dias) { 0L -> "Hoy vence"; 1L -> "Mañana vence"; else -> "En $dias días vence" }
        val casa = Datos.casa(ctx, s.casaId)?.nombre.orEmpty()
        val texto = "${pesos(b.importe)} · ${periodoLargo(b.periodo)} · vence ${b.vencimiento}"
        val nb = NotificationCompat.Builder(ctx, CANAL_VENC)
            .setSmallIcon(s.tipo.icono)
            .setColor(s.tipo.color)
            .setContentTitle("$cuando: ${s.nombre}" + if (Datos.casas(ctx).size > 1) " ($casa)" else "")
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$texto\n${s.empresa}. Si ya la pagaste, marcala como pagada."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(abrir)
        if (s.portal.isNotBlank()) {
            val pagar = PendingIntent.getActivity(ctx, b.id.hashCode() + 1,
                Intent(ctx, PortalActivity::class.java).putExtra(PortalActivity.EXTRA_SERVICIO, s.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nb.addAction(0, "Ir al portal", pagar)
        }
        try { NotificationManagerCompat.from(ctx).notify(("v" + b.id).hashCode(), nb.build()) } catch (_: SecurityException) {}
    }

    // ---------- nueva versión ----------

    data class Version(val nombre: String, val url: String)

    fun versionNueva(ctx: Context): Version? = try {
        val con = (URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 10000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        if (con.responseCode != 200) null else {
            val o = JSONObject(con.inputStream.bufferedReader().readText())
            val tag = o.optString("tag_name").removePrefix("v")
            val actual = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
            val apk = o.optJSONArray("assets")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url")
            } ?: o.optString("html_url")
            if (esMasNueva(tag, actual)) Version(tag, apk) else null
        }
    } catch (_: Exception) { null }

    fun esMasNueva(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    fun guardarVersion(ctx: Context, v: Version?) = ctx.getSharedPreferences(PREFS, 0).edit()
        .putString("nueva_nombre", v?.nombre).putString("nueva_url", v?.url)
        .putLong("nueva_revisada", System.currentTimeMillis()).apply()

    fun versionGuardada(ctx: Context): Version? {
        val p = ctx.getSharedPreferences(PREFS, 0)
        val n = p.getString("nueva_nombre", null) ?: return null
        val actual = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
        return if (esMasNueva(n, actual)) Version(n, p.getString("nueva_url", "")!!) else null
    }

    fun ultimaRevisionVersion(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).getLong("nueva_revisada", 0)

    fun notificarVersion(ctx: Context, v: Version) {
        val p = ctx.getSharedPreferences(PREFS, 0)
        if (p.getString("version_avisada", "") == v.nombre || !puedeNotificar(ctx)) return
        val abrir = PendingIntent.getActivity(ctx, 77, Intent(Intent.ACTION_VIEW, Uri.parse(v.url)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CANAL_APP)
            .setSmallIcon(R.drawable.ic_home)
            .setColor(PRIM)
            .setContentTitle("Mi Vivienda ${v.nombre} disponible")
            .setContentText("Tocá para descargar la nueva versión.")
            .setAutoCancel(true)
            .setContentIntent(abrir)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(77, n) } catch (_: SecurityException) {}
        p.edit().putString("version_avisada", v.nombre).apply()
    }
}

/** Trabajo en segundo plano: avisa vencimientos, limpia PDF sueltos y busca (e instala) versiones nuevas. */
class RevisionWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        runCatching { Avisos.revisarVencimientos(ctx) }
        runCatching { Archivos.limpiar(ctx) }
        if (System.currentTimeMillis() - Actualizador.ultimaRevision(ctx) > TimeUnit.HOURS.toMillis(12)) {
            Actualizador.marcarRevision(ctx)
            if (Actualizador.automatica(ctx)) {
                // baja e instala sola la versión nueva publicada en GitHub
                runCatching { Actualizador.buscarEInstalar(ctx) }
            } else {
                val v = Avisos.versionNueva(ctx)
                Avisos.guardarVersion(ctx, v)
                v?.let { Avisos.notificarVersion(ctx, it) }
            }
        }
        return Result.success()
    }
}
