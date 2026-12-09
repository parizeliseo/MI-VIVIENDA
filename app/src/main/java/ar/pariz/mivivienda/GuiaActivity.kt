package ar.pariz.mivivienda

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/** Un tema de la guía: título, ícono y texto (los renglones que empiezan con «•» son viñetas; **así** va en negrita). */
data class Tema(val icono: Int, val titulo: String, val texto: String)

/** Guía de uso dentro de la app: beneficios y cada función explicada paso a paso. */
class GuiaActivity : Pantalla() {

    companion object {
        const val EXTRA_TEMA = "tema"

        val BENEFICIOS = listOf(
            R.drawable.ic_receipt to "Todas las boletas de la casa en un solo lugar, con su PDF, aunque no tengas internet.",
            R.drawable.ic_bell to "Avisos antes de cada vencimiento: nada de recargos por olvido.",
            R.drawable.ic_chart to "Sabés cuánto gastás por mes, por año y en cada servicio, y si subió o bajó.",
            R.drawable.ic_globe to "Acceso directo a los portales oficiales con tu número de cuenta listo para pegar.",
            R.drawable.ic_shield to "Privado: sin cuentas, sin publicidad; tus datos quedan en tu teléfono."
        )

        val TEMAS = listOf(
            Tema(R.drawable.ic_home, "Primeros pasos", """
                La primera vez, tocá **Cargar mi casa**:
                • Poné un nombre (por ejemplo «Casa») y la dirección.
                • Elegí la **localidad**: define a qué municipalidad le pagás la TCI. San Martín de los Andes y Junín de los Andes tienen portales distintos y la app usa el correcto.
                • Marcá los servicios e impuestos que tiene la casa: luz, agua, gas, TCI, impuesto inmobiliario, cuota IPVU, internet o teléfono.
                • Si tenés a mano una boleta, copiá el **número de cuenta o suministro** de cada servicio. Si no, lo cargás después.
                Si tu vivienda está en el sistema de administración de viviendas (SIGAV), pedí la **ficha de la vivienda** y usá **Importar ficha de SIGAV**: se cargan solos la casa, los servicios con sus números y las boletas registradas.
            """),
            Tema(R.drawable.ic_globe, "Bajar las boletas de los portales", """
                Entrá al servicio y tocá **Ir al portal**. Se abre la página oficial dentro de la app:
                • Arriba ves tu número de cuenta. **Pegar** lo escribe en el campo de la página; **Copiar** lo deja listo para pegar donde quieras.
                • Completá lo que pida el portal (por ejemplo el código de la imagen en el EPEN) y consultá.
                • Cuando el portal entrega la boleta en PDF, la app **la guarda sola**, lee el importe, el vencimiento, el mes y el consumo, y te muestra la boleta para que lo confirmes.
                • Si la misma boleta ya estaba guardada, te avisa y no la duplica.
                • Si el portal muestra la boleta como página y no como PDF: menú → **Guardar la página como PDF**.
                • Los pagos (Mercado Pago, Pago Mis Cuentas, bancos) se abren en el navegador del teléfono, nunca dentro de la app.
            """),
            Tema(R.drawable.ic_bolt, "Portales de cada servicio", """
                • **Luz – EPEN** (servicios.epen.gov.ar): factura vigente, deuda y facturas anteriores con el N° de suministro. Pide un código de imagen en cada consulta.
                • **Agua – Cooperativa de Agua** (autogestión): estado de cuenta, pagos y reimpresión de facturas. Es un portal sin candado (HTTP): no cargues datos de tarjeta desde redes públicas.
                • **Gas – Camuzzi Gas del Sur**: búsqueda por N° de suministro para ver y bajar la factura. Emergencias: 0810-999-0810.
                • **TCI – Municipalidad de San Martín de los Andes**: rentas con el N° de cuenta municipal.
                • **TCI – Municipalidad de Junín de los Andes**: oficina virtual, consulta por imponible.
                • **Impuesto inmobiliario – Rentas Neuquén**: impresión de boleta con la partida.
                • **Cuota de la vivienda – IPVU Neuquén**.
                • **Internet, teléfono, cable, seguro u otros**: cargá la dirección del portal de tu proveedor y se abre igual que los oficiales.
            """),
            Tema(R.drawable.ic_receipt, "Cargar una boleta a mano o desde un PDF", """
                • **Cargar boleta → Cargar a mano**: para lo que pagás en ventanilla o te llega en papel. Elegí el mes, el importe, el vencimiento y, si querés, el consumo y el número de comprobante.
                • **Cargar boleta → Elegir el PDF**: para una boleta que ya bajaste o te mandaron por correo.
                • Desde **WhatsApp, el correo o Descargas**: abrí el PDF, tocá **Compartir** y elegí **Guardar en Mi Vivienda**. La app pregunta de qué servicio es.
                • Todo lo que lee del PDF se puede corregir: cada empresa arma la boleta distinto.
                • El **mes** de la boleta es el mes al que corresponde el gasto (no el del vencimiento). Así los gráficos muestran cuánto costó cada mes.
                • Si salís de una boleta nueva sin guardarla, la app te pregunta: así no se pierde una boleta recién bajada.
                • En cada boleta con PDF: **Ver** la abre en el visor de la app (no hace falta otra app), **Enviar** la reenvía y **Copia** guarda una copia del PDF donde elijas.
            """),
            Tema(R.drawable.ic_bell, "Vencimientos y avisos", """
                • En el inicio, **Para pagar** muestra las boletas sin pagar, primero la que vence antes. Las vencidas aparecen en rojo.
                • La app te avisa con sonido **unos días antes** (3 por defecto, se cambia en Más → Primer aviso), **el día anterior** y **el mismo día**.
                • Desde el aviso podés abrir la boleta o ir directo al portal.
                • Cuando pagás, abrí la boleta y activá **Ya está pagada** (queda la fecha de pago). En Mis boletas podés marcar varias juntas.
                • Si no te llegan los avisos, revisá que el teléfono le permita notificaciones a Mi Vivienda.
            """),
            Tema(R.drawable.ic_history, "Mis boletas: buscar, ordenar, compartir y guardar", """
                • **Filtros**: todas, sin pagar, con PDF o las de un servicio.
                • **Buscar**: por servicio, número de comprobante, mes o importe.
                • **Ordenar**: más recientes, más antiguas, por vencimiento, por importe o por servicio.
                • **Elegir varias**: mantené apretada una boleta y tocá las demás. Después:
                • **Compartir** por WhatsApp, correo o Drive: van los PDF con nombre claro («2026-11 Luz EPEN $ 21.000,00.pdf») y un resumen con importes y vencimientos.
                • **Guardar en…** una carpeta del teléfono, una tarjeta o Drive: se ordenan solas en carpetas **Servicio / Año**.
                • **Más**: marcar como pagadas, como sin pagar o eliminar.
                • Cada PDF guardado también queda copiado en **Descargas / Mi Vivienda / servicio**, para verlo con cualquier app de archivos.
                • Con muchas boletas, la lista se muestra de a tandas: **Mostrar más** trae las siguientes.
            """),
            Tema(R.drawable.ic_chart, "Gastos y presupuesto", """
                • **Gastos** muestra el total del año, el promedio por mes, el mes más caro y la comparación con el año anterior en los mismos meses.
                • El gráfico apila cada servicio con su color. Tocá una barra para ver el detalle de ese mes.
                • **Por servicio**: cuánto se llevó cada uno, su porcentaje y su promedio.
                • **Por rubro**: servicios, impuestos y tasas, vivienda y otros gastos.
                • Cada servicio tiene su gráfico de 12 meses, en importe o en **consumo** (kWh de luz, m³ de agua y gas), para ver si consumiste más o si subió la tarifa.
                • **Presupuesto mensual** (Más → Presupuesto): el inicio muestra cuánto usaste del tope y avisa si lo pasaste.
                • **Exportar planilla**: todas las boletas en un archivo que se abre con Excel o Google Sheets.
            """),
            Tema(R.drawable.ic_apartment, "Varias casas", """
                Podés llevar más de una casa (la tuya, una cabaña, la de un familiar). En **Más → Agregar otra casa**. Cambiás de una a otra tocando el nombre en el inicio o en **Más → Cambiar de casa**. Cada una tiene sus servicios, boletas, gastos y presupuesto.
            """),
            Tema(R.drawable.ic_backup, "Respaldo y cambio de teléfono", """
                • **Más → Guardar respaldo** arma un solo archivo con las casas, los servicios, las boletas y todos los PDF. Guardalo fuera del teléfono (Drive, correo o la PC).
                • En el teléfono nuevo instalá Mi Vivienda y usá **Restaurar respaldo** con ese archivo.
                • Restaurar reemplaza lo que tenga la app en ese momento.
                • Conviene hacer un respaldo cada tanto: si se pierde o se rompe el teléfono, los datos no están en ningún servidor.
            """),
            Tema(R.drawable.ic_swap, "Actualizaciones automáticas", """
                • Mi Vivienda busca versiones nuevas en su página de GitHub, las baja y las instala sola (Más → Actualizar sola).
                • La primera vez Android pide permiso para que la app instale actualizaciones: tocá **Configuración → Permitir** y después **Actualizar**. En Android 12 o posterior, las siguientes se instalan sin preguntar.
                • Las actualizaciones conservan todos tus datos.
                • Podés buscar una versión nueva cuando quieras: Más → Buscar actualización ahora.
            """),
            Tema(R.drawable.ic_shield, "Privacidad y seguridad", """
                • No hay cuentas, servidores propios, publicidad ni estadísticas: todo queda en el teléfono.
                • La app solo se conecta con los portales oficiales que abrís vos y con GitHub para buscar actualizaciones.
                • No guarda contraseñas ni datos de tarjeta. Los pagos se hacen en el sitio de cada medio de pago, en el navegador.
                • Las actualizaciones solo se instalan si están firmadas con la misma clave que la app que tenés (lo controla Android).
            """),
            Tema(R.drawable.ic_help, "Preguntas frecuentes", """
                **El portal no me deja bajar el PDF.** Menú del portal → Guardar la página como PDF, o Abrir en el navegador y después compartí el PDF con Mi Vivienda.
                **Leyó mal el importe o la fecha.** Corregilo en la boleta antes de guardar; lo que escribís vos es lo que vale.
                **Tengo dos boletas del mismo mes** (por ejemplo, cuotas). La app avisa y te deja guardarla igual.
                **No sé mi número de cuenta.** Está en cualquier boleta impresa o en el correo de la empresa. Si la vivienda está en SIGAV, la ficha lo trae.
                **¿Esta app es oficial?** No. Es una herramienta libre que abre los portales públicos de cada organismo.
            """)
        )

        /** Texto con **negritas** y viñetas, listo para un TextView. */
        fun formatear(t: String): CharSequence {
            val sb = SpannableStringBuilder()
            t.trimIndent().lines().map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, linea ->
                if (i > 0) sb.append("\n")
                var resto = linea
                while (true) {
                    val a = resto.indexOf("**"); if (a < 0) break
                    val b = resto.indexOf("**", a + 2); if (b < 0) break
                    sb.append(resto.substring(0, a))
                    val ini = sb.length
                    sb.append(resto.substring(a + 2, b))
                    sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), ini, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    resto = resto.substring(b + 2)
                }
                sb.append(resto)
            }
            return sb
        }
    }

    private val abiertos = mutableSetOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Guía de uso"
        supportActionBar?.subtitle = "Mi Vivienda ${Actualizador.versionActual(this)}"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        intent.getIntExtra(EXTRA_TEMA, -1).takeIf { it >= 0 }?.let { abiertos += it }
        savedInstanceState?.getIntegerArrayList("abiertos")?.let { abiertos.addAll(it) }
        dibujar()
    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putIntegerArrayList("abiertos", ArrayList(abiertos)) }

    private fun dibujar() {
        val raiz = vertical().apply { setPadding(0, 0, 0, dp(24)) }
        // Portada con los beneficios
        raiz.addView(vertical(18).apply {
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(PRIM) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(16), dp(14), dp(16), dp(4)) }
            addView(texto("Tu casa, al día", 22f, true, Color.WHITE))
            addView(texto("Mi Vivienda junta las boletas de luz, agua, gas, TCI e impuestos de tu casa, te avisa antes de cada vencimiento y te muestra cuánto gastás.",
                14f, color = Color.parseColor("#DDFFFFFF")).apply { setPadding(0, dp(6), 0, dp(10)) })
            for ((ic, t) in BENEFICIOS) addView(fila().apply {
                gravity = android.view.Gravity.TOP
                setPadding(0, dp(6), 0, 0)
                addView(icono(ic, AMARILLO, 20))
                addView(texto(t, 13.5f, color = Color.WHITE).apply { setPadding(dp(10), 0, 0, 0) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
        })
        raiz.addView(titulo("Cómo se usa", "${TEMAS.size} temas"))
        TEMAS.forEachIndexed { i, t -> raiz.addView(tarjetaTema(i, t)) }
        raiz.addView(nota("¿Necesitás más ayuda? La guía completa con imágenes está en github.com/${Avisos.REPO}").apply {
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Avisos.REPO}/blob/main/GUIA_DE_USUARIO.md"))) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(16), dp(12), dp(16), 0) })
        setContentView(ScrollView(this).apply { addView(raiz) })
    }

    private fun tarjetaTema(i: Int, t: Tema): View {
        val cuerpo = texto("", 14.5f).apply {
            text = formatear(t.texto)
            setLineSpacing(dp(3).toFloat(), 1.1f)
            setPadding(dp(16), 0, dp(16), dp(16))
            visibility = if (i in abiertos) View.VISIBLE else View.GONE
        }
        val flecha = icono(R.drawable.ic_chevron, GRIS_TEXTO, 18).apply { rotation = if (i in abiertos) 90f else 0f }
        return tarjeta(vertical().apply {
            addView(fila().apply {
                setPadding(dp(16), dp(14), dp(16), dp(14))
                isClickable = true; foreground = efectoToque()
                addView(iconoCircular(t.icono, PRIM, PRIM_CLARO, 36))
                addView(texto(t.titulo, 15f, true).apply { setPadding(dp(12), 0, dp(8), 0) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(flecha)
                setOnClickListener {
                    val abrir = cuerpo.visibility != View.VISIBLE
                    cuerpo.visibility = if (abrir) View.VISIBLE else View.GONE
                    flecha.animate().rotation(if (abrir) 90f else 0f).setDuration(150).start()
                    if (abrir) abiertos += i else abiertos -= i
                }
            })
            addView(cuerpo)
        }, 5)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.agregarInicio()
        menu.add(0, 1, 1, "Abrir todos los temas")
        menu.add(0, 2, 2, "Cerrar todos")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            MENU_INICIO -> irAlInicio()
            1 -> { abiertos.addAll(TEMAS.indices); dibujar() }
            2 -> { abiertos.clear(); dibujar() }
        }
        return true
    }
}
