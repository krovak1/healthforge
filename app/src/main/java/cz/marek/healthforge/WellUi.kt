package cz.marek.healthforge

import android.app.TimePickerDialog
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun WellTab() = Page {
    val d = Data.digi; val g = Opt.goals; val now = System.currentTimeMillis(); val l = look(); val c = LocalContext.current; val today = Core.day(now)
    var limit by remember { mutableStateOf<Pair<String, String>?>(null) }; var pick by remember { mutableStateOf(false) }; var all by remember { mutableStateOf(false) }
    val granted = d.allowed && (Perm.usage || d.day.isNotEmpty())
    if (!granted) Card("Povolte přístup k používání", Icons.Default.Lock) { Note("Android ho dává jen ručně: v seznamu vyberte HealthForge a zapněte ho. Údaje zůstávají v telefonu, aplikace nemá přístup k internetu."); Button(onClick = { c.go(Settings.ACTION_USAGE_ACCESS_SETTINGS, true) }) { Text("Otevřít nastavení") } }
    val on = Focus.until > now
    for (id in Dashboard.visible("well")) key(id) {
        when (id) {
            "summary" -> if (granted) {
                Row(Modifier.fillMaxWidth().card().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Painted(Modifier.size(132.dp), "Displej ${Core.hm(d.min)}") { p -> val part = d.min / g.screen.toFloat(); Draw.ring(p, l, 66f, 66f, 58f, 13f, part, if (part > 1) Draw.HEART else Draw.SCREEN); p.text(Core.hhmm(d.min), 66f, 72f, 27f, l.text, true, 1); p.text("z ${Core.hhmm(g.screen)}", 66f, 90f, 12f, l.dim, false, 1) }
                    Column(Modifier.weight(1f).padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        val y = d.days.lastOrNull { it.d < today }?.v?.toInt()
                        Stat("${d.unlocks}×", "odemčeno, cíl do ${g.unlocks}×"); if (d.first > 0) Stat(Core.clock(d.first), "poprvé v ruce"); if (y != null) Stat(Core.hm(y), "včera u displeje")
                    }
                }
            }
            "hours" -> if (granted) {
                Card("Během dne", Icons.Default.Schedule, Draw.SCREEN) { Painted(Modifier.fillMaxWidth().height(110.dp), "Displej po hodinách") { p -> Draw.bars(p, l, d.hours.map { it.toFloat() }, 0f, 0f, p.w, p.h, Draw.SCREEN, { it == Core.hour(now) }) { if (it % 4 == 0) "$it" else "" } } }
            }
            "apps" -> if (granted) {
                Card("Aplikace dnes", Icons.Default.Apps, Draw.UNLOCK, right = "klepnutím limit") {
                    if (d.apps.isEmpty()) Note("Dnes zatím nic."); val lim = Limits.all(); val top = d.apps.firstOrNull()?.min?.coerceAtLeast(1) ?: 1
                    d.apps.take(if (all) 60 else 7).forEachIndexed { i, a -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { limit = a.pkg to a.name }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.pkg); Column(Modifier.weight(1f).padding(start = 12.dp)) { Row { Text(a.name, Modifier.weight(1f), fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(Core.hm(a.min), fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                            val m = lim[a.pkg]; LinearProgressIndicator({ (a.min / (m ?: top).toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp), color = if (m != null && a.min >= m) Bad else Color(Draw.APPC[i % Draw.APPC.size]), trackColor = Surface2, drawStopIndicator = {})
                            Note("${a.opens}× otevřeno" + if (m != null) ", limit ${Core.hm(m)}" else "") } } }
                    Row { if (d.apps.size > 7) TextButton(onClick = { all = !all }) { Text(if (all) "Méně" else "Všechny (${d.apps.size})") } }
                }
            }
            "week" -> if (granted) {
                Card("Týden", Icons.Default.BarChart, Draw.SCREEN) { Week(Draw.week(d.days, today), g.screen.toFloat(), Draw.SCREEN, true) { Core.hhmm(it.toInt()) } }
            }
            "focus" -> {
                Card("Soustředění", Icons.Default.CenterFocusStrong, if (on) Draw.STEPS else Draw.SCREEN, right = if (on) "do ${Core.clock(Focus.until)}" else "") {
                    Note("Po zvolenou dobu zakryje aplikace, které vás ruší.")
                    if (!on) Chips(listOf(15, 25, 45, 60, 90).map { "$it" to "$it min" }, "${Focus.minutes}") { Opt.put("fokusMin", it.toInt()) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { if (!on && Focus.apps.isEmpty()) pick = true else Focus.toggle() }) { Text(if (on) "Ukončit" else "Začít") }; OutlinedButton(onClick = { pick = true }) { Text("Rušivé aplikace (${Focus.apps.size})") } }
                    if (!Perm.over && (Focus.apps.isNotEmpty() || Limits.all().isNotEmpty())) { Note("Zakrytí potřebuje povolení zobrazovat se přes ostatní aplikace, jinak přijde jen oznámení.", Bad); OutlinedButton(onClick = { c.go(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true) }) { Text("Povolit zakrytí") } }
                    if (!Opt.bool("sluzba", true)) Note("Soustředění a limity hlídá služba na pozadí, která je teď v Nastavení vypnutá.", Bad)
                }
            }
            "bed" -> {
                Card("Večerka", Icons.Default.Bedtime, Draw.SLEEP) {
                    Toggle("Ztlumit telefon na noc", Bed.on, "Půl hodiny předem dostanete připomenutí.") { Opt.put("vecerka", it); if (!it) Bed.check(System.currentTimeMillis()); Tick.plan() }
                    if (Bed.on) {
                        fun time(k: String, v: Int) = TimePickerDialog(c, { _, h, m -> Opt.put(k, h * 60 + m); Tick.plan(); Bed.check(System.currentTimeMillis()) }, v / 60, v % 60, true).show()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { time("vecerkaOd", Bed.from) }) { Text("Od ${Core.hhmm(Bed.from)}") }; OutlinedButton(onClick = { time("vecerkaDo", Bed.to) }) { Text("Do ${Core.hhmm(Bed.to)}") } }
                        Toggle("Zapnout režim Nerušit", Opt.bool("vecerkaRusit", true)) { Opt.put("vecerkaRusit", it) }
                        if (!Perm.dnd) { Note("Bez přístupu k režimu Nerušit přijde jen připomenutí.", Bad); OutlinedButton(onClick = { c.go(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }) { Text("Povolit Nerušit") } }
                    }
                }
            }
            "breaks" -> {
                Card("Přestávky", Icons.Default.Visibility, Draw.STAND) { Note("Upozorní po delším koukání do telefonu v kuse."); Chips(listOf("0" to "Vypnuto", "20" to "20 min", "30" to "30 min", "45" to "45 min", "60" to "60 min"), "${Opt.int("prestavka", 60)}") { Opt.put("prestavka", it.toInt()) } }
            }
            "breath" -> {
                Card("Klidný dech", Icons.Default.SelfImprovement, Draw.OX, { Nav.breath = true }) { Note("Dvě minuty pomalého dýchání podle kruhu.") }
            }
            else -> Unit
        }
        Unit
    }
    limit?.let { (p, n) -> LimitDialog(p, n) { limit = null } }
    if (pick) AppsDialog { pick = false }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 36.dp) {
    val c = LocalContext.current
    val b by produceState<ImageBitmap?>(null, pkg) { value = withContext(Dispatchers.IO) { runCatching { val i = c.packageManager.getApplicationIcon(pkg); val x = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888); i.setBounds(0, 0, 96, 96); i.draw(android.graphics.Canvas(x)); x.asImageBitmap() }.getOrNull() } }
    b?.let { Image(it, null, Modifier.size(size)) } ?: Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(accentBrush()), contentAlignment = Alignment.Center) { Text(Digital.name(pkg).take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold) }
}

@Composable
private fun LimitDialog(pkg: String, name: String, close: () -> Unit) {
    var v by remember { mutableStateOf("${Limits.all()[pkg] ?: 0}") }
    AlertDialog(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.surface, title = { Text(name) }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Denní limit. Po vyčerpání se aplikace do půlnoci zakryje, pět minut navíc si můžete přidat."); Chips(listOf(0, 10, 15, 30, 45, 60, 90, 120).map { "$it" to if (it == 0) "Bez limitu" else Core.hm(it) }, v) { v = it } } },
        confirmButton = { TextButton(onClick = { Limits.set(pkg, v.toInt()); close() }) { Text("Uložit") } }, dismissButton = { TextButton(onClick = close) { Text("Zrušit") } })
}
@Composable
private fun AppsDialog(close: () -> Unit) {
    val l by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { Digital.installed() } }
    var on by remember { mutableStateOf(Focus.apps) }
    AlertDialog(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.surface, title = { Text("Rušivé aplikace") }, text = { LazyColumn(Modifier.heightIn(max = 420.dp)) { items(l, key = { it.first }) { (p, n) -> Row(Modifier.fillMaxWidth().clickable { on = if (p in on) on - p else on + p }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) { AppIcon(p, 30.dp); Text(n, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis); Checkbox(p in on, null) } } } },
        confirmButton = { TextButton(onClick = { Focus.apps = on; close() }) { Text("Uložit") } }, dismissButton = { TextButton(onClick = close) { Text("Zrušit") } })
}

/** Dech: čtyři sekundy nádech, šest výdech. */
@Composable
fun BreathScreen() {
    var left by remember { mutableIntStateOf(120) }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    val into = (120 - left) % 10 < 4 && left > 0
    val r by animateFloatAsState(if (into) 1f else .55f, tween(if (into) 4000 else 6000, easing = FastOutSlowInEasing), label = "dech")
    Column(Modifier.fillMaxSize().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth()) { Text("Klidný dech", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f)); IconButton(onClick = { Nav.breath = false }) { Icon(Icons.Default.Close, "Zavřít", tint = Dim) } }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Box(Modifier.size(280.dp).scale(r).clip(CircleShape).background(accentBrush())); Text(if (left == 0) "Hotovo" else if (into) "Nádech" else "Výdech", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        Text(if (left > 0) Core.timer(left * 1000L) else "", fontSize = 18.sp, color = Dim)
        Button(onClick = { if (left == 0) left = 120 else Nav.breath = false }, Modifier.padding(16.dp)) { Text(if (left == 0) "Ještě jednou" else "Ukončit") }
    }
}
