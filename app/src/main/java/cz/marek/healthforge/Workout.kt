package cz.marek.healthforge

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Právě běžící cvičení. */
data class Live(val type: String, val from: Long, val moved: Long = 0, val since: Long = from, val paused: Boolean = false, val m: Double = 0.0, val up: Double = 0.0, val steps: Int = 0, val path: List<Pair<Double, Double>> = emptyList(), val speed: Double = 0.0, val fix: Boolean = false) {
    fun moving(now: Long) = moved + if (paused) 0 else now - since
}

object Workout {
    var live by mutableStateOf<Live?>(null)
    val gps get() = App.ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private var last: Location? = null
    private var alt = Double.NaN
    private var said = 0

    fun start(type: String) { if (live != null) return; last = null; alt = Double.NaN; said = 0; live = Live(type, System.currentTimeMillis()); save(); runCatching { ContextCompat.startForegroundService(App.ctx, Intent(App.ctx, WorkoutService::class.java)) }.onFailure { App.warn("cvičení", it) } }
    fun pause() { val l = live ?: return; val now = System.currentTimeMillis(); last = null; live = if (l.paused) l.copy(paused = false, since = now) else l.copy(paused = true, moved = l.moving(now), speed = 0.0); save() }
    fun finish(): Wo? {
        val l = live ?: return null; val now = System.currentTimeMillis(); val ms = l.moving(now); val s = Core.sport(l.type)
        live = null; App.file("cviceni.json").delete(); App.ctx.stopService(Intent(App.ctx, WorkoutService::class.java))
        if (ms < 30_000) { Msg.show("Cvičení kratší než půl minuty se neukládá."); return null }
        val step = maxOf(1, l.path.size / 1500)
        val w = Wo("hf-" + java.util.UUID.randomUUID(), l.type, l.from, now, l.m, Core.kcal(met(s, l.m, ms), Opt.kg, ms), l.up.toInt(), l.path.filterIndexed { i, _ -> i % step == 0 || i == l.path.size - 1 }, ms, true)
        Data.addWorkout(w); return w
    }
    /** Zátěž podle skutečné rychlosti: pro běh zhruba tolik MET, kolik km za hodinu. */
    fun met(s: Core.Sport, m: Double, ms: Long): Double { val v = if (ms > 60_000 && m > 100) m / 1000 / (ms / 3_600_000.0) else return s.met
        return when (s.id) { "run" -> v.coerceIn(6.0, 16.0); "walk", "hike" -> (s.met * v / 5).coerceIn(2.5, 8.0); "bike" -> (v * .38).coerceIn(4.0, 14.0); else -> s.met } }
    fun steps(n: Int) { live?.let { if (!it.paused) live = it.copy(steps = it.steps + n) } }

    fun at(x: Location) {
        val l = live ?: return
        if (l.paused || x.hasAccuracy() && x.accuracy > 30) return
        val p = last; val here = x.latitude to x.longitude
        if (p == null) { last = x; live = l.copy(path = l.path + here, fix = true); return }
        val d = Core.dist(p.latitude, p.longitude, x.latitude, x.longitude); val sec = (x.elapsedRealtimeNanos - p.elapsedRealtimeNanos) / 1e9
        // stání na místě a skoky GPS se nepočítají
        if (sec <= 0 || d < maxOf(3f, x.accuracy * .35f) || d / sec > 25) { if (d / maxOf(sec, .1) > 25 && sec > 20) last = x; return }
        last = x
        var up = l.up
        if (x.hasAltitude()) { alt = if (alt.isNaN()) x.altitude else if (x.altitude - alt > 4) { up += x.altitude - alt; x.altitude } else if (alt - x.altitude > 4) x.altitude else alt }
        live = l.copy(m = l.m + d, up = up, path = l.path + here, speed = if (x.hasSpeed()) x.speed.toDouble() else d / sec, fix = true)
    }
    /** Co říct po dalším kilometru. */
    fun word(now: Long): String? { val l = live ?: return null; val k = (l.m / 1000).toInt(); if (k <= said) return null; said = k
        return "${Core.plural(k, "kilometr", "kilometry", "kilometrů").replace('\u00A0', ' ')}, čas ${(l.moving(now) / 60_000).toInt().let { m -> listOfNotNull(if (m >= 60) Core.plural(m / 60, "hodina", "hodiny", "hodin") else null, Core.plural(m % 60, "minuta", "minuty", "minut")).joinToString(" ") }}" }

    fun save() { val l = live ?: return; Codec.write(App.file("cviceni.json"), Codec.wo(Wo("x", l.type, l.from, l.since, l.m, l.steps, l.up.toInt(), l.path, l.moving(System.currentTimeMillis()))).toString()) }
    /** Po pádu nebo ukončení systémem naváže tam, kde cvičení skončilo, a počká na pokračování. */
    fun restore() { if (live != null) return; val w = Codec.read(App.file("cviceni.json"))?.let { runCatching { Codec.wo(it) }.getOrNull() } ?: return; said = (w.m / 1000).toInt(); live = Live(w.type, w.from, w.moving, System.currentTimeMillis(), true, w.m, w.up.toDouble(), w.kcal, w.path) }
}

class WorkoutService : Service(), LocationListener {
    private var job: Job? = null
    private var tts: TextToSpeech? = null
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        Workout.restore()
        val l = Workout.live
        val sport = Core.sport(l?.type ?: "other"); val gps = sport.gps && Workout.gps
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH or (if (gps) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) else if (Build.VERSION.SDK_INT >= 29 && gps) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        // po obnovení z pozadí Android polohu nepovolí, čas a kroky ale běží dál
        val ok = listOf(type, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0).any { t -> try { ServiceCompat.startForeground(this, 2, note(), t); true } catch (e: Exception) { App.warn("služba cvičení", e); false } }
        if (!ok) { stopSelf(); return START_NOT_STICKY }
        if (l == null) { stopSelf(); return START_NOT_STICKY }
        if (job != null) return START_STICKY
        Steps.start()
        val man = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (gps) try { man.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this, Looper.getMainLooper()) } catch (e: Exception) { App.warn("GPS", e) }
        if (Opt.bool("hlas", true) && sport.gps) tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) runCatching { tts?.language = Locale("cs", "CZ") } }
        job = App.scope.launch {
            var n = 0
            while (Workout.live != null) {
                Workout.word(System.currentTimeMillis())?.let { tts?.speak(it, TextToSpeech.QUEUE_ADD, null, "km") }
                if (n++ % 5 == 0) { Workout.save(); if (Notes.allowed) getSystemService(android.app.NotificationManager::class.java).notify(2, note()) }
                delay(1000)
            }
        }
        return START_STICKY
    }
    private fun note() = NotificationCompat.Builder(this, "cviceni").setSmallIcon(R.drawable.ic_oznameni).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setColor(Draw.MOVE).setContentIntent(Widgets.open("sport"))
        .setContentTitle(Core.sport(Workout.live?.type ?: "other").name + if (Workout.live?.paused == true) " (pauza)" else "").setContentText(Workout.live?.let { Core.timer(it.moving(System.currentTimeMillis())) + if (it.m > 10) " · ${Core.km(it.m)} km" else "" } ?: "").build()
    override fun onLocationChanged(x: Location) = Workout.at(x)
    override fun onProviderDisabled(p: String) { Msg.show("GPS je vypnutá, vzdálenost se neměří.") }
    override fun onProviderEnabled(p: String) {}
    @Deprecated("jen pro Android 9 a starší") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
    override fun onDestroy() { job?.cancel(); job = null; runCatching { (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(this) }; tts?.shutdown(); if (!Guard.running) Steps.stop(); super.onDestroy() }
}
