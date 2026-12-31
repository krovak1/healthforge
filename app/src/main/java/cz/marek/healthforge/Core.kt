package cz.marek.healthforge

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** Hodnota v čase. */
data class P(val t: Long, val v: Double)
/** Hodnota za den, den jako 2026-12-31. */
data class D(val d: String, val v: Double)
/** Úsek spánku; druh: 0 bdění, 1 REM, 2 lehký, 3 hluboký. */
data class Seg(val kind: Int, val from: Long, val to: Long)
/** Noc. est = jen odhad podle toho, kdy se nepoužíval telefon. */
data class Night(val from: Long, val to: Long, val segs: List<Seg> = emptyList(), val est: Boolean = false) {
    val awake get() = segs.filter { it.kind == 0 }.sumOf { it.to - it.from }.toInt() / 60_000
    /** Minuty spánku bez bdění. */
    val min get() = ((to - from) / 60_000).toInt() - awake
    fun part(k: Int) = (segs.filter { it.kind == k }.sumOf { it.to - it.from } / 60_000).toInt()
    /** Den, do kterého se člověk probudil. */
    val day get() = Core.day(to)
}
/** Cvičení; type viz Core.SPORTS. */
data class Wo(val id: String, val type: String, val from: Long, val to: Long, val m: Double = 0.0, val kcal: Int = 0, val up: Int = 0, val path: List<Pair<Double, Double>> = emptyList(), val moving: Long = to - from, val own: Boolean = false)
/** Ruční zápis v telefonu: voda (ml), vaha (kg), tlak (v/v2), tep. synced = už je i v Health Connect. */
data class Rec(val id: String, val kind: String, val t: Long, val v: Double, val v2: Double = 0.0, val synced: Boolean = false)

/** Zdravotní údaje tak, jak je ukazují obrazovky a widgety. */
data class Snap(
    val at: Long = 0, val day: String = "",
    val steps: Int = 0, val hours: List<Int> = List(24) { 0 }, val m: Double = 0.0, val mEst: Boolean = true, val kcal: Int = 0, val kcalEst: Boolean = true, val floors: Int = 0, val active: Int = 0,
    val days: List<D> = emptyList(),
    val hr: P? = null, val hrDay: List<P> = emptyList(), val hrMin: Int = 0, val hrMax: Int = 0, val rest: Int = 0, val rests: List<D> = emptyList(),
    val ox: P? = null, val oxs: List<P> = emptyList(), val hrv: P? = null, val hrvs: List<P> = emptyList(),
    val nights: List<Night> = emptyList(), val weights: List<P> = emptyList(), val height: Double = 0.0,
    val bp: Rec? = null, val temp: P? = null, val breath: P? = null, val vo2: P? = null,
    val water: Int = 0, val waters: List<D> = emptyList(), val workouts: List<Wo> = emptyList(),
) {
    val stand get() = hours.count { it >= Core.STAND }
    val weight get() = weights.lastOrNull()
    /** Poslední noc, nejvýš den stará. */
    fun night(now: Long) = nights.lastOrNull()?.takeIf { it.day == Core.day(now) }
    val bmi get() = weight?.let { if (height > 1) it.v / height / height else null }
}

data class App1(val pkg: String, val name: String, val min: Int, val opens: Int)
/** Používání telefonu za dnešek. */
data class Digi(val at: Long = 0, val day: String = "", val min: Int = 0, val hours: List<Int> = List(24) { 0 }, val apps: List<App1> = emptyList(), val unlocks: Int = 0, val first: Long = 0,
                val days: List<D> = emptyList(), val unlockDays: List<D> = emptyList(), val allowed: Boolean = true)

/** Denní cíle. */
data class Goals(val steps: Int = 8000, val active: Int = 30, val stand: Int = 10, val sleep: Int = 450, val water: Int = 2000, val screen: Int = 180, val unlocks: Int = 60)

/** Událost ze systémové statistiky používání; čísla jako UsageEvents.Event. */
class Ev(val t: Long, val type: Int, val pkg: String = "", val cls: String = "")
class Use(val min: Map<String, Long>, val opens: Map<String, Int>, val hours: LongArray, val unlocks: Int, val first: Long)

object Core {
    const val HOUR = 3_600_000L
    const val DAY = 86_400_000L
    /** Od kolika kroků se hodina počítá jako aktivní. */
    const val STAND = 250
    val zone: ZoneId get() = ZoneId.systemDefault()
    fun date(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    fun day(t: Long) = date(t).toString()
    fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun startOf(t: Long) = start(date(t))
    fun hour(t: Long) = Instant.ofEpochMilli(t).atZone(zone).hour
    fun clock(t: Long): String = Instant.ofEpochMilli(t).atZone(zone).let { "%d:%02d".format(it.hour, it.minute) }

    // ------------------------------------------------ text
    /** 8432 → 8 432 (s pevnou mezerou). */
    fun n(x: Int): String { val s = kotlin.math.abs(x).toString(); return (if (x < 0) "−" else "") + s.reversed().chunked(3).joinToString("\u00A0").reversed() }
    fun d1(x: Double): String = ((x * 10).roundToInt() / 10.0).let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it".replace('.', ',') }
    fun km(m: Double): String = "%.2f".format(java.util.Locale.US, m / 1000).replace('.', ',')
    fun hm(min: Int): String = if (min < 60) "$min min" else "${min / 60} h" + if (min % 60 > 0) " ${min % 60} min" else ""
    /** 95 → 1:35 */
    fun hhmm(min: Int): String = "%d:%02d".format(min / 60, min % 60)
    fun timer(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60) }
    fun plural(n: Int, a: String, b: String, c: String) = "${n(n)} " + if (n == 1) a else if (n in 2..4) b else c
    fun ago(t: Long, now: Long): String { val m = (now - t) / 60_000; return if (m < 1) "teď" else if (m < 60) "před $m min" else if (m < 60 * 24) "před ${m / 60} h" else date(t).let { "${it.dayOfMonth}. ${it.monthValue}." } }
    val DAYS = listOf("Po", "Út", "St", "Čt", "Pá", "So", "Ne")
    private val LONG = listOf("pondělí", "úterý", "středa", "čtvrtek", "pátek", "sobota", "neděle")
    private val MON = listOf("ledna", "února", "března", "dubna", "května", "června", "července", "srpna", "září", "října", "listopadu", "prosince")
    fun dayShort(d: String) = DAYS[LocalDate.parse(d).dayOfWeek.value - 1]
    fun dayLong(t: Long) = date(t).let { "${LONG[it.dayOfWeek.value - 1]} ${it.dayOfMonth}. ${MON[it.monthValue - 1]}" }
    fun pace(m: Double, ms: Long): String { if (m < 20) return "–"; val s = (ms / m).roundToInt(); return "%d:%02d".format(s / 60, s % 60) }

    // ------------------------------------------------ kroky
    /** Přírůstek čidla, které počítá od zapnutí telefonu; po restartu začíná od nuly. */
    fun stepDelta(last: Long, now: Long): Long = if (last < 0) 0 else if (now >= last) now - last else now

    /** Minuty svižného pohybu: úseky aspoň s 90 kroky za minutu a doba cvičení, bez dvojího počítání. */
    fun activeMinutes(steps: List<Triple<Long, Long, Long>>, sports: List<Pair<Long, Long>>, dayStart: Long): Int {
        val on = BooleanArray(24 * 60 + 60)
        fun mark(a: Long, b: Long) { for (i in max(0, ((a - dayStart + 30_000) / 60_000).toInt()) until min(on.size, ((b - dayStart + 30_000) / 60_000).toInt())) on[i] = true }
        for ((a, b, n) in steps) { val m = (b - a) / 60_000.0; if (m > 0 && m <= 90 && n / m >= 90) mark(a, b) else if (m > 0 && n >= 90 && m <= 15) mark(a, a + n / 110 * 60_000) }
        for ((a, b) in sports) mark(a, b)
        return on.count { it }
    }
    /** Odhad vzdálenosti podle výšky, když ji nikdo nenaměřil. */
    fun metres(steps: Int, height: Double) = steps * .414 * (if (height > 1) height else 1.75)
    fun stepKcal(steps: Int, kg: Double) = (steps * .00053 * kg).roundToInt()

    /** Kolik dní po sobě byl cíl splněný. Dnešek se počítá, jen když už splněný je. */
    fun streak(days: List<D>, today: String, ok: (Double) -> Boolean): Int {
        val m = days.associate { it.d to it.v }
        var d = LocalDate.parse(today); var n = 0
        if (m[today]?.let(ok) == true) n++
        d = d.minusDays(1)
        while (m[d.toString()]?.let(ok) == true) { n++; d = d.minusDays(1) }
        return n
    }

    // ------------------------------------------------ spánek
    /** Orientační známka 0 až 100: délka proti cíli, podíl hlubokého a REM spánku a bdění. */
    fun sleepScore(n: Night, goal: Int): Int {
        val len = min(1.0, n.min / goal.toDouble())
        if (n.segs.isEmpty()) return (len * 100).roundToInt()
        val good = min(1.0, (n.part(1) + n.part(3)) / max(1.0, n.min * .38))
        val calm = 1 - min(1.0, n.awake / 60.0)
        return (len * 65 + good * 20 + calm * 15).roundToInt()
    }
    fun scoreText(s: Int) = if (s >= 85) "výborný" else if (s >= 70) "dobrý" else if (s >= 50) "ujde to" else "krátký"

    /** Nejdelší noční přestávka v používání telefonu jako odhad spánku. on = kdy se displej rozsvítil (true) a zhasl (false). */
    fun guessNight(on: List<Pair<Long, Boolean>>, from: Long, to: Long): Night? {
        val gaps = ArrayList<LongArray>(); var off = -1L
        for ((t, lit) in on.sortedBy { it.first }) {
            if (!lit) off = t else if (off >= 0) { gaps += longArrayOf(off, t); off = -1 }
        }
        if (off >= 0) gaps += longArrayOf(off, to)
        // krátké rozsvícení kvůli oznámení noc neruší
        val all = ArrayList<LongArray>()
        for (g in gaps) if (all.isNotEmpty() && g[0] - all.last()[1] < 120_000) all.last()[1] = g[1] else all += g
        return all.map { max(it[0], from) to min(it[1], to) }.maxByOrNull { it.second - it.first }?.takeIf { it.second - it.first in 3 * HOUR..14 * HOUR }?.let { Night(it.first, it.second, est = true) }
    }

    // ------------------------------------------------ používání telefonu
    /** Čas v popředí po aplikacích. Jen jedna aplikace naráz, při zhasnutém displeji nic. */
    fun usage(evs: List<Ev>, from: Long, to: Long, skip: Set<String>): Use {
        val min = HashMap<String, Long>(); val opens = HashMap<String, Int>(); val hours = LongArray(24)
        var cur = ""; var cls = ""; var since = 0L; var last = ""; var unlocks = 0; var first = 0L; var lit = 0
        fun close(t: Long) {
            if (cur.isEmpty()) return
            val a = max(since, from); val b = min(t, to)
            if (b > a && cur !in skip) {
                min[cur] = (min[cur] ?: 0) + b - a
                var x = a
                while (x < b) { val e = min(b, startOfHour(x) + HOUR); hours[hour(x)] += e - x; x = e }
            }
            cur = ""
        }
        for (e in evs.sortedBy { it.t }) {
            if (e.t > to) break
            when (e.type) {
                1 -> { if (cur != e.pkg) { close(e.t); if (e.t >= from && e.pkg != last && e.pkg !in skip) opens[e.pkg] = (opens[e.pkg] ?: 0) + 1; cur = e.pkg; since = e.t; last = e.pkg }; cls = e.cls }
                2, 23 -> if (cur == e.pkg && cls == e.cls) close(e.t)
                16, 26 -> { close(e.t); last = "" }
                15 -> if (e.t >= from) { lit++; if (first == 0L) first = e.t }
                18 -> if (e.t >= from) unlocks++
            }
        }
        close(to)
        return Use(min, opens, hours, if (unlocks > 0) unlocks else lit, first)
    }
    private fun startOfHour(t: Long) = Instant.ofEpochMilli(t).atZone(zone).truncatedTo(java.time.temporal.ChronoUnit.HOURS).toInstant().toEpochMilli()

    /** Je teď čas mezi from a to (minuty od půlnoci), i přes půlnoc? */
    fun within(now: Int, from: Int, to: Int) = if (from == to) false else if (from < to) now in from until to else now >= from || now < to
    /** Nejbližší okamžik, kdy na hodinách bude min. */
    fun next(now: Long, min: Int): Long { val d = date(now)
        fun at(x: LocalDate) = x.atTime(LocalTime.of(min / 60, min % 60)).atZone(zone).toInstant().toEpochMilli()
        return at(d).takeIf { it > now } ?: at(d.plusDays(1)) }
    fun minute(t: Long) = Instant.ofEpochMilli(t).atZone(zone).let { it.hour * 60 + it.minute }

    // ------------------------------------------------ cvičení
    /** Druh → název, MET, venku s GPS, číslo druhu v Health Connect. */
    class Sport(val id: String, val name: String, val met: Double, val gps: Boolean, val hc: Int)
    val SPORTS = listOf(Sport("walk", "Chůze", 3.5, true, 79), Sport("run", "Běh", 9.5, true, 56), Sport("bike", "Kolo", 7.0, true, 8), Sport("hike", "Turistika", 5.5, true, 37),
        Sport("treadmill", "Běžecký pás", 8.5, false, 57), Sport("bikein", "Rotoped", 6.5, false, 9), Sport("gym", "Posilování", 5.0, false, 70), Sport("yoga", "Jóga", 2.8, false, 83), Sport("swim", "Plavání", 7.0, false, 74), Sport("other", "Jiné cvičení", 4.5, false, 0))
    fun sport(id: String) = SPORTS.firstOrNull { it.id == id } ?: SPORTS.last()
    fun kcal(met: Double, kg: Double, ms: Long) = (met * kg * ms / HOUR).roundToInt()
    /** Vzdálenost dvou míst v metrech. */
    fun dist(a: Double, b: Double, c: Double, d: Double): Double {
        val k = Math.PI / 180; val x = (d - b) * k * kotlin.math.cos((a + c) / 2 * k); val y = (c - a) * k
        return kotlin.math.sqrt(x * x + y * y) * 6_371_000
    }

    /** Návyky dne: název, splněno, podíl. */
    class Habit(val id: String, val name: String, val part: Float) { val ok get() = part >= 1f }
    fun habits(s: Snap, d: Digi, g: Goals, now: Long): List<Habit> = listOf(
        Habit("steps", "Kroky", s.steps / g.steps.toFloat()), Habit("active", "Pohyb", s.active / g.active.toFloat()),
        Habit("water", "Voda", s.water / g.water.toFloat()), Habit("sleep", "Spánek", (s.night(now)?.min ?: 0) / g.sleep.toFloat()),
        // displej je splněný, dokud se vejde do cíle; pak podíl klesá
        Habit("screen", "Displej", if (!d.allowed || d.day.isEmpty()) 0f else if (d.min <= g.screen) 1f else (g.screen / d.min.toFloat()).coerceAtMost(.99f)))
}

/** Snímek údajů ↔ soubor, ze kterého widgety kreslí hned a bez čekání na Health Connect. */
object Codec {
    private fun ps(l: List<P>) = JSONArray().also { a -> l.forEach { a.put(it.t).put(it.v) } }
    private fun ds(l: List<D>) = JSONArray().also { a -> l.forEach { a.put(it.d).put(it.v) } }
    private fun JSONArray?.ps() = if (this == null) emptyList() else (0 until length() / 2).map { P(getLong(it * 2), getDouble(it * 2 + 1)) }
    private fun JSONArray?.ds() = if (this == null) emptyList() else (0 until length() / 2).map { D(getString(it * 2), getDouble(it * 2 + 1)) }
    private fun p1(p: P?) = ps(listOfNotNull(p))
    private fun JSONArray?.ints() = if (this == null || length() != 24) List(24) { 0 } else List(24) { getInt(it) }

    fun rec(r: Rec): JSONObject = JSONObject().put("i", r.id).put("k", r.kind).put("t", r.t).put("v", r.v).put("w", r.v2).put("s", r.synced)
    fun rec(o: JSONObject) = Rec(o.getString("i"), o.getString("k"), o.getLong("t"), o.getDouble("v"), o.optDouble("w", 0.0), o.optBoolean("s"))
    fun wo(w: Wo): JSONObject = JSONObject().put("i", w.id).put("y", w.type).put("a", w.from).put("b", w.to).put("m", w.m).put("k", w.kcal).put("u", w.up).put("g", w.moving).put("o", w.own)
        .put("p", JSONArray().also { a -> w.path.forEach { a.put(it.first).put(it.second) } })
    fun wo(o: JSONObject): Wo { val p = o.optJSONArray("p"); return Wo(o.getString("i"), o.getString("y"), o.getLong("a"), o.getLong("b"), o.optDouble("m", 0.0), o.optInt("k"), o.optInt("u"),
        if (p == null) emptyList() else (0 until p.length() / 2).map { p.getDouble(it * 2) to p.getDouble(it * 2 + 1) }, o.optLong("g"), o.optBoolean("o")) }

    fun snap(s: Snap): JSONObject = JSONObject().put("at", s.at).put("day", s.day).put("steps", s.steps).put("hours", JSONArray(s.hours)).put("m", s.m).put("mE", s.mEst).put("kcal", s.kcal).put("kE", s.kcalEst).put("floors", s.floors).put("active", s.active)
        .put("days", ds(s.days)).put("hr", p1(s.hr)).put("hrDay", ps(s.hrDay)).put("hrMin", s.hrMin).put("hrMax", s.hrMax).put("rest", s.rest).put("rests", ds(s.rests)).put("ox", p1(s.ox)).put("oxs", ps(s.oxs)).put("hrv", p1(s.hrv)).put("hrvs", ps(s.hrvs))
        .put("nights", JSONArray().also { a -> s.nights.forEach { n -> a.put(JSONObject().put("a", n.from).put("b", n.to).put("e", n.est).put("s", JSONArray().also { x -> n.segs.forEach { x.put(it.kind).put(it.from).put(it.to) } })) } })
        .put("weights", ps(s.weights)).put("height", s.height).put("bp", s.bp?.let { rec(it) }).put("temp", p1(s.temp)).put("breath", p1(s.breath)).put("vo2", p1(s.vo2)).put("water", s.water).put("waters", ds(s.waters))
        .put("wo", JSONArray().also { a -> s.workouts.forEach { a.put(wo(it.copy(path = emptyList()))) } })

    fun snap(o: JSONObject): Snap {
        fun p(k: String) = o.optJSONArray(k).ps()
        val ns = o.optJSONArray("nights") ?: JSONArray(); val ws = o.optJSONArray("wo") ?: JSONArray()
        return Snap(o.optLong("at"), o.optString("day"), o.optInt("steps"), o.optJSONArray("hours").ints(), o.optDouble("m", 0.0), o.optBoolean("mE", true), o.optInt("kcal"), o.optBoolean("kE", true), o.optInt("floors"), o.optInt("active"),
            o.optJSONArray("days").ds(), p("hr").firstOrNull(), p("hrDay"), o.optInt("hrMin"), o.optInt("hrMax"), o.optInt("rest"), o.optJSONArray("rests").ds(), p("ox").firstOrNull(), p("oxs"), p("hrv").firstOrNull(), p("hrvs"),
            (0 until ns.length()).map { ns.getJSONObject(it) }.map { n -> val x = n.getJSONArray("s"); Night(n.getLong("a"), n.getLong("b"), (0 until x.length() / 3).map { Seg(x.getInt(it * 3), x.getLong(it * 3 + 1), x.getLong(it * 3 + 2)) }, n.optBoolean("e")) },
            p("weights"), o.optDouble("height", 0.0), o.optJSONObject("bp")?.let { rec(it) }, p("temp").firstOrNull(), p("breath").firstOrNull(), p("vo2").firstOrNull(), o.optInt("water"), o.optJSONArray("waters").ds(), (0 until ws.length()).map { wo(ws.getJSONObject(it)) })
    }

    /** Po půlnoci začínají dnešní čísla od nuly, dny zůstávají. */
    fun today(s: Snap, day: String): Snap = if (s.day == day) s else s.copy(day = day, steps = 0, hours = List(24) { 0 }, m = 0.0, kcal = 0, floors = 0, active = 0, hrDay = emptyList(), hrMin = 0, hrMax = 0, water = 0)
    fun today(d: Digi, day: String): Digi = if (d.day == day) d else d.copy(day = day, min = 0, hours = List(24) { 0 }, apps = emptyList(), unlocks = 0, first = 0)

    fun digi(d: Digi): JSONObject = JSONObject().put("at", d.at).put("day", d.day).put("min", d.min).put("hours", JSONArray(d.hours)).put("un", d.unlocks).put("first", d.first).put("days", ds(d.days)).put("unD", ds(d.unlockDays)).put("ok", d.allowed)
        .put("apps", JSONArray().also { a -> d.apps.forEach { a.put(JSONObject().put("p", it.pkg).put("n", it.name).put("m", it.min).put("o", it.opens)) } })
    fun digi(o: JSONObject): Digi { val a = o.optJSONArray("apps") ?: JSONArray()
        return Digi(o.optLong("at"), o.optString("day"), o.optInt("min"), o.optJSONArray("hours").ints(), (0 until a.length()).map { a.getJSONObject(it) }.map { App1(it.getString("p"), it.getString("n"), it.getInt("m"), it.getInt("o")) }, o.optInt("un"), o.optLong("first"), o.optJSONArray("days").ds(), o.optJSONArray("unD").ds(), o.optBoolean("ok", true)) }

    fun read(f: File): JSONObject? = runCatching { JSONObject(f.readText()) }.getOrNull()
    /** Zápis přes dočasný soubor, aby pád uprostřed nezničil původní data. */
    @Synchronized fun write(f: File, s: String) { val t = File(f.path + ".tmp"); t.writeText(s); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) } }
}
