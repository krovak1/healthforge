package cz.marek.healthforge

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import java.time.LocalDate

/** Používání telefonu ze systémové statistiky. Nic z toho telefon neopustí. */
object Digital {
    private val man get() = App.ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val allowed: Boolean get() = runCatching {
        val o = App.ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION") val m = o.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), App.ctx.packageName)
        m == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private val homes: Set<String> by lazy { App.ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet() - "com.android.settings" + "com.android.systemui" }
    fun isHome(pkg: String) = pkg in homes
    private val names = HashMap<String, String>()
    fun name(pkg: String): String = synchronized(names) { names.getOrPut(pkg) { runCatching { App.ctx.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() } }.getOrDefault(pkg.substringAfterLast('.')) } }

    /** Aplikace, které jde spustit: balíček a jméno. */
    fun installed(): List<Pair<String, String>> = App.ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName }.distinct().filter { it != App.ctx.packageName }.map { it to name(it) }.sortedBy { it.second.lowercase() }

    private fun events(from: Long, to: Long): List<Ev> {
        val q = runCatching { man.queryEvents(from, to) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Ev>(); val e = UsageEvents.Event()
        while (q.hasNextEvent()) { q.getNextEvent(e); if (e.eventType in KEEP) out += Ev(e.timeStamp, e.eventType, e.packageName.orEmpty(), e.className.orEmpty()) }
        return out
    }
    private val KEEP = setOf(1, 2, 15, 16, 18, 23, 26)

    fun read(old: Digi, now: Long): Digi {
        if (!allowed) return Digi(now, Core.day(now), allowed = false)
        val from = Core.startOf(now)
        val u = Core.usage(events(from - 3 * Core.HOUR, now), from, now, homes)
        val apps = u.min.entries.filter { it.value >= 30_000 }.sortedByDescending { it.value }.map { App1(it.key, name(it.key), Math.round(it.value / 60_000f), u.opens[it.key] ?: 0) }
        val total = (u.min.values.sum() / 60_000).toInt()
        // systém drží události jen pár dní, proto se každý uzavřený den uloží natrvalo
        val days = old.days.associate { it.d to it.v }.toSortedMap(); val uns = old.unlockDays.associate { it.d to it.v }.toSortedMap()
        val today = LocalDate.parse(Core.day(now))
        for (i in 1..7) {
            val d = today.minusDays(i.toLong()); val k = d.toString()
            if (Opt.bool("hotovo:$k", false)) continue
            val a = Core.start(d); val b = Core.start(d.plusDays(1))
            val x = Core.usage(events(a - 3 * Core.HOUR, b), a, b, homes)
            if (x.min.isNotEmpty()) { days[k] = (x.min.values.sum() / 60_000).toDouble(); uns[k] = x.unlocks.toDouble() }
            Opt.put("hotovo:$k", true)
        }
        Opt.keys("hotovo:").sorted().dropLast(10).forEach { Opt.put(it, null) }
        days[today.toString()] = total.toDouble(); uns[today.toString()] = u.unlocks.toDouble()
        return Digi(now, today.toString(), total, u.hours.map { (it / 60_000).toInt() }, apps, u.unlocks, u.first, days.map { D(it.key, it.value) }.takeLast(60), uns.map { D(it.key, it.value) }.takeLast(60), true)
    }

    /** Odhad poslední noci podle zhasnutého displeje, od 19 hodin včera do teď (nejvýš do 14 hodin). */
    fun night(now: Long): Night? {
        if (!allowed) return null
        val d = Core.startOf(now); val from = d - 5 * Core.HOUR; val to = minOf(now, d + 14 * Core.HOUR)
        return Core.guessNight(events(from, to).filter { it.type == 15 || it.type == 16 }.map { it.t to (it.type == 15) }, from, to)?.takeIf { it.to >= d + 3 * Core.HOUR }
    }

    private var fg = ""; private var fgAt = 0L
    /** Aplikace, která je právě vidět. */
    fun foreground(now: Long): String {
        val from = if (fgAt == 0L || now - fgAt > Core.HOUR) now - Core.HOUR else fgAt - 2_000
        for (e in events(from, now)) when (e.type) { 1 -> fg = e.pkg; 16 -> fg = "" }
        fgAt = now
        return fg
    }
}
