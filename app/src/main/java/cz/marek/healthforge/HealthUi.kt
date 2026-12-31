package cz.marek.healthforge

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.health.connect.client.HealthConnectClient

@Composable
fun HealthTab() = Page {
    val s = Data.snap; val g = Opt.goals; val now = System.currentTimeMillis(); val l = look(); var add by remember { mutableStateOf("") }
    HealthLink()
    @Composable fun M(k: String, v: String, note: String, plus: String = "", h: Int = 46, art: ((Pen) -> Unit)? = null) { val (n, ic, c) = METRIC.getValue(k)
        Card(n, ic, c, { Nav.detail = k }, v) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Note(note) }; if (plus.isNotEmpty()) OutlinedButton(onClick = { if (k == "water") Data.add("voda", Opt.int("sklenice", 250).toDouble()) else add = k }) { Text(plus) } }; if (art != null) Painted(Modifier.fillMaxWidth().height(h.dp), f = art) } }
    val a = Core.startOf(now)
    val n = s.night(now)
    for (id in Dashboard.visible("health")) key(id) {
        when (id) {
            "hr" -> {
                M("hr", s.hr?.let { "${it.v.toInt()} /min" } ?: "–", if (s.hrMax > 0) "Dnes ${s.hrMin} až ${s.hrMax}" + (if (s.rest > 0) ", klidový ${s.rest}" else "") else s.hr?.let { "Naposledy " + Core.ago(it.t, now) } ?: "Tep dodají hodinky přes Health Connect, nebo ho zapište.", "Zapsat", art = if (s.hrDay.isEmpty()) null else { p -> Draw.curve(p, l, s.hrDay, a, now, 0f, 4f, p.w - 4, p.h - 6, Draw.HEART, 40 * 60_000L) })
            }
            "sleep" -> {
                M("sleep", n?.let { Core.hm(it.min) } ?: "–", n?.let { "${Core.clock(it.from)}–${Core.clock(it.to)}, ${Core.scoreText(Core.sleepScore(it, g.sleep))}" + if (it.est) ". Odhad podle zhasnutého displeje." else "" } ?: "Poslední noc zatím nemám.", art = if (n == null || n.segs.isEmpty()) null else { p -> Draw.phases(p, l, n, 0f, 2f, p.w, p.h - 4) })
            }
            "ox" -> {
                M("ox", s.ox?.let { "${Math.round(it.v)} %" } ?: "–", s.ox?.let { "Naposledy " + Core.ago(it.t, now) } ?: "Kyslík dodají hodinky přes Health Connect.", art = if (s.oxs.size < 2) null else { p -> Draw.curve(p, l, s.oxs, s.oxs.first().t, s.oxs.last().t, 0f, 4f, p.w - 4, p.h - 6, Draw.OX) })
            }
            "steps" -> {
                M("steps", Core.n(s.steps), (if (s.mEst) "≈ " else "") + "${Core.km(s.m)} km, " + (if (s.kcalEst) "≈ " else "") + "${s.kcal} kcal pohybem" + if (s.floors > 0) ", ${Core.plural(s.floors, "patro", "patra", "pater")}" else "") { p -> Draw.bars(p, l, s.hours.map { it.toFloat() }, 0f, 0f, p.w, p.h + 13, Draw.STEPS, { it == Core.hour(now) }) { "" } }
            }
            "water" -> {
                M("water", "${Core.d1(s.water / 1000.0)} l", "Cíl ${Core.d1(g.water / 1000.0)} l", "+ ${Opt.int("sklenice", 250)} ml")
            }
            "weight" -> {
                M("weight", s.weight?.let { "${Core.d1(it.v)} kg" } ?: "–", s.bmi?.let { "BMI ${Core.d1(it)}" } ?: if (s.weight == null) "Zatím bez záznamu." else "Výšku pro BMI doplníte v Nastavení.", "Zapsat", art = if (s.weights.size < 2) null else { p -> Draw.curve(p, l, s.weights, s.weights.first().t, s.weights.last().t, 0f, 4f, p.w - 4, p.h - 6, Draw.WEIGHT) })
            }
            "bp" -> {
                M("bp", s.bp?.let { "${it.v.toInt()}/${it.v2.toInt()}" } ?: "–", s.bp?.let { "Naposledy " + Core.ago(it.t, now) } ?: "Zapište hodnoty z tlakoměru.", "Zapsat")
            }
            "hrv" -> {
                M("hrv", s.hrv?.let { "${Math.round(it.v)} ms" } ?: "–", if (s.hrv == null) "Dodají ji některé hodinky přes Health Connect." else "Průměr za den. Sledujte hlavně svůj dlouhodobý vývoj.", art = if (s.hrvs.size < 2) null else { p -> Draw.curve(p, l, s.hrvs, s.hrvs.first().t, s.hrvs.last().t, 0f, 4f, p.w - 4, p.h - 6, Draw.MOVE) })
            }
            "other" -> {
                val rest = listOfNotNull(s.temp?.let { Core.d1(it.v) + " °C" to "tělesná teplota" }, s.breath?.let { Core.d1(it.v) + " /min" to "dýchání" }, s.vo2?.let { Core.d1(it.v) to "VO₂ max" })
                if (rest.isNotEmpty()) Card("Další měření", Icons.Default.Biotech) { Stats(*rest.toTypedArray()) }
            }
            else -> Unit
        }
        Unit
    }
    Note("Údaje jsou orientační a nenahrazují lékaře.")
    if (add.isNotEmpty()) AddDialog(add) { add = "" }
}

@Composable
fun AddDialog(k: String, close: () -> Unit) = when (k) {
    "weight" -> NumberDialog("Zapsat váhu", listOf("Váha v kg" to (Data.snap.weight?.let { Core.d1(it.v) } ?: "")), close) { (v) -> if (v !in 20.0..400.0) "Váha má být 20 až 400 kg." else { Data.add("vaha", v); null } }
    "bp" -> NumberDialog("Zapsat tlak", listOf("Horní (systolický)" to "", "Dolní (diastolický)" to ""), close) { (a, b) -> if (a !in 50.0..260.0 || b !in 30.0..180.0 || b >= a) "Zkontrolujte hodnoty, horní má být vyšší než dolní." else { Data.add("tlak", a, b); null } }
    "hr" -> NumberDialog("Zapsat tep", listOf("Tepů za minutu" to ""), close) { (v) -> if (v !in 25.0..250.0) "Tep má být 25 až 250." else { Data.add("tep", v); null } }
    else -> NumberDialog("Zapsat vodu", listOf("Mililitry" to "${Opt.int("sklenice", 250)}"), close) { (v) -> if (v !in 10.0..3000.0) "Zadejte 10 až 3000 ml." else { Data.add("voda", v); null } }
}

/** Stav propojení s Health Connect. */
@Composable
fun HealthLink(always: Boolean = false) {
    val c = LocalContext.current; val ask = healthAsk(); val st = Health.status
    if (Health.connected && !always && (Health.background || Build)) return
    Card("Health Connect", Icons.Default.Link, right = if (Health.connected) "propojeno" else "") {
        when {
            st == HealthConnectClient.SDK_UNAVAILABLE -> Note("Tenhle telefon Health Connect nepodporuje. Kroky počítá čidlo telefonu a ostatní hodnoty můžete zapisovat ručně.")
            st != HealthConnectClient.SDK_AVAILABLE -> { Note("Health Connect chybí nebo potřebuje aktualizaci."); Button(onClick = ask) { Text("Otevřít v Google Play") } }
            !Health.connected -> { Note("Tudy přijde tep, spánek, kyslík, váha a cvičení z hodinek a ostatních aplikací. HealthForge tam zpátky zapisuje vodu, váhu, tlak, tep a svoje cvičení. Nic neposílá na internet."); Button(onClick = ask) { Text("Propojit") } }
            else -> {
                val all = Health.wanted(); val ok = all.count { it in Health.granted }
                Note("Povoleno $ok z ${all.size} údajů." + if (Health.background) " Čtení na pozadí je povolené." else "")
                if (!Health.background && !Build) Note("Čtení na pozadí povolené není, widgety by se obnovovaly jen s otevřenou aplikací nebo zapnutou službou.", Bad)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (ok < all.size) Button(onClick = ask) { Text("Povolit zbytek") }; OutlinedButton(onClick = { healthOpen(c) }) { Text("Otevřít Health Connect") } }
            }
        }
    }
}
/** Verze Health Connect, která zvláštní povolení ke čtení na pozadí nezná. */
private val Build: Boolean get() = Health.wanted().none { it.endsWith("IN_BACKGROUND") }

@Composable
fun DetailScreen(k: String) {
    val (name, ic, c) = METRIC[k] ?: return
    val s = Data.snap; val g = Opt.goals; val now = System.currentTimeMillis(); val l = look(); val today = Core.day(now); val a = Core.startOf(now)
    var span by remember(k) { mutableStateOf("den") }; var add by remember { mutableStateOf(false) }
    @Composable fun Line(v: List<P>, col: Int, unit: String, h: Int = 170, from: Long = v.first().t, to: Long = v.last().t, gap: Long = Long.MAX_VALUE, x: (Long) -> String) { val lo = v.minOf { it.v }; val hi = v.maxOf { it.v }
        Painted(Modifier.fillMaxWidth().height(h.dp), "Graf od ${Core.d1(lo)} do ${Core.d1(hi)} $unit") { p -> val lw = 34f; val gh = p.h - 26
            for (i in 0..2) { val y = 6 + gh * i / 2; p.line(lw, y, p.w, y, 1f, l.hair); p.text(Core.d1(hi - (hi - lo) * i / 2), lw - 5, y + 4, 11f, l.dim, false, 2) }
            Draw.curve(p, l, v, from, to, lw + 2, 6f, p.w - lw - 8, gh, col, gap, lo, hi)
            p.text(x(from), lw, p.h - 3, 11f, l.dim); p.text(x(to), p.w, p.h - 3, 11f, l.dim, false, 2) } }
    fun date(t: Long) = Core.date(t).let { "${it.dayOfMonth}. ${it.monthValue}." }
    Sub(name) {
        when (k) {
            "steps" -> {
                Chips(listOf("den" to "Dnes", "tyden" to "Týden", "mesic" to "Měsíc"), span) { span = it }
                val v = if (span == "tyden") Draw.week(s.days, today) else s.days
                Card(if (span == "den") "${Core.n(s.steps)} kroků" else "Průměr ${Core.n(Draw.avg(v))} denně", ic, c) {
                    if (span == "den") Painted(Modifier.fillMaxWidth().height(170.dp), "Kroky po hodinách") { p -> Draw.bars(p, l, s.hours.map { it.toFloat() }, 0f, 0f, p.w, p.h, c, { it == Core.hour(now) }) { if (it % 4 == 0) "$it" else "" } }
                    else Week(v, g.steps.toFloat(), c) { if (it >= 1000) Core.d1(it / 1000) + "k" else "${it.toInt()}" }
                }
                Card { Stats((if (s.mEst) "≈ " else "") + "${Core.km(s.m)} km" to "vzdálenost", (if (s.kcalEst) "≈ " else "") + "${s.kcal} kcal" to "pohybem", "${s.floors}" to "pater"); Stats("${s.active} min" to "svižného pohybu", "${s.stand} h" to "aktivních hodin", Core.plural(Core.streak(s.days, today) { it >= g.steps }, "den", "dny", "dní") to "série cíle") }
                Note("Svižný pohyb je chůze od 90 kroků za minutu a cvičení. Aktivní hodina má aspoň ${Core.STAND} kroků." + if (s.mEst) " Vzdálenost je odhad podle výšky." else "")
            }
            "hr" -> {
                Card(s.hr?.let { "${it.v.toInt()} tepů za minutu" } ?: "Zatím bez měření", ic, c, right = s.hr?.let { Core.ago(it.t, now) } ?: "") { if (s.hrDay.isNotEmpty()) Line(s.hrDay, c, "tepů", from = a, to = now, gap = 40 * 60_000L) { Core.clock(it) }; if (s.hrMax > 0) Stats("${s.hrMin}" to "nejnižší dnes", "${s.hrMax}" to "nejvyšší dnes", (if (s.rest > 0) "${s.rest}" else "–") to "klidový") }
                if (s.rests.size > 1) Card("Klidový tep za měsíc", ic, c) { Line(s.rests.map { P(Core.start(java.time.LocalDate.parse(it.d)), it.v) }, c, "tepů", 130) { date(it) } }
                Button(onClick = { add = true }) { Text("Zapsat tep") }
            }
            "ox" -> { Card(s.ox?.let { "${Math.round(it.v)} %" } ?: "Zatím bez měření", ic, c, right = s.ox?.let { Core.ago(it.t, now) } ?: "") { if (s.oxs.size > 1) { Line(s.oxs, c, "%") { date(it) }; Stats("${Math.round(s.oxs.minOf { it.v })} %" to "nejnižší za týden", "${Core.d1(s.oxs.sumOf { it.v } / s.oxs.size)} %" to "průměr za týden") } else Note("Kyslík dodají hodinky přes Health Connect.") }
                Note("Měření hodinkami je orientační, zkresluje ho pohyb i studené ruce. Když máte potíže nebo jsou hodnoty opakovaně nízké, obraťte se na lékaře.") }
            "sleep" -> {
                var back by remember { mutableIntStateOf(0) }; val ns = s.nights; val n = ns.getOrNull(ns.size - 1 - back)
                if (n == null) Card("Zatím bez údajů", ic, c) { Note("Spánek dodají hodinky přes Health Connect. Bez nich ho HealthForge odhadne podle zhasnutého displeje, když povolíte přístup k údajům o používání.") } else {
                    val sc = Core.sleepScore(n, g.sleep)
                    Card(Core.hm(n.min), ic, c, right = "$sc · ${Core.scoreText(sc)}") {
                        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(enabled = back < ns.size - 1, onClick = { back++ }) { Icon(Icons.Default.ChevronLeft, "Předchozí noc") }; Text("${Core.dayLong(n.to)}, ${Core.clock(n.from)}–${Core.clock(n.to)}", fontSize = 14.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center); IconButton(enabled = back > 0, onClick = { back-- }) { Icon(Icons.Default.ChevronRight, "Další noc") } }
                        if (n.segs.isNotEmpty()) { Painted(Modifier.fillMaxWidth().height(130.dp), "Fáze spánku") { p -> Draw.phases(p, l, n, 0f, 0f, p.w, p.h) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (x in listOf(3, 2, 1, 0)) Stat(Core.hhmm(n.part(x)), Draw.PHASES[x], Modifier.weight(1f), Color(if (l.light && x == 1) 0xFF0891B2.toInt() else if (!l.light && x == 3) 0xFF8E78F0.toInt() else Draw.PHASE[x])) } }
                        else if (n.est) Note("Odhad podle toho, jak dlouho byl zhasnutý displej.")
                    }
                }
                Card("Týden", ic, c) { Week(Draw.week(ns.map { D(it.day, it.min.toDouble()) }, today), g.sleep.toFloat(), c) { Core.hhmm(it.toInt()) } }
                Note("Známka vychází z délky proti cíli, podílu hlubokého a REM spánku a z bdění. Není to lékařské hodnocení.")
            }
            "weight" -> { Card(s.weight?.let { "${Core.d1(it.v)} kg" } ?: "Zatím bez záznamu", ic, c, right = s.bmi?.let { "BMI ${Core.d1(it)}" } ?: "") { if (s.weights.size > 1) { Line(s.weights, c, "kg") { date(it) }; val f = s.weights.first(); val d = s.weights.last().v - f.v; Note("Od ${date(f.t)} ${if (d > 0) "+" else if (d < 0) "−" else "±"}${Core.d1(kotlin.math.abs(d))} kg") } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { add = true }) { Text("Zapsat váhu") }; Undo("vaha") } }
            "water" -> { Card("${Core.d1(s.water / 1000.0)} l z ${Core.d1(g.water / 1000.0)} l", ic, c) { LinearProgressIndicator({ (s.water / g.water.toFloat()).coerceAtMost(1f) }, Modifier.fillMaxWidth().height(9.dp), color = Color(c), trackColor = Surface2, drawStopIndicator = {})
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(150, 250, 330, 500).forEach { m -> FilledTonalButton(onClick = { Data.add("voda", m.toDouble()) }) { Text("+ $m ml") } }; OutlinedButton(onClick = { add = true }) { Text("Jinak") }; Undo("voda") } }
                Card("Týden", ic, c) { Week(Draw.week(s.waters, today), g.water.toFloat(), c) { Core.d1(it / 1000) } } }
            "bp" -> { val v = Data.records("tlak").takeLast(60); Card(s.bp?.let { "${it.v.toInt()}/${it.v2.toInt()} mmHg" } ?: "Zatím bez záznamu", ic, c, right = s.bp?.let { Core.ago(it.t, now) } ?: "") { v.reversed().take(12).forEach { Row { Text("${date(it.t)} ${Core.clock(it.t)}", Modifier.weight(1f), color = Dim, fontSize = 14.sp); Text("${it.v.toInt()}/${it.v2.toInt()}", fontWeight = FontWeight.SemiBold) } } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { add = true }) { Text("Zapsat tlak") }; Undo("tlak") }; Note("Tlak HealthForge neměří, jen ho zapisuje z tlakoměru nebo Health Connect.") }
            "hrv" -> Card(s.hrv?.let { "${Math.round(it.v)} ms" } ?: "Zatím bez měření", ic, c) { if (s.hrvs.size > 1) Line(s.hrvs, c, "ms") { date(it) }; Note("Rozdíly mezi jednotlivými údery (RMSSD). Mezi lidmi se hodně liší, smysl má porovnávat jen s vlastními hodnotami.") }
        }
    }
    if (add) AddDialog(k) { add = false }
}
@Composable private fun Undo(kind: String) { val now = System.currentTimeMillis(); if (Data.records(kind).any { it.t >= Core.startOf(now) }) TextButton(onClick = { Data.undo(kind) }) { Text("Vrátit poslední") } }
