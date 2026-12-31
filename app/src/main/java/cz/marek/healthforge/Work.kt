package cz.marek.healthforge

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/*
 * Widgety obnovují tři na sobě nezávislé cesty, aby je šetření baterie neumlčelo:
 *   1. Guard  služba s trvalým oznámením: při každém rozsvícení displeje a pak každé 3 minuty (jde vypnout),
 *   2. Tick   budík, který si drží samy widgety: každých 10 minut, telefon kvůli němu nevstává a dožene ho při probuzení,
 *   3. Work   WorkManager každých 15 minut a vlastní perioda widgetů každých 30 minut.
 */
class Work(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { Data.refresh(); Tick.plan(); Guard.start(); return Result.success() }

    companion object {
        /** Smí aplikace pracovat na pozadí i při šetření baterie? */
        fun free(): Boolean = App.ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(App.ctx.packageName)
        fun plan() { runCatching { WorkManager.getInstance(App.ctx).enqueueUniquePeriodicWork("obnova", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Work>(15, TimeUnit.MINUTES).build()) }.onFailure { App.warn("plán", it) } }
    }
}

/** Budík widgetů a večerky. */
class Tick : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = App.later(this, "budík") {
        plan(); Bed.check(System.currentTimeMillis()); Guard.start()
        if (System.currentTimeMillis() - Opt.long("obnoveno", 0) > 4 * 60_000) Data.refresh()
    }
    companion object {
        private fun intent(n: Int) = PendingIntent.getBroadcast(App.ctx, n, Intent(App.ctx, Tick::class.java).setAction("budik.$n"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun plan() {
            val a = App.ctx.getSystemService(AlarmManager::class.java)
            runCatching {
                if (Widgets.any) a.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 10 * 60_000, intent(1)) else a.cancel(intent(1))
                if (Bed.on) a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Bed.next(System.currentTimeMillis()), intent(2)) else a.cancel(intent(2))
            }.onFailure { App.warn("budík", it) }
        }
    }
}

/** Po zapnutí telefonu a po aktualizaci aplikace všechno znovu rozjede. */
class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = App.later(this, "start") { Widgets.draw(); Widgets.wake(); Bed.check(System.currentTimeMillis()); Data.refresh() }
}

object Notes {
    val allowed get() = Build.VERSION.SDK_INT < 33 || App.ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun show(ch: String, id: Int, title: String, text: String, tab: String = "home") {
        if (!allowed) return
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(App.ctx).notify(id, NotificationCompat.Builder(App.ctx, ch).setSmallIcon(R.drawable.ic_oznameni).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(Widgets.open(tab)).setAutoCancel(true).setColor(Draw.WEIGHT).build())
    }
}

/** Připomínky a splněné cíle. */
object Remind {
    fun check(now: Long) {
        val s = Data.snap; val d = Data.digi; val g = Opt.goals; val h = Core.hour(now)
        Bed.check(now)
        if (Opt.bool("up:cil", true) && s.steps >= g.steps && Opt.daily("cil", now)) Notes.show("zdravi", 20, "Cíl splněn: ${Core.n(s.steps)} kroků", Core.streak(s.days, s.day) { it >= g.steps }.let { if (it > 1) "Série trvá ${Core.plural(it, "den", "dny", "dní")}." else "Dnešní kruh kroků je plný." }, "steps")
        if (Opt.bool("up:displej", true) && d.allowed && d.min > g.screen && Opt.daily("displej", now)) Notes.show("rovnovaha", 21, "Denní čas u displeje je vyčerpaný", "Dnes ${Core.hm(d.min)}, cíl je ${Core.hm(g.screen)}.", "well")
        val night = Bed.active(now) || h < 9 || h >= 21
        if (night) return
        if (Opt.bool("up:pohyb", false) && h >= 10 && s.hours[h - 1] < 50 && s.hours[h] < 50 && Core.minute(now) % 60 >= 40 && now - Opt.long("naposledPohyb", 0) > 90 * 60_000) { Opt.put("naposledPohyb", now); Notes.show("zdravi", 22, "Chce to protáhnout", "Za poslední hodinu skoro žádné kroky. Stačí se na chvíli projít.", "home") }
        // voda: porovná vypité s rovnoměrným pitím od 8 do 20 hodin
        if (Opt.bool("up:voda", false) && h in 10..20 && s.water < g.water * (Core.minute(now) - 480) / 720 - 250 && now - Opt.long("naposledVoda", 0) > 2 * Core.HOUR) { Opt.put("naposledVoda", now); Notes.show("zdravi", 23, "Napijte se", "Zatím ${Core.d1(s.water / 1000.0)} l z ${Core.d1(g.water / 1000.0)} l.", "water") }
        if (Opt.bool("up:tyden", true) && Core.date(now).dayOfWeek.value == 1 && h >= 9 && Opt.daily("tyden", now)) {
            val today = Core.day(now); val w = s.days.filter { it.d < today }.takeLast(7); val u = d.days.filter { it.d < today }.takeLast(7); if (w.size < 3) return
            Notes.show("zdravi", 24, "Minulý týden", "Průměrně ${Core.n((w.sumOf { it.v } / w.size).toInt())} kroků denně, cíl splněn ${w.count { it.v >= g.steps }}×." + if (u.isNotEmpty()) " U displeje ${Core.hm((u.sumOf { it.v } / u.size).toInt())} denně." else "", "home")
        }
    }
}

/** Večerka: ve zvolenou dobu ztlumí telefon režimem Nerušit a ráno ho vrátí. */
object Bed {
    val on get() = Opt.bool("vecerka", false)
    val from get() = Opt.int("vecerkaOd", 22 * 60 + 30)
    val to get() = Opt.int("vecerkaDo", 6 * 60 + 30)
    private val man get() = App.ctx.getSystemService(NotificationManager::class.java)
    val allowed get() = man.isNotificationPolicyAccessGranted
    fun active(now: Long) = on && Core.within(Core.minute(now), from, to)
    fun next(now: Long) = minOf(Core.next(now, from), Core.next(now, to), Core.next(now, Math.floorMod(from - 30, 1440)))
    fun check(now: Long) {
        val a = active(now); val ours = Opt.bool("vecerkaTicho", false)
        if (on && !a && Core.within(Core.minute(now), Math.floorMod(from - 30, 1440), from) && Opt.daily("vecerka", now)) Notes.show("rovnovaha", 25, "Za chvíli večerka", "V ${Core.clock(Core.next(now, from))} se telefon ztlumí.", "well")
        runCatching {
            // ztlumení, které si zapnul sám uživatel, večerka nemění
            if (a && !ours && allowed && Opt.bool("vecerkaRusit", true) && man.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) { man.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); Opt.put("vecerkaTicho", true) }
            if (!a && ours) { if (allowed) man.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL); Opt.put("vecerkaTicho", false) }
        }.onFailure { App.warn("večerka", it) }
    }
}
