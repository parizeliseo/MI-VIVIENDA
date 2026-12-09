package ar.pariz.mivivienda

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Abre cada pantalla con datos de ejemplo: si algo falla al dibujar, la prueba falla.
 * Deja capturas en app/build/capturas para revisarlas.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PantallasTest {

    private lateinit var ctx: Context
    private lateinit var casa: Casa

    @Before fun sembrar() {
        ctx = ApplicationProvider.getApplicationContext()
        casa = Semilla.cargar(ctx)
    }

    private fun capturar(v: View, nombre: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        assertTrue("$nombre quedó vacía", v.measuredHeight > 100)
        // segunda pasada: algunas vistas se acomodan después del primer layout
        v.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight.coerceIn(1, 9000), Bitmap.Config.ARGB_8888)
        b.eraseColor(0xFFF2F5F7.toInt())
        v.draw(Canvas(b))
        val dir = File("build/capturas").apply { mkdirs() }
        File(dir, "$nombre.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun scroll(v: View): ScrollView? {
        if (v is ScrollView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) scroll(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun buscar(v: View, t: String): View? {
        if (v is TextView && v.text.toString().contains(t)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) buscar(v.getChildAt(i), t)?.let { return it }
        return null
    }

    private fun <T : Activity> abrir(c: Class<T>, i: Intent = Intent(ctx, c)): T = Robolectric.buildActivity(c, i).setup().get()

    private fun contenido(a: Activity): View = scroll(a.window.decorView)!!.getChildAt(0)

    @Test fun bienvenida() {
        Semilla.limpiar(ctx)
        val a = abrir(MainActivity::class.java)
        assertNotNull(buscar(a.window.decorView, "Bienvenido a Mi Vivienda"))
        capturar(contenido(a), "01_bienvenida")
    }

    @Test fun inicio() {
        val a = abrir(MainActivity::class.java)
        assertNotNull(buscar(a.window.decorView, "Casa del barrio"))
        assertNotNull(buscar(a.window.decorView, "Para pagar"))
        capturar(contenido(a), "02_inicio")
    }

    @Test fun servicio() {
        val luz = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.LUZ }
        val a = abrir(ServicioActivity::class.java, Intent(ctx, ServicioActivity::class.java).putExtra(ServicioActivity.EXTRA_SERVICIO, luz.id))
        assertNotNull(buscar(a.window.decorView, "118310/1"))
        capturar(contenido(a), "03_servicio_luz")
        buscar(a.window.decorView, "Consumo (kWh)")!!.performClick()
        ShadowLooper.idleMainLooper()
        capturar(contenido(a), "04_servicio_consumo")
    }

    @Test fun boleta() {
        val b = Datos.boletasDeCasa(ctx, casa.id).first { it.archivo.isNotBlank() }
        val a = abrir(BoletaActivity::class.java, Intent(ctx, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, b.id))
        capturar(contenido(a), "05_boleta")
        val gas = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.GAS }
        val n = abrir(BoletaActivity::class.java, Intent(ctx, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_SERVICIO, gas.id))
        capturar(contenido(n), "06_boleta_nueva")
    }

    @Test fun gastos() {
        val a = abrir(GastosActivity::class.java)
        assertNotNull(buscar(a.window.decorView, "Por servicio"))
        capturar(contenido(a), "07_gastos")
    }

    @Test fun historial() {
        val a = abrir(HistorialActivity::class.java)
        capturar(contenido(a), "08_mis_boletas")
        // selección de varias
        fun largo(v: View): View? {
            if (v.isLongClickable && v !is TextView) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) largo(v.getChildAt(i))?.let { return it }
            return null
        }
        val fila = largo(contenido(a))!!
        fila.performLongClick()
        ShadowLooper.idleMainLooper()
        assertNotNull(buscar(a.window.decorView, "elegidas"))
        capturar(a.window.decorView.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), "09_seleccion")
        val p = abrir(HistorialActivity::class.java, Intent(ctx, HistorialActivity::class.java).putExtra(HistorialActivity.EXTRA_FILTRO, "pendientes"))
        capturar(contenido(p), "10_sin_pagar")
    }

    @Test fun casas() {
        val nueva = abrir(CasaActivity::class.java)
        assertNotNull(buscar(nueva.window.decorView, "¿Qué servicios e impuestos tiene?"))
        capturar(contenido(nueva), "11_casa_nueva")
        val ed = abrir(CasaActivity::class.java, Intent(ctx, CasaActivity::class.java).putExtra(CasaActivity.EXTRA_CASA, casa.id))
        capturar(contenido(ed), "12_casa_editar")
    }

    @Test fun ajustesYGuia() {
        val a = abrir(AjustesActivity::class.java)
        assertNotNull(buscar(a.window.decorView, "Presupuesto mensual"))
        capturar(contenido(a), "13_mas_opciones")
        val g = abrir(GuiaActivity::class.java, Intent(ctx, GuiaActivity::class.java).putExtra(GuiaActivity.EXTRA_TEMA, 1))
        assertNotNull(buscar(g.window.decorView, "Primeros pasos"))
        capturar(contenido(g), "14_guia")
    }

    @Test fun presupuestoYBusqueda() {
        Preferencias.setPresupuesto(ctx, casa.id, 80000.0)
        val a = abrir(MainActivity::class.java)
        capturar(contenido(a), "15_inicio_presupuesto")
        assertNotNull(buscar(a.window.decorView, "presupuesto"))
        val h = abrir(HistorialActivity::class.java)
        val edit = h.window.decorView.let { fun e(v: View): android.widget.EditText? {
            if (v is android.widget.EditText) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) e(v.getChildAt(i))?.let { return it }
            return null }; e(it) }!!
        edit.setText("gas")
        ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertNotNull(buscar(h.window.decorView, "Gas"))
        // solo quedan las 14 boletas de gas
        assertNotNull(buscar(h.window.decorView, "14 boletas"))
        capturar(contenido(h), "16_busqueda")
    }

    @Test fun portal() {
        val luz = Datos.servicios(ctx, casa.id).first { it.tipo == TipoServicio.LUZ }
        val a = abrir(PortalActivity::class.java, Intent(ctx, PortalActivity::class.java).putExtra(PortalActivity.EXTRA_SERVICIO, luz.id))
        assertTrue(a.title.toString() == "EPEN")
    }
}
