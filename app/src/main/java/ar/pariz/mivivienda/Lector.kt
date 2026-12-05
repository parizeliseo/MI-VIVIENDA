package ar.pariz.mivivienda

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** Lo que se pudo leer de una boleta. Lo que no aparece claro queda vacío: el usuario lo revisa. */
data class DatosLeidos(
    val importe: Double? = null,
    val vencimiento: String = "",
    val periodo: String = "",
    val consumo: Double? = null,
    val numero: String = ""
) {
    val algo: Boolean get() = importe != null || vencimiento.isNotBlank() || periodo.isNotBlank() || consumo != null || numero.isNotBlank()
}

/**
 * Lectura de boletas en PDF de distintos organismos (EPEN, Cooperativa de Agua, Camuzzi,
 * municipalidades, Rentas). Cada uno tiene su formato y ninguno es público, así que las
 * reglas son tolerantes y buscan los rótulos de siempre: "total a pagar", "vencimiento",
 * "período", "consumo". La pantalla de la boleta muestra lo leído para confirmarlo.
 */
object Lector {

    private const val MONTO = """(\d{1,3}(?:\.\d{3})+,\d{2}|\d+,\d{2}|\d{1,3}(?:,\d{3})+\.\d{2})"""
    private const val FECHA = """(\d{1,2})[/.-](\d{1,2})[/.-](\d{2,4})"""

    private val reVenc = Regex("""(?:venc\w*|vto\.?|1\s*[°º]?\s*(?:er)?\.?\s*venc\w*)[^0-9\n]{0,40}?$FECHA""", RegexOption.IGNORE_CASE)
    private val reFechaSuelta = Regex("""(?<!\d)$FECHA(?!\d)""")

    /** Rótulos de importe, del más confiable al menos. */
    private val rotulosImporte = listOf(
        "total\\s*a\\s*pagar", "importe\\s*a\\s*pagar", "monto\\s*a\\s*pagar", "total\\s*factura\\w*",
        "total\\s*(?:de\\s*la\\s*)?boleta", "saldo\\s*a\\s*pagar", "a\\s*pagar", "total\\s*general", "importe\\s*total",
        "total(?!\\s*(?:neto|gravado|exento|iva|impuestos?|kwh|m3))", "importe"
    ).map { Regex("""(?:$it)[^0-9\n$]{0,30}?\$?\s*$MONTO""", RegexOption.IGNORE_CASE) }

    private val reMontoPesos = Regex("""\$\s*$MONTO""")

    private val rePeriodoNum = Regex(
        """(?:per[ií]odo|mes|cuota|bimestre|liquidaci[oó]n|facturaci[oó]n)[^0-9\n]{0,20}?(\d{1,2})\s*[/-]\s*(\d{4}|\d{2})(?![/\d])""",
        RegexOption.IGNORE_CASE
    )
    private val nombresMes = MESES_LARGOS.joinToString("|") { it.take(3) + "\\w*" } + "|set\\w*"
    private val rePeriodoTexto = Regex("""(?<![a-záéíóú])($nombresMes)\s*(?:de|del|/|-)?\s*(\d{4}|\d{2})(?!\d)""", RegexOption.IGNORE_CASE)

    private val reKwh = Regex("""(\d{1,3}(?:\.\d{3})+|\d{1,6})(?:,\d+)?\s*kwh""", RegexOption.IGNORE_CASE)
    private val reM3 = Regex("""(\d{1,3}(?:\.\d{3})+|\d{1,6})(?:,(\d+))?\s*(?:m3|m³|mts?3)""", RegexOption.IGNORE_CASE)
    private val reConsumoM3 = Regex("""consumo[^0-9\n]{0,40}?(\d{1,3}(?:\.\d{3})+|\d{1,6})(?:,(\d+))?\s*(?:m3|m³|mts?3)""", RegexOption.IGNORE_CASE)
    private val reConsumo = Regex("""consumo[^0-9\n]{0,40}?(\d{1,3}(?:\.\d{3})+|\d{1,6})(?:,(\d+))?(?![/\d])""", RegexOption.IGNORE_CASE)

    private val reNumero = listOf(
        Regex("""(?<!\d)(\d{4,5}-\d{8})(?!\d)"""),                                  // 0001-00003217 / 00007-03125034
        Regex("""(?:factura|comprobante|boleta|liquidaci[oó]n)\s*(?:n[°ºo.]*|nro\.?|n[úu]mero)?\s*:?\s*([A-Z]?\s?\d[\d-]{5,20})""", RegexOption.IGNORE_CASE)
    )

    fun importe(s: String): Double? {
        val t = s.trim()
        // 1.234,56 (formato argentino) o 1,234.56 (algunos sistemas)
        return if (Regex("""\d{1,3}(?:,\d{3})+\.\d{2}""").matches(t)) t.replace(",", "").toDoubleOrNull()
        else t.replace(".", "").replace(",", ".").toDoubleOrNull()
    }

    private fun fecha(d: String, m: String, a: String): String? {
        val dd = d.toIntOrNull() ?: return null
        val mm = m.toIntOrNull() ?: return null
        var aa = a.toIntOrNull() ?: return null
        if (aa < 100) aa += 2000
        if (dd !in 1..31 || mm !in 1..12 || aa !in 2000..2100) return null
        return "%02d/%02d/%04d".format(dd, mm, aa)
    }

    private fun mesPorNombre(n: String): Int? {
        val t = sinAcentos(n).take(3)
        if (t == "set") return 9
        return MESES_LARGOS.indexOfFirst { it.startsWith(t) }.takeIf { it >= 0 }?.plus(1)
    }

    /** Lee una boleta a partir del texto de su PDF. [tipo] ayuda a elegir la unidad de consumo. */
    fun leer(texto: String, tipo: TipoServicio? = null): DatosLeidos {
        val t = texto.replace(' ', ' ')

        val venc = reVenc.findAll(t).mapNotNull { m -> fecha(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }.firstOrNull() ?: ""

        var total: Double? = null
        for (re in rotulosImporte) {
            // si el rótulo aparece varias veces (cuerpo y talón), vale el último
            total = re.findAll(t).mapNotNull { importe(it.groupValues[1]) }.filter { it > 0 }.lastOrNull()
            if (total != null) break
        }
        if (total == null) total = reMontoPesos.findAll(t).mapNotNull { importe(it.groupValues[1]) }.maxOrNull()

        var per = rePeriodoNum.findAll(t).mapNotNull { m ->
            val mes = m.groupValues[1].toInt(); var a = m.groupValues[2].toInt(); if (a < 100) a += 2000
            if (mes in 1..12 && a in 2015..2100) periodo(a, mes) else null
        }.firstOrNull()
        if (per == null) per = rePeriodoTexto.findAll(t).mapNotNull { m ->
            val mes = mesPorNombre(m.groupValues[1]) ?: return@mapNotNull null
            var a = m.groupValues[2].toInt(); if (a < 100) a += 2000
            if (a in 2015..2100) periodo(a, mes) else null
        }.firstOrNull()
        // sin período escrito: el mes anterior al vencimiento (lo habitual en servicios)
        if (per == null && venc.isNotBlank()) per = periodoDeFecha(venc)?.let { sumarMeses(it, -1) }

        val consumo = when (tipo?.unidad) {
            "kWh" -> reKwh.findAll(t).mapNotNull { it.groupValues[1].replace(".", "").toDoubleOrNull() }.firstOrNull { it in 1.0..200_000.0 }
            "m³" -> (reConsumoM3.findAll(t) + reConsumo.findAll(t) + reM3.findAll(t)).mapNotNull { m ->
                (m.groupValues[1].replace(".", "") + (m.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { ".$it" } ?: "")).toDoubleOrNull()
            }.firstOrNull { it in 0.5..50_000.0 }
            else -> null
        }

        val numero = reNumero.firstNotNullOfOrNull { re -> re.find(t)?.groupValues?.get(1)?.trim() } ?: ""
        return DatosLeidos(total, venc, per ?: "", consumo, numero)
    }

    /** Una fecha cualquiera del texto (para pruebas y como último recurso). */
    fun primeraFecha(texto: String): String? = reFechaSuelta.findAll(texto)
        .mapNotNull { fecha(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.firstOrNull()

    @Volatile private var iniciado = false

    private fun iniciar(ctx: Context) {
        if (iniciado) return
        synchronized(this) { if (!iniciado) { PDFBoxResourceLoader.init(ctx.applicationContext); iniciado = true } }
    }

    /** Texto de un PDF; "" si no se puede (PDF escaneado como imagen, dañado o con clave). */
    fun texto(ctx: Context, f: File): String = try {
        iniciar(ctx)
        val memoria = com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(16L * 1024 * 1024).setTempDir(ctx.cacheDir)
        PDDocument.load(f, memoria).use { doc ->
            PDFTextStripper().apply { sortByPosition = true; endPage = minOf(doc.numberOfPages, 4) }.getText(doc)
        }
    } catch (e: Throwable) { "" }
}
