package cz.marek.healthforge

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Kroky z čidla telefonu. Fungují i bez hodinek a bez Health Connect; čidlo počítá samo, i když aplikace neběží. */
object Steps : SensorEventListener {
    private val man get() = App.ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? get() = man.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    val exists get() = sensor != null
    val allowed get() = Build.VERSION.SDK_INT < 29 || App.ctx.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    private var wait: CompletableDeferred<Unit>? = null
    private var lasting = false

    fun hours(day: String): IntArray = Opt.str("kroky:$day").split(',').mapNotNull { it.toIntOrNull() }.let { l -> IntArray(24) { l.getOrElse(it) { 0 } } }
    fun days(): List<D> = Opt.keys("kroky:").sorted().map { k -> k.substringAfter(':').let { D(it, hours(it).sum().toDouble()) } }

    /** Trvalý odběr pro službu na pozadí. */
    fun start() { if (!allowed || lasting) return; sensor?.let { lasting = man.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, 60_000_000) } }
    fun stop() { if (lasting) { lasting = false; man.unregisterListener(this) } }

    /** Jedno čtení čidla, třeba z obnovy přes widget. */
    suspend fun read() {
        val s = sensor ?: return
        if (!allowed) return
        val w = CompletableDeferred<Unit>().also { wait = it }
        if (lasting) man.flush(this)
        val once = object : SensorEventListener { override fun onSensorChanged(e: SensorEvent) = this@Steps.onSensorChanged(e); override fun onAccuracyChanged(s: Sensor?, a: Int) {} }
        man.registerListener(once, s, SensorManager.SENSOR_DELAY_FASTEST)
        withTimeoutOrNull(1500) { w.await() }
        man.unregisterListener(once)
    }

    override fun onSensorChanged(e: SensorEvent) { add(e.values[0].toLong(), System.currentTimeMillis()); wait?.complete(Unit) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    @Synchronized
    fun add(counter: Long, now: Long) {
        val last = Opt.long("cidlo", -1); val at = Opt.long("cidloCas", now)
        var plus = Core.stepDelta(last, counter)
        Opt.put("cidlo", counter); Opt.put("cidloCas", now)
        if (plus <= 0) return
        val today = Core.startOf(now)
        // čtení přes půlnoc: dnešku patří jen poměrná část
        if (at < today) { val part = (plus * (now - today).toDouble() / (now - at)).toLong(); save(Core.day(at), Core.hour(at), plus - part); plus = part }
        save(Core.day(now), Core.hour(now), plus)
        Workout.steps(plus.toInt())
    }
    private fun save(day: String, hour: Int, n: Long) {
        if (n <= 0) return
        val h = hours(day); h[hour] += n.toInt(); Opt.put("kroky:$day", h.joinToString(","))
        Opt.keys("kroky:").sorted().dropLast(400).forEach { Opt.put(it, null) }
    }
}
