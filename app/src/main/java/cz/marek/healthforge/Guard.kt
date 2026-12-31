package cz.marek.healthforge

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Služba s trvalým oznámením: počítá kroky, po rozsvícení displeje obnoví widgety a hlídá limity aplikací a soustředění. */
class Guard : Service() {
    private var loop: Job? = null
    private var litAt = 0L; private var rested = 0L; private var told = 0L
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = when (i.action) {
            Intent.ACTION_SCREEN_OFF -> { rested = System.currentTimeMillis(); loop?.cancel(); Block.hide(); Unit }
            Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> watch()
            else -> { App.scope.launch { Data.refresh(true) }; Unit }       // nový den nebo změna času
        }
    }

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        if (!front()) { stopSelf(); return }
        running = true
        Steps.start()
        // všechno jsou zprávy, které smí poslat jen systém
        val f = IntentFilter().apply { listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED).forEach { addAction(it) } }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screen, f)
        if (getSystemService(PowerManager::class.java).isInteractive) watch()
    }
    /** Android čeká potvrzení po každém spuštění, i když služba už běží. */
    private fun front() = try { ServiceCompat.startForeground(this, ID, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0); true } catch (e: Exception) { App.warn("služba", e); false }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int { if (!running) return START_NOT_STICKY; front(); Steps.start(); return START_STICKY }
    override fun onDestroy() { if (running) { running = false; runCatching { unregisterReceiver(screen) }; loop?.cancel(); Steps.stop(); Block.hide() }; super.onDestroy() }

    /** Dokud displej svítí: hned obnova, pak hlídání po čtyřech sekundách a nová obnova každé tři minuty. */
    private fun watch() {
        val now = System.currentTimeMillis()
        // pauza kratší než pět minut souvislé koukání nepřeruší
        if (litAt == 0L || rested > 0 && now - rested > 5 * 60_000) { litAt = now; told = now }
        rested = 0
        if (loop?.isActive == true) return
        loop = App.scope.launch {
            var at = Opt.long("obnoveno", 0); var stat = 0L
            while (true) {
                try {
                    val t = System.currentTimeMillis()
                    if (t - at > (if (stat == 0L) 45_000 else 180_000)) { at = t; Data.refresh() }
                    guard(t, t - stat > 60_000); if (t - stat > 60_000) stat = t
                    val b = Opt.int("prestavka", 60)
                    if (b > 0 && t - told > b * 60_000L) { told = t; Notes.show("rovnovaha", 26, "Dejte očím přestávku", "Telefon používáte ${Core.hm(((t - litAt) / 60_000).toInt())} v kuse. Podívejte se na chvíli do dálky.", "well") }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { App.warn("hlídání", e) }
                delay(4_000)
            }
        }
    }

    private fun guard(now: Long, stat: Boolean) {
        val focus = Focus.until > now
        if (!focus && Opt.long("fokusDo", 0) > 0) Focus.stop()
        if (!focus && Limits.all().isEmpty() || !Digital.allowed) return Block.hide()
        if (stat) Data.screen(now)
        val fg = Digital.foreground(now)
        if (fg == packageName) return
        val why = if (fg.isEmpty() || Digital.isHome(fg)) null else Limits.why(fg, now)
        if (why == null) Block.hide() else Block.show(this, fg, why)
    }

    companion object {
        const val ID = 1
        @Volatile var running = false
        fun start() {
            if (!Opt.bool("sluzba", true)) return
            if (running) return
            // z pozadí to Android dovolí jen někdy (po zapnutí, z widgetu, bez omezení baterie); jinak to zkusí další probuzení
            runCatching { ContextCompat.startForegroundService(App.ctx, Intent(App.ctx, Guard::class.java)) }.onFailure { App.warn("službu teď nejde spustit: ${it.message}") }
        }
        fun stop() { App.ctx.stopService(Intent(App.ctx, Guard::class.java)) }
        fun show() { if (running && Notes.allowed) runCatching { App.ctx.getSystemService(android.app.NotificationManager::class.java).notify(ID, note()) } }
        private fun note(): Notification {
            val s = Data.snap; val d = Data.digi; val g = Opt.goals
            val t = listOfNotNull(s.hr?.let { "tep ${it.v.toInt()}" }, if (d.allowed && d.day.isNotEmpty()) "displej ${Core.hm(d.min)}" else null, if (Focus.until > System.currentTimeMillis()) "soustředění do ${Core.clock(Focus.until)}" else null).joinToString(" · ")
            return NotificationCompat.Builder(App.ctx, "beh").setSmallIcon(R.drawable.ic_oznameni).setContentTitle("${Core.n(s.steps)} z ${Core.n(g.steps)} kroků").setContentText(t.ifEmpty { "HealthForge běží na pozadí" })
                .setProgress(g.steps, minOf(s.steps, g.steps), false).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false).setColor(Draw.WEIGHT).setCategory(NotificationCompat.CATEGORY_SERVICE).setContentIntent(Widgets.open("home")).build()
        }
    }
}

/** Soustředění: po zvolenou dobu zakryje rušivé aplikace. */
object Focus {
    val until: Long get() = Opt.long("fokusDo", 0)
    var apps: Set<String>
        get() = Opt.str("fokusApky").split(',').filter { it.isNotEmpty() }.toSet()
        set(v) = Opt.put("fokusApky", v.joinToString(","))
    val minutes get() = Opt.int("fokusMin", 25)
    fun start(min: Int = minutes) { Opt.put("fokusDo", System.currentTimeMillis() + min * 60_000L); changed() }
    fun stop() { Opt.put("fokusDo", 0L); changed() }
    fun toggle() = if (until > System.currentTimeMillis()) stop() else start()
    private fun changed() { Guard.start(); Guard.show(); App.scope.launch { Widgets.draw() } }
}

/** Denní limity aplikací v minutách. */
object Limits {
    fun all(): Map<String, Int> = Opt.keys("limit:").associate { it.substringAfter(':') to Opt.int(it, 0) }.filterValues { it > 0 }
    fun set(pkg: String, min: Int) { Opt.put("limit:$pkg", if (min > 0) min else null); Guard.start() }
    private fun extra(pkg: String, now: Long) = Opt.str("navic:$pkg").split('|').let { if (it.size == 2 && it[0] == Core.day(now)) it[1].toIntOrNull() ?: 0 else 0 }
    fun more(pkg: String, now: Long) = Opt.put("navic:$pkg", Core.day(now) + "|" + (extra(pkg, now) + 5))
    /** Proč aplikaci teď zakrýt; null = nezakrývat. */
    fun why(pkg: String, now: Long): String? {
        if (Focus.until > now && pkg in Focus.apps) return "Soustředění běží do ${Core.clock(Focus.until)}."
        val l = all()[pkg] ?: return null
        val used = Data.digi.apps.firstOrNull { it.pkg == pkg }?.min ?: 0
        return if (used >= l + extra(pkg, now)) "Dnešní limit ${Core.hm(l)} je vyčerpaný." else null
    }
}

/** Zakrytí aplikace přes celou obrazovku. Bez povolení „Zobrazení přes ostatní aplikace“ přijde místo něj oznámení. */
object Block {
    private var view: LinearLayout? = null
    private var told = ""
    val allowed get() = Settings.canDrawOverlays(App.ctx)

    fun show(c: Context, pkg: String, why: String) {
        val name = Digital.name(pkg)
        if (!allowed) { val k = pkg + why; if (told != k) { told = k; Notes.show("rovnovaha", 27, name, "$why Aby ji HealthForge uměl zakrýt, povolte zobrazení přes ostatní aplikace.", "well") }; return }
        App.ui {
            if (view != null) return@ui
            val p = Widgets.palette(); val d = c.resources.displayMetrics.density
            fun dp(x: Int) = (x * d).toInt()
            fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(c).apply { text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER; if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(12)) }
            fun button(s: String, main: Boolean, f: () -> Unit) = Button(c).apply { text = s; isAllCaps = false; textSize = 16f; setTextColor(if (main) -1 else p.text.toArgb()); setOnClickListener { f() }
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, if (main) intArrayOf(p.accent.toArgb(), p.accent2.toArgb()) else intArrayOf(p.surface2.toArgb(), p.surface2.toArgb())).apply { cornerRadius = 26 * d }
                layoutParams = LinearLayout.LayoutParams(dp(260), dp(52)).apply { topMargin = dp(12) } }
            val v = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(p.bg.toArgb()); setPadding(dp(28), dp(28), dp(28), dp(28))
                addView(text(name, 26f, p.text.toArgb(), true)); addView(text(why, 17f, p.muted.toArgb()))
                addView(button("Zavřít aplikaci", true) { runCatching { c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; hide() })
                if (Focus.until > System.currentTimeMillis() && pkg in Focus.apps) addView(button("Ukončit soustředění", false) { Focus.stop(); hide() })
                else addView(button("Ještě 5 minut", false) { Limits.more(pkg, System.currentTimeMillis()); hide() })
            }
            runCatching { c.getSystemService(WindowManager::class.java).addView(v, WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE)); view = v }.onFailure { App.warn("zakrytí", it) }
        }
    }
    fun hide() { told = ""; if (view != null) App.ui { view?.let { v -> runCatching { App.ctx.getSystemService(WindowManager::class.java).removeViewImmediate(v) }.onFailure { App.warn("odkrytí", it) } }; view = null } }
}
