package ar.pariz.mivivienda

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatosTest {

    private lateinit var ctx: Context

    @Before fun iniciar() { ctx = ApplicationProvider.getApplicationContext() }

    @Test fun guardaYReleeDelDisco() {
        val casa = Semilla.cargar(ctx)
        val n = Datos.boletasDeCasa(ctx, casa.id).size
        Datos.reiniciar()                       // fuerza leer el archivo de nuevo
        assertEquals(n, Datos.boletasDeCasa(ctx, casa.id).size)
        assertEquals("Casa del barrio", Datos.casaActual(ctx)!!.nombre)
        assertEquals(6, Datos.servicios(ctx, casa.id).size)
        assertEquals(TipoServicio.LUZ, Datos.servicios(ctx, casa.id).first().tipo)
    }

    @Test fun gastosYPendientes() {
        val casa = Semilla.cargar(ctx)
        val porMes = Gastos.porMes(ctx, casa.id)
        val p = sumarMeses(periodoActual(), -1)
        assertTrue(Gastos.totalMes(porMes, p) > 0)
        val pend = Datos.pendientes(ctx, casa.id)
        // la de gas venció hace 2 días: va primero
        assertEquals(TipoServicio.GAS, Datos.servicio(ctx, pend.first().servicioId)!!.tipo)
        assertTrue(pend.first().vencida)
        val avisar = Avisos.porAvisar(ctx).map { Datos.servicio(ctx, it.first.servicioId)!!.tipo }
        assertTrue(TipoServicio.LUZ in avisar)      // vence en 3 días
    }

    @Test fun fichaDeSigav() {
        Semilla.limpiar(ctx)
        val ficha = JSONObject("""
            {"formato":"SIGAV_FICHA_VIVIENDA","version":1,
             "vivienda":{"codigo":"JDA-BM-0007","nombre":"Vivienda JDA-BM-0007","direccion":"Av. San Martín 820","localidad":"Junín de los Andes","barrio":"Barrio Militar"},
             "servicios":[{"organismo":"EPEN","numero":"00147351/02","titular":"Pariz"},
                          {"organismo":"TCI_JUNIN","numero":"12873"},
                          {"organismo":"CAMUZZI","numero":"9000123456"}],
             "boletas":[{"organismo":"EPEN","numero_servicio":"147351/2","periodo":"2026-10","comprobante":"0001-00003217","vencimiento":"2026-11-10","importe":23456.78,"consumo":254,"unidad":"kWh","estado":"PAGADA","fecha_pago":"2026-11-08"},
                        {"organismo":"TCI_JUNIN","numero_servicio":"12873","periodo":"2026-11","vencimiento":"2026-12-20","importe":6200,"estado":"PENDIENTE"}]}
        """.trimIndent())
        val r = FichaSigav.importar(ctx, ficha)
        assertEquals(3, r.serviciosNuevos)
        assertEquals(2, r.boletasNuevas)
        assertEquals(JUNIN, r.casa.localidad)
        val luz = Datos.servicios(ctx, r.casa.id).first { it.tipo == TipoServicio.LUZ }
        val b = Datos.boletas(ctx, luz.id).single()
        assertEquals("10/11/2026", b.vencimiento)
        assertTrue(b.pagada)
        assertEquals("08/11/2026", b.fechaPago)
        // importar de nuevo no duplica
        val r2 = FichaSigav.importar(ctx, ficha)
        assertEquals(0, r2.serviciosNuevos); assertEquals(0, r2.boletasNuevas); assertTrue(r2.actualizada)
        assertEquals(1, Datos.casas(ctx).size)
    }

    @Test fun fichaRealDeSigav() {
        // tal cual la exporta SIGAV: una vivienda sin servicios cargados pero con una boleta del EPEN
        Semilla.limpiar(ctx)
        val r = FichaSigav.importar(ctx, JSONObject("""
            {"formato": "SIGAV_FICHA_VIVIENDA", "version": 1, "generado": "2026-12-05T04:13:29+00:00",
             "vivienda": {"codigo": "033/SMA/001", "nombre": "Casa 1", "direccion": "RIVADAVIA 470", "localidad": "San Martín de los Andes", "barrio": "Barrio 33"},
             "servicios": [],
             "boletas": [{"organismo": "EPEN", "numero_servicio": "", "periodo": "2026-09", "comprobante": "", "vencimiento": "2026-10-10",
                          "importe": 58000.0, "consumo": 412.0, "unidad": "kWh", "estado": "PENDIENTE", "fecha_pago": ""}]}
        """.trimIndent()))
        assertEquals(1, r.serviciosNuevos)
        assertEquals(1, r.boletasNuevas)
        val luz = Datos.servicios(ctx, r.casa.id).single()
        assertEquals(TipoServicio.LUZ, luz.tipo)
        assertEquals(412.0, Datos.boletas(ctx, luz.id).single().consumo!!, 0.01)
    }

    @Test fun pdfSinDuplicados() {
        val casa = Semilla.cargar(ctx)
        val luz = Datos.servicios(ctx, casa.id).first()
        val pdf = "%PDF-1.4\nboleta de prueba\n".toByteArray()
        val a = Archivos.guardarPdf(ctx, pdf, luz)
        Datos.guardarBoleta(ctx, Boleta(servicioId = luz.id, periodo = "2026-11", importe = 1.0, archivo = a.archivo.name, hash = a.hash))
        val b = Archivos.guardarPdf(ctx, pdf, luz)
        assertNotNull(b.existente)
        assertEquals(a.archivo.name, b.archivo.name)
        assertTrue(runCatching { Archivos.guardarPdf(ctx, "<html>".toByteArray(), luz) }.isFailure)
    }

    @Test fun planillaYNombres() {
        val casa = Semilla.cargar(ctx)
        val f = Respaldo.csv(ctx, casa)
        val lineas = f.readLines()
        assertTrue(lineas.first().contains("Período;Servicio"))
        assertEquals(Datos.boletasDeCasa(ctx, casa.id).size + 1, lineas.size)
        val b = Datos.boletasDeCasa(ctx, casa.id).first { it.archivo.isNotBlank() }
        val n = Compartir.nombreArchivo(b, Datos.servicio(ctx, b.servicioId))
        assertTrue(n, n.startsWith(b.periodo + " Luz EPEN") && n.endsWith(".pdf"))
        val orden = Orden.IMPORTE_MAYOR.aplicar(Datos.boletasDeCasa(ctx, casa.id)) { "" }
        assertTrue(orden.zipWithNext().all { (x, y) -> x.importe >= y.importe })
    }

    @Test fun versiones() {
        assertTrue(Avisos.esMasNueva("1.1", "1.0"))
        assertTrue(Avisos.esMasNueva("1.10", "1.9"))
        assertTrue(!Avisos.esMasNueva("1.0", "1.0"))
    }
}
