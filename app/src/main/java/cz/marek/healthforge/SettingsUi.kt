package cz.marek.healthforge

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

/** Živý náhled widgetu se skutečnými údaji. */
@Composable
fun Preview(k: Kind, bg: String, op: Int, fields: List<String> = WidgetContent.defaults(k.id)) {
    val pal = resolvePal(Opt.str("motiv", "dark")); val d = WData(Data.snap, Data.digi, Opt.goals, System.currentTimeMillis(), Focus.until)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(0xFF1B2A6B), Color(0xFF1E7F8C)))).padding(14.dp), contentAlignment = Alignment.Center) {
        Painted((if (k.w == 2) Modifier.width(150.dp) else Modifier.fillMaxWidth()).height((when (k.h) { 1 -> 62; 2 -> 150; 3 -> 215; else -> 290 }).dp), "Náhled: ${k.name}") { p -> Widgets.paint(k.id, p, Widgets.look(bg, op, pal), d, pal, fields) }
        if (k.act.isNotEmpty()) Box(Modifier.align(Alignment.BottomEnd).then(if (k.w == 2) Modifier.offset(x = (-70).dp) else Modifier))
    }
}

@Composable
fun WidgetsTab() {
    val c = LocalContext.current; val man = remember { AppWidgetManager.getInstance(c) }
    val bg = Opt.str("widget:bg", "tmavy"); val op = Opt.int("widget:kryti", 100)
    fun pin(k: Kind) { val ok = man?.isRequestPinAppWidgetSupported == true && runCatching { man.requestPinAppWidget(ComponentName(c, CLASSES.getValue(k.id)), null, null) }.getOrDefault(false); if (!ok) Msg.show("Tahle plocha přidání z aplikace neumí. Podržte prst na ploše a vyberte Widgety.") }
    LazyVerticalGrid(GridCells.Fixed(if (wide()) 4 else 2), contentPadding = PaddingValues(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { Card("${Draw.KINDS.size} widgetů", Icons.Default.Widgets) { Note("Klepnutím přidáte na plochu. Vzhled platí pro nové widgety, obsah každého upravíte zde nebo podržením na ploše."); Chips(Draw.BGS, bg) { Opt.put("widget:bg", it); App.scope.launch { Widgets.draw() } }
            Text("Krytí $op %", fontSize = 14.sp); Slider(op.toFloat(), { Opt.put("widget:kryti", it.toInt()) }, valueRange = 10f..100f, onValueChangeFinished = { App.scope.launch { Widgets.draw() } }) } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            var installed by remember { mutableStateOf(emptyList<Pair<Kind, Int>>()) }
            DisposableEffect(c) {
                val lifecycle = (c as? androidx.lifecycle.LifecycleOwner)?.lifecycle
                fun refresh() { installed = Draw.KINDS.flatMap { k -> Widgets.ids(k).map { k to it } } }
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
                }
                refresh()
                lifecycle?.addObserver(observer)
                onDispose { lifecycle?.removeObserver(observer) }
            }
            if (installed.isNotEmpty()) Card("Na ploše", Icons.Default.Widgets) {
                installed.forEach { (k, w) ->
                    TextButton(onClick = {
                        c.startActivity(Intent(c, WidgetConfig::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, w))
                    }) { Text("Upravit ${k.name} · #$w") }
                }
            }
        }
        for ((g, n) in listOf("zdravi" to "Zdraví", "displej" to "Digitální rovnováha")) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(n, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
            // malé vedle sebe, široké přes celou šířku
            val l = Draw.KINDS.filter { it.group == g }.sortedBy { it.w }
            items(l, key = { it.id }, span = { GridItemSpan(if (it.w == 2) 1 else 2) }) { k -> Column(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = "Přidat na plochu") { pin(k) }) { Preview(k, bg, op); Text(k.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp, top = 5.dp)); Text(k.desc, fontSize = 12.sp, color = Dim, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 6.dp).padding(bottom = 4.dp)) } }
        }
    }
}

@Composable
private fun Step(name: String, key: String, def: Int, step: Int, range: IntRange, text: (Int) -> String) { val v = Opt.int(key, def)
    fun set(x: Int) { Opt.put(key, x.coerceIn(range)); App.scope.launch { Widgets.draw(); Guard.show() } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), fontSize = 14.5.sp); IconButton(onClick = { set(v - step) }) { Icon(Icons.Default.Remove, "Méně", tint = Accent) }; Text(text(v), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp); IconButton(onClick = { set(v + step) }) { Icon(Icons.Default.Add, "Více", tint = Accent) } } }

@Composable
fun SettingsScreen() = Sub("Nastavení") {
    val c = LocalContext.current; val now = System.currentTimeMillis()
    Card("Vzhled", Icons.Default.Palette) {
        val cur = Opt.str("motiv", "dark")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { (PALETTES.map { it.key to it.label } + ("system" to "Systém")).forEach { (k, n) -> val p = PALETTES.firstOrNull { it.key == k }
            Column(Modifier.width(92.dp).clip(RoundedCornerShape(12.dp)).border(if (cur == k) 2.dp else 1.dp, if (cur == k) Accent else Border, RoundedCornerShape(12.dp)).clickable { Opt.put("motiv", k); App.scope.launch { Widgets.draw() } }.padding(7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (p == null) Brush.linearGradient(listOf(PALETTES[0].bg, PALETTES[0].bg, PALETTES[1].bg, PALETTES[1].bg)) else SolidColor(p.bg)).border(1.dp, Border, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Box(Modifier.width(40.dp).height(10.dp).clip(CircleShape).background(Brush.linearGradient((p ?: PALETTES[0]).let { listOf(it.accent, it.accent2) }))) }
                Text(n, fontSize = 11.5.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp)) } } }
    }
    Card("Denní cíle", Icons.Default.Flag, Draw.STEPS) {
        Step("Kroky", "cil:kroky", 8000, 500, 1000..50000) { Core.n(it) }; Step("Svižný pohyb", "cil:pohyb", 30, 5, 5..300) { "$it min" }; Step("Aktivní hodiny", "cil:hodiny", 10, 1, 1..18) { "$it h" }; Step("Spánek", "cil:spanek", 450, 15, 240..720) { Core.hhmm(it) + " h" }
        Step("Voda", "cil:voda", 2000, 100, 500..6000) { Core.d1(it / 1000.0) + " l" }; Step("Sklenice", "sklenice", 250, 10, 50..1000) { "$it ml" }; Step("Displej nejvýš", "cil:displej", 180, 15, 15..900) { Core.hhmm(it) + " h" }; Step("Odemčení nejvýš", "cil:odemceni", 60, 5, 5..300) { "$it×" }
        Step("Vaše výška", "vyska", 175, 1, 100..230) { if (Opt.int("vyska", 0) == 0) "nezadaná" else "$it cm" }
    }
    Card("Běh na pozadí", Icons.Default.Sync, Draw.STAND) {
        val at = Opt.long("obnoveno", 0); Note(if (at > 0) "Naposledy obnoveno ${Core.ago(at, now)} (${Core.clock(at)})." else "Zatím neproběhla žádná obnova.")
        Toggle("Služba s trvalým oznámením", Opt.bool("sluzba", true), "Obnoví widgety při každém rozsvícení displeje, počítá kroky a hlídá limity.") { Opt.put("sluzba", it); if (it) Guard.start() else Guard.stop() }
        Note("I bez ní widgety samy budí obnovu zhruba po 10 až 15 minutách.")
        if (Perm.free) Note("Běh na pozadí není omezený.", Ok) else { Note("Android smí aplikaci při šetření baterie uspat a widgety pak zůstanou staré.", Bad); OutlinedButton(onClick = { c.go(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true) }) { Text("Povolit běh bez omezení") } }
        Note("Telefony Xiaomi, Huawei, Honor, Samsung a další mají ještě vlastní omezení, například Automatické spouštění. HealthForge v něm povolte.")
        OutlinedButton(onClick = { c.go(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }) { Text("Nastavení aplikace v telefonu") }
    }
    HealthLink(true)
    Card("Upozornění", Icons.Default.Notifications, Draw.MOVE) {
        @Composable fun T(n: String, k: String, d: Boolean) = Toggle(n, Opt.bool("up:$k", d)) { Opt.put("up:$k", it) }
        T("Splněný cíl kroků", "cil", true); T("Vyčerpaný čas u displeje", "displej", true); T("Přehled minulého týdne", "tyden", true); T("Protáhnout se po hodině sezení", "pohyb", false); T("Pitný režim", "voda", false)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u -> if (u != null) Msg.show(if (runCatching { c.contentResolver.openOutputStream(u)!!.use { it.write(Data.csv().toByteArray()) } }.isSuccess) "Tabulka je uložená." else "Uložit se nepodařilo.") }
    Card("Údaje", Icons.Default.Storage) { Note("Všechno zůstává v telefonu. HealthForge nemá povolení k internetu, takže údaje nemůže nikam poslat."); OutlinedButton(onClick = { save.launch("HealthForge-${Core.day(now)}.csv") }) { Text("Uložit tabulku (CSV)") } }
    Note("HealthForge ${BuildConfig.VERSION_NAME} · Marek Chromý · GPL-3.0. Údaje jsou orientační, aplikace není zdravotnický prostředek.")
}

@Composable
private fun ContentEditor(id: String, fields: List<String>, change: (List<String>) -> Unit) {
    Text("Zobrazené údaje", fontWeight = FontWeight.SemiBold)
    if (WidgetContent.mainFields(id, fields).size > 2) Note("Pole se počítají zleva doprava, po řádcích. Výběrem obsazeného údaje prohodíte pozice.")
    WidgetContent.slots(id).forEachIndexed { index, slot ->
        if (!WidgetContent.showSlot(id, fields, index)) return@forEachIndexed
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(slot.label + " · " + WidgetContent.names.getValue(fields[index]), Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, "Vybrat")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                slot.choices.forEach { key ->
                    DropdownMenuItem(text = { Text(WidgetContent.names.getValue(key)) }, onClick = {
                        change(WidgetContent.choose(id, fields, index, key))
                        expanded = false
                    })
                }
            }
        }
    }
    TextButton(onClick = { change(WidgetContent.defaults(id)) }) { Text("Obnovit výchozí údaje") }
}

class WidgetConfig : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val w = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0); val back = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, w)
        setResult(Activity.RESULT_CANCELED, back)
        val cls = AppWidgetManager.getInstance(this).getAppWidgetInfo(w)?.provider?.className
        val kind = Draw.KINDS.firstOrNull { CLASSES.getValue(it.id).name == cls } ?: return finish()
        enableEdgeToEdge(); Perm.look()
        setContent { ForgeTheme(Opt.str("motiv", "dark")) {
            var bg by rememberSaveable { mutableStateOf(WidgetPrefs.bg(w)) }; var op by rememberSaveable { mutableFloatStateOf(WidgetPrefs.opacity(w).toFloat()) }; val dark = isDark(Opt.str("motiv", "dark"))
            var raw by rememberSaveable(w) { mutableStateOf(WidgetPrefs.content(w)) }
            val fields = WidgetContent.decode(kind.id, raw)
            DisposableEffect(dark) { bars(dark); onDispose {} }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.safeDrawingPadding()) { Page {
                Text(kind.name, fontWeight = FontWeight.Bold, fontSize = 22.sp); Preview(kind, bg, op.toInt(), fields)
                ContentEditor(kind.id, fields) { raw = it.joinToString(",") }
                Text("Podklad", fontWeight = FontWeight.SemiBold); Chips(Draw.BGS, bg) { bg = it }
                Text("Krytí ${op.toInt()} %", fontWeight = FontWeight.SemiBold); Slider(op, { op = it }, valueRange = 10f..100f)
                if (!Perm.free) { Note("Aby widget ukazoval čerstvá čísla, povolte běh na pozadí bez omezení.", Bad); OutlinedButton(onClick = { go(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true) }) { Text("Povolit běh na pozadí") } }
                Button(onClick = { WidgetPrefs.set(w, bg, op.toInt(), fields); App.scope.launch { Widgets.draw(listOf(w)); Widgets.wake(); Data.refresh() }; setResult(Activity.RESULT_OK, back); finish() }, Modifier.fillMaxWidth()) { Text("Uložit") }
            } } }
        } }
    }
    override fun onResume() { super.onResume(); Perm.look() }
}

/** Proč aplikace zdravotní údaje chce; otevírá ho Health Connect. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge()
        setContent { ForgeTheme(Opt.str("motiv", "dark")) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.safeDrawingPadding()) { Page {
            Text("Ochrana soukromí", fontWeight = FontWeight.Bold, fontSize = 22.sp)
            listOf("HealthForge čte kroky, vzdálenost, kalorie, patra, tep, variabilitu tepu, kyslík, spánek, váhu, výšku, tlak, teplotu, dýchání, VO₂ max, vodu a cvičení, aby je ukázal v aplikaci a ve widgetech, i když je zavřená.",
                "Do Health Connect zapisuje jen to, co v něm sami zadáte nebo zaznamenáte: vodu, váhu, tlak, tep a cvičení s trasou.", "Aplikace nemá povolení k internetu. Údaje zůstávají v telefonu, autor je nedostává a nejsou tu reklamy ani analytika.",
                "Povolení odvoláte kdykoli v Health Connect. Uložené kopie smažete vymazáním dat aplikace nebo odinstalováním.").forEach { Text(it) }
            Button(onClick = { finish() }) { Text("Zavřít") } } } } } }
    }
}
