package ar.pariz.mivivienda

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** Cuánto se gasta: por mes, por año, por servicio y por rubro, con comparación contra el año anterior. */
class GastosActivity : Pantalla() {

    private var anio = anioDe(periodoActual())
    private var mesSel: Int? = null
    private lateinit var detalleMes: LinearLayout

    override val seccion = Navegacion.GASTOS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Gastos"
                anio = savedInstanceState?.getInt("anio", anio) ?: anio
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt("anio", anio) }

    override fun onResume() { super.onResume(); dibujar() }

    private fun dibujar() {
        val casa = Datos.casaActual(this) ?: run { finish(); return }
        supportActionBar?.subtitle = casa.nombre
        val servicios = Datos.servicios(this, casa.id)
        val porId = servicios.associateBy { it.id }
        val porMes = Gastos.porMes(this, casa.id)
        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }

        // Años
        val anios = Gastos.anios(porMes)
        if (anio !in anios) anio = anios.first()
        raiz.addView(ChipGroup(this).apply {
            isSingleSelection = true; isSelectionRequired = true
            setPadding(dp(16), dp(12), dp(16), 0)
            for (a in anios) addView(Chip(context).apply {
                text = a.toString(); isCheckable = true; isChecked = a == anio
                setOnClickListener { anio = a; mesSel = null; dibujar() }
            })
        })

        val periodos = (1..12).map { periodo(anio, it) }
        val total = Gastos.totalAnio(porMes, anio)
        val totalAnt = Gastos.totalAnio(porMes, anio - 1)
        val prom = Gastos.promedio(porMes, periodos)
        val mesMax = periodos.maxByOrNull { Gastos.totalMes(porMes, it) }?.takeIf { Gastos.totalMes(porMes, it) > 0 }

        if (total <= 0.0) {
            raiz.addView(vacio(R.drawable.ic_chart, "Sin gastos en $anio", "Cargá o bajá boletas y acá vas a ver cuánto gastás cada mes."))
            setContentView(ScrollView(this).apply { addView(raiz) }); return
        }

        // Mismo tramo del año anterior (si el año está en curso, hasta el mes actual)
        val hasta = if (anio == anioDe(periodoActual())) mesDe(periodoActual()) else 12
        // solo los meses que tienen boletas en los dos años, para comparar lo mismo con lo mismo
        val comparables = (1..hasta).filter { Gastos.totalMes(porMes, periodo(anio, it)) > 0 && Gastos.totalMes(porMes, periodo(anio - 1, it)) > 0 }
        val tramoAct = comparables.sumOf { Gastos.totalMes(porMes, periodo(anio, it)) }
        val tramoAnt = comparables.sumOf { Gastos.totalMes(porMes, periodo(anio - 1, it)) }
        val varAnual = Gastos.variacion(tramoAct, tramoAnt)

        raiz.addView(titulo("Resumen $anio"))
        raiz.addView(grilla(listOf(
            mosaico(R.drawable.ic_receipt, PRIM, PRIM_CLARO, pesosCorto(total), "Total del año", if (totalAnt > 0) "${anio - 1}: ${pesosCorto(totalAnt)}" else null),
            mosaico(R.drawable.ic_chart, PRIM, PRIM_CLARO, pesosCorto(prom), "Promedio por mes", "meses con gastos"),
            mosaico(R.drawable.ic_history, if ((varAnual ?: 0.0) > 0) ROJO else VERDE, if ((varAnual ?: 0.0) > 0) ROJO_CLARO else VERDE_CLARO,
                varAnual?.let { (if (it >= 0) "+" else "") + "%.0f %%".format(it) } ?: "—", "Contra ${anio - 1}",
                when (comparables.size) { 0 -> "sin meses para comparar"; 1 -> "1 mes comparable"; else -> "${comparables.size} meses comparables" }),
            mosaico(R.drawable.ic_alert, AMARILLO, AMARILLO_CLARO, mesMax?.let { pesosCorto(Gastos.totalMes(porMes, it)) } ?: "—",
                "Mes más caro", mesMax?.let { periodoLargo(it) })
        )), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(4), dp(16), dp(4)) })

        // Gráfico por mes
        raiz.addView(titulo("Mes a mes", "tocá una barra"))
        detalleMes = vertical()
        val graf = BarrasView(this).apply {
            barras = periodos.map { p -> Barra(MESES_CORTOS[mesDe(p) - 1].take(1).uppercase(), servicios.map { s -> s.tipo.color to (porMes[p]?.get(s.id) ?: 0.0) }) }
            mesSel?.let { seleccion = it }
            alTocar = { i -> mesSel = i; dibujarDetalle(periodos[i], porMes, porId) }
        }
        raiz.addView(tarjeta(vertical(14).apply {
            addView(graf)
            addView(leyenda(servicios.filter { s -> periodos.any { (porMes[it]?.get(s.id) ?: 0.0) > 0 } }))
            addView(detalleMes, lp(8))
        }))
        dibujarDetalle(periodos[graf.seleccion ?: (hasta - 1)], porMes, porId)

        // Por servicio
        val porServ = Gastos.porServicio(porMes, anio).toList().sortedByDescending { it.second }
        raiz.addView(titulo("Por servicio"))
        raiz.addView(tarjeta(vertical(16).apply {
            porServ.forEachIndexed { i, (id, v) ->
                val s = porId[id]
                if (i > 0) addView(View(context), LinearLayout.LayoutParams(1, dp(12)))
                addView(fila().apply {
                    if (s != null) addView(iconoServicio(s.tipo, 30))
                    addView(texto(s?.nombre ?: "Servicio borrado", 14.5f, true).apply { setPadding(dp(10), 0, 0, 0) },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(texto(pesos(v), 14.5f, true))
                })
                addView(barraPorcentaje(v / total, s?.tipo?.color ?: PRIM), lp(6))
                val ant = Gastos.porServicio(porMes, anio - 1)[id] ?: 0.0
                val meses = periodos.count { (porMes[it]?.get(id) ?: 0.0) > 0 }
                addView(texto(listOfNotNull(
                    "%.0f %% del total".format(v / total * 100),
                    if (meses > 0) "promedio ${pesos(v / meses)}" else null,
                    if (ant > 0) "${anio - 1}: ${pesosCorto(ant)}" else null
                ).joinToString(" · "), 12f, color = GRIS_TEXTO).apply { setPadding(0, dp(4), 0, 0) })
            }
        }))

        // Por rubro
        raiz.addView(titulo("Por rubro"))
        val porRubro = porServ.groupBy { porId[it.first]?.tipo?.rubro ?: Rubro.OTRO }.mapValues { (_, l) -> l.sumOf { it.second } }
        raiz.addView(tarjeta(vertical(16).apply {
            Rubro.entries.filter { (porRubro[it] ?: 0.0) > 0 }.forEachIndexed { i, r ->
                if (i > 0) addView(separador(), lp(10))
                addView(fila().apply {
                    setPadding(0, if (i > 0) dp(10) else 0, 0, 0)
                    addView(texto(r.titulo, 14.5f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(texto("%.0f %%".format((porRubro[r] ?: 0.0) / total * 100), 13f, color = GRIS_TEXTO).apply { setPadding(0, 0, dp(12), 0) })
                    addView(texto(pesos(porRubro[r] ?: 0.0), 14.5f, true))
                })
            }
        }))

        setContentView(ScrollView(this).apply { addView(raiz) })
    }

    private fun dibujarDetalle(p: String, porMes: Map<String, Map<String, Double>>, porId: Map<String, Servicio>) {
        detalleMes.removeAllViews()
        val m = porMes[p].orEmpty().filterValues { it > 0 }.toList().sortedByDescending { it.second }
        detalleMes.addView(fila().apply {
            addView(texto(periodoLargo(p).replaceFirstChar { it.uppercase() }, 14f, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(texto(pesos(m.sumOf { it.second }), 14f, true))
        })
        if (m.isEmpty()) detalleMes.addView(texto("Sin boletas ese mes.", 13f, color = GRIS_TEXTO))
        for ((id, v) in m) detalleMes.addView(fila().apply {
            setPadding(0, dp(4), 0, 0)
            addView(texto("●", 13f, color = porId[id]?.tipo?.color ?: PRIM).apply { setPadding(0, 0, dp(8), 0) })
            addView(texto(porId[id]?.nombre ?: "—", 13.5f, color = GRIS_TEXTO), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(texto(pesos(v), 13.5f))
        })
    }

    private fun barraPorcentaje(f: Double, color: Int): View = FrameLayout(this).apply {
        background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(FONDO) }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
        addView(View(context).apply {
            background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(color) }
        }, FrameLayout.LayoutParams(0, dp(8), Gravity.START))
        addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ ->
            val hijo = (v as FrameLayout).getChildAt(0)
            val ancho = ((r - l) * f.coerceIn(0.0, 1.0)).toInt().coerceAtLeast(dp(4))
            if (hijo.layoutParams.width != ancho) { hijo.layoutParams.width = ancho; hijo.post { hijo.requestLayout() } }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        menu.add(0, 1, 1, "Exportar planilla (Excel)")
        menu.add(0, 2, 2, "Historial de boletas")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            MENU_INICIO -> irAlInicio()
            1 -> Datos.casaActual(this)?.let { c -> trabajar("Armando la planilla…", { Respaldo.csv(this, c) }) {
                Archivos.compartir(this, it, "text/csv", "Planilla de gastos") } }
            2 -> startActivity(Intent(this, HistorialActivity::class.java))
        }
        return true
    }
}
