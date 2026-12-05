package ar.pariz.mivivienda

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reglas de lectura con textos parecidos a los de cada organismo. */
@RunWith(RobolectricTestRunner::class)
class LectorTest {

    @Test fun luzEpen() {
        val d = Lector.leer("""
            ENTE PROVINCIAL DE ENERGIA DEL NEUQUEN
            Factura B 0001-00003217   Liquidación 00007-03125034
            Período 10/2026   Consumo 254 kWh
            Cargo fijo 6.200,00
            Energía consumida 14.300,40
            1° Vencimiento: 10/11/2026   Total a pagar $ 23.456,78
        """.trimIndent(), TipoServicio.LUZ)
        assertEquals(23456.78, d.importe!!, 0.001)
        assertEquals("10/11/2026", d.vencimiento)
        assertEquals("2026-10", d.periodo)
        assertEquals(254.0, d.consumo!!, 0.001)
        assertEquals("0001-00003217", d.numero)
    }

    @Test fun aguaCooperativa() {
        val d = Lector.leer("""
            COOPERATIVA DE AGUA POTABLE
            Socio N° 4521 - Cuenta 4521
            Mes: Octubre 2026
            Lectura anterior 1200 m3  Lectura actual 1216 m3  Consumo 16 m3
            Vto.: 15-11-2026
            IMPORTE A PAGAR $ 8.950,00
        """.trimIndent(), TipoServicio.AGUA)
        assertEquals(8950.0, d.importe!!, 0.001)
        assertEquals("15/11/2026", d.vencimiento)
        assertEquals("2026-10", d.periodo)
        assertEquals(16.0, d.consumo!!, 0.001)
    }

    @Test fun gasCamuzzi() {
        val d = Lector.leer("""
            Camuzzi Gas del Sur S.A.
            Período de consumo: 08/2026
            Consumo del período 312,5 m³
            Fecha de vencimiento 22/09/26
            Total $ 41.230,15
        """.trimIndent(), TipoServicio.GAS)
        assertEquals(41230.15, d.importe!!, 0.001)
        assertEquals("22/09/2026", d.vencimiento)
        assertEquals("2026-08", d.periodo)
        assertEquals(312.5, d.consumo!!, 0.001)
    }

    @Test fun tasaMunicipalSinPeriodoEscrito() {
        val d = Lector.leer("""
            MUNICIPALIDAD DE JUNIN DE LOS ANDES - TASA POR SERVICIOS A LA PROPIEDAD
            Imponible 12873
            Vencimiento 20/12/2026
            Saldo a pagar 6.200,00
        """.trimIndent(), TipoServicio.TCI_JUNIN)
        assertEquals(6200.0, d.importe!!, 0.001)
        assertEquals("20/12/2026", d.vencimiento)
        assertEquals("2026-11", d.periodo)   // mes anterior al vencimiento
        assertNull(d.consumo)
    }

    @Test fun textoVacioNoInventa() {
        val d = Lector.leer("", TipoServicio.LUZ)
        assertTrue(!d.algo)
    }

    @Test fun importes() {
        assertEquals(1234.56, Lector.importe("1.234,56")!!, 0.001)
        assertEquals(1234.56, Lector.importe("1,234.56")!!, 0.001)
        assertEquals(15230.5, leerImporte("15.230,50")!!, 0.001)
        assertEquals(15230.5, leerImporte("15230.50")!!, 0.001)
        assertEquals(15230.0, leerImporte("$ 15.230")!!, 0.001)
    }

    @Test fun periodos() {
        assertEquals("2026-01", sumarMeses("2025-12", 1))
        assertEquals("2025-12", sumarMeses("2026-01", -1))
        assertEquals("noviembre 2026", periodoLargo("2026-11"))
        assertEquals(12, ultimosPeriodos(12, "2026-11").size)
        assertEquals("2025-12", ultimosPeriodos(12, "2026-11").first())
        assertTrue(esJunin("Junín de los Andes"))
        assertEquals(TipoServicio.TCI_JUNIN, TipoServicio.tciPara("JUNIN DE LOS ANDES"))
        assertEquals(TipoServicio.TCI_SMA, TipoServicio.tciPara(SAN_MARTIN))
    }
}
