package cz.marek.healthforge

import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CoreTest {
    private val d0 get() = Core.start(LocalDate.parse("2026-12-30"))
    private fun t(h: Int, m: Int = 0) = d0 + h * Core.HOUR + m * 60_000L
    @Before fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Prague"))

    @Test fun texty() {
        assertEquals("8\u00A0432", Core.n(8432)); assertEquals("999", Core.n(999)); assertEquals("1\u00A0234\u00A0567", Core.n(1234567)); assertEquals("−12", Core.n(-12))
        assertEquals("1 h 5 min", Core.hm(65)); assertEquals("45 min", Core.hm(45)); assertEquals("2 h", Core.hm(120)); assertEquals("1:05", Core.hhmm(65))
        assertEquals("5:00", Core.pace(1000.0, 300_000)); assertEquals("5,24", Core.km(5240.0)); assertEquals("82,4", Core.d1(82.4)); assertEquals("2", Core.d1(2.0)); assertEquals("−", Core.n(-1).take(1))
    }
    @Test fun cidlo() { assertEquals(0, Core.stepDelta(-1, 5000)); assertEquals(120, Core.stepDelta(5000, 5120)); assertEquals("po restartu", 40, Core.stepDelta(5120, 40)) }
    @Test fun svizneMinuty() {
        // 10 minut po 100 krocích, k tomu cvičení, které se s nimi z poloviny kryje; pomalé kroky se nepočítají
        assertEquals(15, Core.activeMinutes(listOf(Triple(t(8), t(8, 10), 1000L), Triple(t(12), t(13), 600L)), listOf(t(8, 5) to t(8, 15)), d0))
        assertEquals(0, Core.activeMinutes(emptyList(), emptyList(), d0))
    }
    @Test fun serie() {
        val l = listOf(D("2026-12-27", 9000.0), D("2026-12-28", 8000.0), D("2026-12-29", 8100.0), D("2026-12-30", 100.0)); val ok = { v: Double -> v >= 8000 }
        assertEquals("nesplněný dnešek sérii neruší", 3, Core.streak(l, "2026-12-30", ok)); assertEquals(4, Core.streak(l.dropLast(1) + D("2026-12-30", 8000.0), "2026-12-30", ok)); assertEquals(0, Core.streak(l, "2027-01-05", ok))
    }
    @Test fun pouzivani() {
        val e = listOf(Ev(t(-1, 50), 1, "a", "A"), Ev(t(0, 10), 16), Ev(t(8), 15), Ev(t(8), 18), Ev(t(8), 1, "home", "H"), Ev(t(8, 1), 2, "home", "H"), Ev(t(8, 1), 1, "a", "A"),
            // přechod mezi obrazovkami stejné aplikace a pozdní STOPPED té první
            Ev(t(8, 5), 2, "a", "A"), Ev(t(8, 5), 1, "a", "B"), Ev(t(8, 5) + 500, 23, "a", "A"), Ev(t(8, 31), 1, "b", "X"), Ev(t(9, 11), 16), Ev(t(10), 15), Ev(t(10), 18), Ev(t(10), 1, "a", "A"))
        val u = Core.usage(e, d0, t(10, 5), setOf("home"))
        assertEquals("přes půlnoc jen dnešní část, a běží dál až do teď", 10 + 30 + 5, (u.min["a"]!! / 60_000).toInt()); assertEquals(40, (u.min["b"]!! / 60_000).toInt()); assertNull(u.min["home"])
        assertEquals(2, u.unlocks); assertEquals(t(8), u.first); assertEquals(2, u.opens["a"]); assertEquals(listOf(10L, 59L, 11L, 5L), listOf(0, 8, 9, 10).map { u.hours[it] / 60_000 }); assertEquals(u.min.values.sum(), u.hours.sum())
    }
    @Test fun odhadNoci() {
        val n = Core.guessNight(listOf(t(-3) to true, t(-1) to false, t(3) to true, t(3) + 20_000 to false, t(6, 30) to true, t(7) to false, t(8) to true), d0 - 5 * Core.HOUR, t(12))!!
        assertEquals(t(-1), n.from); assertEquals(t(6, 30), n.to); assertTrue(n.est); assertEquals("2026-12-30", n.day)
        assertNull(Core.guessNight(listOf(t(1) to false, t(2) to true), d0, t(12))); assertNull(Core.guessNight(emptyList(), d0, t(12)))
    }
    @Test fun spanek() {
        val n = Night(t(-1), t(7), listOf(Seg(2, t(-1), t(3)), Seg(3, t(3), t(5)), Seg(1, t(5), t(6, 30)), Seg(0, t(6, 30), t(7))))
        assertEquals(450, n.min); assertEquals(30, n.awake); assertEquals(120, n.part(3)); assertTrue(Core.sleepScore(n, 450) in 85..95); assertEquals(100, Core.sleepScore(Night(t(-1), t(7)), 480))
    }
    @Test fun vecerka() {
        assertTrue(Core.within(23 * 60, 1350, 390)); assertTrue(Core.within(60, 1350, 390)); assertFalse(Core.within(720, 1350, 390)); assertFalse(Core.within(5, 60, 60)); assertTrue(Core.within(100, 60, 120))
        assertEquals(t(22, 30), Core.next(t(12), 1350)); assertEquals(t(24 + 6, 30), Core.next(t(12), 390))
    }
    @Test fun ulozeni() {
        val s = sample(t(15)); val x = Codec.snap(org.json.JSONObject(Codec.snap(s).toString()))
        assertEquals(s.copy(workouts = s.workouts.map { it.copy(path = emptyList()) }), x); val d = sampleDigi(t(15)); assertEquals(d, Codec.digi(org.json.JSONObject(Codec.digi(d).toString())))
        val n = Codec.today(s, "2026-12-31"); assertEquals(0, n.steps); assertEquals(0, n.water); assertEquals(s.days, n.days); assertEquals(s.weights, n.weights); assertSame(s, Codec.today(s, s.day))
        assertEquals(Snap().copy(day = ""), Codec.snap(org.json.JSONObject("{}")))
    }
    @Test fun vzdalenost() { assertEquals(1112.0, Core.dist(49.0, 16.0, 49.01, 16.0), 2.0); assertEquals(0.0, Core.dist(49.0, 16.0, 49.0, 16.0), .001) }
    @Test fun trida() { assertEquals(Draw.KINDS.map { it.id }.toSet(), CLASSES.keys); assertTrue(Draw.KINDS.size >= 20); Draw.KINDS.forEach { k -> assertTrue(k.tab, k.tab in Nav.DETAILS || Nav.TABS.any { it.first == k.tab }) } }
}

// ============================================================ smyšlené údaje pro testy a náhledy
fun sample(now: Long): Snap {
    val a = Core.startOf(now); val today = Core.date(now); fun day(i: Int) = today.minusDays(i.toLong()).toString()
    val st = listOf(8420, 10350, 6120, 9240, 12110, 7530, 8890, 9410, 5200, 11020)
    val days = (29 downTo 1).map { D(day(it), st[it % 10].toDouble()) } + D(day(0), 6842.0)
    val hours = listOf(0, 0, 0, 0, 0, 40, 420, 880, 310, 260, 540, 390, 1450, 610, 1240, 702) + List(8) { 0 }
    fun night(i: Int, len: Int): Night { val from = Core.start(today.minusDays(i.toLong())) - 75 * 60_000L + i * 7 * 60_000; val p = listOf(2 to 25, 3 to 48, 2 to 40, 1 to 18, 2 to 35, 3 to 40, 2 to 45, 0 to 7, 1 to 32, 2 to 50, 3 to 15, 2 to 30, 1 to 38, 0 to 4); var t = from; val f = len / 427.0
        return p.map { (k, m) -> Seg(k, t, (t + m * f * 60_000).toLong()).also { t = it.to } }.let { Night(from, t, it) } }
    val nights = listOf(6 to 402, 5 to 455, 4 to 378, 3 to 470, 2 to 431, 1 to 492, 0 to 446).map { night(it.first, it.second) }
    val hr = (0 until ((now - a) / 600_000).toInt()).map { i -> val h = i / 6.0; P(a + i * 600_000L, Math.round(58 + (if (h > 6) 16 else 0) + 9 * kotlin.math.sin(i / 3.1) + (if (h in 12.0..13.0) 42 else 0) + 5 * kotlin.math.cos(i * 1.7)).toDouble()) }
    val path = (0..120).map { i -> val t = i / 120.0 * 2 * Math.PI; 49.352 + .008 * kotlin.math.sin(t) + .0015 * kotlin.math.sin(5 * t) to 16.413 + .014 * kotlin.math.cos(t) + .002 * kotlin.math.cos(3 * t) }
    return Snap(now, day(0), 6842, hours, 4980.0, false, 312, false, 7, 24, days, P(now - 6 * 60_000, 72.0), hr, 49, 126, 57, (20 downTo 0).map { D(day(it), 56.0 + it % 5) }, P(now - 3 * Core.HOUR, 97.0), (14 downTo 0).map { P(now - it * 11 * Core.HOUR, 96.0 + it % 4) }, P(now - 8 * Core.HOUR, 42.0),
        (14 downTo 0).map { P(now - it * Core.DAY, 38.0 + it * 7 % 11) }, nights, (12 downTo 0).map { P(now - it * 7 * Core.DAY, 82.4 + it * .22 + (it % 3) * .15) }, 1.81, Rec("b", "tlak", now - 26 * Core.HOUR, 124.0, 79.0, 0.0 == 0.0), null, P(now - 9 * Core.HOUR, 14.6), P(now - 4 * Core.DAY, 41.0), 1250, (6 downTo 0).map { D(day(it), if (it == 0) 1250.0 else 1500.0 + it * 170 % 900) },
        listOf(Wo("1", "walk", a + 12 * Core.HOUR, a + 12 * Core.HOUR + 46 * 60_000, 4120.0, 236, 64, path), Wo("2", "bike", a - 30 * Core.HOUR, a - 29 * Core.HOUR + 12 * 60_000, 24300.0, 640, 210), Wo("3", "run", a - 80 * Core.HOUR, a - 80 * Core.HOUR + 34 * 60_000, 5640.0, 455, 38)))
}
fun sampleDigi(now: Long): Digi { val today = Core.date(now); val a = Core.startOf(now)
    return Digi(now, today.toString(), 134, listOf(0, 0, 0, 0, 0, 0, 9, 14, 3, 6, 11, 8, 24, 17, 28, 14) + List(8) { 0 }, listOf(App1("yt", "Přehrávač videa", 48, 9), App1("chat", "Zprávy a hovory", 31, 26), App1("nf", "NewsForge", 22, 11), App1("br", "Prohlížeč", 15, 14), App1("ma", "Mapy", 9, 3), App1("ph", "Fotky", 6, 4), App1("em", "E-mail v práci", 3, 5)), 41, a + 6 * Core.HOUR + 12 * 60_000,
        listOf(6 to 201, 5 to 164, 4 to 245, 3 to 152, 2 to 178, 1 to 193, 0 to 134).map { D(today.minusDays(it.first.toLong()).toString(), it.second.toDouble()) }, listOf(3 to 66, 2 to 58, 1 to 52, 0 to 41).map { D(today.minusDays(it.first.toLong()).toString(), it.second.toDouble()) }) }
