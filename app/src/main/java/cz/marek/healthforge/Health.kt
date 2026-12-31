package cz.marek.healthforge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Pressure
import androidx.health.connect.client.units.Volume
import java.time.Duration
import java.time.Instant
import java.time.Period
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException

/** Propojení s Health Connect: čte, co tam zapisují hodinky a ostatní aplikace, a vrací tam vodu, váhu, tlak, tep a cvičení. */
object Health {
    private val READ: List<KClass<out Record>> = listOf(StepsRecord::class, DistanceRecord::class, ActiveCaloriesBurnedRecord::class, FloorsClimbedRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class,
        HeartRateVariabilityRmssdRecord::class, OxygenSaturationRecord::class, SleepSessionRecord::class, WeightRecord::class, HeightRecord::class, BloodPressureRecord::class, BodyTemperatureRecord::class,
        RespiratoryRateRecord::class, Vo2MaxRecord::class, HydrationRecord::class, ExerciseSessionRecord::class)
    private val WRITE: List<KClass<out Record>> = listOf(HydrationRecord::class, WeightRecord::class, BloodPressureRecord::class, HeartRateRecord::class, ExerciseSessionRecord::class, DistanceRecord::class, ActiveCaloriesBurnedRecord::class)

    val status: Int get() = runCatching { HealthConnectClient.getSdkStatus(App.ctx) }.getOrDefault(HealthConnectClient.SDK_UNAVAILABLE)
    val ready get() = fake != null || status == HealthConnectClient.SDK_AVAILABLE
    /** Náhradní klient pro testy. */
    var fake: HealthConnectClient? = null
    private val real by lazy { HealthConnectClient.getOrCreate(App.ctx) }
    private val client get() = fake ?: real
    var granted by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Poslední potíž srozumitelně, prázdné = v pořádku. */
    var problem by mutableStateOf("")
        private set

    private fun has(f: Int) = runCatching { client.features.getFeatureStatus(f) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE }.getOrDefault(false)
    /** Všechna povolení, která tenhle telefon umí. */
    fun wanted(): Set<String> = (READ.map { HealthPermission.getReadPermission(it) } + WRITE.map { HealthPermission.getWritePermission(it) } + HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE).toMutableSet().also {
        if (has(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)) it += HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        if (has(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)) it += HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
    }
    fun can(c: KClass<out Record>) = HealthPermission.getReadPermission(c) in granted
    private fun canWrite(c: KClass<out Record>) = HealthPermission.getWritePermission(c) in granted
    val connected get() = READ.any { can(it) }
    /** Pro widgety: stačí naposledy zjištěný stav, i když se povolení ještě nenačetla. */
    var connectedNow: Boolean
        get() = Opt.bool("hcOk", false)
        set(v) { if (v != connectedNow) Opt.put("hcOk", v) }
    val background get() = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted

    suspend fun check() {
        granted = if (ready) runCatching { client.permissionController.getGrantedPermissions() }.getOrElse { App.warn("povolení", it); granted } else emptySet()
        connectedNow = connected
    }

    private var denied = false
    /** Jedna část čtení: bez povolení prázdná, při chybě zůstanou poslední známé hodnoty. */
    private suspend fun <T> part(c: KClass<out Record>, none: T, old: T, f: suspend () -> T): T = if (!can(c)) none else try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        App.warn("Health Connect ${c.simpleName}", e); if (e is SecurityException) denied = true; old
    }

    private suspend inline fun <reified T : Record> list(from: Long, to: Long, most: Int = 1000, asc: Boolean = true): List<T> {
        val out = ArrayList<T>(); var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(T::class, TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to)), ascendingOrder = asc, pageSize = minOf(1000, most), pageToken = token))
            out += r.records; token = r.pageToken
        } while (token != null && out.size < most)
        return out
    }
    private suspend inline fun <reified T : Record> last(now: Long): T? = list<T>(now - 30 * Core.DAY, now, 1, false).firstOrNull()
    private suspend fun daily(m: androidx.health.connect.client.aggregate.AggregateMetric<*>, now: Long, days: Int, v: (androidx.health.connect.client.aggregate.AggregationResult) -> Double?): List<D> {
        val d = Core.date(now)
        return client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(m), TimeRangeFilter.between(d.minusDays(days - 1L).atStartOfDay(), d.plusDays(1).atStartOfDay()), Period.ofDays(1)))
            .mapNotNull { x -> v(x.result)?.let { D(x.startTime.toLocalDate().toString(), it) } }
    }

    /** Přečte dnešek; full = i měsíční přehledy. [o] jsou poslední známé hodnoty. */
    suspend fun read(o: Snap, now: Long, full: Boolean): Snap {
        check()
        if (!ready || !connected) return o.copy(steps = 0, hours = List(24) { 0 }, m = 0.0, mEst = true, kcal = 0, kcalEst = true, floors = 0, active = 0, days = emptyList(), hr = null, hrDay = emptyList(), hrMin = 0, hrMax = 0, rest = 0, rests = emptyList(),
            ox = null, oxs = emptyList(), hrv = null, hrvs = emptyList(), nights = emptyList(), weights = emptyList(), height = 0.0, bp = null, temp = null, breath = null, vo2 = null, water = 0, waters = emptyList(), workouts = emptyList())
        denied = false
        val start = Core.startOf(now); val month = start - 29 * Core.DAY
        val day = TimeRangeFilter.between(Instant.ofEpochMilli(start), Instant.ofEpochMilli(now))
        var s = o
        val hours = part(StepsRecord::class, List(24) { 0 }, o.hours) {
            val h = IntArray(24)
            client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(StepsRecord.COUNT_TOTAL), day, Duration.ofHours(1))).forEach { h[Core.hour(it.startTime.toEpochMilli())] += (it.result[StepsRecord.COUNT_TOTAL] ?: 0).toInt() }
            h.toList()
        }
        val m = part(DistanceRecord::class, null, o.m.takeIf { !o.mEst }) { client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), day))[DistanceRecord.DISTANCE_TOTAL]?.inMeters }
        val kcal = part(ActiveCaloriesBurnedRecord::class, null, o.kcal.takeIf { !o.kcalEst }) { client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), day))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.toInt() }
        s = s.copy(steps = hours.sum(), hours = hours, m = m ?: 0.0, mEst = m == null, kcal = kcal ?: 0, kcalEst = kcal == null,
            floors = part(FloorsClimbedRecord::class, 0, o.floors) { (client.aggregate(AggregateRequest(setOf(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL), day))[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL] ?: 0.0).toInt() })
        // tep: denní křivka po deseti minutách a poslední měření
        s = part(HeartRateRecord::class, s.copy(hr = null, hrDay = emptyList(), hrMin = 0, hrMax = 0), s) {
            val l = client.aggregateGroupByDuration(AggregateGroupByDurationRequest(setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX), day, Duration.ofMinutes(10)))
            val new = last<HeartRateRecord>(now)?.samples?.maxByOrNull { it.time }
            s.copy(hr = new?.let { P(it.time.toEpochMilli(), it.beatsPerMinute.toDouble()) }, hrDay = l.mapNotNull { x -> x.result[HeartRateRecord.BPM_AVG]?.let { P(x.startTime.toEpochMilli(), it.toDouble()) } },
                hrMin = l.mapNotNull { it.result[HeartRateRecord.BPM_MIN] }.minOrNull()?.toInt() ?: 0, hrMax = l.mapNotNull { it.result[HeartRateRecord.BPM_MAX] }.maxOrNull()?.toInt() ?: 0)
        }
        s = s.copy(ox = part(OxygenSaturationRecord::class, null, o.ox) { last<OxygenSaturationRecord>(now)?.let { P(it.time.toEpochMilli(), it.percentage.value) } },
            water = part(HydrationRecord::class, 0, o.water) { (client.aggregate(AggregateRequest(setOf(HydrationRecord.VOLUME_TOTAL), TimeRangeFilter.between(Instant.ofEpochMilli(start), Instant.ofEpochMilli(start + Core.DAY))))[HydrationRecord.VOLUME_TOTAL]?.inMilliliters ?: 0.0).toInt() })
        if (full) {
            s = s.copy(
                days = part(StepsRecord::class, emptyList(), o.days) { daily(StepsRecord.COUNT_TOTAL, now, 30) { it[StepsRecord.COUNT_TOTAL]?.toDouble() } },
                rests = part(RestingHeartRateRecord::class, emptyList(), o.rests) { daily(RestingHeartRateRecord.BPM_AVG, now, 30) { it[RestingHeartRateRecord.BPM_AVG]?.toDouble() } },
                oxs = part(OxygenSaturationRecord::class, emptyList(), o.oxs) { list<OxygenSaturationRecord>(now - 7 * Core.DAY, now, 1000, false).reversed().map { P(it.time.toEpochMilli(), it.percentage.value) } },
                hrvs = part(HeartRateVariabilityRmssdRecord::class, emptyList(), o.hrvs) { list<HeartRateVariabilityRmssdRecord>(month, now, 1000, false).reversed().groupBy { Core.day(it.time.toEpochMilli()) }.values.map { g -> P(g.last().time.toEpochMilli(), g.sumOf { it.heartRateVariabilityMillis } / g.size) } },
                nights = part(SleepSessionRecord::class, emptyList(), o.nights) { nights(list(month - Core.DAY, now)) },
                weights = part(WeightRecord::class, emptyList(), o.weights) { list<WeightRecord>(now - 365 * Core.DAY, now).map { P(it.time.toEpochMilli(), it.weight.inKilograms) } },
                height = part(HeightRecord::class, 0.0, o.height) { list<HeightRecord>(now - 3650 * Core.DAY, now, 1, false).firstOrNull()?.height?.inMeters ?: 0.0 },
                bp = part(BloodPressureRecord::class, null, o.bp) { last<BloodPressureRecord>(now)?.let { Rec("", "tlak", it.time.toEpochMilli(), it.systolic.inMillimetersOfMercury, it.diastolic.inMillimetersOfMercury, true) } },
                temp = part(BodyTemperatureRecord::class, null, o.temp) { last<BodyTemperatureRecord>(now)?.let { P(it.time.toEpochMilli(), it.temperature.inCelsius) } },
                breath = part(RespiratoryRateRecord::class, null, o.breath) { last<RespiratoryRateRecord>(now)?.let { P(it.time.toEpochMilli(), it.rate) } },
                vo2 = part(Vo2MaxRecord::class, null, o.vo2) { last<Vo2MaxRecord>(now)?.let { P(it.time.toEpochMilli(), it.vo2MillilitersPerMinuteKilogram) } },
                waters = part(HydrationRecord::class, emptyList(), o.waters) { daily(HydrationRecord.VOLUME_TOTAL, now, 30) { it[HydrationRecord.VOLUME_TOTAL]?.inMilliliters } },
                workouts = part(ExerciseSessionRecord::class, emptyList(), o.workouts.filter { !it.own }) { sports(o, month, now) })
            s = s.copy(hrv = s.hrvs.lastOrNull(), rest = s.rests.lastOrNull()?.v?.toInt() ?: 0)
        }
        // svižné minuty z podrobných záznamů kroků a ze cvičení
        s = s.copy(active = part(StepsRecord::class, 0, o.active) {
            Core.activeMinutes(list<StepsRecord>(start, now, 5000).map { Triple(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.count) }, s.workouts.filter { it.to > start }.map { it.from to it.to }, start)
        })
        problem = if (denied && !background) "Health Connect nedovolil čtení na pozadí. Povolte „Přístup k údajům na pozadí“." else if (denied) "Health Connect čtení odmítl, zkontrolujte povolení." else ""
        return s
    }

    /** Pro každý den nejdelší spánek; kratší záznamy (zdřímnutí nebo kopie z jiné aplikace) se nepočítají. */
    private fun nights(l: List<SleepSessionRecord>) = l.map { r ->
        Night(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), r.stages.mapNotNull { s -> when (s.stage) {
            SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> 0
            SleepSessionRecord.STAGE_TYPE_REM -> 1; SleepSessionRecord.STAGE_TYPE_LIGHT, SleepSessionRecord.STAGE_TYPE_SLEEPING -> 2; SleepSessionRecord.STAGE_TYPE_DEEP -> 3; else -> null
        }?.let { Seg(it, s.startTime.toEpochMilli(), s.endTime.toEpochMilli()) } })
    }.groupBy { it.day }.values.map { g -> g.maxByOrNull { it.to - it.from + if (it.segs.isNotEmpty()) 1 else 0 }!! }.sortedBy { it.from }

    private suspend fun sports(o: Snap, from: Long, now: Long): List<Wo> {
        val known = o.workouts.associateBy { it.id }
        val mine = Data.workouts().map { it.id }.toSet()
        return list<ExerciseSessionRecord>(from, now, 200, false).filter { it.metadata.clientRecordId !in mine }.take(60).map { r ->
            val id = r.metadata.id
            known[id]?.takeIf { it.to == r.endTime.toEpochMilli() } ?: run {
                val a = runCatching { client.aggregate(AggregateRequest(buildSet { if (can(DistanceRecord::class)) add(DistanceRecord.DISTANCE_TOTAL); if (can(ActiveCaloriesBurnedRecord::class)) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) }, TimeRangeFilter.between(r.startTime, r.endTime))) }.getOrNull()
                Wo(id, Core.SPORTS.firstOrNull { it.hc == r.exerciseType }?.id ?: "other", r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), a?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters ?: 0.0, a?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.toInt() ?: 0)
            }
        }
    }

    // ------------------------------------------------ zápis
    private val phone get() = Device(Device.TYPE_PHONE, android.os.Build.MANUFACTURER, android.os.Build.MODEL)
    private fun off(t: Instant) = Core.zone.rules.getOffset(t)

    /** Zapíše jeden ruční záznam. Stejné id zápis nezdvojí. */
    suspend fun write(r: Rec): Boolean {
        if (!ready) return false
        val t = Instant.ofEpochMilli(r.t); val meta = Metadata.manualEntry(r.id, 1, phone)
        val x: Record = when (r.kind) {
            "voda" -> HydrationRecord(t, off(t), t.plusSeconds(1), off(t), Volume.milliliters(r.v), meta)
            "vaha" -> WeightRecord(t, off(t), Mass.kilograms(r.v), meta)
            "tlak" -> BloodPressureRecord(t, off(t), meta, Pressure.millimetersOfMercury(r.v), Pressure.millimetersOfMercury(r.v2))
            "tep" -> HeartRateRecord(t, off(t), t.plusSeconds(1), off(t), listOf(HeartRateRecord.Sample(t, r.v.toLong())), meta)
            else -> return false
        }
        if (!canWrite(x::class)) return false
        return try { client.insertRecords(listOf(x)); true } catch (e: CancellationException) { throw e } catch (e: Exception) { App.warn("zápis ${r.kind}", e); false }
    }

    suspend fun delete(r: Rec) {
        val c: KClass<out Record> = when (r.kind) { "voda" -> HydrationRecord::class; "vaha" -> WeightRecord::class; "tlak" -> BloodPressureRecord::class; else -> HeartRateRecord::class }
        runCatching { client.deleteRecords(c, emptyList(), listOf(r.id)) }.onFailure { App.warn("mazání", it) }
    }

    suspend fun write(w: Wo): Boolean {
        if (!ready || !canWrite(ExerciseSessionRecord::class)) return false
        val a = Instant.ofEpochMilli(w.from); val b = Instant.ofEpochMilli(maxOf(w.to, w.from + 1000))
        fun meta(x: String) = Metadata.activelyRecorded(phone, w.id + x, 1)
        // body trasy musí ležet uvnitř cvičení a mít rostoucí čas
        val route = if (HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted && w.path.size > 1) ExerciseRoute(w.path.mapIndexed { i, p -> ExerciseRoute.Location(a.plusMillis((b.toEpochMilli() - a.toEpochMilli() - 1) * i / w.path.size), p.first, p.second) }) else null
        return try {
            val l = arrayListOf<Record>(if (route != null) ExerciseSessionRecord(a, off(a), b, off(b), meta(""), Core.sport(w.type).hc, Core.sport(w.type).name, null, emptyList(), emptyList(), route) else ExerciseSessionRecord(a, off(a), b, off(b), meta(""), Core.sport(w.type).hc, Core.sport(w.type).name))
            if (w.m > 0 && canWrite(DistanceRecord::class)) l += DistanceRecord(a, off(a), b, off(b), Length.meters(w.m), meta("-m"))
            if (w.kcal > 0 && canWrite(ActiveCaloriesBurnedRecord::class)) l += ActiveCaloriesBurnedRecord(a, off(a), b, off(b), Energy.kilocalories(w.kcal.toDouble()), meta("-k"))
            client.insertRecords(l); true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { App.warn("zápis cvičení", e); false }
    }
    suspend fun delete(w: Wo) {
        runCatching { client.deleteRecords(ExerciseSessionRecord::class, emptyList(), listOf(w.id)); client.deleteRecords(DistanceRecord::class, emptyList(), listOf(w.id + "-m")); client.deleteRecords(ActiveCaloriesBurnedRecord::class, emptyList(), listOf(w.id + "-k")) }.onFailure { App.warn("mazání cvičení", it) }
    }
}
