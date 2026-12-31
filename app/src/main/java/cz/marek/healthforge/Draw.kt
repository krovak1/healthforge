package cz.marek.healthforge

import kotlin.math.max
import kotlin.math.min

/** Výplň: jedna barva nebo přechod mezi dvěma body. Barvy jsou ARGB. */
class Fill(val a: Int, val b: Int = a, val x1: Float = 0f, val y1: Float = 0f, val x2: Float = 0f, val y2: Float = 0f)

/** Kreslicí plocha v dp, viz Pens.kt. */
interface Pen {
    val w: Float
    val h: Float
    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float, f: Fill)
    fun circle(x: Float, y: Float, r: Float, f: Fill)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, c: Int)
    fun poly(p: FloatArray, f: Fill?, stroke: Float = 0f, c: Int = 0)
    fun text(s: String, x: Float, base: Float, size: Float, c: Int, bold: Boolean = false, align: Int = 0, shadow: Boolean = false)
    fun measure(s: String, size: Float, bold: Boolean = false): Float
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float, width: Float, c: Int)
    /** Ikona zapsaná jako cesta v poli 24 × 24. */
    fun icon(path: String, x: Float, y: Float, s: Float, c: Int)
}

/** Vzhled widgetu: podklad a krytí v procentech. */
class Look(val bg: String = "tmavy", val opacity: Int = 100, val accent: Int = 0xFF14B8A6.toInt(), val accent2: Int = 0xFF0EA5E9.toInt(), val dark: Boolean = true) {
    val light get() = bg == "svetly" || bg == "motiv" && !dark
    val text get() = if (light) 0xFF141A22.toInt() else -1
    val dim get() = if (light) 0xFF5F6B7A.toInt() else if (bg == "tmavy" || bg == "motiv") 0xFFA9B3C1.toInt() else 0xE0FFFFFF.toInt()
    val hair get() = if (light) 0x1C000000 else 0x30FFFFFF
    val shadow get() = bg == "sklo"
}

class WData(val s: Snap, val d: Digi, val g: Goals, val now: Long, /** Do kdy běží soustředění, 0 = vypnuté. */ val focus: Long = 0, val busy: Boolean = false, val bed: String = "")

/** Druh widgetu. Rozměry w × h jsou v buňkách plochy; tab = karta, kterou otevře; act = tlačítko vpravo dole. */
class Kind(val id: String, val name: String, val desc: String, val w: Int, val h: Int, val group: String, val tab: String, val act: String = "")

object Draw {
    val KINDS = listOf(
        Kind("z_kruhy", "Kruhy dne", "Kroky, pohyb a aktivní hodiny", 2, 2, "zdravi", "home"),
        Kind("z_prehled", "Kruhy s čísly", "Kruhy dne a vedle nich hodnoty", 4, 2, "zdravi", "home"),
        Kind("z_kroky", "Kroky", "Dnešní kroky proti cíli", 2, 2, "zdravi", "steps"),
        Kind("z_graf", "Kroky po hodinách", "Kdy jste dnes chodili", 4, 2, "zdravi", "steps"),
        Kind("z_tyden", "Kroky za týden", "Sedm dní a čára cíle", 4, 2, "zdravi", "steps"),
        Kind("z_radek", "Zdraví řádek", "Kroky, tep, spánek a voda", 4, 1, "zdravi", "home"),
        Kind("z_mini", "Kroky mini", "Jen počet kroků", 2, 1, "zdravi", "steps"),
        Kind("t_tep", "Tep", "Poslední tep a klidový tep", 2, 2, "zdravi", "hr"),
        Kind("t_graf", "Tep za den", "Křivka tepu od půlnoci", 4, 2, "zdravi", "hr"),
        Kind("k_kyslik", "Kyslík v krvi", "Poslední SpO₂", 2, 2, "zdravi", "ox"),
        Kind("s_spanek", "Spánek", "Délka a známka poslední noci", 2, 2, "zdravi", "sleep"),
        Kind("s_faze", "Fáze spánku", "Průběh poslední noci", 4, 2, "zdravi", "sleep"),
        Kind("s_tyden", "Spánek za týden", "Sedm nocí a čára cíle", 4, 2, "zdravi", "sleep"),
        Kind("v_vaha", "Váha", "Poslední váha a její vývoj", 2, 2, "zdravi", "weight"),
        Kind("p_voda", "Voda", "Pitný režim, sklenici přidá tlačítko", 2, 2, "zdravi", "water", "voda"),
        Kind("c_cviceni", "Cvičení", "Poslední cvičení a týden, tlačítkem začnete", 4, 2, "zdravi", "sport", "cviceni"),
        Kind("n_navyky", "Návyky dne", "Pět návyků a série dní", 4, 2, "zdravi", "home"),
        Kind("m_zdravi", "Zdraví velké", "Kruhy a šest hodnot pohromadě", 4, 4, "zdravi", "health"),
        Kind("d_cas", "Čas u displeje", "Dnešní čas proti dennímu cíli", 2, 2, "displej", "well"),
        Kind("d_aplikace", "Nejpoužívanější aplikace", "Kde dnes utekl čas", 4, 3, "displej", "well"),
        Kind("d_hodiny", "Displej po hodinách", "Kdy jste dnes byli na telefonu", 4, 2, "displej", "well"),
        Kind("d_tyden", "Displej za týden", "Sedm dní a čára cíle", 4, 2, "displej", "well"),
        Kind("d_odemceni", "Odemčení", "Kolikrát jste vzali telefon do ruky", 2, 2, "displej", "well"),
        Kind("d_fokus", "Soustředění", "Zapne a vypne klid od rušivých aplikací", 2, 2, "displej", "well", "fokus"),
        Kind("d_radek", "Displej řádek", "Čas, odemčení a hlavní aplikace", 4, 1, "displej", "well"),
        Kind("o_vse", "Zdraví a displej", "Kroky, spánek, tep a displej", 4, 3, "displej", "home"),
    )
    val KIND = KINDS.associateBy { it.id }
    val BGS = listOf("motiv" to "Jako aplikace", "tmavy" to "Tmavý", "svetly" to "Světlý", "sklo" to "Průhledné sklo", "barva" to "Barvy motivu")
    const val R = 24f

    const val STEPS = 0xFF22C55E.toInt(); const val MOVE = 0xFFF59E0B.toInt(); const val STAND = 0xFF0EA5E9.toInt(); const val HEART = 0xFFF43F5E.toInt(); const val OX = 0xFF06B6D4.toInt()
    const val SLEEP = 0xFF8B5CF6.toInt(); const val WEIGHT = 0xFF14B8A6.toInt(); const val WATER = 0xFF38BDF8.toInt(); const val SCREEN = 0xFF6366F1.toInt(); const val UNLOCK = 0xFFEC4899.toInt()
    /** Bdění, REM, lehký, hluboký. */
    val PHASE = listOf(0xFFF59E0B.toInt(), 0xFF22D3EE.toInt(), 0xFF8B7CF6.toInt(), 0xFF5B3FD6.toInt())
    val PHASES = listOf("Bdění", "REM", "Lehký", "Hluboký")

    // tvary ikon Material Icons (Apache 2.0)
    const val I_WALK = "M13.5,5.5c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM9.8,8.9L7,23h2.1l1.8,-8 2.1,2v6h2v-7.5l-2.1,-2 0.6,-3C14.8,12 16.8,13 19,13v-2c-1.9,0 -3.5,-1 -4.3,-2.4l-1,-1.6c-0.4,-0.6 -1,-1 -1.7,-1 -0.3,0 -0.5,0.1 -0.8,0.1L6,8.3V13h2V9.6l1.8,-0.7z"
    const val I_HEART = "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z"
    const val I_DROP = "M12,2c-5.33,4.55 -8,8.48 -8,11.8 0,4.98 3.8,8.2 8,8.2s8,-3.22 8,-8.2c0,-3.32 -2.67,-7.25 -8,-11.8z"
    const val I_MOON = "M12.34,2.02C6.59,1.82 2,6.42 2,12c0,5.52 4.48,10 10,10c3.71,0 6.93,-2.02 8.66,-5.02C13.15,16.73 8.57,8.55 12.34,2.02z"
    const val I_PHONE = "M17,1.01L7,1c-1.1,0 -2,0.9 -2,2v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3c0,-1.1 -0.9,-1.99 -2,-1.99zM17,19H7V5h10v14z"
    const val I_LOCK = "M12,17c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6h1.9c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM18,20H6V10h12v10z"
    const val I_BOLT = "M11,21h-1l1,-7H7.5c-0.58,0 -0.57,-0.32 -0.38,-0.66 0.19,-0.34 0.05,-0.08 0.07,-0.12C8.48,10.94 10.42,7.54 13,3h1l-1,7h3.5c0.49,0 0.56,0.33 0.47,0.51l-0.07,0.15C12.96,17.55 11,21 11,21z"
    const val I_CLOCK = "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23 -4.5,-2.67z"
    const val I_FOCUS = "M12,8c-2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4 -1.79,-4 -4,-4zM5,15H3v4c0,1.1 0.9,2 2,2h4v-2H5v-4zM5,5h4V3H5c-1.1,0 -2,0.9 -2,2v4h2V5zM19,3h-4v2h4v4h2V5c0,-1.1 -0.9,-2 -2,-2zM19,19h-4v2h4c1.1,0 2,-0.9 2,-2v-4h-2v4z"
    const val I_SCALE = "M5,3H19C20.1,3 21,3.9 21,5V19C21,20.1 20.1,21 19,21H5C3.9,21 3,20.1 3,19V5C3,3.9 3.9,3 5,3ZM12,6C9.5,6 7.4,7.6 6.6,9.8L9.6,12H14.4L17.4,9.8C16.6,7.6 14.5,6 12,6Z"
    const val I_CHECK = "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z"
    const val I_FIRE = "M13.5,0.67s0.74,2.65 0.74,4.8c0,2.06 -1.35,3.73 -3.41,3.73 -2.07,0 -3.63,-1.67 -3.63,-3.73l0.03,-0.36C5.21,7.51 4,10.62 4,14c0,4.42 3.58,8 8,8s8,-3.58 8,-8C20,8.61 17.41,3.8 13.5,0.67z"

    fun argb(a: Int, c: Int) = (a.coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)
    private fun mix(a: Int, b: Int, t: Float): Int { fun k(s: Int) = (((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt()
        return (0xFF shl 24) or (k(16) shl 16) or (k(8) shl 8) or k(0) }
    /** Barva čitelná na daném podkladu. */
    private fun Look.ink(c: Int) = if (light) mix(c, 0xFF000000.toInt(), .18f) else if (bg == "barva" || bg == "sklo") mix(c, -1, .45f) else mix(c, -1, .12f)

    fun cut(p: Pen, s: String, w: Float, size: Float, bold: Boolean = false): String {
        if (p.measure(s, size, bold) <= w) return s
        var n = s.length
        while (n > 0 && p.measure(s.take(n).trimEnd() + "…", size, bold) > w) n--
        return s.take(n).trimEnd(' ', ',', '–', '-') + "…"
    }
    /** Největší písmo do size, se kterým se text vejde na šířku w. */
    private fun fit(p: Pen, s: String, w: Float, size: Float, bold: Boolean = true): Float { val m = p.measure(s, size, bold); return if (m <= w) size else size * w / m }

    fun back(p: Pen, l: Look, pal: IntArray) {
        val o = l.opacity * 255 / 100; val w = p.w; val h = p.h
        fun g(a: Int, b: Int) = Fill(argb(o, a), argb(o, b), 0f, 0f, w * .25f, h)
        when (l.bg) {
            "svetly" -> p.rect(0f, 0f, w, h, R, g(0xFFFFFF, 0xEEF3F8))
            "sklo" -> p.rect(0f, 0f, w, h, R, Fill(argb(o * 42 / 100, 0x0D1014)))
            "barva" -> p.rect(0f, 0f, w, h, R, Fill(argb(o, mix(l.accent, 0, .3f)), argb(o, mix(l.accent2, 0, .42f)), 0f, 0f, w, h))
            "motiv" -> p.rect(0f, 0f, w, h, R, g(pal[0], pal[1]))
            else -> p.rect(0f, 0f, w, h, R, g(0x10182A, 0x0B111D))
        }
    }

    // ============================================================ stavební díly
    private fun Pen.t(l: Look, s: String, x: Float, base: Float, size: Float, dim: Boolean = false, bold: Boolean = !dim, align: Int = 0, c: Int = if (dim) l.dim else l.text) = text(s, x, base, size, c, bold, align, l.shadow)

    fun ring(p: Pen, l: Look, x: Float, y: Float, r: Float, w: Float, part: Float, c: Int) {
        p.arc(x, y, r, 0f, 360f, w, argb(if (l.light) 40 else 60, if (l.bg == "barva") -1 else c))
        if (part > 0.004f) p.arc(x, y, r, -90f, 360f * min(1f, part), w, l.ink(c))
    }
    fun rings(p: Pen, l: Look, d: WData, x: Float, y: Float, r: Float) {
        val w = r * .17f; val q = d.s
        ring(p, l, x, y, r - w / 2, w, q.steps / d.g.steps.toFloat(), STEPS)
        ring(p, l, x, y, r - w * 1.8f, w, q.active / d.g.active.toFloat(), MOVE)
        ring(p, l, x, y, r - w * 3.1f, w, q.stand / d.g.stand.toFloat(), STAND)
    }
    /** Hlavička: ikona, název a vpravo doplněk. */
    private fun head(p: Pen, l: Look, ic: String, c: Int, name: String, right: String = "", x: Float = 14f, y: Float = 12f, w: Float = p.w - 28, gap: Float = 0f) {
        p.icon(ic, x, y, 17f, l.ink(c))
        val r = right.takeIf { p.w >= 200 }.orEmpty()
        val rw = if (r.isEmpty()) 0f else p.measure(r, 12f) + 8
        p.t(l, cut(p, name, w - 23 - rw - gap, 14f, true), x + 23, y + 13.5f, 14f)
        if (r.isNotEmpty()) p.t(l, r, x + w - gap, y + 13f, 12f, true, align = 2)
    }
    /** Místo pro tlačítko obnovy vpravo nahoře. */
    private const val REF = 26f

    fun bars(p: Pen, l: Look, v: List<Float>, x: Float, y: Float, w: Float, h: Float, c: Int, on: (Int) -> Boolean, goal: Float = 0f, label: (Int) -> String) {
        val top = max(max(v.maxOrNull() ?: 0f, goal * 1.05f), 1f); val s = w / v.size; val bw = min(s * .62f, 22f); val ph = h - 15
        v.forEachIndexed { i, q ->
            val bh = if (q <= 0) 2.5f else max(4f, q / top * ph); val cx = x + (i + .5f) * s
            p.rect(cx - bw / 2, y + ph - bh, bw, bh, min(bw / 2, 5f), Fill(if (q <= 0) l.hair else if (on(i)) l.ink(c) else argb(if (l.light) 110 else 130, l.ink(c))))
            label(i).let { if (it.isNotEmpty()) p.t(l, it, cx, y + h - 1, 11f, true, align = 1) }
        }
        if (goal > 0) { val gy = y + ph - goal / top * ph; var a = x; while (a < x + w) { p.line(a, gy, min(a + 4, x + w), gy, 1.2f, l.dim and 0x90FFFFFF.toInt()); a += 9 } }
    }

    /** Křivka s výplní; mezera delší než gap ji přeruší. */
    fun curve(p: Pen, l: Look, v: List<P>, from: Long, to: Long, x: Float, y: Float, w: Float, h: Float, c: Int, gap: Long = Long.MAX_VALUE, lo0: Double? = null, hi0: Double? = null) {
        if (v.isEmpty()) return
        var lo = lo0 ?: v.minOf { it.v }; var hi = hi0 ?: v.maxOf { it.v }
        if (hi - lo < 1e-6) { lo -= 1; hi += 1 }
        fun px(q: P) = x + ((q.t - from).toFloat() / max(1L, to - from)).coerceIn(0f, 1f) * w
        fun py(q: P) = y + h - ((q.v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) * h
        val runs = ArrayList<ArrayList<P>>()
        for (q in v) if (runs.isEmpty() || q.t - runs.last().last().t > gap) runs += arrayListOf(q) else runs.last() += q
        val k = l.ink(c)
        for (r in runs) {
            if (r.size == 1) { p.circle(px(r[0]), py(r[0]), 2.2f, Fill(k)); continue }
            val line = FloatArray(r.size * 2) { if (it % 2 == 0) px(r[it / 2]) else py(r[it / 2]) }
            p.poly(line + floatArrayOf(px(r.last()), y + h, px(r.first()), y + h), Fill(argb(95, k), argb(0, k), 0f, y, 0f, y + h))
            p.poly(line, null, 2f, k)
        }
        v.last().let { p.circle(px(it), py(it), 3.4f, Fill(k)) }
    }

    fun phases(p: Pen, l: Look, n: Night, x: Float, y: Float, w: Float, h: Float) {
        val len = max(1L, n.to - n.from).toFloat(); val rh = h / 4
        var last: Pair<Float, Float>? = null
        for (s in n.segs) {
            val a = x + (s.from - n.from) / len * w; val b = x + (s.to - n.from) / len * w; val yy = y + s.kind * rh
            last?.let { p.line(a, it.second, a, yy + rh / 2, 1f, l.hair) }
            p.rect(a, yy + 1, max(1.5f, b - a), rh - 2, min(4f, (b - a) / 2), Fill(PHASE[s.kind]))
            last = b to yy + rh / 2
        }
    }

    /** Velké číslo, jednotka a popisek pod ním. */
    private fun big(p: Pen, l: Look, v: String, unit: String, x: Float, base: Float, size: Float, w: Float) {
        val u = if (unit.isEmpty()) 0f else p.measure(unit, size * .42f) + 4
        val z = size * min(1f, w / (p.measure(v, size, true) + u))
        p.t(l, v, x, base, z)
        if (unit.isNotEmpty()) p.t(l, unit, x + p.measure(v, z, true) + 3, base, z * .42f, true)
    }
    private fun none(p: Pen, l: Look, s: String, x: Float, y: Float, w: Float) { val ws = s.split(' '); val lines = ArrayList<String>(); var c = ""
        for (q in ws) { val t = if (c.isEmpty()) q else "$c $q"; if (p.measure(t, 12.5f) <= w) c = t else { lines += c; c = q } }; lines += c
        lines.take(3).forEachIndexed { i, q -> p.t(l, q, x, y + i * 16, 12.5f, true) } }

    /** Ikona s hodnotou a popiskem, pro řádky a dlaždice. */
    private fun cell(p: Pen, l: Look, ic: String, c: Int, v: String, name: String, x: Float, y: Float, w: Float, h: Float, tile: Boolean) {
        if (tile) p.rect(x, y, w, h, 12f, Fill(if (l.light) 0x0D000000 else 0x17FFFFFF))
        val px = if (tile) 9f else 4f
        val two = h >= 44
        val z = fit(p, v, w - px * 2 - 20, if (two) 17f else 15f)
        val cy = y + h / 2
        p.icon(ic, x + px, cy - (if (two) 17 else 8), 16f, l.ink(c))
        p.t(l, v, x + px + 20, if (two) cy - 3 else cy + 5.5f, z)
        if (two) p.t(l, cut(p, name, w - px * 2, 11.5f), x + px, cy + 15, 11.5f, true)
    }

    fun week(l: List<D>, today: String): List<D> { val m = l.associateBy { it.d }; val t = java.time.LocalDate.parse(today); return (6 downTo 0).map { t.minusDays(it.toLong()).toString() }.map { m[it] ?: D(it, 0.0) } }
    fun avg(l: List<D>): Int = l.filter { it.v > 0 }.let { if (it.isEmpty()) 0 else (it.sumOf { d -> d.v } / it.size).toInt() }
    private fun hourLabel(i: Int) = if (i % 6 == 0) "$i" else ""

    // ============================================================ widgety
    fun paint(id: String, p: Pen, l: Look, d: WData) {
        val s = d.s; val u = d.d; val w = p.w; val h = p.h; val x = 14f; val iw = w - 28
        val today = Core.day(d.now); val night = s.night(d.now)
        val foot = h - 13
        val noUse = !u.allowed
        when (id) {
            "z_kruhy" -> {
                val r = min(w, h - 22) / 2 - 9
                rings(p, l, d, w / 2, 8 + r, r)
                p.icon(I_WALK, w / 2 - r * .19f, 8 + r - r * .19f, r * .38f, l.ink(STEPS))
                p.t(l, Core.n(s.steps), w / 2, h - 10, min(17f, h * .12f), align = 1)
            }
            "z_prehled" -> {
                val r = min(h - 24, w * .42f) / 2; val rx = 13 + r
                rings(p, l, d, rx, h / 2, r)
                p.icon(I_WALK, rx - r * .19f, h / 2 - r * .19f, r * .38f, l.ink(STEPS))
                val a = rx + r + 15; val rw = w - a - 12; val rh = (h - 20) / 3
                listOf(Triple(STEPS, Core.n(s.steps), "z ${Core.n(d.g.steps)} kroků"), Triple(MOVE, "${s.active} min", "z ${d.g.active} min pohybu"), Triple(STAND, "${s.stand} h", "z ${d.g.stand} aktivních hodin")).forEachIndexed { i, (c, v, n) ->
                    val y = 10 + i * rh; val z = min(20f, rh * .5f)
                    p.t(l, v, a, y + rh / 2 + 1, z, c = l.ink(c)); p.t(l, cut(p, n, rw - (if (i == 0) REF - 14 else 0f), min(12f, rh * .32f)), a, y + rh / 2 + min(12f, rh * .32f) + 3, min(12f, rh * .32f), true)
                }
            }
            "z_kroky", "d_cas" -> {
                val scr = id == "d_cas"; val c = if (scr) SCREEN else STEPS
                val r = min(w, h) / 2 - 15; val cy = h / 2 + r * .1f
                val part = if (scr) u.min / d.g.screen.toFloat() else s.steps / d.g.steps.toFloat()
                val col = if (scr && part > 1) HEART else c
                p.arc(w / 2, cy, r, 135f, 270f, 9f, argb(if (l.light) 40 else 60, if (l.bg == "barva") -1 else col)); if (part > .004f) p.arc(w / 2, cy, r, 135f, 270f * min(1f, part), 9f, l.ink(col))
                p.icon(if (scr) I_PHONE else I_WALK, w / 2 - 10, cy - r * .62f, 20f, l.ink(col))
                val v = if (!scr) Core.n(s.steps) else if (noUse) "–" else Core.hhmm(u.min)
                p.t(l, v, w / 2, cy + r * .22f, fit(p, v, r * 1.6f, r * .5f), align = 1)
                p.t(l, if (scr) "cíl ${Core.hhmm(d.g.screen)}" else "z ${Core.n(d.g.steps)}", w / 2, cy + r * .5f, 12f, true, align = 1)
                p.t(l, if (scr) "displej" else (if (s.mEst) "≈ " else "") + "${Core.d1(s.m / 1000)} km", w / 2, cy + r * .92f, 12f, true, align = 1)
            }
            "z_graf", "d_hodiny" -> {
                val scr = id == "d_hodiny"; val v = if (scr) u.hours else s.hours; val hr = Core.hour(d.now)
                head(p, l, if (scr) I_PHONE else I_WALK, if (scr) SCREEN else STEPS, if (scr) "Dnes u displeje" else "Kroky dnes", if (scr) Core.plural(u.unlocks, "odemčení", "odemčení", "odemčení") else (if (s.mEst) "≈ " else "") + "${Core.d1(s.m / 1000)} km", gap = REF)
                big(p, l, if (scr) (if (noUse) "–" else Core.hm(u.min)) else Core.n(s.steps), if (scr) "" else "kroků", x, 54f, 25f, iw)
                if (noUse && scr) none(p, l, "Povolte v aplikaci přístup k údajům o používání.", x, 78f, iw) else bars(p, l, v.map { it.toFloat() }, x, 63f, iw, h - 63 - 9, if (scr) SCREEN else STEPS, { it == hr }, 0f, ::hourLabel)
            }
            "z_tyden", "d_tyden", "s_tyden" -> {
                val v = when (id) { "z_tyden" -> week(s.days, today); "d_tyden" -> week(u.days, today); else -> week(s.nights.map { D(it.day, it.min.toDouble()) }, today) }
                val c = when (id) { "z_tyden" -> STEPS; "d_tyden" -> SCREEN; else -> SLEEP }
                val goal = when (id) { "z_tyden" -> d.g.steps; "d_tyden" -> d.g.screen; else -> d.g.sleep }
                val a = avg(if (id == "s_tyden") v else v.dropLast(1).ifEmpty { v })
                head(p, l, when (id) { "z_tyden" -> I_WALK; "d_tyden" -> I_PHONE; else -> I_MOON }, c, when (id) { "z_tyden" -> "Kroky za týden"; "d_tyden" -> "Displej za týden"; else -> "Spánek za týden" }, if (a == 0) "" else "ø " + if (id == "z_tyden") Core.n(a) else Core.hhmm(a), gap = REF)
                val top = 40f; val wide = h > 120
                if (wide) v.forEachIndexed { i, q -> if (q.v > 0) p.t(l, if (id == "z_tyden") (if (q.v >= 1000) Core.d1(q.v / 1000) + "k" else "${q.v.toInt()}") else Core.hhmm(q.v.toInt()), x + (i + .5f) * iw / 7, top + 9, 11f, true, align = 1) }
                bars(p, l, v.map { it.v.toFloat() }, x, top + if (wide) 14 else 0, iw, h - top - (if (wide) 14 else 0) - 9, c, { if (id == "d_tyden") v[it].v > 0 && v[it].v <= goal else v[it].v >= goal }, goal.toFloat()) { Core.dayShort(v[it].d) }
            }
            "z_radek", "d_radek" -> {
                val c = if (id == "z_radek") listOf(Quad(I_WALK, STEPS, Core.n(s.steps), "kroků"), Quad(I_HEART, HEART, s.hr?.let { "${it.v.toInt()}" } ?: "–", "tep"), Quad(I_MOON, SLEEP, night?.let { Core.hhmm(it.min) } ?: "–", "spánek"), Quad(I_DROP, WATER, "${Core.d1(s.water / 1000.0)} l", "voda"))
                else listOf(Quad(I_PHONE, SCREEN, if (noUse) "–" else Core.hhmm(u.min), "u displeje"), Quad(I_LOCK, UNLOCK, if (noUse) "–" else "${u.unlocks}", "odemčení")) + u.apps.take(1).map { Quad(I_CLOCK, MOVE, Core.hhmm(it.min), it.name) }
                val cw = (w - 16) / c.size
                c.forEachIndexed { i, q -> cell(p, l, q.ic, q.c, q.v, q.n, 8 + i * cw, 0f, cw, h, false); if (i > 0) p.line(8 + i * cw, h * .28f, 8 + i * cw, h * .72f, 1f, l.hair) }
            }
            "z_mini" -> {
                val v = Core.n(s.steps); val z = fit(p, v, w - 56, min(24f, h * .42f)); val a = (w - 30 - p.measure(v, z, true)) / 2
                p.icon(I_WALK, a, h / 2 - 15, 24f, l.ink(STEPS)); p.t(l, v, a + 30, h / 2 + z * .28f, z)
                val part = min(1f, s.steps / d.g.steps.toFloat()); p.rect(18f, h - 11, w - 36, 4f, 2f, Fill(l.hair)); if (part > 0) p.rect(18f, h - 11, max(4f, (w - 36) * part), 4f, 2f, Fill(l.ink(STEPS)))
            }
            "t_tep", "k_kyslik" -> {
                val ox = id == "k_kyslik"; val c = if (ox) OX else HEART; val v = if (ox) s.ox else s.hr
                head(p, l, if (ox) I_DROP else I_HEART, c, if (ox) "Kyslík" else "Tep")
                if (v == null) none(p, l, if (Health.connectedNow) "Zatím žádné měření" else "Propojte Health Connect", x, 58f, iw) else {
                    big(p, l, "${Math.round(v.v)}", if (ox) "%" else "/min", x, 72f, 36f, iw)
                    p.t(l, Core.ago(v.t, d.now), x, 90f, 12f, true)
                    val l1 = if (ox) s.oxs.filter { it.t > d.now - 2 * Core.DAY } else s.hrDay
                    if (h > 128 && l1.size > 2) curve(p, l, l1, l1.first().t, l1.last().t, x, 98f, iw, h - 98 - (if (s.rest > 0 && !ox) 28 else 14), c, if (ox) Long.MAX_VALUE else 40 * 60_000L)
                    if (!ox && s.rest > 0 && h >= 116) p.t(l, "klidový ${s.rest}", x, foot, 12f, true)
                }
            }
            "t_graf" -> {
                head(p, l, I_HEART, HEART, "Tep dnes", if (s.hrMax > 0) "${s.hrMin}–${s.hrMax}" else "", gap = REF)
                if (s.hr == null) none(p, l, if (Health.connectedNow) "Zatím žádné měření. Tep dodají hodinky přes Health Connect." else "Propojte v aplikaci Health Connect.", x, 56f, iw) else {
                    big(p, l, "${s.hr.v.toInt()}", "/min · " + Core.ago(s.hr.t, d.now) + if (s.rest > 0) " · klidový ${s.rest}" else "", x, 54f, 25f, iw)
                    val a = Core.startOf(d.now)
                    curve(p, l, s.hrDay, a, a + Core.DAY, x, 64f, iw, h - 64 - 25, HEART, 40 * 60_000L)
                    for (i in 0..18 step 6) p.t(l, "$i", x + iw * i / 24, h - 10, 11f, true)
                }
            }
            "s_spanek", "s_faze" -> {
                val wide = id == "s_faze"
                head(p, l, I_MOON, SLEEP, if (night?.est == true) "Spánek (odhad)" else "Spánek", night?.let { "${Core.clock(it.from)}–${Core.clock(it.to)}" } ?: "", gap = if (wide) REF else 0f)
                if (night == null) none(p, l, "Poslední noc zatím nemám.", x, 58f, iw) else {
                    val sc = Core.sleepScore(night, d.g.sleep)
                    if (wide) {
                        big(p, l, Core.hm(night.min), "", x, 54f, 24f, iw * .55f); p.t(l, "$sc · ${Core.scoreText(sc)}", x + iw, 53f, 14f, align = 2, c = l.ink(SLEEP))
                        if (night.segs.isEmpty()) { p.rect(x, 68f, iw, 14f, 7f, Fill(l.hair)); p.rect(x, 68f, iw * min(1f, night.min / d.g.sleep.toFloat()), 14f, 7f, Fill(l.ink(SLEEP))); if (h > 105) none(p, l, if (night.est) "Odhad podle zhasnutého displeje." else "Bez podrobných fází.", x, 102f, iw) }
                        else { phases(p, l, night, x, 64f, iw, h - 64 - 28); val tx = (3 downTo 0).map { "${PHASES[it]} ${Core.hhmm(night.part(it))}" }
                            // popisky dostanou místo podle délky, aby se žádný nezkrátil
                            val sum = tx.fold(0f) { a, t -> a + p.measure(t, 11f) }; val z = min(1f, (iw - 4 * 11 - 12) / sum); val space = (iw - 4 * 11 - sum * z) / 3; var a = x
                            tx.forEachIndexed { k, t -> p.circle(a + 4, h - 15, 3.5f, Fill(PHASE[3 - k])); p.t(l, t, a + 11, h - 11, 11f * z, true); a += 11 + p.measure(t, 11f) * z + space } }
                    } else {
                        big(p, l, Core.hhmm(night.min), "h", x, 72f, 34f, iw)
                        p.t(l, "$sc · ${Core.scoreText(sc)}", x, 91f, 13f, c = l.ink(SLEEP))
                        val by = h - 32; if (by > 98) { p.rect(x, by, iw, 6f, 3f, Fill(l.hair)); p.rect(x, by, iw * min(1f, night.min / d.g.sleep.toFloat()), 6f, 3f, Fill(l.ink(SLEEP))) }
                        p.t(l, "${Core.clock(night.from)}–${Core.clock(night.to)}", x, foot, 12f, true)
                    }
                }
            }
            "v_vaha" -> {
                head(p, l, I_SCALE, WEIGHT, "Váha")
                val v = s.weight
                if (v == null) none(p, l, "Zapište váhu v aplikaci", x, 58f, iw) else {
                    big(p, l, Core.d1(v.v), "kg", x, 72f, 32f, iw)
                    val l1 = s.weights.filter { it.t > d.now - 90 * Core.DAY }; val diff = if (l1.size > 1) v.v - l1.first().v else 0.0
                    p.t(l, if (l1.size > 1) (if (diff > 0) "+" else if (diff < 0) "−" else "±") + Core.d1(kotlin.math.abs(diff)) + " kg za ${max(1, (v.t - l1.first().t) / Core.DAY)} dní" else Core.ago(v.t, d.now), x, 90f, 12f, true)
                    if (h > 124 && l1.size > 1) curve(p, l, l1, l1.first().t, l1.last().t, x + 2, 100f, iw - 6, h - 100 - 16, WEIGHT)
                }
            }
            "p_voda" -> {
                head(p, l, I_DROP, WATER, "Voda")
                big(p, l, Core.d1(s.water / 1000.0), "l", x, 70f, 34f, iw)
                p.t(l, "z ${Core.d1(d.g.water / 1000.0)} l", x, 88f, 12f, true)
                val part = min(1f, s.water / d.g.water.toFloat()); val bw = w - 28 - 50
                if (h >= 124) p.rect(x, h - 31, bw, 9f, 4.5f, Fill(l.hair)); if (part > 0 && h >= 124) p.rect(x, h - 31, max(9f, bw * part), 9f, 4.5f, Fill(l.ink(WATER)))
            }
            "c_cviceni" -> {
                val a = s.workouts.firstOrNull(); val wk = s.workouts.filter { it.from > d.now - 7 * Core.DAY }
                head(p, l, I_BOLT, MOVE, "Cvičení", if (wk.isEmpty()) "" else "7 dní: " + Core.hm((wk.sumOf { it.moving } / 60_000).toInt()), gap = REF)
                if (a == null) none(p, l, "Zatím žádné cvičení. Začněte tlačítkem.", x, 58f, iw - 50) else {
                    p.t(l, Core.sport(a.type).name, x, 56f, 19f); p.t(l, Core.ago(a.to, d.now), x + p.measure(Core.sport(a.type).name, 19f, true) + 8, 56f, 12f, true)
                    val c = listOfNotNull(Core.timer(a.moving) to "čas", if (a.m > 50) Core.km(a.m) to "km" else null, if (a.m > 50 && a.type != "bike") Core.pace(a.m, a.moving) to "min/km" else null, if (a.kcal > 0) "${a.kcal}" to "kcal" else null)
                    val cw = (iw - 56) / max(3, min(4, c.size)); val y = 60 + (h - 60) / 2
                    c.take(4).forEachIndexed { i, (v, n) -> p.t(l, v, x + i * cw, y, fit(p, v, cw - 6, 17f)); p.t(l, n, x + i * cw, y + 15, 11.5f, true) }
                }
            }
            "n_navyky" -> {
                val hs = Core.habits(s, u, d.g, d.now); val st = Core.streak(s.days, today) { it >= d.g.steps }
                head(p, l, I_CHECK, STEPS, "Návyky ${hs.count { it.ok }} z ${hs.size}", if (st > 1) "série " + Core.plural(st, "den", "dny", "dní") else "", gap = REF)
                val cw = iw / hs.size; val r = min(cw / 2 - 5, (h - 74) / 2); val cy = 42 + r + 2
                hs.forEachIndexed { i, q -> val cx = x + (i + .5f) * cw; val (ic, c) = HABIT.getValue(q.id)
                    ring(p, l, cx, cy, r - 2.5f, 5f, q.part, c); p.icon(if (q.ok) I_CHECK else ic, cx - r * .4f, cy - r * .4f, r * .8f, l.ink(c)); p.t(l, q.name, cx, cy + r + 15, 11.5f, true, align = 1) }
            }
            "m_zdravi", "o_vse" -> {
                val all = id == "m_zdravi"
                val r = if (all) min(62f, (h - 40) * .22f) else min(50f, (h - 24) * .27f); val rx = x + r
                rings(p, l, d, rx, 14 + r, r); p.icon(I_WALK, rx - r * .19f, 14 + r - r * .19f, r * .38f, l.ink(STEPS))
                val a = rx + r + 16; val z = r * .52f
                p.t(l, Core.n(s.steps), a, 14 + r * .72f, z); p.t(l, "z ${Core.n(d.g.steps)} kroků", a, 14 + r * .72f + 16, 12f, true)
                p.t(l, cut(p, "${s.active} min · ${s.stand} aktivních h", w - a - 10, 12f), a, 14 + r * .72f + 34, 12f, true)
                val hr = Quad(I_HEART, HEART, s.hr?.let { "${it.v.toInt()} /min" } ?: "–", s.hr?.let { "tep " + Core.ago(it.t, d.now) } ?: "tep"); val sl = Quad(I_MOON, SLEEP, night?.let { Core.hhmm(it.min) + " h" } ?: "–", "spánek")
                val c = if (all) listOf(hr, Quad(I_DROP, OX, s.ox?.let { "${Math.round(it.v)} %" } ?: "–", "kyslík"), sl, Quad(I_SCALE, WEIGHT, s.weight?.let { Core.d1(it.v) + " kg" } ?: "–", "váha"), Quad(I_DROP, WATER, Core.d1(s.water / 1000.0) + " l", "voda"), Quad(I_FIRE, MOVE, (if (s.kcalEst) "≈ " else "") + "${s.kcal}", "kcal pohybem"))
                else listOf(hr, sl, Quad(I_PHONE, SCREEN, if (noUse) "–" else Core.hhmm(u.min) + " h", "u displeje"), Quad(I_LOCK, UNLOCK, if (noUse) "–" else "${u.unlocks}×", "odemčení"))
                val top = 14 + 2 * r + 12; val rows = c.size / 2; val rh = (h - top - 12 - (rows - 1) * 7) / rows; val cw = (iw - 7) / 2
                c.forEachIndexed { i, q -> cell(p, l, q.ic, q.c, q.v, q.n, x + i % 2 * (cw + 7), top + i / 2 * (rh + 7), cw, rh, true) }
            }
            "d_aplikace" -> {
                head(p, l, I_PHONE, SCREEN, if (noUse) "Aplikace" else "Dnes " + Core.hm(u.min), Core.plural(u.unlocks, "odemčení", "odemčení", "odemčení").takeIf { !noUse } ?: "", gap = REF)
                if (noUse || u.apps.isEmpty()) none(p, l, if (noUse) "Povolte v aplikaci přístup k údajům o používání." else "Dnes zatím nic.", x, 58f, iw) else {
                    val n = max(1, min(u.apps.size, ((h - 48) / 27).toInt())); val rh = min(38f, (h - 48) / n); val top = max(1, u.apps[0].min)
                    u.apps.take(n).forEachIndexed { i, a -> val y = 40 + i * rh; val t = Core.hm(a.min); val tw = p.measure(t, 12.5f, true)
                        p.t(l, cut(p, a.name, iw - tw - 10, 13f), x, y + 12, 13f, bold = false); p.t(l, t, x + iw, y + 12, 12.5f, align = 2)
                        p.rect(x, y + 17, iw, 5f, 2.5f, Fill(l.hair)); p.rect(x, y + 17, max(5f, iw * a.min / top), 5f, 2.5f, Fill(l.ink(APPC[i % APPC.size]))) }
                }
            }
            "d_odemceni" -> {
                head(p, l, I_LOCK, UNLOCK, "Odemčení")
                if (noUse) none(p, l, "Povolte přístup k používání", x, 58f, iw) else {
                    big(p, l, "${u.unlocks}", "×", x, 72f, 36f, iw)
                    val y = u.unlockDays.lastOrNull { it.d < today }
                    p.t(l, if (y != null) "včera ${y.v.toInt()}×" else "cíl do ${d.g.unlocks}×", x, 90f, 12f, true)
                    val part = min(1f, u.unlocks / d.g.unlocks.toFloat()); p.rect(x, h - 32, iw, 6f, 3f, Fill(l.hair)); if (part > 0) p.rect(x, h - 32, max(6f, iw * part), 6f, 3f, Fill(l.ink(if (u.unlocks > d.g.unlocks) HEART else UNLOCK)))
                    if (u.first > 0) p.t(l, "poprvé ${Core.clock(u.first)}", x, foot, 12f, true)
                }
            }
            "d_fokus" -> {
                val on = d.focus > d.now
                head(p, l, I_FOCUS, if (on) STEPS else SCREEN, "Soustředění")
                p.t(l, if (on) "Zapnuto" else "Vypnuto", x, 64f, 22f, c = if (on) l.ink(STEPS) else l.text)
                p.t(l, if (on) "do ${Core.clock(d.focus)}" else "na ${Focus.minutes} min", x, 82f, 12f, true)
            }
        }
    }
    private class Quad(val ic: String, val c: Int, val v: String, val n: String)
    val HABIT = mapOf("steps" to (I_WALK to STEPS), "active" to (I_BOLT to MOVE), "water" to (I_DROP to WATER), "sleep" to (I_MOON to SLEEP), "screen" to (I_PHONE to SCREEN))
    val APPC = listOf(SCREEN, UNLOCK, MOVE, STAND, STEPS, SLEEP, HEART)
}
