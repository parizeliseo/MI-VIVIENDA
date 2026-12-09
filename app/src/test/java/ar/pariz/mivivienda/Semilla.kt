package ar.pariz.mivivienda

import android.content.Context
import java.util.Calendar

/** Datos de ejemplo para las pruebas (una casa de San Martín de los Andes con 14 meses de boletas). */
object Semilla {

    fun fechaEnDias(n: Int): String = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, n) }.let {
        "%02d/%02d/%04d".format(it.get(Calendar.DAY_OF_MONTH), it.get(Calendar.MONTH) + 1, it.get(Calendar.YEAR))
    }

    fun limpiar(ctx: Context) {
        Datos.reiniciar()           // espera escrituras pendientes antes de borrar
        ctx.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        ctx.getSharedPreferences("mivivienda", 0).edit().clear().putBoolean("permiso_avisos_pedido", true).commit()
        ctx.getSharedPreferences("actualizador", 0).edit().putLong("revisada", System.currentTimeMillis()).commit()
    }

    fun cargar(ctx: Context): Casa {
        limpiar(ctx)
        val casa = Casa(nombre = "Casa del barrio", direccion = "Los Cipreses 245", localidad = SAN_MARTIN,
            barrio = "Barrio Militar", codigoSigav = "SMA-BM-0001")
        Datos.guardarCasa(ctx, casa)
        val luz = Servicio(casaId = casa.id, tipo = TipoServicio.LUZ, numero = "118310/1", titular = "Pariz Ramón")
        val agua = Servicio(casaId = casa.id, tipo = TipoServicio.AGUA, numero = "4521")
        val gas = Servicio(casaId = casa.id, tipo = TipoServicio.GAS, numero = "9000123456")
        val tci = Servicio(casaId = casa.id, tipo = TipoServicio.TCI_SMA, numero = "12873")
        val inm = Servicio(casaId = casa.id, tipo = TipoServicio.INMOBILIARIO, numero = "09-RR-012-3456")
        val net = Servicio(casaId = casa.id, tipo = TipoServicio.INTERNET, numero = "77812", prestador = "Starlink")
        Datos.lote(ctx) {
            listOf(luz, agua, gas, tci, inm, net).forEach { Datos.guardarServicio(ctx, it) }
            val actual = periodoActual()
            for (i in 0 until 14) {
                val p = sumarMeses(actual, -i - 1)
                val invierno = mesDe(p) in 5..9
                val pend = i == 0
                fun venc(d: Int) = if (pend) fechaEnDias(d) else "10/%02d/%04d".format(mesDe(sumarMeses(p, 1)), anioDe(sumarMeses(p, 1)))
                Datos.guardarBoleta(ctx, Boleta(servicioId = luz.id, periodo = p, importe = 21000.0 + i * 380 + (if (invierno) 6000 else 0),
                    vencimiento = venc(3), consumo = 210.0 + (if (invierno) 90 else 0) - i, pagada = !pend, numero = "0001-000%05d".format(3200 + i),
                    fechaPago = if (pend) "" else venc(0), archivo = if (i < 3) "luz_$i.pdf" else ""))
                Datos.guardarBoleta(ctx, Boleta(servicioId = agua.id, periodo = p, importe = 8400.0 + i * 120, vencimiento = venc(12),
                    consumo = 14.0 + i % 4, pagada = !pend, fechaPago = if (pend) "" else venc(0)))
                Datos.guardarBoleta(ctx, Boleta(servicioId = gas.id, periodo = p, importe = if (invierno) 38000.0 + i * 300 else 9800.0 + i * 90,
                    vencimiento = venc(-2), consumo = if (invierno) 310.0 else 60.0, pagada = !pend && i != 1, fechaPago = if (pend || i == 1) "" else venc(0)))
                Datos.guardarBoleta(ctx, Boleta(servicioId = tci.id, periodo = p, importe = 6200.0, vencimiento = venc(20), pagada = !pend,
                    fechaPago = if (pend) "" else venc(0)))
                Datos.guardarBoleta(ctx, Boleta(servicioId = net.id, periodo = p, importe = 42000.0, vencimiento = venc(8), pagada = true, fechaPago = venc(0)))
                if (mesDe(p) % 3 == 0) Datos.guardarBoleta(ctx, Boleta(servicioId = inm.id, periodo = p, importe = 15800.0, vencimiento = venc(25), pagada = !pend))
            }
        }
        // PDF de ejemplo para las boletas que lo tienen
        for (i in 0 until 3) java.io.File(Archivos.carpeta(ctx), "luz_$i.pdf").writeBytes("%PDF-1.4\n%prueba\n".toByteArray())
        Datos.elegirCasa(ctx, casa.id)
        return casa
    }
}
