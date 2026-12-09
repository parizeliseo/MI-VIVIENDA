package ar.pariz.mivivienda

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Los recorridos que importan de punta a punta: guardar una boleta en PDF (como llega del
 * portal o compartida desde WhatsApp), leerla, verla, reenviarla y guardar copias.
 * Y una prueba de carga con miles de boletas para que la app siga fluida.
 */
@RunWith(RobolectricTestRunner::class)
class FlujosTest {

    private lateinit var ctx: Context

    @Before fun iniciar() {
        ctx = ApplicationProvider.getApplicationContext()
        // FileProvider recuerda las carpetas de la prueba anterior (en el teléfono son siempre las mismas)
        runCatching { androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            .let { (it.get(null) as MutableMap<*, *>).clear() } }
    }

    /** PDF real (mínimo pero válido) con texto, como el que entregan los portales. */
    private fun pdf(lineas: List<String>): ByteArray {
        val texto = StringBuilder("BT /F1 11 Tf 14 TL 40 800 Td\n")
        for (l in lineas) texto.append("(").append(l.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")).append(") Tj T*\n")
        texto.append("ET")
        val flujo = texto.toString().toByteArray(Charsets.ISO_8859_1)
        val objetos = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
        )
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        w("%PDF-1.4\n")
        val pos = mutableListOf<Int>()
        objetos.forEachIndexed { i, o -> pos += out.size(); w("${i + 1} 0 obj\n$o\nendobj\n") }
        pos += out.size(); w("5 0 obj\n<< /Length ${flujo.size} >>\nstream\n"); out.write(flujo); w("\nendstream\nendobj\n")
        val xref = out.size()
        w("xref\n0 6\n0000000000 65535 f \n")
        pos.forEach { w("%010d 00000 n \n".format(it)) }
        w("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toByteArray()
    }

    private fun buscar(v: View, t: String): View? {
        if (v is TextView && v.text.toString().contains(t)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) buscar(v.getChildAt(i), t)?.let { return it }
        return null
    }

    private fun campos(v: View, out: MutableList<EditText> = mutableListOf()): List<EditText> {
        if (v is EditText) out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) campos(v.getChildAt(i), out)
        return out
    }

    /** Espera los trabajos en segundo plano (lectura del PDF) y procesa la pantalla. */
    private fun esperar(condicion: () -> Boolean) {
        val fin = System.currentTimeMillis() + 15000
        while (!condicion() && System.currentTimeMillis() < fin) { Thread.sleep(50); ShadowLooper.idleMainLooper() }
    }

    @Test fun boletaDelPortalSeGuardaLeidaYSeReenvia() {
        val casa = Semilla.cargar(ctx)
        val luz = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.LUZ }
        val antes = Datos.boletas(ctx, luz.id).size

        // 1. el portal entrega el PDF
        val bytes = pdf(listOf("ENTE PROVINCIAL DE ENERGIA DEL NEUQUEN", "Factura B 0001-00009999",
            "Periodo 11/2026   Consumo 254 kWh", "1 Vencimiento: 10/12/2026", "Total a pagar $ 23.456,78"))
        val r = Archivos.guardarPdf(ctx, bytes, luz)
        assertTrue(r.archivo.exists())
        assertTrue("El texto del PDF se tiene que poder leer", Lector.texto(ctx, r.archivo).contains("Total a pagar"))

        // 2. se abre la boleta para confirmar: los datos llegan leídos del PDF
        val a = Robolectric.buildActivity(BoletaActivity::class.java, Intent(ctx, BoletaActivity::class.java)
            .putExtra(BoletaActivity.EXTRA_SERVICIO, luz.id).putExtra(BoletaActivity.EXTRA_ARCHIVO, r.archivo.name)
            .putExtra(BoletaActivity.EXTRA_HASH, r.hash).putExtra(BoletaActivity.EXTRA_ORIGEN, "portal")).setup().get()
        esperar { buscar(a.window.decorView, "Leí del PDF") != null }
        assertNotNull("Debe avisar qué leyó", buscar(a.window.decorView, "Leí del PDF"))
        assertEquals("23.456,78", campos(a.window.decorView).first().text.toString())
        assertNotNull(buscar(a.window.decorView, "10/12/2026"))
        assertNotNull(buscar(a.window.decorView, "Noviembre 2026"))

        // 3. salir sin guardar pregunta (no se pierde la boleta por error)
        a.onBackPressedDispatcher.onBackPressed()
        ShadowLooper.idleMainLooper()
        assertTrue(!a.isFinishing)

        // 4. guardar
        buscar(a.window.decorView, "Guardar")!!.let { var v: View = it; while (!v.isClickable) v = v.parent as View; v.performClick() }
        ShadowLooper.idleMainLooper()
        // si pregunta por otra boleta del mismo mes, se confirma
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { d ->
            (d as? androidx.appcompat.app.AlertDialog)?.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.performClick()
            ShadowLooper.idleMainLooper()
        }
        Datos.esperarEscritura()
        val guardada = Datos.boletas(ctx, luz.id).first { it.archivo == r.archivo.name }
        assertEquals(antes + 1, Datos.boletas(ctx, luz.id).size)
        assertEquals(23456.78, guardada.importe, 0.001)
        assertEquals("10/12/2026", guardada.vencimiento)
        assertEquals("2026-11", guardada.periodo)
        assertEquals(254.0, guardada.consumo!!, 0.01)
        assertEquals("portal", guardada.origen)

        // 5. queda escrita en el disco
        Datos.reiniciar()
        assertNotNull(Datos.boleta(ctx, guardada.id))

        // 6. el mismo PDF otra vez: no se duplica
        assertEquals(guardada.id, Archivos.guardarPdf(ctx, bytes, luz).existente?.id)

        // 7. reenviar: el menú de compartir recibe el PDF con nombre claro, permiso de lectura y el resumen
        Compartir.compartir(a, listOf(guardada))
        val chooser = shadowOf(a).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val envio = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, envio.action)
        val uri = envio.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertTrue(uri.toString(), uri.lastPathSegment!!.startsWith("2026-11 Luz EPEN"))
        assertTrue(envio.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, envio.clipData!!.getItemAt(0).uri)
        assertTrue(envio.getStringExtra(Intent.EXTRA_TEXT)!!.contains("23.456,78"))
        // el archivo que se comparte existe y es el mismo PDF
        val enviado = File(ctx.cacheDir, "exportes/compartir").walk().first { it.isFile && it.name.startsWith("2026-11 Luz EPEN") }
        assertTrue(enviado.readBytes().contentEquals(bytes))
    }

    @Test fun reenviarVariasConYSinPdf() {
        val casa = Semilla.cargar(ctx)
        val act = Robolectric.buildActivity(HistorialActivity::class.java).setup().get()
        val varias = Datos.boletasDeCasa(ctx, casa.id).take(6)          // 3 con PDF y otras sin
        Compartir.compartir(act, varias)
        val envio = shadowOf(act).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val conPdf = varias.count { it.archivo.isNotBlank() }
        if (conPdf > 1) {
            assertEquals(Intent.ACTION_SEND_MULTIPLE, envio.action)
            assertEquals(conPdf, envio.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)!!.size)
            assertEquals(conPdf, envio.clipData!!.itemCount)
        }
        val texto = envio.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(texto.contains("Total:"))
        // solo texto cuando ninguna tiene PDF
        Compartir.compartir(act, varias.filter { it.archivo.isBlank() })
        val soloTexto = shadowOf(act).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("text/plain", soloTexto.type)
    }

    @Test fun pdfCompartidoDesdeWhatsapp() {
        val casa = Semilla.cargar(ctx)
        val gas = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.GAS }
        val f = File(ctx.cacheDir, "Factura Camuzzi.pdf").apply {
            writeBytes(pdf(listOf("Camuzzi Gas del Sur", "Periodo de consumo: 10/2026", "Consumo del periodo 312,5 m3",
                "Fecha de vencimiento 22/11/26", "Total $ 41.230,15")))
        }
        val a = Robolectric.buildActivity(ServicioActivity::class.java,
            Intent(ctx, ServicioActivity::class.java).putExtra(ServicioActivity.EXTRA_SERVICIO, gas.id)).setup().get()
        a.recibirPdf(Uri.fromFile(f), cerrar = false, servicioFijo = gas)
        esperar { shadowOf(a).peekNextStartedActivity() != null }
        val siguiente = shadowOf(a).nextStartedActivity
        assertEquals(BoletaActivity::class.java.name, siguiente.component!!.className)
        val nombre = siguiente.getStringExtra(BoletaActivity.EXTRA_ARCHIVO)!!
        val guardado = File(Archivos.carpeta(ctx), nombre)
        assertTrue(guardado.exists())
        val d = Lector.leer(Lector.texto(ctx, guardado), TipoServicio.GAS)
        assertEquals(41230.15, d.importe!!, 0.001)
        assertEquals("22/11/2026", d.vencimiento)
        assertEquals(312.5, d.consumo!!, 0.01)
    }

    @Test fun visorYGuardarCopia() {
        val casa = Semilla.cargar(ctx)
        val luz = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.LUZ }
        val r = Archivos.guardarPdf(ctx, pdf(listOf("Total a pagar $ 1.000,00")), luz)
        val v = Robolectric.buildActivity(VisorPdfActivity::class.java, Intent(ctx, VisorPdfActivity::class.java)
            .putExtra(VisorPdfActivity.EXTRA_ARCHIVO, r.archivo.absolutePath)).setup().get()
        assertTrue(!v.isFinishing)
        assertNotNull(buscar(v.window.decorView, "Guardar copia"))
        // Guardar copia: escribe el PDF tal cual en el destino elegido
        val destino = File(ctx.cacheDir, "copia.pdf")
        Archivos.copiarA(ctx, r.archivo, Uri.fromFile(destino))
        assertTrue(destino.readBytes().contentEquals(r.archivo.readBytes()))
        // el visor no abre archivos de fuera de la carpeta de boletas
        val otro = Robolectric.buildActivity(VisorPdfActivity::class.java, Intent(ctx, VisorPdfActivity::class.java)
            .putExtra(VisorPdfActivity.EXTRA_ARCHIVO, destino.absolutePath)).setup().get()
        assertTrue(otro.isFinishing)
    }

    @Test fun guardarEnCarpetaPorServicioYAnio() {
        val casa = Semilla.cargar(ctx)
        val conPdf = Datos.boletasDeCasa(ctx, casa.id).filter { it.archivo.isNotBlank() }
        val raiz = File(ctx.cacheDir, "destino").apply { deleteRecursively(); mkdirs() }
        val dRaiz = androidx.documentfile.provider.DocumentFile.fromFile(raiz)
        val n = Compartir.guardarEnCarpeta(ctx, dRaiz, conPdf)
        assertEquals(conPdf.size, n)
        val luz = raiz.walk().filter { it.isFile }.toList()
        assertEquals(conPdf.size, luz.size)
        assertTrue(luz.all { it.parentFile!!.parentFile!!.name == "Luz" && it.name.endsWith(".pdf") })
        // repetir no duplica
        assertEquals(conPdf.size, Compartir.guardarEnCarpeta(ctx, dRaiz, conPdf))
        assertEquals(conPdf.size, raiz.walk().count { it.isFile })
    }

    /** Con muchos datos (6 servicios × 50 años de boletas ≈ 3.700) todo tiene que responder rápido. */
    @Test fun fluidaConMuchasBoletas() {
        val casa = Semilla.cargar(ctx)
        val servs = Datos.servicios(ctx, casa.id)
        var t = System.nanoTime()
        Datos.lote(ctx) {
            for (m in 0 until 600) for (s in servs) Datos.guardarBoleta(ctx, Boleta(servicioId = s.id,
                periodo = sumarMeses("1975-01", m), importe = 1000.0 + m, vencimiento = "10/01/2000", pagada = true))
        }
        Datos.esperarEscritura(30000)
        val total = Datos.boletasDeCasa(ctx, casa.id).size
        assertTrue(total > 3000)
        fun ms(): Long { val r = (System.nanoTime() - t) / 1_000_000; t = System.nanoTime(); return r }
        val tCarga = ms()
        Datos.reiniciar(); Datos.casas(ctx)
        val tLeer = ms()
        val b = Datos.boletasDeCasa(ctx, casa.id).first()
        Datos.guardarBoleta(ctx, b.copy(notas = "x"))
        val tGuardarUna = ms()                    // la pantalla no espera al disco
        Datos.esperarEscritura(); ms()
        Gastos.porMes(ctx, casa.id)
        val tGastos = ms()
        // primera vez (carga de clases del simulador), después se mide
        Robolectric.buildActivity(MainActivity::class.java).setup(); Robolectric.buildActivity(HistorialActivity::class.java).setup()
        Robolectric.buildActivity(GastosActivity::class.java).setup(); ms()
        Robolectric.buildActivity(MainActivity::class.java).setup()
        val tInicio = ms()
        val h = Robolectric.buildActivity(HistorialActivity::class.java).setup().get()
        val tLista = ms()
        val boletasDibujadas = (buscar(h.window.decorView, "Mostrar") != null)
        Robolectric.buildActivity(GastosActivity::class.java).setup()
        val tGastosPantalla = ms()
        // buscar entre todas las boletas
        val campo = h.window.decorView.let { fun e(v: View): EditText? {
            if (v is EditText) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) e(v.getChildAt(i))?.let { return it }
            return null }; e(it) }!!
        ms(); campo.setText("1985"); ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
        val tBuscar = ms()
        println("Rendimiento con $total boletas: alta=$tCarga ms, leer=$tLeer ms, guardar una=$tGuardarUna ms, " +
            "cuentas=$tGastos ms, inicio=$tInicio ms, lista=$tLista ms, gastos=$tGastosPantalla ms, buscar=$tBuscar ms")
        assertTrue("Mis boletas se dibuja de a tandas", boletasDibujadas)
        assertTrue("Leer los datos tardó $tLeer ms", tLeer < 3000)
        assertTrue("Guardar una boleta tardó $tGuardarUna ms", tGuardarUna < 200)
        assertTrue("Las cuentas tardaron $tGastos ms", tGastos < 1000)
        assertTrue("Buscar tardó $tBuscar ms", tBuscar < 3000)
    }
}
