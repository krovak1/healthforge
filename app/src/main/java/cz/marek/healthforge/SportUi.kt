package cz.marek.healthforge

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

fun sportIcon(id: String): ImageVector = when (id) { "walk" -> Icons.AutoMirrored.Filled.DirectionsWalk; "run", "treadmill" -> Icons.AutoMirrored.Filled.DirectionsRun; "bike", "bikein" -> Icons.AutoMirrored.Filled.DirectionsBike; "hike" -> Icons.Default.Hiking; "gym" -> Icons.Default.FitnessCenter; "yoga" -> Icons.Default.SelfImprovement; "swim" -> Icons.Default.Pool; else -> Icons.Default.SportsScore }

@Composable
fun SportTab() {
    val live = Workout.live
    if (live != null) return LiveScreen(live)
    val s = Data.snap; val now = System.currentTimeMillis()
    var want by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Perm.look(); if (!Workout.gps) Msg.show("Bez přesné polohy se změří jen čas a kroky."); Workout.start(want) }
    Page {
        Card("Začít cvičení", Icons.Default.PlayArrow, Draw.MOVE) {
            Core.SPORTS.chunked(if (wide()) 5 else 3).forEach { r -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) { r.forEach { x -> Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(Surface2).clickable {
                if (x.gps && !Workout.gps) { want = x.id; ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } else Workout.start(x.id) }.padding(vertical = 13.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(sportIcon(x.id), null, tint = Accent, modifier = Modifier.size(28.dp)); Text(x.name, fontSize = 12.5.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp), maxLines = 1) } }; repeat((if (wide()) 5 else 3) - r.size) { Spacer(Modifier.weight(1f)) } } }
            Toggle("Hlásit kilometry hlasem", Opt.bool("hlas", true)) { Opt.put("hlas", it) }
        }
        val wk = s.workouts.filter { it.from > now - 7 * Core.DAY }
        if (wk.isNotEmpty()) Card("Posledních 7 dní", Icons.Default.BarChart, Draw.MOVE) { Stats("${wk.size}×" to "cvičení", Core.hm((wk.sumOf { it.moving } / 60_000).toInt()) to "v pohybu", Core.km(wk.sumOf { it.m }) + " km" to "vzdálenost") }
        Text("Historie", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
        if (s.workouts.isEmpty()) Note("Tady budou vaše cvičení, i ta z hodinek přes Health Connect.")
        s.workouts.take(60).forEach { w -> Box(Modifier.fillMaxWidth().card().clickable { Nav.workout = w }.padding(13.dp)) { WorkoutLine(w, true) } }
    }
}

@Composable
fun WorkoutLine(w: Wo, date: Boolean = false) = Row(verticalAlignment = Alignment.CenterVertically) {
    Chip(sportIcon(w.type), Draw.MOVE, 38.dp)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(Core.sport(w.type).name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp); Note(listOfNotNull(if (date) Core.date(w.from).let { "${it.dayOfMonth}. ${it.monthValue}. " } + Core.clock(w.from) else null, Core.hm((w.moving / 60_000).toInt()), if (w.kcal > 0) "${w.kcal} kcal" else null).joinToString(" · ")) }
    if (w.m > 50) Text(Core.km(w.m) + " km", fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

@Composable
private fun LiveScreen(l: Live) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    var end by remember { mutableStateOf(false) }
    val s = Core.sport(l.type); val ms = l.moving(now)
    Page {
        Card(s.name + if (l.paused) " · pauza" else "", sportIcon(l.type), Draw.MOVE, right = if (!s.gps) "" else if (!Workout.gps) "bez GPS" else if (l.fix) "GPS" else "hledám GPS…") {
            Text(Core.timer(ms), fontSize = 58.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (s.gps) Stats(Core.km(l.m) + " km" to "vzdálenost", (if (l.type == "bike") Core.d1(l.speed * 3.6) + " km/h" else Core.pace(l.m, ms)) to if (l.type == "bike") "rychlost" else "min/km", "${l.up.toInt()} m" to "nastoupáno")
            Stats("${Core.kcal(Workout.met(s, l.m, ms), Opt.kg, ms)} kcal" to "odhad", Core.n(l.steps) to "kroků", (if (s.gps && ms > 0) Core.d1(l.m / 1000 / (ms / 3_600_000.0)) + " km/h" else Core.clock(l.from)) to if (s.gps) "průměr" else "začátek")
        }
        if (l.path.size > 1) Card { Route(l.path, 220) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(onClick = { Workout.pause() }, Modifier.weight(1f).height(54.dp)) { Icon(if (l.paused) Icons.Default.PlayArrow else Icons.Default.Pause, null); Text(if (l.paused) " Pokračovat" else " Pauza") }; OutlinedButton(onClick = { end = true }, Modifier.weight(1f).height(54.dp)) { Icon(Icons.Default.Stop, null); Text(" Ukončit") } }
        Note("Cvičení běží dál i se zhasnutým displejem.")
    }
    if (end) AlertDialog(onDismissRequest = { end = false }, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Ukončit cvičení?") }, text = { Text("Uloží se do historie a do Health Connect.") }, confirmButton = { TextButton(onClick = { end = false; Workout.finish()?.let { Nav.workout = it } }) { Text("Ukončit") } }, dismissButton = { TextButton(onClick = { end = false }) { Text("Pokračovat") } })
}

/** Tvar trasy bez mapového podkladu: aplikace nemá internet. */
@Composable
fun Route(path: List<Pair<Double, Double>>, h: Int) { val l = look()
    Painted(Modifier.fillMaxWidth().height(h.dp), "Trasa cvičení") { p ->
        val k = kotlin.math.cos(Math.toRadians(path[0].first)); val xs = path.map { it.second * k }; val ys = path.map { -it.first }
        val x0 = xs.min(); val y0 = ys.min(); val z = minOf((p.w - 24) / maxOf(1e-6, xs.max() - x0), (p.h - 24) / maxOf(1e-6, ys.max() - y0))
        val ox = (p.w - (xs.max() - x0) * z) / 2; val oy = (p.h - (ys.max() - y0) * z) / 2
        val q = FloatArray(path.size * 2) { if (it % 2 == 0) (ox + (xs[it / 2] - x0) * z).toFloat() else (oy + (ys[it / 2] - y0) * z).toFloat() }
        p.poly(q, null, 7f, Draw.argb(70, Draw.MOVE)); p.poly(q, null, 3.5f, Draw.MOVE)
        p.circle(q[0], q[1], 6f, Fill(Draw.STEPS)); p.circle(q[q.size - 2], q[q.size - 1], 6f, Fill(Draw.HEART)); p.text("start zeleně, cíl červeně", p.w, p.h - 2, 11f, l.dim, false, 2) } }

@Composable
fun WorkoutScreen(w: Wo) {
    var del by remember { mutableStateOf(false) }; val own = Data.workouts().any { it.id == w.id }; val full = Data.workouts().firstOrNull { it.id == w.id } ?: w
    Sub(Core.sport(w.type).name) {
        Card(Core.dayLong(w.from), sportIcon(w.type), Draw.MOVE, right = "${Core.clock(w.from)}–${Core.clock(w.to)}") {
            Stats(Core.timer(w.moving) to "čas v pohybu", (if (w.m > 0) Core.km(w.m) + " km" else "–") to "vzdálenost", (if (w.kcal > 0) "${w.kcal}" else "–") to "kcal")
            if (w.m > 50) Stats(Core.pace(w.m, w.moving) to "min/km", Core.d1(w.m / 1000 / (w.moving / 3_600_000.0)) + " km/h" to "průměr", (if (own) "${w.up} m" else "–") to "nastoupáno")
        }
        if (full.path.size > 1) Card("Trasa", Icons.Default.Route, Draw.MOVE) { Route(full.path, 280) }
        if (own) OutlinedButton(onClick = { del = true }) { Text("Smazat cvičení") } else Note("Cvičení přišlo z Health Connect, smazat ho jde tam.")
    }
    if (del) AlertDialog(onDismissRequest = { del = false }, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Smazat cvičení?") }, text = { Text("Zmizí z HealthForge i z Health Connect.") }, confirmButton = { TextButton(onClick = { Data.removeWorkout(w); Nav.workout = null; del = false }) { Text("Smazat") } }, dismissButton = { TextButton(onClick = { del = false }) { Text("Zrušit") } })
}
