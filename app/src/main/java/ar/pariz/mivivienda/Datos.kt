package ar.pariz.mivivienda

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Todo lo que guarda la app: casas, servicios y boletas, en un único archivo JSON dentro
 * del teléfono. Se mantiene en memoria y se escribe completo (en un archivo temporal que
 * después reemplaza al anterior) para que un corte nunca deje el registro a medias.
 */
object Datos {

    const val VERSION_FORMATO = 1
    private const val ARCHIVO = "datos.json"

    private var cargado = false
    private val casas = linkedMapOf<String, Casa>()
    private val servicios = linkedMapOf<String, Servicio>()
    private val boletas = linkedMapOf<String, Boleta>()
    private var enLote = 0
    private var pendienteGuardar = false

    private fun archivo(ctx: Context) = File(ctx.filesDir, ARCHIVO)

    @Synchronized
    private fun cargar(ctx: Context) {
        if (cargado) return
        cargado = true
        val f = archivo(ctx)
        if (!f.exists()) return
        runCatching { leerJson(JSONObject(f.readText())) }
            .onFailure {
                // Un archivo dañado no se pisa: se aparta para poder recuperarlo y se arranca vacío.
                f.copyTo(File(ctx.filesDir, "datos_danado_${System.currentTimeMillis()}.json"), overwrite = true)
            }
    }

    private fun leerJson(o: JSONObject) {
        casas.clear(); servicios.clear(); boletas.clear()
        o.optJSONArray("casas")?.let { a -> for (i in 0 until a.length()) Casa.de(a.getJSONObject(i)).let { casas[it.id] = it } }
        o.optJSONArray("servicios")?.let { a -> for (i in 0 until a.length()) Servicio.de(a.getJSONObject(i)).let { servicios[it.id] = it } }
        o.optJSONArray("boletas")?.let { a -> for (i in 0 until a.length()) Boleta.de(a.getJSONObject(i)).let { boletas[it.id] = it } }
    }

    @Synchronized
    fun json(ctx: Context): JSONObject {
        cargar(ctx)
        return JSONObject()
            .put("formato", "MI_VIVIENDA").put("version", VERSION_FORMATO)
            .put("casas", JSONArray(casas.values.map { it.json() }))
            .put("servicios", JSONArray(servicios.values.map { it.json() }))
            .put("boletas", JSONArray(boletas.values.map { it.json() }))
    }

    @Synchronized
    private fun guardar(ctx: Context) {
        if (enLote > 0) { pendienteGuardar = true; return }
        // Se escribe en segundo plano para que la pantalla no espere al disco. Varios cambios
        // seguidos se juntan en una sola escritura; cada pantalla, al salir, espera a que termine.
        sucio = true
        val app = ctx.applicationContext
        escritor.execute { escribirSiHaceFalta(app) }
    }

    private val escritor = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "datos").apply { isDaemon = true } }
    @Volatile private var sucio = false

    private fun escribirSiHaceFalta(ctx: Context) {
        val texto = synchronized(this) { if (!sucio) return; sucio = false; json(ctx).toString() }
        val f = archivo(ctx)
        val tmp = File(ctx.filesDir, "$ARCHIVO.tmp")
        tmp.outputStream().use { out -> out.write(texto.toByteArray()); out.fd.sync() }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** Espera a que lo pendiente quede escrito en el disco (al salir de una pantalla y en respaldos). */
    fun esperarEscritura(msMax: Long = 3000) {
        runCatching { escritor.submit {}.get(msMax, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    /** Varios cambios seguidos se guardan una sola vez al final. */
    @Synchronized
    fun <T> lote(ctx: Context, bloque: () -> T): T {
        cargar(ctx)
        enLote++
        try { return bloque() } finally {
            enLote--
            if (enLote == 0 && pendienteGuardar) { pendienteGuardar = false; guardar(ctx) }
        }
    }

    /** Reemplaza todo (restaurar un respaldo). */
    @Synchronized
    fun reemplazar(ctx: Context, o: JSONObject) {
        cargar(ctx)
        leerJson(o)
        guardar(ctx)
    }

    /** Solo para pruebas. */
    fun reiniciar() {
        esperarEscritura()
        synchronized(this) { cargado = false; casas.clear(); servicios.clear(); boletas.clear(); enLote = 0 }
    }

    // ---------- Casas ----------

    @Synchronized fun casas(ctx: Context): List<Casa> { cargar(ctx); return casas.values.sortedBy { it.creada } }
    @Synchronized fun casa(ctx: Context, id: String?): Casa? { cargar(ctx); return id?.let { casas[it] } }

    @Synchronized
    fun guardarCasa(ctx: Context, c: Casa) { cargar(ctx); casas[c.id] = c; guardar(ctx) }

    @Synchronized
    fun borrarCasa(ctx: Context, id: String) {
        cargar(ctx)
        lote(ctx) {
            servicios.values.filter { it.casaId == id }.map { it.id }.forEach { borrarServicio(ctx, it) }
            casas.remove(id)
            pendienteGuardar = true
        }
        if (casaActualId(ctx) == id) elegirCasa(ctx, casas.keys.firstOrNull())
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("mivivienda", 0)

    fun casaActualId(ctx: Context): String? = prefs(ctx).getString("casa_actual", null)

    fun elegirCasa(ctx: Context, id: String?) = prefs(ctx).edit().putString("casa_actual", id).apply()

    /** La casa que se está mirando (la elegida o la primera). */
    @Synchronized
    fun casaActual(ctx: Context): Casa? {
        cargar(ctx)
        return casas[casaActualId(ctx)] ?: casas.values.minByOrNull { it.creada }
    }

    // ---------- Servicios ----------

    /** Servicios de una casa en un orden fijo: luz, agua, gas, impuestos, el resto. */
    @Synchronized
    fun servicios(ctx: Context, casaId: String): List<Servicio> {
        cargar(ctx)
        return servicios.values.filter { it.casaId == casaId }.sortedWith(compareBy({ it.tipo.ordinal }, { it.creado }))
    }

    @Synchronized fun servicio(ctx: Context, id: String?): Servicio? { cargar(ctx); return id?.let { servicios[it] } }

    @Synchronized
    fun guardarServicio(ctx: Context, s: Servicio) { cargar(ctx); servicios[s.id] = s; guardar(ctx) }

    @Synchronized
    fun borrarServicio(ctx: Context, id: String) {
        cargar(ctx)
        boletas.values.filter { it.servicioId == id }.forEach {
            if (it.archivo.isNotBlank()) File(Archivos.carpeta(ctx), it.archivo).delete()
            boletas.remove(it.id)
        }
        servicios.remove(id)
        guardar(ctx)
    }

    /** Busca el servicio de una casa por tipo y número (sin importar ceros, espacios ni guiones). */
    @Synchronized
    fun buscarServicio(ctx: Context, casaId: String, tipo: TipoServicio, numero: String): Servicio? {
        cargar(ctx)
        val n = normalizarNumero(numero)
        return servicios.values.firstOrNull { it.casaId == casaId && it.tipo == tipo && normalizarNumero(it.numero) == n }
    }

    fun normalizarNumero(s: String): String =
        s.uppercase().replace(Regex("[^0-9A-Z]"), "").trimStart('0')

    // ---------- Boletas ----------

    @Synchronized fun boleta(ctx: Context, id: String?): Boleta? { cargar(ctx); return id?.let { boletas[it] } }

    /** Boletas de un servicio, la más reciente primero. */
    @Synchronized
    fun boletas(ctx: Context, servicioId: String): List<Boleta> {
        cargar(ctx)
        return boletas.values.filter { it.servicioId == servicioId }.sortedWith(ordenBoletas)
    }

    /** Todas las boletas de una casa, la más reciente primero. */
    @Synchronized
    fun boletasDeCasa(ctx: Context, casaId: String): List<Boleta> {
        cargar(ctx)
        val ids = servicios.values.filter { it.casaId == casaId }.map { it.id }.toSet()
        return boletas.values.filter { it.servicioId in ids }.sortedWith(ordenBoletas)
    }

    @Synchronized fun todasLasBoletas(ctx: Context): List<Boleta> { cargar(ctx); return boletas.values.toList() }

    private val ordenBoletas = compareByDescending<Boleta> { it.periodo }
        .thenByDescending { fechaOrdenable(it.vencimiento) }.thenByDescending { it.creada }

    /** dd/mm/aaaa → aaaammdd para ordenar (camino rápido sin expresiones regulares: se usa al ordenar miles). */
    fun fechaOrdenable(f: String): String =
        if (f.length == 10 && f[2] == '/' && f[5] == '/') f.substring(6) + f.substring(3, 5) + f.substring(0, 2)
        else REGEX_FECHA.find(f)?.destructured?.let { (d, m, a) -> "$a$m$d" } ?: ""

    private val REGEX_FECHA = Regex("""(\d{2})/(\d{2})/(\d{4})""")

    @Synchronized
    fun guardarBoleta(ctx: Context, b: Boleta) { cargar(ctx); boletas[b.id] = b; guardar(ctx) }

    @Synchronized
    fun borrarBoleta(ctx: Context, id: String) {
        cargar(ctx)
        boletas.remove(id)?.let { b ->
            // el PDF se borra solo si ninguna otra boleta lo usa
            if (b.archivo.isNotBlank() && boletas.values.none { it.archivo == b.archivo })
                File(Archivos.carpeta(ctx), b.archivo).delete()
        }
        guardar(ctx)
    }

    @Synchronized
    fun boletaConHash(ctx: Context, hash: String): Boleta? {
        cargar(ctx)
        return if (hash.isBlank()) null else boletas.values.firstOrNull { it.hash == hash }
    }

    /** Otra boleta del mismo servicio y período (para avisar de un posible duplicado). */
    @Synchronized
    fun mismaBoleta(ctx: Context, b: Boleta): Boleta? {
        cargar(ctx)
        return boletas.values.firstOrNull {
            it.id != b.id && it.servicioId == b.servicioId && it.periodo == b.periodo &&
                (b.numero.isBlank() || it.numero.isBlank() || normalizarNumero(it.numero) == normalizarNumero(b.numero))
        }
    }

    /** Boletas sin pagar de una casa, la que vence antes primero (las sin fecha al final). */
    @Synchronized
    fun pendientes(ctx: Context, casaId: String): List<Boleta> =
        boletasDeCasa(ctx, casaId).filter { !it.pagada }
            .sortedWith(compareBy({ it.vencimiento.isBlank() }, { fechaOrdenable(it.vencimiento) }, { it.periodo }))

    /** Archivos PDF que usa alguna boleta. */
    @Synchronized
    fun archivosEnUso(ctx: Context): Set<String> { cargar(ctx); return boletas.values.map { it.archivo }.filter { it.isNotBlank() }.toSet() }
}

/** Cuentas de gastos de una casa a partir de sus boletas. */
object Gastos {

    /** Total por período y por servicio: {"2026-11": {servicioId: total}}. */
    fun porMes(ctx: Context, casaId: String): Map<String, Map<String, Double>> {
        val out = sortedMapOf<String, MutableMap<String, Double>>()
        for (b in Datos.boletasDeCasa(ctx, casaId)) {
            val m = out.getOrPut(b.periodo) { linkedMapOf() }
            m[b.servicioId] = (m[b.servicioId] ?: 0.0) + b.importe
        }
        return out
    }

    fun totalMes(porMes: Map<String, Map<String, Double>>, p: String): Double = porMes[p]?.values?.sum() ?: 0.0

    fun totalAnio(porMes: Map<String, Map<String, Double>>, anio: Int): Double =
        porMes.filterKeys { anioDe(it) == anio }.values.sumOf { it.values.sum() }

    /** Total del año por servicio. */
    fun porServicio(porMes: Map<String, Map<String, Double>>, anio: Int): Map<String, Double> {
        val out = linkedMapOf<String, Double>()
        porMes.filterKeys { anioDe(it) == anio }.values.forEach { m -> m.forEach { (k, v) -> out[k] = (out[k] ?: 0.0) + v } }
        return out
    }

    /** Promedio de los meses que tienen algún gasto en el rango. */
    fun promedio(porMes: Map<String, Map<String, Double>>, periodos: List<String>): Double {
        val conGasto = periodos.map { totalMes(porMes, it) }.filter { it > 0 }
        return if (conGasto.isEmpty()) 0.0 else conGasto.average()
    }

    fun anios(porMes: Map<String, Map<String, Double>>): List<Int> =
        (porMes.keys.map { anioDe(it) } + anioDe(periodoActual())).distinct().sortedDescending()

    /** Variación porcentual (null si no hay base para comparar). */
    fun variacion(actual: Double, anterior: Double): Double? =
        if (anterior <= 0.0 || actual <= 0.0) null else (actual - anterior) / anterior * 100.0
}
