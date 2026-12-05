package ar.pariz.mivivienda

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Una barra del gráfico: el mes y sus partes (una por servicio), cada una con su color. */
data class Barra(val etiqueta: String, val partes: List<Pair<Int, Double>>) {
    val total: Double get() = partes.sumOf { it.second }
}

/**
 * Gráfico de barras apiladas por mes, dibujado a mano (sin librerías). Muestra líneas de
 * referencia, la línea del promedio y, al tocar una barra, su total arriba.
 */
class BarrasView(ctx: Context) : View(ctx) {

    var barras: List<Barra> = emptyList()
        set(v) { field = v; seleccion = v.indexOfLast { it.total > 0 }.takeIf { it >= 0 }; invalidate() }

    /** Cómo escribir los valores (pesos o consumo). */
    var formato: (Double) -> String = { pesosCorto(it) }
    /** Rótulos del eje (más cortos que el valor de la barra tocada). */
    var formatoEje: (Double) -> String = { pesosEje(it) }
    var mostrarPromedio = true
    var alTocar: ((Int) -> Unit)? = null
    var seleccion: Int? = null
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val pGrilla = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BORDE; strokeWidth = d }
    private val pTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GRIS_TEXTO; textSize = 10.5f * d }
    private val pValor = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXTO; textSize = 12f * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val pBarra = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pPromedio = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AMARILLO; strokeWidth = 1.6f * d; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val rect = RectF()
    private var zonas: List<Pair<Float, Float>> = emptyList()

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize((200 * d).toInt(), h))
    }

    private fun techo(max: Double): Double {
        if (max <= 0) return 1.0
        val e = Math.pow(10.0, Math.floor(Math.log10(max)))
        return listOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0).map { it * e }.first { it >= max }
    }

    override fun onDraw(c: Canvas) {
        val izq = 52 * d
        val arriba = 22 * d
        val abajo = height - 20 * d
        val der = width - 6 * d
        val maximo = techo(barras.maxOfOrNull { it.total } ?: 0.0)

        // grilla con 4 líneas
        pTexto.textAlign = Paint.Align.RIGHT
        for (i in 0..4) {
            val y = abajo - (abajo - arriba) * i / 4f
            c.drawLine(izq, y, der, y, pGrilla)
            c.drawText(formatoEje(maximo * i / 4), izq - 6 * d, y + 4 * d, pTexto)
        }
        if (barras.isEmpty()) return

        val ancho = (der - izq) / barras.size
        val grosor = minOf(ancho * 0.62f, 34 * d)
        val z = mutableListOf<Pair<Float, Float>>()
        pTexto.textAlign = Paint.Align.CENTER
        barras.forEachIndexed { i, b ->
            val cx = izq + ancho * (i + 0.5f)
            z += (cx - ancho / 2) to (cx + ancho / 2)
            var base = abajo
            val atenuar = seleccion != null && seleccion != i
            b.partes.filter { it.second > 0 }.forEachIndexed { j, (color, v) ->
                val alto = ((abajo - arriba) * (v / maximo)).toFloat()
                pBarra.color = color
                pBarra.alpha = if (atenuar) 110 else 255
                rect.set(cx - grosor / 2, base - alto, cx + grosor / 2, base)
                // solo la parte de arriba lleva las puntas redondeadas
                val esUltima = j == b.partes.count { it.second > 0 } - 1
                if (esUltima) {
                    c.drawRoundRect(rect, 5 * d, 5 * d, pBarra)
                    if (alto > 5 * d) c.drawRect(rect.left, rect.top + 5 * d, rect.right, rect.bottom, pBarra)
                } else c.drawRect(rect, pBarra)
                base -= alto
            }
            // etiquetas del eje: todas si entran, si no una sí y una no
            if (barras.size <= 12 || i % 2 == (barras.size - 1) % 2)
                c.drawText(b.etiqueta, cx, height - 5 * d, pTexto)
        }
        zonas = z

        if (mostrarPromedio) {
            val conDato = barras.map { it.total }.filter { it > 0 }
            if (conDato.size >= 2) {
                val y = (abajo - (abajo - arriba) * (conDato.average() / maximo)).toFloat()
                c.drawLine(izq, y, der, y, pPromedio)
            }
        }

        seleccion?.let { i ->
            val b = barras.getOrNull(i) ?: return@let
            val cx = izq + ancho * (i + 0.5f)
            val top = (abajo - (abajo - arriba) * (b.total / maximo)).toFloat()
            val txt = formato(b.total)
            val x = cx.coerceIn(izq + pValor.measureText(txt) / 2, der - pValor.measureText(txt) / 2)
            c.drawText(txt, x, maxOf(top - 6 * d, 12 * d), pValor)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
            val i = zonas.indexOfFirst { e.x >= it.first && e.x < it.second }
            if (i >= 0 && i != seleccion) { seleccion = i; alTocar?.invoke(i) }
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        if (e.action == MotionEvent.ACTION_UP) performClick()
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
