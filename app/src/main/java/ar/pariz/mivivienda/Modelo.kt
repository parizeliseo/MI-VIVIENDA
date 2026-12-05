package ar.pariz.mivivienda

import android.graphics.Color
import org.json.JSONObject
import java.text.Normalizer
import java.util.Calendar
import java.util.UUID

/** En qué grupo de gastos cae cada servicio. */
enum class Rubro(val titulo: String) {
    SERVICIO("Servicios"), IMPUESTO("Impuestos y tasas"), VIVIENDA("Vivienda"), OTRO("Otros gastos")
}

/**
 * Los servicios e impuestos de una vivienda de la zona, con el portal oficial donde se
 * consulta y descarga la boleta. [codigoSigav] es el organismo tal como lo guarda SIGAV.
 */
enum class TipoServicio(
    val titulo: String,
    val prestador: String,
    val url: String,
    val rotuloNumero: String,
    val unidad: String?,
    colorHex: String,
    val icono: Int,
    val rubro: Rubro,
    val codigoSigav: String,
    val ayuda: String,
    val telefono: String = ""
) {
    LUZ("Luz", "EPEN", "https://servicios.epen.gov.ar/", "N° de suministro / contrato", "kWh", "#E0A100",
        R.drawable.ic_bolt, Rubro.SERVICIO, "EPEN",
        "En el portal del EPEN elegí la consulta (factura vigente, deuda o facturas anteriores), pegá tu N° de suministro y escribí el código de la imagen."),
    AGUA("Agua", "Cooperativa de Agua", "http://autogestion.agua.coop:8086/limbo.html", "N° de cuenta / socio", "m³", "#1E88E5",
        R.drawable.ic_water, Rubro.SERVICIO, "COOP_AGUA",
        "Autogestión de la Cooperativa: estado de cuenta, pagos y reimpresión de facturas. Es un portal sin candado (HTTP): no cargues datos de tarjeta desde redes públicas."),
    GAS("Gas", "Camuzzi Gas del Sur", "https://oficinavirtual.camuzzigas.com.ar/busqueda-suministro", "N° de cuenta / suministro", "m³", "#E65100",
        R.drawable.ic_flame, Rubro.SERVICIO, "CAMUZZI",
        "Oficina virtual de Camuzzi: buscá por N° de suministro para ver y descargar la factura y el consumo.",
        telefono = "0810-999-0810"),
    TCI_SMA("TCI municipal", "Municipalidad de San Martín de los Andes", "https://app.sma.gob.ar/rentas/pagar", "N° de cuenta municipal", null, "#7B1FA2",
        R.drawable.ic_city, Rubro.IMPUESTO, "TCI_SMA",
        "Rentas de la Municipalidad de San Martín de los Andes: ingresá tu N° de cuenta para ver, imprimir y pagar la TCI y otras tasas."),
    TCI_JUNIN("TCI municipal", "Municipalidad de Junín de los Andes", "https://oficinavirtual.junindelosandes.gov.ar/consulta/#destino=imponible", "N° de imponible", null, "#7B1FA2",
        R.drawable.ic_city, Rubro.IMPUESTO, "TCI_JUNIN",
        "Oficina virtual de la Municipalidad de Junín de los Andes, consulta por imponible: deuda, impresión y pago de la TCI y otras tasas."),
    INMOBILIARIO("Impuesto inmobiliario", "Rentas Neuquén", "https://rentasneuquenweb.gob.ar/nqn/SCF/impresion_boleta.php", "N° de partida / cuenta", null, "#455A64",
        R.drawable.ic_bank, Rubro.IMPUESTO, "RENTAS_NQN",
        "Rentas de la Provincia del Neuquén: ingresá la partida inmobiliaria para generar la boleta del impuesto."),
    IPVU("Cuota de la vivienda", "IPVU Neuquén", "https://www.ipvuneuquen.gob.ar/", "N° de cuenta IPVU", null, "#2E7D32",
        R.drawable.ic_apartment, Rubro.VIVIENDA, "CUOTA_IPVU",
        "Instituto Provincial de Vivienda y Urbanismo: boletas y chequeras de las cuotas."),
    INTERNET("Internet", "", "", "N° de cliente", null, "#00838F",
        R.drawable.ic_wifi, Rubro.SERVICIO, "INTERNET",
        "Cargá el portal de tu proveedor de internet para abrirlo desde acá."),
    TELEFONO("Teléfono", "", "", "N° de línea / cliente", null, "#6D4C41",
        R.drawable.ic_phone, Rubro.SERVICIO, "TELEFONIA",
        "Cargá el portal de tu compañía para abrirlo desde acá."),
    TV("Cable / TV", "", "", "N° de cliente", null, "#3949AB",
        R.drawable.ic_tv, Rubro.SERVICIO, "TV",
        "Cargá el portal de tu proveedor para abrirlo desde acá."),
    SEGURO("Seguro del hogar", "", "", "N° de póliza", null, "#00695C",
        R.drawable.ic_shield, Rubro.OTRO, "SEGURO",
        "Cargá el portal de tu aseguradora para abrirlo desde acá."),
    OTRO("Otro gasto", "", "", "N° de referencia", null, "#616161",
        R.drawable.ic_receipt, Rubro.OTRO, "OTRO",
        "Expensas, alquiler, mantenimiento o cualquier otro gasto fijo de la casa.");

    val color: Int = Color.parseColor(colorHex)
    val colorClaro: Int = Color.argb(0x22, Color.red(color), Color.green(color), Color.blue(color))

    /** El que hay que ofrecer al crear una vivienda nueva en esa localidad. */
    companion object {
        fun deSigav(codigo: String): TipoServicio = when (codigo.uppercase()) {
            "EPEN" -> LUZ
            "COOP_AGUA", "AGUA" -> AGUA
            "CAMUZZI", "GAS" -> GAS
            "TCI_SMA" -> TCI_SMA
            "TCI_JUNIN" -> TCI_JUNIN
            "RENTAS_NQN" -> INMOBILIARIO
            "CUOTA_IPVU", "IPVU" -> IPVU
            "INTERNET" -> INTERNET
            "TELEFONIA", "TELEFONO" -> TELEFONO
            "TV", "CABLE" -> TV
            "SEGURO" -> SEGURO
            else -> entries.firstOrNull { it.name == codigo.uppercase() } ?: OTRO
        }

        /** La TCI depende de la localidad: Junín de los Andes tiene su propio portal municipal. */
        fun tciPara(localidad: String): TipoServicio = if (esJunin(localidad)) TCI_JUNIN else TCI_SMA
    }
}

fun sinAcentos(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

fun esJunin(localidad: String): Boolean = sinAcentos(localidad).contains("junin")

const val SAN_MARTIN = "San Martín de los Andes"
const val JUNIN = "Junín de los Andes"

fun nuevoId(): String = UUID.randomUUID().toString()

/** Una vivienda. Se pueden registrar varias (la casa, una cabaña, la de un familiar…). */
data class Casa(
    val id: String = nuevoId(),
    val nombre: String = "Mi casa",
    val direccion: String = "",
    val localidad: String = SAN_MARTIN,
    val barrio: String = "",
    val codigoSigav: String = "",      // legajo de la vivienda en SIGAV (SMA-BM-0001)
    val notas: String = "",
    val creada: Long = System.currentTimeMillis()
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("nombre", nombre).put("direccion", direccion)
        .put("localidad", localidad).put("barrio", barrio).put("codigoSigav", codigoSigav)
        .put("notas", notas).put("creada", creada)

    companion object {
        fun de(o: JSONObject) = Casa(
            o.getString("id"), o.optString("nombre", "Mi casa"), o.optString("direccion"),
            o.optString("localidad", SAN_MARTIN), o.optString("barrio"), o.optString("codigoSigav"),
            o.optString("notas"), o.optLong("creada", System.currentTimeMillis())
        )
    }
}

/** Un servicio o impuesto de una casa: la luz, el agua, la TCI… con su número de cuenta. */
data class Servicio(
    val id: String = nuevoId(),
    val casaId: String,
    val tipo: TipoServicio,
    val numero: String = "",
    val alias: String = "",            // "Luz de la cabaña", "Wifi"…
    val titular: String = "",
    val prestador: String = "",        // para internet, teléfono y otros
    val url: String = "",              // portal propio (si se quiere otro distinto del oficial)
    val notas: String = "",
    val creado: Long = System.currentTimeMillis()
) {
    val nombre: String get() = alias.ifBlank { tipo.titulo }
    val empresa: String get() = prestador.ifBlank { tipo.prestador }
    val portal: String get() = url.ifBlank { tipo.url }

    fun json(): JSONObject = JSONObject().put("id", id).put("casaId", casaId).put("tipo", tipo.name)
        .put("numero", numero).put("alias", alias).put("titular", titular).put("prestador", prestador)
        .put("url", url).put("notas", notas).put("creado", creado)

    companion object {
        fun de(o: JSONObject) = Servicio(
            o.getString("id"), o.getString("casaId"),
            runCatching { TipoServicio.valueOf(o.getString("tipo")) }.getOrDefault(TipoServicio.OTRO),
            o.optString("numero"), o.optString("alias"), o.optString("titular"), o.optString("prestador"),
            o.optString("url"), o.optString("notas"), o.optLong("creado", System.currentTimeMillis())
        )
    }
}

/**
 * Una boleta (factura, cuota o tasa) de un servicio. [periodo] es el mes al que corresponde
 * el gasto (AAAA-MM, igual que en SIGAV); [vencimiento] va en dd/mm/aaaa.
 */
data class Boleta(
    val id: String = nuevoId(),
    val servicioId: String,
    val periodo: String,
    val importe: Double = 0.0,
    val vencimiento: String = "",
    val numero: String = "",
    val consumo: Double? = null,
    val pagada: Boolean = false,
    val fechaPago: String = "",
    val archivo: String = "",          // PDF dentro de la app (carpeta boletas)
    val hash: String = "",             // SHA-256 del PDF, evita guardar dos veces la misma boleta
    val notas: String = "",
    val origen: String = "manual",     // manual, portal, pdf, sigav
    val creada: Long = System.currentTimeMillis()
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("servicioId", servicioId).put("periodo", periodo)
        .put("importe", importe).put("vencimiento", vencimiento).put("numero", numero)
        .put("consumo", consumo ?: JSONObject.NULL).put("pagada", pagada).put("fechaPago", fechaPago)
        .put("archivo", archivo).put("hash", hash).put("notas", notas).put("origen", origen).put("creada", creada)

    /** Días hasta el vencimiento (negativo si ya venció); null si no tiene fecha. */
    val diasParaVencer: Long? get() = if (vencimiento.isBlank()) null else diasHasta(vencimiento)
    val vencida: Boolean get() = !pagada && (diasParaVencer ?: 1) < 0

    companion object {
        fun de(o: JSONObject) = Boleta(
            o.getString("id"), o.getString("servicioId"), o.getString("periodo"),
            o.optDouble("importe", 0.0).takeUnless { it.isNaN() } ?: 0.0,
            o.optString("vencimiento"), o.optString("numero"),
            if (o.isNull("consumo") || !o.has("consumo")) null else o.optDouble("consumo").takeUnless { it.isNaN() },
            o.optBoolean("pagada"), o.optString("fechaPago"), o.optString("archivo"), o.optString("hash"),
            o.optString("notas"), o.optString("origen", "manual"), o.optLong("creada", System.currentTimeMillis())
        )
    }
}

/* ---------- Períodos AAAA-MM ---------- */

val MESES_LARGOS = arrayOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
    "septiembre", "octubre", "noviembre", "diciembre")
val MESES_CORTOS = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

fun periodo(anio: Int, mes: Int) = "%04d-%02d".format(anio, mes)

fun periodoActual(): String = Calendar.getInstance().let { periodo(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1) }

fun anioDe(p: String) = p.take(4).toIntOrNull() ?: 0
fun mesDe(p: String) = p.drop(5).take(2).toIntOrNull() ?: 1

/** Suma (o resta) meses a un período. */
fun sumarMeses(p: String, n: Int): String {
    val total = anioDe(p) * 12 + (mesDe(p) - 1) + n
    return periodo(Math.floorDiv(total, 12), Math.floorMod(total, 12) + 1)
}

/** "noviembre 2026" */
fun periodoLargo(p: String): String = "${MESES_LARGOS.getOrElse(mesDe(p) - 1) { "?" }} ${anioDe(p)}"

/** "nov 26" */
fun periodoCorto(p: String): String = "${MESES_CORTOS.getOrElse(mesDe(p) - 1) { "?" }} ${p.drop(2).take(2)}"

/** Los últimos [n] períodos terminando en [hasta], del más viejo al más nuevo. */
fun ultimosPeriodos(n: Int, hasta: String = periodoActual()): List<String> = (n - 1 downTo 0).map { sumarMeses(hasta, -it) }

/** dd/mm/aaaa → AAAA-MM */
fun periodoDeFecha(fecha: String): String? =
    Regex("""(\d{2})/(\d{2})/(\d{4})""").find(fecha)?.destructured?.let { (_, m, a) -> "$a-$m" }

fun hoy(): String = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(java.util.Date())
