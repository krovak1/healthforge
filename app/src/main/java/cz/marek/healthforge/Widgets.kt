package cz.marek.healthforge

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Společný předek všech widgetů. Každé probuzení od systému nejdřív překreslí uložené hodnoty a pak přečte nové, takže widgety udržují celou aplikaci v běhu. */
abstract class Wid(val id: String) : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = later { Widgets.draw(ids.toList()); Widgets.wake(); if (System.currentTimeMillis() - Opt.long("obnoveno", 0) > 60_000) Data.refresh() }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, w: Int, o: Bundle?) = later { Widgets.draw(listOf(w)) }
    override fun onEnabled(c: Context) { Widgets.wake() }
    override fun onDeleted(c: Context, ids: IntArray) { ids.forEach { WidgetPrefs.forget(it) }; Widgets.wake() }

    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Widgets.LOAD -> later { val w = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0); Widgets.busy = w; Widgets.draw(listOf(w)); Widgets.wake(); try { Data.refresh(true) } finally { Widgets.busy = 0; Widgets.draw(listOf(w)) } }
            Widgets.ACT -> later { when (Draw.KIND.getValue(id).act) { "voda" -> Data.add("voda", Opt.int("sklenice", 250).toDouble()); "fokus" -> Focus.toggle() }; Widgets.wake(); Widgets.draw() }
            else -> super.onReceive(c, i)
        }
    }
    private fun later(f: suspend () -> Unit) = App.later(this, "widget $id", f)
}

/** Práce z broadcastu: drží aplikaci vzhůru, dokud neskončí, nejvýš 25 sekund. */
fun App.Companion.later(r: android.content.BroadcastReceiver, name: String, f: suspend () -> Unit) {
    val p = r.goAsync()
    scope.launch { try { withTimeoutOrNull(25_000) { f() } } catch (e: Exception) { warn(name, e) } finally { runCatching { p?.finish() } } }
}

/** Nastavení jednoho widgetu na ploše. */
object WidgetPrefs {
    fun bg(w: Int) = Opt.str("w${w}_bg").ifEmpty { Opt.str("widget:bg", "tmavy") }
    fun opacity(w: Int) = Opt.int("w${w}_kryti", Opt.int("widget:kryti", 100))
    fun content(w: Int) = Opt.str("w${w}_content")
    fun set(w: Int, bg: String, op: Int, fields: List<String>) {
        Opt.put("w${w}_content", fields.joinToString(","))
        Opt.put("w${w}_bg", bg); Opt.put("w${w}_kryti", op)
    }
    fun forget(w: Int) = Opt.keys("w${w}_").forEach { Opt.put(it, null) }
}

object Widgets {
    const val LOAD = "cz.marek.healthforge.NACIST"
    const val ACT = "cz.marek.healthforge.TLACITKO"
    @Volatile var busy = 0
    private val man: AppWidgetManager? get() = AppWidgetManager.getInstance(App.ctx)
    private val drawing = Mutex()

    fun ids(k: Kind): List<Int> = runCatching { man?.getAppWidgetIds(ComponentName(App.ctx, CLASSES.getValue(k.id)))?.toList() }.getOrNull().orEmpty()
    fun all(): List<Int> = Draw.KINDS.flatMap { ids(it) }
    val any get() = Draw.KINDS.any { ids(it).isNotEmpty() }

    /** Zkontroluje, že obnova na pozadí běží všemi cestami. */
    fun wake() { Work.plan(); Tick.plan(); Guard.start() }

    fun palette(): Pal = PALETTES.firstOrNull { it.key == Opt.str("motiv", "dark") } ?: PALETTES[if ((App.ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO) 1 else 0]
    fun look(bg: String, op: Int, p: Pal = palette()) = Look(bg, op, p.accent.toArgb(), p.accent2.toArgb(), p.dark)
    fun data(now: Long = System.currentTimeMillis()): WData { Data.rollover(now); return WData(Data.snap, Data.digi, Opt.goals, now, Focus.until) }
    fun paint(kind: String, p: Pen, l: Look, d: WData, pal: Pal = palette(), fields: List<String> = WidgetContent.defaults(kind)) { Draw.back(p, l, intArrayOf(pal.surface.toArgb(), pal.side.toArgb())); Draw.paint(kind, p, l, d, fields) }

    suspend fun draw(ids: List<Int> = all()) = drawing.withLock {
        val m = man
        if (ids.isEmpty() || m == null) return@withLock
        val d = data()
        for (w in ids) try {
            val cls = m.getAppWidgetInfo(w)?.provider?.className ?: continue
            val kind = Draw.KINDS.firstOrNull { CLASSES.getValue(it.id).name == cls } ?: continue
            val (a, b) = size(m.getAppWidgetOptions(w), kind)
            // systém odmítne widget, jehož obrázky zaberou víc než jeden a půl obrazovky; pak to zkusit úsporněji
            for (q in listOf(1f, .6f, .35f)) try { m.updateAppWidget(w, views(kind, w, a, b, d, q)); break } catch (e: RuntimeException) { if (q < .5f) throw e; App.warn("widget $w: menší obrázky", e) }
        } catch (e: Exception) { App.warn("widget $w", e) }
    }

    /** Skutečná velikost widgetu v dp. */
    private fun size(o: Bundle, kind: Kind): Pair<Float, Float> {
        val land = App.ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("DEPRECATION") val l = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().filter { it.width > 30 && it.height > 25 }
            val high = if (land) 0f else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
            (if (land) l.maxByOrNull { it.width } else l.minByOrNull { it.width })?.let { return it.width to maxOf(it.height, high) }
        }
        val a = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        val b = o.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        return (if (a < 40) kind.w * 84f else a) to (if (b < 30) kind.h * 80f - 12 else b)
    }
    /** Plocha často hlásí jinou velikost, než jakou widget má; Android 12 si z nabídky vybere podle skutečnosti, a to i během roztahování. */
    private fun sizes(a: Float, b: Float): List<Pair<Float, Float>> = if (Build.VERSION.SDK_INT < 31) listOf(a to b) else { val x = maxOf(a - 18, a * .85f); listOf(a * .78f to b * .62f, x to b * .78f, x to b * .94f, x to b * 1.12f, x to b * 1.34f) }
    private fun density(w: Float, h: Float, share: Float): Float { val d = App.ctx.resources.displayMetrics; return minOf(d.density, kotlin.math.sqrt(d.widthPixels.toFloat() * d.heightPixels * 1.2f * share / (w * h))) }
    private fun pen(a: Float, b: Float, k: Float, f: (BitmapPen) -> Unit): Bitmap? = BitmapPen(a, b, k).also(f).bitmap

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    fun open(tab: String): PendingIntent = PendingIntent.getActivity(App.ctx, tab.hashCode(), Intent(App.ctx, MainActivity::class.java).setAction("karta.$tab").putExtra("karta", tab), FLAGS)
    private fun tell(k: Kind, w: Int, action: String): PendingIntent = PendingIntent.getBroadcast(App.ctx, w * 4 + if (action == LOAD) 1 else 2, Intent(App.ctx, CLASSES.getValue(k.id)).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, w), FLAGS)

    suspend fun views(kind: Kind, w: Int, a: Float, b: Float, d: WData, q: Float = 1f): RemoteViews = withContext(Dispatchers.Default) {
        val l = look(WidgetPrefs.bg(w), WidgetPrefs.opacity(w)); val pal = palette()
        val fields = WidgetContent.decode(kind.id, WidgetPrefs.content(w))
        val v = sizes(a, b); val one = v.size == 1
        // podklad mají všechny velikosti společný, do limitu paměti se počítá jen jednou
        val back = pen(a, b, if (one) density(a, b, .4f * q) else minOf(1.5f, density(a, b, .1f * q))) { Draw.back(it, l, intArrayOf(pal.surface.toArgb(), pal.side.toArgb())) }
        fun make(x: Float, y: Float): RemoteViews = RemoteViews(App.ctx.packageName, R.layout.widget).apply {
            setImageViewBitmap(R.id.w_podklad, back)
            setImageViewBitmap(R.id.w_img, pen(x, y, density(x, y, (if (one) .5f else .17f) * q)) { Draw.paint(kind.id, it, l, d, fields) })
            setContentDescription(R.id.w_img, kind.name + ". " + (Draw.summary(kind.id, d, fields) ?: speak(kind.id, d)))
            setOnClickPendingIntent(R.id.w_img, open(kind.tab))
            val load = kind.w == 4 && kind.h >= 2
            setViewVisibility(R.id.w_obnovit, if (load) View.VISIBLE else View.GONE)
            if (load) { setInt(R.id.w_obnovit, "setColorFilter", if (busy == w) l.accent else l.dim or 0xFF000000.toInt()); setOnClickPendingIntent(R.id.w_obnovit, tell(kind, w, LOAD)) }
            setViewVisibility(R.id.w_tlacitko, if (kind.act.isEmpty()) View.GONE else View.VISIBLE)
            if (kind.act.isNotEmpty()) {
                val on = kind.act == "fokus" && d.focus > d.now
                setImageViewResource(R.id.w_tlacitko, when { kind.act == "voda" -> R.drawable.w_plus; on -> R.drawable.w_stop; else -> R.drawable.w_start })
                setContentDescription(R.id.w_tlacitko, when { kind.act == "voda" -> "Přidat sklenici vody"; kind.act == "cviceni" -> "Začít cvičení"; on -> "Ukončit soustředění"; else -> "Začít soustředění" })
                setOnClickPendingIntent(R.id.w_tlacitko, if (kind.act == "cviceni") open("sport") else tell(kind, w, ACT))
            }
        }
        if (one) make(a, b) else RemoteViews(v.associate { (x, y) -> SizeF(x, y) to make(x, y) })
    }

    /** Totéž slovy pro odečítač obrazovky. */
    private fun speak(id: String, d: WData): String = when (id[0]) {
        't' -> d.s.hr?.let { "Tep ${it.v.toInt()} za minutu" } ?: "Bez měření"
        'k' -> d.s.ox?.let { "Kyslík ${it.v.toInt()} procent" } ?: "Bez měření"
        's' -> d.s.night(d.now)?.let { "Spánek " + Core.hm(it.min) } ?: "Bez údajů o spánku"
        'v' -> d.s.weight?.let { "Váha ${Core.d1(it.v)} kilogramů" } ?: "Bez váhy"
        'p' -> "Vypito ${d.s.water} mililitrů"
        'd' -> if (id == "d_fokus") (if (d.focus > d.now) "Zapnuto" else "Vypnuto") else "Displej ${Core.hm(d.d.min)}, odemčeno ${d.d.unlocks}krát"
        else -> "Kroků ${d.s.steps} z ${d.g.steps}"
    }
}
