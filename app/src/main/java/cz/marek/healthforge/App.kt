package cz.marek.healthforge

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Společné součásti aplikace. Pád zapíše do crash.txt a příští spuštění chybu ukáže. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ctx = this
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                crashFile().writeText("HealthForge ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\nČas: ${java.util.Date()}\n" +
                    "Zařízení: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nVlákno: ${t.name}\n\n" + e.stackTraceToString().take(60_000))
            }
            previous?.uncaughtException(t, e)
        }
        Opt.init(this)
        Data.load()
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel("beh", "Trvalé oznámení s kroky", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            NotificationChannel("cviceni", "Probíhající cvičení", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            NotificationChannel("zdravi", "Cíle a připomínky zdraví", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("rovnovaha", "Digitální rovnováha", NotificationManager.IMPORTANCE_HIGH)))
        Work.plan()
    }

    companion object {
        lateinit var ctx: App
        /** Práce, která má běžet, i když se obrazovka zavře. Nečekaná chyba na pozadí aplikaci neshodí. */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> warn("práce na pozadí", e) })
        private val main = Handler(Looper.getMainLooper())
        fun ui(f: () -> Unit) { main.post(f) }
        fun file(n: String) = File(ctx.filesDir, n)
        fun crashFile() = file("crash.txt")
        fun warn(s: String, e: Throwable? = null) { Log.w("HealthForge", s, e) }
    }
}

/** Nastavení. Obrazovky, které ho čtou, se po změně samy překreslí. */
object Opt {
    private lateinit var p: android.content.SharedPreferences
    private var rev by mutableIntStateOf(0)
    fun init(c: Context) { p = c.getSharedPreferences("healthforge", Context.MODE_PRIVATE) }

    fun str(k: String, d: String = ""): String { rev; return p.getString(k, d) ?: d }
    fun int(k: String, d: Int): Int { rev; return p.getInt(k, d) }
    fun long(k: String, d: Long): Long { rev; return p.getLong(k, d) }
    fun bool(k: String, d: Boolean): Boolean { rev; return p.getBoolean(k, d) }
    fun put(k: String, v: Any?) {
        p.edit().apply { when (v) { null -> remove(k); is String -> putString(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); is Boolean -> putBoolean(k, v); else -> error("typ $k") } }.apply()
        if (Looper.myLooper() == Looper.getMainLooper()) rev++ else App.ui { rev++ }
    }
    fun keys(start: String): List<String> { rev; return p.all.keys.filter { it.startsWith(start) } }
    /** Udělá se nejvýš jednou za den. */
    fun daily(k: String, now: Long = System.currentTimeMillis()): Boolean { val d = Core.day(now); if (str("den:$k") == d) return false; put("den:$k", d); return true }

    val goals get() = Goals(int("cil:kroky", 8000), int("cil:pohyb", 30), int("cil:hodiny", 10), int("cil:spanek", 450), int("cil:voda", 2000), int("cil:displej", 180), int("cil:odemceni", 60))
    val kg: Double get() = Data.snap.weight?.v ?: 75.0
}

/** Krátká zpráva dole na obrazovce. */
object Msg { var text by mutableStateOf<String?>(null); fun show(s: String) { App.ui { text = s } } }
