package cz.marek.healthforge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun wide() = LocalConfiguration.current.screenWidthDp >= 600
val METRIC: Map<String, Triple<String, ImageVector, Int>> = mapOf("steps" to Triple("Kroky", Icons.AutoMirrored.Filled.DirectionsWalk, Draw.STEPS), "hr" to Triple("Tep", Icons.Default.Favorite, Draw.HEART), "ox" to Triple("Kyslík v krvi", Icons.Default.Air, Draw.OX),
    "sleep" to Triple("Spánek", Icons.Default.Bedtime, Draw.SLEEP), "weight" to Triple("Váha", Icons.Default.MonitorWeight, Draw.WEIGHT), "water" to Triple("Voda", Icons.Default.WaterDrop, Draw.WATER), "bp" to Triple("Krevní tlak", Icons.Default.Speed, 0xFFEF4444.toInt()), "hrv" to Triple("Variabilita tepu", Icons.Default.Timeline, Draw.MOVE))

// ============================================================ okno
@Composable
fun Root() {
    BackHandler(enabled = !Nav.atHome()) { Nav.back() }
    Surface(Modifier.fillMaxSize().background(bgBrush()), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        val crash = Nav.crash
        if (crash != null) { Crash(crash); return@Surface }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) { MainPane() }
            Slide(Nav.detail.isNotEmpty()) { val k = remember { Nav.detail }; DetailScreen(if (Nav.detail.isEmpty()) k else Nav.detail) }
            Slide(Nav.workout != null) { val k = remember { Nav.workout }; (Nav.workout ?: k)?.let { WorkoutScreen(it) } }
            Slide(Nav.settings) { SettingsScreen() }
            Slide(Nav.breath) { BreathScreen() }
            Msg.text?.let { m ->
                LaunchedEffect(m) { delay(2500L + 40 * m.length); if (Msg.text == m) Msg.text = null }
                Snackbar(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(14.dp)) { Text(m) }
            }
        }
    }
}
@Composable private fun BoxScope.Slide(on: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(on, enter = slideInHorizontally { it }, exit = slideOutHorizontally { it }) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) { Box(Modifier.fillMaxSize().background(bgBrush()).safeDrawingPadding()) { content() } }
}

@Composable
private fun MainPane() {
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_fg), null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(accentBrush()).scale(1.35f))
        Text("HealthForge", fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f).padding(start = 10.dp))
        EditDashboard(Nav.tab)
        IconButton(onClick = { scope.launch { Data.refresh(true); Msg.show("Obnoveno v ${Core.clock(System.currentTimeMillis())}.") } }, enabled = !Data.busy) { Icon(Icons.Default.Refresh, "Obnovit", tint = Dim) }
        IconButton(onClick = { Nav.settings = true }) { Icon(Icons.Default.Settings, "Nastavení", tint = Dim) }
    }
    val at = Nav.TABS.indexOfFirst { it.first == Nav.tab }.coerceAtLeast(0)
    ScrollableTabRow(at, containerColor = Color.Transparent, edgePadding = 6.dp) {
        Nav.TABS.forEachIndexed { i, (k, n) -> Tab(at == i, { Nav.go(k) }, unselectedContentColor = Dim) { Text(n, maxLines = 1, softWrap = false, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) } }
    }
    var on by remember { mutableStateOf(false) }
    PullToRefreshBox(on, { on = true; scope.launch { Data.refresh(true); on = false } }, Modifier.fillMaxSize()) {
        when (Nav.tab) { "health" -> HealthTab(); "well" -> WellTab(); "sport" -> SportTab(); "widgets" -> WidgetsTab(); else -> HomeTab() }
    }
}

@Composable
private fun Crash(text: String) {
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("HealthForge minule spadl", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("Zkopírujte popis chyby a pošlete ho vývojáři.", color = Dim)
        Text(text, Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).clip(RoundedCornerShape(12.dp)).background(Surface2).padding(10.dp), fontSize = 11.sp, lineHeight = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(text)) }) { Text("Kopírovat") }; Button(onClick = { App.crashFile().delete(); Nav.crash = null }) { Text("Pokračovat") } }
    }
}

// ============================================================ stavební díly
/** Posuvná stránka; na širokém displeji drží obsah uprostřed. */
@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
@Composable
fun Sub(title: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = { Nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět", tint = Dim) }; Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.semantics { heading() }) }
    Page(content)
}
fun Modifier.card(): Modifier = composed { val s = RoundedCornerShape(16.dp); clip(s).background(MaterialTheme.colorScheme.surface).border(1.dp, Border, s) }

@Composable
fun Card(title: String = "", icon: ImageVector? = null, color: Int = 0, more: (() -> Unit)? = null, right: String = "", content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().card().then(if (more != null) Modifier.clickable(onClick = more) else Modifier).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (title.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Chip(icon, color); Spacer(Modifier.width(10.dp)) }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f).semantics { heading() })
            if (right.isNotEmpty()) Text(right, fontSize = 13.sp, color = Dim)
            if (more != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Dim)
        }
        content()
    }
@Composable fun Chip(icon: ImageVector, color: Int, size: Dp = 28.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size * .3f)).background(if (color == 0) accentBrush() else Brush.linearGradient(listOf(Color(color), Color(color).copy(.72f)))), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * .62f), tint = Color.White) }
@Composable fun Note(t: String, color: Color = Dim) = Text(t, fontSize = 12.5.sp, lineHeight = 17.sp, color = color)
@Composable fun Toggle(t: String, on: Boolean, note: String = "", set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) { Text(t, fontSize = 14.5.sp); if (note.isNotEmpty()) Note(note) }; Switch(on, null) }
@Composable fun Chips(l: List<Pair<String, String>>, cur: String, set: (String) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) { l.forEach { (k, n) -> FilterChip(cur == k, { set(k) }, { Text(n) }) } }
@Composable fun Stat(v: String, n: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) = Column(modifier) { Text(v, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = color, maxLines = 1); Text(n, fontSize = 12.sp, color = Dim, maxLines = 2, lineHeight = 15.sp) }
@Composable fun Stats(vararg l: Pair<String, String>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { Stat(it.first, it.second, Modifier.weight(1f)) } }

/** Kreslení stejným kódem jako ve widgetech, v bodech dp. */
@Composable
fun Painted(modifier: Modifier, say: String = "", f: (Pen) -> Unit) = Canvas(modifier.then(if (say.isEmpty()) Modifier else Modifier.semantics { contentDescription = say })) {
    val d = density
    drawIntoCanvas { c -> val g = c.nativeCanvas; g.save(); g.scale(d, d); f(BitmapPen(size.width / d, size.height / d, 1f, null, g)); g.restore() }
}
@Composable fun look(): Look { val p = resolvePal(Opt.str("motiv", "dark")); return Look("motiv", 100, p.accent.toArgb(), p.accent2.toArgb(), p.dark) }

@Composable
fun NumberDialog(title: String, fields: List<Pair<String, String>>, close: () -> Unit, save: (List<Double>) -> String?) {
    val v = remember { mutableStateListOf(*fields.map { it.second }.toTypedArray()) }
    var bad by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, containerColor = MaterialTheme.colorScheme.surface, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { fields.forEachIndexed { i, (n, _) -> OutlinedTextField(v[i], { v[i] = it }, label = { Text(n) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) }; if (bad.isNotEmpty()) Note(bad, Bad) }
    }, confirmButton = { TextButton(onClick = { val x = v.map { it.trim().replace(',', '.').toDoubleOrNull() }; val e = if (x.any { it == null }) "Zadejte číslo." else save(x.map { it!! }); if (e == null) close() else bad = e }) { Text("Uložit") } }, dismissButton = { TextButton(onClick = close) { Text("Zrušit") } })
}

// ============================================================ povolení
fun Context.go(action: String, own: Boolean = false) { runCatching { startActivity(Intent(action).apply { if (own) data = Uri.parse("package:$packageName") }) }.recoverCatching { startActivity(Intent(action)) }.onFailure { Msg.show("Tahle obrazovka v telefonu není, otevřete Nastavení ručně.") } }

/** Žádost o povolení Health Connect; když v telefonu chybí, nabídne instalaci. */
@Composable
fun healthAsk(): () -> Unit {
    val c = LocalContext.current
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g -> App.scope.launch { Health.check(); if (g.isEmpty() && !Health.connected) Msg.show("Povolení nepřibylo. Zkuste ho zapnout přímo v Health Connect."); Data.refresh(true) } }
    return {
        when (Health.status) {
            HealthConnectClient.SDK_AVAILABLE -> runCatching { ask.launch(Health.wanted()) }.onFailure { healthOpen(c) }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }.onFailure { Msg.show("Nainstalujte aplikaci Health Connect z Google Play.") }
            else -> Msg.show("Tenhle telefon Health Connect nepodporuje. Kroky počítá čidlo telefonu.")
        }
    }
}
fun healthOpen(c: Context) { runCatching { c.startActivity(HealthConnectClient.getHealthConnectManageDataIntent(c)) }.recoverCatching { c.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }.onFailure { Msg.show("Health Connect se nepodařilo otevřít.") } }

@Composable
fun permAsk(perm: String, deny: () -> Unit): () -> Unit {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> Perm.look(); if (!ok) deny() else { Guard.start(); App.scope.launch { Data.refresh(true) } } }
    return { if (perm.isNotEmpty()) ask.launch(perm) }
}

/** Co ještě chybí k tomu, aby všechno fungovalo. Hotové kroky mizí. */
@Composable
fun Setup() {
    val c = LocalContext.current
    val hc = healthAsk()
    val steps = permAsk(Perm.STEPS) { c.go(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
    val notes = permAsk(Perm.NOTES) { c.go(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
    val l = listOfNotNull(
        if (!Health.connected && Health.status != HealthConnectClient.SDK_UNAVAILABLE) Todo(Icons.Default.Favorite, "Propojit Health Connect", "Tep, spánek, kyslík, váha a cvičení z hodinek a jiných aplikací.", hc) else null,
        if (!Perm.steps && Steps.exists) Todo(Icons.AutoMirrored.Filled.DirectionsWalk, "Kroky z telefonu", "Počítají se i bez hodinek.", steps) else null,
        if (!Perm.usage) Todo(Icons.Default.PhoneAndroid, "Čas u displeje", "V seznamu vyberte HealthForge a povolte přístup k údajům o používání.") { c.go(Settings.ACTION_USAGE_ACCESS_SETTINGS, true) } else null,
        if (!Perm.notes) Todo(Icons.Default.Notifications, "Oznámení", "Cíle, limity a připomínky.", notes) else null,
        if (!Perm.free) Todo(Icons.Default.BatteryFull, "Běh na pozadí bez omezení", "Aby widgety ukazovaly čerstvá čísla, i když je aplikace zavřená.") { c.go(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true) } else null)
    if (l.isEmpty() || Opt.bool("bezPruvodce", false)) return
    Card("Dokončete nastavení", Icons.Default.AutoAwesome, right = "zbývá ${l.size}") {
        l.forEach { t -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).clickable(onClick = t.go).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(t.icon, null, tint = Accent); Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp); Note(t.why) }; Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Dim) } }
        TextButton(onClick = { Opt.put("bezPruvodce", true) }, Modifier.align(Alignment.End)) { Text("Skrýt") }
    }
}
private class Todo(val icon: ImageVector, val name: String, val why: String, val go: () -> Unit)
