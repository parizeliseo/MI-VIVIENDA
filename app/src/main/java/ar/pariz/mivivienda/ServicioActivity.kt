package ar.pariz.mivivienda

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Un servicio: su número, el portal, el resumen de gastos, el gráfico y todas sus boletas. */
class ServicioActivity : Pantalla() {

    companion object { const val EXTRA_SERVICIO = "servicio" }

    private lateinit var id: String
    private var verConsumo = false

    private val elegirPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val s = Datos.servicio(this, id)
        if (uri != null && s != null) recibirPdf(uri, cerrar = false, servicioFijo = s)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getStringExtra(EXTRA_SERVICIO) ?: run { finish(); return }
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    override fun onResume() {
        super.onResume()
        refrescar()
    }

    private fun refrescar() {
        val s = Datos.servicio(this, id) ?: run { finish(); return }
        title = s.nombre
        supportActionBar?.subtitle = listOf(s.empresa, s.numero).filter { it.isNotBlank() }.joinToString(" · ")
        dibujar(s)
    }

    private fun dibujar(s: Servicio) {
        val t = s.tipo
        val boletas = Datos.boletas(this, s.id)
        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }

        // Ficha
        raiz.addView(tarjeta(vertical(16).apply {
            addView(fila().apply {
                addView(iconoServicio(t, 48))
                addView(vertical().apply {
                    setPadding(dp(14), 0, 0, 0)
                    addView(texto(s.nombre, 18f, true))
                    addView(texto(s.empresa.ifBlank { t.titulo }, 13f, color = GRIS_TEXTO))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
            addView(fila().apply {
                setPadding(0, dp(14), 0, 0)
                addView(vertical().apply {
                    addView(texto(t.rotuloNumero, 12f, color = GRIS_TEXTO))
                    addView(texto(s.numero.ifBlank { "Sin cargar" }, 17f, true, if (s.numero.isBlank()) GRIS_TEXTO else TEXTO))
                    if (s.titular.isNotBlank()) addView(texto("Titular: ${s.titular}", 12.5f, color = GRIS_TEXTO))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (s.numero.isNotBlank()) addView(boton("Copiar", relleno = false) { copiar(t.rotuloNumero, s.numero) })
                else addView(boton("Cargar", relleno = false) { editarServicio(s) { refrescar() } })
            })
            addView(fila().apply {
                setPadding(0, dp(12), 0, 0)
                if (s.portal.isNotBlank()) addView(boton("Ir al portal") {
                    startActivity(Intent(this@ServicioActivity, PortalActivity::class.java).putExtra(PortalActivity.EXTRA_SERVICIO, s.id))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                addView(boton("Cargar boleta", relleno = s.portal.isBlank()) { cargarBoleta(s) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        }))
        val ayuda = t.ayuda + if (t.telefono.isNotBlank()) "\nTeléfono de emergencias: ${t.telefono}" else ""
        raiz.addView(nota(ayuda), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(6), dp(16), dp(2)) })

        if (boletas.isEmpty()) {
            raiz.addView(vacio(R.drawable.ic_receipt, "Sin boletas todavía",
                if (s.portal.isNotBlank()) "Abrí el portal y bajá la boleta: queda guardada acá con su importe y vencimiento. También podés cargarla a mano o elegir un PDF."
                else "Cargá la boleta a mano o elegí el PDF que te mandaron."))
            setContentView(ScrollView(this).apply { addView(raiz) }); return
        }

        // Resumen
        val anio = anioDe(periodoActual())
        val periodos = ultimosPeriodos(12)
        val porMes = boletas.groupBy { it.periodo }.mapValues { (_, l) -> l.sumOf { it.importe } }
        val prom = periodos.mapNotNull { porMes[it]?.takeIf { v -> v > 0 } }.average().takeUnless { it.isNaN() } ?: 0.0
        val ult = boletas.first()
        val totalAnio = boletas.filter { anioDe(it.periodo) == anio }.sumOf { it.importe }
        val celdas = mutableListOf<View>(
            mosaico(R.drawable.ic_receipt, t.color, t.colorClaro, pesosCorto(ult.importe), "Última boleta", periodoLargo(ult.periodo)),
            mosaico(R.drawable.ic_chart, PRIM, PRIM_CLARO, pesosCorto(prom), "Promedio por mes", "últimos 12 meses"),
            mosaico(R.drawable.ic_clock, PRIM, PRIM_CLARO, pesosCorto(totalAnio), "Total $anio", "${boletas.count { anioDe(it.periodo) == anio }} boletas")
        )
        val pend = boletas.filter { !it.pagada }
        celdas += if (t.unidad != null && ult.consumo != null)
            mosaico(t.icono, t.color, t.colorClaro, "${numero(ult.consumo)} ${t.unidad}", "Consumo último", periodoLargo(ult.periodo))
        else mosaico(R.drawable.ic_alert, if (pend.isEmpty()) VERDE else ROJO, if (pend.isEmpty()) VERDE_CLARO else ROJO_CLARO,
            if (pend.isEmpty()) "Al día" else pesosCorto(pend.sumOf { it.importe }), "Sin pagar", "${pend.size} boletas")
        raiz.addView(titulo("Resumen"))
        raiz.addView(grilla(celdas), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(dp(16), dp(4), dp(16), dp(4)) })

        // Gráfico
        raiz.addView(titulo("Últimos 12 meses"))
        val consumos = boletas.filter { it.consumo != null }.groupBy { it.periodo }.mapValues { (_, l) -> l.sumOf { it.consumo ?: 0.0 } }
        val graf = BarrasView(this)
        fun cargarGrafico() {
            if (verConsumo) {
                graf.formato = { v -> numero(Math.round(v).toDouble()) + " " + t.unidad }
                graf.formatoEje = { v -> numero(Math.round(v).toDouble()) }
                graf.barras = periodos.map { Barra(periodoCorto(it).take(3), listOf(t.color to (consumos[it] ?: 0.0))) }
            } else {
                graf.formato = { pesosCorto(it) }
                graf.formatoEje = { pesosEje(it) }
                graf.barras = periodos.map { Barra(periodoCorto(it).take(3), listOf(t.color to (porMes[it] ?: 0.0))) }
            }
        }
        cargarGrafico()
        raiz.addView(tarjeta(vertical(14).apply {
            if (t.unidad != null && consumos.isNotEmpty()) {
                val grupo = MaterialButtonToggleGroup(context).apply { isSingleSelection = true; isSelectionRequired = true }
                val bImp = boton("Importe", relleno = false) {}.apply { id = View.generateViewId() }
                val bCon = boton("Consumo (${t.unidad})", relleno = false) {}.apply { id = View.generateViewId() }
                grupo.addView(bImp); grupo.addView(bCon)
                grupo.check(if (verConsumo) bCon.id else bImp.id)
                grupo.addOnButtonCheckedListener { _, bid, si -> if (si) { verConsumo = bid == bCon.id; cargarGrafico() } }
                addView(grupo, lp().apply { bottomMargin = dp(8) })
            }
            addView(graf)
        }))

        // Boletas
        raiz.addView(titulo("Boletas", "${boletas.size}"))
        val lista = vertical()
        boletas.forEachIndexed { i, b ->
            if (i > 0) lista.addView(separador())
            lista.addView(filaBoleta(b, s, false) {
                startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_BOLETA, b.id))
            })
        }
        raiz.addView(tarjeta(lista))
        setContentView(ScrollView(this).apply { addView(raiz) })
    }

    private fun cargarBoleta(s: Servicio) {
        MaterialAlertDialogBuilder(this).setTitle("Cargar boleta de ${s.nombre}")
            .setItems(arrayOf("Elegir el PDF (descargado o recibido)", "Cargar a mano")) { _, i ->
                if (i == 0) elegirPdf.launch(arrayOf("application/pdf"))
                else startActivity(Intent(this, BoletaActivity::class.java).putExtra(BoletaActivity.EXTRA_SERVICIO, s.id))
            }.setNegativeButton("Cancelar", null).show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        menu.add(0, 1, 1, "Editar servicio")
        menu.add(0, 2, 2, "Cargar boleta")
        menu.add(0, 3, 3, "Eliminar servicio")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val s = Datos.servicio(this, id) ?: return true
        when (item.itemId) {
            android.R.id.home -> finish()
            MENU_INICIO -> irAlInicio()
            1 -> editarServicio(s) { refrescar() }
            2 -> cargarBoleta(s)
            3 -> confirmar("¿Eliminar ${s.nombre}?", "Se borran también sus ${Datos.boletas(this, s.id).size} boletas y sus PDF.", "Eliminar") {
                Datos.borrarServicio(this, s.id); finish()
            }
        }
        return true
    }
}
