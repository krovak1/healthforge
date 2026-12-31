package cz.marek.healthforge

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Kde se uživatel v aplikaci nachází. */
object Nav {
    val TABS = listOf("home" to "Domů", "health" to "Zdraví", "well" to "Digitální rovnováha", "sport" to "Cvičení", "widgets" to "Widgety")
    val DETAILS = listOf("steps", "hr", "ox", "sleep", "weight", "water", "bp", "hrv")
    var tab by mutableStateOf("home")
    var detail by mutableStateOf("")
    var workout by mutableStateOf<Wo?>(null)
    var settings by mutableStateOf(false)
    var breath by mutableStateOf(false)
    var crash by mutableStateOf<String?>(null)
    fun go(k: String) { settings = false; workout = null; breath = false; if (k in DETAILS) detail = k else if (TABS.any { it.first == k }) { detail = ""; tab = k } }
    fun atHome() = tab == "home" && detail.isEmpty() && !settings && workout == null && !breath
    fun back() { when { breath -> breath = false; settings -> settings = false; workout != null -> workout = null; detail.isNotEmpty() -> detail = ""; else -> tab = "home" } }
}

/** Ikony stavového řádku čitelné na světlém i tmavém motivu aplikace, ať je telefon přepnutý jakkoli. */
fun ComponentActivity.bars(dark: Boolean) = Color.TRANSPARENT.let { t -> (if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)).let { enableEdgeToEdge(it, it) } }

class MainActivity : ComponentActivity() {
    private var clock: Job? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (b == null) { Nav.crash = App.crashFile().takeIf { it.exists() }?.readText(); open(intent) }
        Workout.restore()
        enableEdgeToEdge()
        setContent {
            val mode = Opt.str("motiv", "dark"); val dark = isDark(mode)
            DisposableEffect(dark) { bars(dark); onDispose {} }
            ForgeTheme(mode) { Root() }
        }
    }
    private fun open(i: Intent?) { i?.getStringExtra("karta")?.let { Nav.go(it) }; i?.removeExtra("karta") }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }

    override fun onStart() {
        super.onStart()
        Perm.look()
        Widgets.wake()
        clock?.cancel()
        // otevřená aplikace se obnovuje sama
        clock = App.scope.launch { var full = true; while (true) { Data.refresh(full); full = false; Perm.look(); delay(30_000) } }
    }
    override fun onStop() { clock?.cancel(); super.onStop() }
}

/** Povolení a přístupy, které aplikace potřebuje; stav se po návratu z nastavení zjistí znovu. */
object Perm {
    var usage by mutableStateOf(false); var steps by mutableStateOf(false); var notes by mutableStateOf(false); var free by mutableStateOf(false); var over by mutableStateOf(false); var dnd by mutableStateOf(false); var place by mutableStateOf(false)
    fun look() { App.ui { usage = Digital.allowed; steps = Steps.allowed; notes = Notes.allowed; free = Work.free(); over = Block.allowed; dnd = Bed.allowed; place = Workout.gps } }
    val STEPS = if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACTIVITY_RECOGNITION else ""
    val NOTES = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else ""
}
