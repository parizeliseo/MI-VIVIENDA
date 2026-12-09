package ar.pariz.mivivienda

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Resultado de importar una ficha de SIGAV. */
data class ResultadoFicha(val casa: Casa, val serviciosNuevos: Int, val boletasNuevas: Int, val actualizada: Boolean)

/**
 * Ficha de la vivienda exportada por SIGAV (Sistema Integral de Administración de Viviendas):
 * datos de la casa, los servicios con sus números de cuenta y las boletas registradas.
 * Formato: {"formato":"SIGAV_FICHA_VIVIENDA","version":1,"vivienda":{…},"servicios":[…],"boletas":[…]}
 */
object FichaSigav {

    const val FORMATO = "SIGAV_FICHA_VIVIENDA"

    fun esFicha(o: JSONObject) = o.optString("formato") == FORMATO

    /** dd/mm/aaaa a partir de AAAA-MM-DD o dd/mm/aaaa. */
    private fun fecha(s: String): String {
        Regex("""(\d{4})-(\d{2})-(\d{2})""").find(s)?.destructured?.let { (a, m, d) -> return "$d/$m/$a" }
        return Regex("""\d{2}/\d{2}/\d{4}""").find(s)?.value ?: ""
    }

    fun importar(ctx: Context, o: JSONObject): ResultadoFicha {
        if (!esFicha(o)) throw IllegalArgumentException("El archivo no es una ficha de vivienda de SIGAV.")
        if (o.optInt("version", 1) > 1) throw IllegalArgumentException("La ficha es de una versión más nueva de SIGAV: actualizá Mi Vivienda.")
        val v = o.optJSONObject("vivienda") ?: JSONObject()
        val codigo = v.optString("codigo")
        return Datos.lote(ctx) {
            val previa = Datos.casas(ctx).firstOrNull { codigo.isNotBlank() && it.codigoSigav == codigo }
            val casa = (previa ?: Casa(nombre = v.optString("nombre").ifBlank { "Mi casa" })).copy(
                direccion = v.optString("direccion").ifBlank { previa?.direccion.orEmpty() },
                localidad = v.optString("localidad").ifBlank { previa?.localidad ?: SAN_MARTIN },
                barrio = v.optString("barrio").ifBlank { previa?.barrio.orEmpty() },
                codigoSigav = codigo
            )
            Datos.guardarCasa(ctx, casa)

            var nuevosS = 0
            val porOrganismoYNumero = mutableMapOf<String, Servicio>()
            val servicios = o.optJSONArray("servicios")
            for (i in 0 until (servicios?.length() ?: 0)) {
                val s = servicios!!.getJSONObject(i)
                val org = s.optString("organismo")
                val tipo = TipoServicio.deSigav(org)
                val numero = s.optString("numero")
                val existente = Datos.buscarServicio(ctx, casa.id, tipo, numero)
                val serv = existente?.copy(
                    titular = s.optString("titular").ifBlank { existente.titular },
                    prestador = s.optString("prestador").ifBlank { existente.prestador }
                ) ?: Servicio(casaId = casa.id, tipo = tipo, numero = numero, titular = s.optString("titular"),
                    prestador = s.optString("prestador").takeIf { tipo.prestador.isBlank() }.orEmpty(),
                    notas = s.optString("notas")).also { nuevosS++ }
                Datos.guardarServicio(ctx, serv)
                porOrganismoYNumero["${org.uppercase()}|${Datos.normalizarNumero(numero)}"] = serv
                porOrganismoYNumero.putIfAbsent(org.uppercase(), serv)
            }

            var nuevasB = 0
            val boletas = o.optJSONArray("boletas")
            for (i in 0 until (boletas?.length() ?: 0)) {
                val b = boletas!!.getJSONObject(i)
                val org = b.optString("organismo").uppercase()
                val numServ = b.optString("numero_servicio")
                val serv = porOrganismoYNumero["$org|${Datos.normalizarNumero(numServ)}"] ?: porOrganismoYNumero[org]
                    ?: run {
                        // boleta de un servicio que la ficha no lista: se crea el servicio para no perderla
                        if (org.isBlank()) return@run null
                        val tipo = TipoServicio.deSigav(org)
                        (Datos.buscarServicio(ctx, casa.id, tipo, numServ) ?: Servicio(casaId = casa.id, tipo = tipo, numero = numServ)
                            .also { Datos.guardarServicio(ctx, it); nuevosS++ })
                            .also { porOrganismoYNumero[org] = it }
                    } ?: continue
                val per = b.optString("periodo")
                if (!Regex("""\d{4}-\d{2}""").matches(per)) continue
                val nueva = Boleta(
                    servicioId = serv.id, periodo = per, importe = b.optDouble("importe", 0.0).takeUnless { it.isNaN() } ?: 0.0,
                    vencimiento = fecha(b.optString("vencimiento")), numero = b.optString("comprobante"),
                    consumo = if (b.isNull("consumo") || !b.has("consumo")) null else b.optDouble("consumo").takeUnless { it.isNaN() },
                    pagada = b.optString("estado").uppercase() == "PAGADA",
                    fechaPago = fecha(b.optString("fecha_pago")), origen = "sigav"
                )
                if (Datos.mismaBoleta(ctx, nueva) == null) { Datos.guardarBoleta(ctx, nueva); nuevasB++ }
            }
            Datos.elegirCasa(ctx, casa.id)
            ResultadoFicha(casa, nuevosS, nuevasB, previa != null)
        }
    }
}

/**
 * Respaldo completo en un .zip: datos.json más todos los PDF. Sirve para pasar la app a
 * otro teléfono o recuperar todo después de reinstalarla.
 */
object Respaldo {

    fun nombre(): String = "MiVivienda_respaldo_${hoy().split("/").reversed().joinToString("-")}.zip"

    fun exportar(ctx: Context, destino: Uri) {
        Datos.esperarEscritura()
        val out = ctx.contentResolver.openOutputStream(destino) ?: throw IllegalStateException("No se pudo crear el archivo.")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("datos.json"))
            zip.write(Datos.json(ctx).toString(1).toByteArray())
            zip.closeEntry()
            for (n in Datos.archivosEnUso(ctx)) {
                val f = File(Archivos.carpeta(ctx), n)
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry("boletas/$n"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Lee un respaldo y reemplaza todo lo que tiene la app. Devuelve (casas, boletas). */
    fun restaurar(ctx: Context, origen: Uri): Pair<Int, Int> {
        val tmp = File(ctx.cacheDir, "restaurar").apply { deleteRecursively(); mkdirs() }
        var json: JSONObject? = null
        ctx.contentResolver.openInputStream(origen)?.use { ins ->
            ZipInputStream(ins.buffered()).use { zip ->
                var total = 0L
                while (true) {
                    val e = zip.nextEntry ?: break
                    val nombre = e.name
                    // solo lo esperado y sin rutas raras
                    if (e.isDirectory || nombre.contains("..") || nombre.startsWith("/")) continue
                    val bytes = zip.readBytes()
                    total += bytes.size
                    if (total > 2_000_000_000L) throw IllegalStateException("El respaldo es demasiado grande.")
                    when {
                        nombre == "datos.json" -> json = JSONObject(String(bytes))
                        nombre.startsWith("boletas/") && nombre.endsWith(".pdf") && !nombre.drop(8).contains("/") ->
                            File(tmp, nombre.drop(8)).writeBytes(bytes)
                    }
                }
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo.")
        val datos = json ?: throw IllegalArgumentException("El archivo no es un respaldo de Mi Vivienda (falta datos.json).")
        if (datos.optString("formato") != "MI_VIVIENDA") throw IllegalArgumentException("El archivo no es un respaldo de Mi Vivienda.")
        val dest = Archivos.carpeta(ctx)
        tmp.listFiles()?.forEach { it.copyTo(File(dest, it.name), overwrite = true) }
        tmp.deleteRecursively()
        Datos.reemplazar(ctx, datos)
        Datos.elegirCasa(ctx, Datos.casas(ctx).firstOrNull()?.id)
        return Datos.casas(ctx).size to Datos.todasLasBoletas(ctx).size
    }

    /** Planilla CSV (se abre con Excel o Google Sheets) con todas las boletas de una casa. */
    fun csv(ctx: Context, casa: Casa): File {
        val f = Archivos.exporte(ctx, "MiVivienda_${sinAcentos(casa.nombre).replace(Regex("[^a-z0-9]+"), "_")}_gastos.csv")
        val sb = StringBuilder("\uFEFFPeríodo;Servicio;Empresa;N° de cuenta;Comprobante;Vencimiento;Importe;Consumo;Unidad;Estado;Fecha de pago\n")
        fun c(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        for (b in Datos.boletasDeCasa(ctx, casa.id).sortedBy { it.periodo }) {
            val s = Datos.servicio(ctx, b.servicioId) ?: continue
            sb.append(listOf(
                b.periodo, c(s.nombre), c(s.empresa), c(s.numero), c(b.numero), b.vencimiento,
                "%.2f".format(java.util.Locale.US, b.importe).replace(".", ","),
                b.consumo?.let { "%.2f".format(java.util.Locale.US, it).replace(".", ",") } ?: "", s.tipo.unidad ?: "",
                if (b.pagada) "Pagada" else "Pendiente", b.fechaPago
            ).joinToString(";")).append('\n')
        }
        f.writeText(sb.toString())
        return f
    }
}
