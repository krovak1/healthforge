package cz.marek.healthforge

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

@Composable
fun HomeTab() = Page {
    val s = Data.snap; val d = Data.digi; val g = Opt.goals; val now = System.currentTimeMillis(); val l = look()
    val today = Core.day(now); val wd = WData(s, d, g, now)
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Core.dayLong(now).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
        Opt.long("obnoveno", 0).let { if (it > 0) Text("obnoveno " + Core.ago(it, now), fontSize = 12.sp, color = Dim) }
    }
    Setup()
    if (Health.problem.isNotEmpty()) { val ask = healthAsk(); Card { Note(Health.problem, Bad); OutlinedButton(onClick = ask) { Text("Upravit povolení") } } }
    val tileViews = listOf<@Composable (Modifier) -> Unit>(
        { m -> Tile("hr", s.hr?.let { "${it.v.toInt()}" } ?: "–", "/min", s.hr?.let { Core.ago(it.t, now) } ?: "bez měření", m) { p -> val a = Core.startOf(now); Draw.curve(p, l, s.hrDay, a, now, 0f, 4f, p.w - 4, p.h - 6, Draw.HEART, 40 * 60_000L) } },
        { m -> val n = s.night(now); Tile("sleep", n?.let { Core.hhmm(it.min) } ?: "–", "h", n?.let { (if (it.est) "odhad · " else "") + Core.scoreText(Core.sleepScore(it, g.sleep)) } ?: "noc zatím nemám", m) { p -> if (n != null && n.segs.isNotEmpty()) Draw.phases(p, l, n, 0f, 2f, p.w, p.h - 4) else if (n != null) line(p, l, n.min / g.sleep.toFloat(), Draw.SLEEP) } },
        { m -> Tile("water", Core.d1(s.water / 1000.0), "l", "z ${Core.d1(g.water / 1000.0)} l", m, plus = { Data.add("voda", Opt.int("sklenice", 250).toDouble()) }) { p -> line(p, l, s.water / g.water.toFloat(), Draw.WATER) } },
        { m -> TileBox("Displej", Icons.Default.PhoneAndroid, Draw.SCREEN, if (d.allowed) Core.hhmm(d.min) else "–", "h", if (d.allowed) "${d.unlocks}× odemčeno" else "povolte přístup", m, { Nav.go("well") }) { p -> if (d.allowed) Draw.bars(p, l, d.hours.map { it.toFloat() }, 0f, 0f, p.w, p.h + 13, Draw.SCREEN, { it == Core.hour(now) }) { "" } } },
        { m -> Tile("ox", s.ox?.let { "${Math.round(it.v)}" } ?: "–", "%", s.ox?.let { Core.ago(it.t, now) } ?: "bez měření", m) { p -> if (s.oxs.size > 1) Draw.curve(p, l, s.oxs, s.oxs.first().t, s.oxs.last().t, 0f, 4f, p.w - 4, p.h - 6, Draw.OX) } },
        { m -> Tile("weight", s.weight?.let { Core.d1(it.v) } ?: "–", "kg", s.weight?.let { Core.ago(it.t, now) } ?: "zapište první", m) { p -> if (s.weights.size > 1) Draw.curve(p, l, s.weights.takeLast(30), s.weights.takeLast(30).first().t, s.weights.last().t, 0f, 4f, p.w - 4, p.h - 6, Draw.WEIGHT) } })
    val order = Dashboard.visible("home")
    val small = Dashboard.tiles
    for ((index, id) in order.withIndex()) key(id) {
        if (id in small) {
            if (order.getOrNull(index - 1) !in small) {
                val group = order.drop(index).takeWhile { it in small }
                Tiles(group.map { tileViews[small.indexOf(it)] })
            }
        } else when (id) {
            "rings" -> {
                Row(Modifier.fillMaxWidth().card().clickable { Nav.detail = "steps" }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Painted(Modifier.size(148.dp), "Kruhy dne") { p -> Draw.rings(p, l, wd, 74f, 74f, 73f); p.icon(Draw.I_WALK, 60f, 60f, 28f, Draw.STEPS) }
                    Column(Modifier.weight(1f).padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Stat(Core.n(s.steps), "z ${Core.n(g.steps)} kroků · ${if (s.mEst) "≈ " else ""}${Core.d1(s.m / 1000)} km", color = Color(Draw.STEPS))
                        Stat("${s.active} min", "z ${g.active} min svižného pohybu", color = Color(Draw.MOVE))
                        Stat("${s.stand} h", "z ${g.stand} aktivních hodin", color = Color(Draw.STAND))
                    }
                }
            }
            "habits" -> {
                val hs = Core.habits(s, d, g, now); val streak = Core.streak(s.days, today) { it >= g.steps }
                Card("Návyky dne", Icons.Default.CheckCircle, Draw.STEPS, right = "${hs.count { it.ok }} z ${hs.size}") {
                    Row(Modifier.fillMaxWidth()) { hs.forEach { h -> val (ic, c) = Draw.HABIT.getValue(h.id)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Painted(Modifier.size(50.dp), "${h.name} ${(h.part * 100).toInt().coerceAtMost(100)} procent") { p -> Draw.ring(p, l, 25f, 25f, 22f, 5f, h.part, c); p.icon(if (h.ok) Draw.I_CHECK else ic, 15f, 15f, 20f, c) }
                            Text(h.name, fontSize = 12.sp, color = Dim, modifier = Modifier.padding(top = 3.dp)) } } }
                    if (streak > 1) Note("Cíl kroků plníte ${Core.plural(streak, "den", "dny", "dní")} v řadě.")
                }
            }
            "week" -> {
                Card("Kroky za týden", METRIC.getValue("steps").second, Draw.STEPS, { Nav.detail = "steps" }) { Week(Draw.week(s.days, today), g.steps.toFloat(), Draw.STEPS) { Core.n(it.toInt()) } }
            }
            "workout" -> {
                s.workouts.firstOrNull()?.let { w -> Card("Poslední cvičení", Icons.Default.FitnessCenter, Draw.MOVE, { Nav.workout = w }, Core.ago(w.to, now)) { WorkoutLine(w) } }
            }
            "medals" -> {
                Medals(s)
            }
            else -> Unit
        }
        Unit
    }
}

private fun line(p: Pen, l: Look, part: Float, c: Int) { p.rect(0f, p.h / 2 - 4, p.w, 8f, 4f, Fill(l.hair)); if (part > 0) p.rect(0f, p.h / 2 - 4, maxOf(8f, p.w * minOf(1f, part)), 8f, 4f, Fill(c)) }

@Composable
fun Tiles(l: List<@Composable (Modifier) -> Unit>) { val n = if (wide()) 3 else 2
    l.chunked(n).forEach { r -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { r.forEach { it(Modifier.weight(1f)) }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } }
@Composable
fun Tile(k: String, v: String, unit: String, sub: String, modifier: Modifier, plus: (() -> Unit)? = null, art: (Pen) -> Unit) { val (n, ic, c) = METRIC.getValue(k); TileBox(n, ic, c, v, unit, sub, modifier, { Nav.detail = k }, plus, art) }
@Composable
fun TileBox(n: String, ic: androidx.compose.ui.graphics.vector.ImageVector, c: Int, v: String, unit: String, sub: String, modifier: Modifier, go: () -> Unit, plus: (() -> Unit)? = null, art: (Pen) -> Unit) = Column(modifier.card().clickable(onClick = go).padding(13.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Chip(ic, c, 24.dp); Text(n, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
        if (plus != null) Box(Modifier.size(30.dp).clip(CircleShape).background(accentBrush()).clickable(onClickLabel = "Přidat", onClick = plus), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, "Přidat", tint = Color.White, modifier = Modifier.size(20.dp)) } else Spacer(Modifier.height(30.dp)) }
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 5.dp)) { Text(v, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 1); Text(" $unit", fontSize = 13.sp, color = Dim, modifier = Modifier.padding(bottom = 4.dp)) }
    Text(sub, fontSize = 12.sp, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Painted(Modifier.fillMaxWidth().height(38.dp).padding(top = 6.dp), f = art)
}
@Composable
fun Week(v: List<D>, goal: Float, c: Int, max: Boolean = false, text: (Double) -> String) { val l = look()
    Painted(Modifier.fillMaxWidth().height(130.dp), v.joinToString { Core.dayShort(it.d) + " " + text(it.v) }) { p -> val w = p.w / v.size
        if (v.size <= 8) v.forEachIndexed { i, d -> if (d.v > 0) p.text(text(d.v), (i + .5f) * w, 11f, 11f, l.dim, false, 1) }
        val top = if (v.size <= 8) 17f else 0f
        Draw.bars(p, l, v.map { it.v.toFloat() }, 0f, top, p.w, p.h - top, c, { if (max) v[it].v <= goal else v[it].v >= goal }, goal) { i -> if (v.size <= 8) Core.dayShort(v[i].d) else java.time.LocalDate.parse(v[i].d).dayOfMonth.let { x -> if (i % 5 == v.size % 5) "$x." else "" } } } }

/** Osobní rekordy z toho, co telefon ví. */
@Composable
private fun Medals(s: Snap) {
    val best = s.days.maxByOrNull { it.v } ?: return
    val far = s.workouts.filter { it.m > 500 }.maxByOrNull { it.m }; val sleep = s.nights.filter { !it.est }.maxByOrNull { it.min }
    if (best.v < 100) return
    fun date(d: String) = java.time.LocalDate.parse(d).let { "${it.dayOfMonth}. ${it.monthValue}." }
    Card("Nejlepší za měsíc", Icons.Default.EmojiEvents, Draw.MOVE) {
        Stats(*listOfNotNull(Core.n(best.v.toInt()) to "kroků ${date(best.d)}", far?.let { Core.km(it.m) + " km" to "${Core.sport(it.type).name.lowercase()} ${date(Core.day(it.from))}" }, sleep?.let { Core.hhmm(it.min) + " h" to "spánek ${date(it.day)}" }).toTypedArray())
    }
}
