package cz.marek.healthforge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** Všechny údaje na jednom místě: spojí Health Connect, čidlo telefonu, ruční zápisy a statistiku používání. */
object Data {
    var snap by mutableStateOf(Snap())
        private set
    var digi by mutableStateOf(Digi())
        private set
    var busy by mutableStateOf(false)
        private set
    private var recs by mutableStateOf<List<Rec>>(emptyList())
    private var mine by mutableStateOf<List<Wo>>(emptyList())
    /** Naposledy přečtené z Health Connect, ještě bez vlastních údajů telefonu. */
    private var raw = Snap()
    private val lock = Mutex()
    private var fullAt = 0L

    fun workouts(): List<Wo> = mine
    fun records(kind: String) = recs.filter { it.kind == kind }

    fun load() {
        val day = Core.day(System.currentTimeMillis())
        Codec.read(App.file("raw.json"))?.let { o -> runCatching { raw = Codec.today(Codec.snap(o), day) }.onFailure { App.warn("raw", it) } }
        Codec.read(App.file("digi.json"))?.let { o -> runCatching { digi = Codec.today(Codec.digi(o), day) }.onFailure { App.warn("digi", it) } }
        Codec.read(App.file("vlastni.json"))?.let { o -> runCatching {
            recs = o.getJSONArray("r").let { a -> (0 until a.length()).map { Codec.rec(a.getJSONObject(it)) } }
            mine = o.getJSONArray("w").let { a -> (0 until a.length()).map { Codec.wo(a.getJSONObject(it)) } }
        }.onFailure { App.warn("vlastní", it) } }
        snap = merge(raw, System.currentTimeMillis())
    }
    /** Po půlnoci vynuluje dnešek, i když se ještě nic nepřečetlo. */
    fun rollover(now: Long) { val d = Core.day(now); if (snap.day != d || digi.day != d) { raw = Codec.today(raw, d); snap = merge(raw, now); digi = Codec.today(digi, d) } }

    private fun saveOwn() = Codec.write(App.file("vlastni.json"), JSONObject().put("r", JSONArray().also { a -> recs.forEach { a.put(Codec.rec(it)) } }).put("w", JSONArray().also { a -> mine.forEach { a.put(Codec.wo(it)) } }).toString())

    /** K údajům z Health Connect přidá, co ví jen telefon. */
    fun merge(h: Snap, now: Long): Snap {
        val day = Core.day(now); val start = Core.startOf(now)
        val own = Steps.hours(day).toList()
        // stejné kroky počítá telefon i hodinky, proto platí ten, kdo jich má víc, nikdy součet
        val hours = if (own.sum() > h.hours.sum()) own else h.hours
        val steps = hours.sum()
        val height = if (h.height > 1) h.height else Opt.int("vyska", 0) / 100.0
        fun fresh(k: String, read: Boolean) = recs.filter { it.kind == k && (!it.synced || !read) }
        val water = fresh("voda", Health.can(androidx.health.connect.client.records.HydrationRecord::class))
        val days = (h.days + Steps.days()).groupBy { it.d }.map { (d, l) -> D(d, l.maxOf { it.v }) }.filter { it.d != day }.plus(D(day, steps.toDouble())).sortedBy { it.d }.takeLast(30)
        val weights = (h.weights + fresh("vaha", h.weights.isNotEmpty()).map { P(it.t, it.v) }).sortedBy { it.t }
        val kg = weights.lastOrNull()?.v ?: 75.0
        val today = mine.filter { it.to > start }
        // cvičení z téhle aplikace už v Health Connect je, svižné minuty z něj se tam ale nemusí dostat hned
        val own2 = Core.activeMinutes(emptyList(), (h.workouts + today).filter { it.to > start }.map { it.from to it.to }, start)
        val nights = h.nights.ifEmpty { listOfNotNull(guess?.takeIf { it.day == day }) }
        val hr = (listOfNotNull(h.hr) + fresh("tep", false).map { P(it.t, it.v) }).maxByOrNull { it.t }
        return h.copy(at = maxOf(h.at, now), day = day, steps = steps, hours = hours, height = height, days = days, weights = weights, nights = nights, hr = hr,
            m = if (h.mEst || h.m <= 0) Core.metres(steps, height) else h.m, mEst = h.mEst || h.m <= 0,
            kcal = if (h.kcalEst || h.kcal <= 0) Core.stepKcal(steps, kg) + today.filter { !Core.sport(it.type).gps }.sumOf { it.kcal } else h.kcal, kcalEst = h.kcalEst || h.kcal <= 0,
            active = maxOf(h.active, own2), bp = (listOfNotNull(h.bp) + recs.filter { it.kind == "tlak" }).maxByOrNull { it.t },
            water = h.water + water.filter { it.t >= start }.sumOf { it.v }.toInt(),
            waters = (h.waters.filter { it.d != day }.map { it.d to it.v } + water.map { Core.day(it.t) to it.v } + (day to h.water.toDouble())).groupBy { it.first }.map { (d, l) -> D(d, l.sumOf { it.second }) }.sortedBy { it.d }.takeLast(30),
            workouts = (h.workouts + mine).distinctBy { it.id }.sortedByDescending { it.from }.take(100))
    }
    private var guess: Night? = null

    /** Přečte všechno znovu a překreslí widgety. Volá ji aplikace, služba, obnova přes widgety i WorkManager. */
    suspend fun refresh(full: Boolean = false, digital: Boolean = true) = lock.withLock {
        busy = true
        try {
            val now = System.currentTimeMillis()
            rollover(now)
            val all = full || now - fullAt > 15 * 60_000 || raw.days.isEmpty()
            part("čidlo") { Steps.read() }
            if (digital) part("používání") { digi = Digital.read(digi, now); Codec.write(App.file("digi.json"), Codec.digi(digi).toString()) }
            part("odhad spánku") { if (all && raw.nights.isEmpty()) guess = Digital.night(now) }
            part("zápis") { push() }
            part("Health Connect") { raw = Health.read(raw, now, all).copy(at = now, day = Core.day(now)); if (all) fullAt = now }
            snap = merge(raw, now)
            Codec.write(App.file("raw.json"), Codec.snap(raw).toString())
            Opt.put("obnoveno", now)
        } finally { busy = false }
        Widgets.draw()
        Guard.show()
        part("připomínky") { Remind.check(System.currentTimeMillis()) }
    }
    /** Jen statistika používání, kvůli limitům. */
    fun screen(now: Long) { rollover(now); digi = Digital.read(digi, now) }

    private suspend fun part(n: String, f: suspend () -> Unit) = try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { App.warn("obnova: $n", e) }

    /** Odešle do Health Connect, co tam ještě není. */
    private suspend fun push() {
        if (!Health.ready) return
        Health.check()
        var hit = false
        for (r in recs.filter { !it.synced }) if (Health.write(r)) { recs = recs.map { if (it.id == r.id) it.copy(synced = true) else it }; hit = true }
        val sent = Opt.str("odeslano").split(',').toSet()
        val new = mine.filter { it.id !in sent && Health.write(it) }.map { it.id }
        if (new.isNotEmpty()) Opt.put("odeslano", (sent + new).toList().takeLast(500).joinToString(","))
        if (hit) saveOwn()
    }

    fun add(kind: String, v: Double, v2: Double = 0.0, t: Long = System.currentTimeMillis()): Rec {
        val r = Rec("hf-" + java.util.UUID.randomUUID(), kind, t, v, v2)
        recs = (recs + r).sortedBy { it.t }.takeLast(4000); saveOwn(); snap = merge(raw, System.currentTimeMillis())
        App.scope.launch { Widgets.draw(); refresh(full = kind != "voda", digital = false) }
        return r
    }
    /** Vrátí poslední dnešní zápis. */
    fun undo(kind: String) {
        val r = recs.lastOrNull { it.kind == kind && it.t >= Core.startOf(System.currentTimeMillis()) } ?: return
        recs = recs - r; saveOwn()
        if (r.synced && kind == "voda") raw = raw.copy(water = maxOf(0, raw.water - r.v.toInt()))
        snap = merge(raw, System.currentTimeMillis())
        App.scope.launch { if (r.synced) Health.delete(r); Widgets.draw(); refresh(full = true, digital = false) }
    }
    fun addWorkout(w: Wo) { mine = (mine + w).takeLast(500); saveOwn(); snap = merge(raw, System.currentTimeMillis()); App.scope.launch { refresh(true) } }
    fun removeWorkout(w: Wo) { mine = mine.filter { it.id != w.id }; saveOwn(); snap = merge(raw, System.currentTimeMillis()); App.scope.launch { Health.delete(w); refresh(true) } }

    /** Denní přehled pro export do tabulky. */
    fun csv(): String {
        val s = snap; val d = digi
        val days = (s.days.map { it.d } + d.days.map { it.d } + s.waters.map { it.d } + s.nights.map { it.day }).distinct().sorted()
        fun List<D>.of(x: String) = firstOrNull { it.d == x }?.v?.toInt()?.toString().orEmpty()
        return "\uFEFFDen;Kroky;Voda ml;Spánek min;Klidový tep;Displej min;Odemčení\n" + days.joinToString("\n") { x -> listOf(x, s.days.of(x), s.waters.of(x), s.nights.firstOrNull { it.day == x }?.min?.toString().orEmpty(), s.rests.of(x), d.days.of(x), d.unlockDays.of(x)).joinToString(";") } + "\n"
    }

    /** Jen pro testy a náhledy. */
    fun fake(s: Snap, d: Digi) { snap = s; digi = d }
}
