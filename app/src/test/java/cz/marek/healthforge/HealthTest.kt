package cz.marek.healthforge

import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.aggregate.AggregationResultGroupedByPeriod
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.*
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.health.connect.client.testing.AggregationResult
import androidx.health.connect.client.testing.FakeHealthConnectClient
import androidx.health.connect.client.testing.FakePermissionController
import androidx.health.connect.client.testing.stubs.Stub
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.*
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Čtení a zápis přes Health Connect proti testovacímu klientovi od Googlu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HealthTest {
    init { val h = Instant.now().atZone(ZoneOffset.UTC).hour; val o = (15 - h).let { if (it < -11) it + 24 else it }; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT%+03d:00".format(o))) }
    private val now = System.currentTimeMillis(); private val a = Core.startOf(now)
    private val perms = FakePermissionController(false); private val hc = FakeHealthConnectClient(permissionController = perms)
    private val watch = Metadata.autoRecorded(Device(Device.TYPE_WATCH)); private val z: ZoneOffset get() = ZoneId.systemDefault().rules.getOffset(Instant.now())
    private fun i(t: Long) = Instant.ofEpochMilli(t)
    private fun <A, B : Any> stub(f: (A) -> B) = object : Stub<A, B> { override fun next(request: A): B = f(request) }
    private val all = listOf(StepsRecord::class, DistanceRecord::class, HeartRateRecord::class, OxygenSaturationRecord::class, SleepSessionRecord::class, WeightRecord::class, HydrationRecord::class, ExerciseSessionRecord::class, ActiveCaloriesBurnedRecord::class).map { HealthPermission.getReadPermission(it) } +
        listOf(HydrationRecord::class, WeightRecord::class, BloodPressureRecord::class, HeartRateRecord::class, ExerciseSessionRecord::class, DistanceRecord::class, ActiveCaloriesBurnedRecord::class).map { HealthPermission.getWritePermission(it) } + HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE

    @Before fun up() {
        Health.fake = hc; perms.replaceGrantedPermissions(all.toSet())
        hc.overrides.aggregate = stub { AggregationResult(metrics = mapOf(DistanceRecord.DISTANCE_TOTAL to Length.meters(3210.0), HydrationRecord.VOLUME_TOTAL to Volume.milliliters(750.0), ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL to Energy.kilocalories(220.0))) }
        hc.overrides.aggregateGroupByDuration = stub { r -> if (r.toString().isEmpty()) emptyList() else listOf(AggregationResultGroupedByDuration(AggregationResult(metrics = mapOf(StepsRecord.COUNT_TOTAL to 1500L, HeartRateRecord.BPM_AVG to 70L, HeartRateRecord.BPM_MIN to 61L, HeartRateRecord.BPM_MAX to 99L)), i(a + 8 * Core.HOUR), i(a + 9 * Core.HOUR), z)) }
        val d = LocalDate.parse(Core.day(now)).atStartOfDay()
        hc.overrides.aggregateGroupByPeriod = stub { listOf(AggregationResultGroupedByPeriod(AggregationResult(metrics = mapOf(StepsRecord.COUNT_TOTAL to 9100L, HydrationRecord.VOLUME_TOTAL to Volume.milliliters(1900.0))), d.minusDays(1), d)) }
    }
    @After fun down() { Health.fake = null }

    @Test fun cteni() = runBlocking {
        hc.insertRecords(listOf(
            StepsRecord(i(a + 8 * Core.HOUR), z, i(a + 8 * Core.HOUR + 600_000), z, 1100, watch),
            HeartRateRecord(i(a + 9 * Core.HOUR), z, i(a + 9 * Core.HOUR + 60_000), z, listOf(HeartRateRecord.Sample(i(a + 9 * Core.HOUR), 66), HeartRateRecord.Sample(i(a + 9 * Core.HOUR + 30_000), 71)), watch),
            OxygenSaturationRecord(i(a + 3 * Core.HOUR), z, Percentage(96.0), watch), WeightRecord(i(a + 7 * Core.HOUR), z, Mass.kilograms(81.5), watch),
            SleepSessionRecord(i(a - Core.HOUR), z, i(a + 6 * Core.HOUR), z, watch, stages = listOf(SleepSessionRecord.Stage(i(a - Core.HOUR), i(a + 3 * Core.HOUR), SleepSessionRecord.STAGE_TYPE_LIGHT), SleepSessionRecord.Stage(i(a + 3 * Core.HOUR), i(a + 5 * Core.HOUR), SleepSessionRecord.STAGE_TYPE_DEEP), SleepSessionRecord.Stage(i(a + 5 * Core.HOUR), i(a + 6 * Core.HOUR), SleepSessionRecord.STAGE_TYPE_AWAKE))),
            SleepSessionRecord(i(a + 13 * Core.HOUR), z, i(a + 13 * Core.HOUR + 1_200_000), z, watch),
            ExerciseSessionRecord(i(a + 10 * Core.HOUR), z, i(a + 10 * Core.HOUR + 1_800_000), z, watch, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)))
        val s = Health.read(Snap(), now, true)
        assertEquals("", Health.problem); assertTrue(Health.connected); assertEquals(1500, s.steps); assertEquals(1500, s.hours[8]); assertEquals(3210.0, s.m, .1); assertFalse(s.mEst); assertEquals(220, s.kcal); assertEquals(750, s.water)
        assertEquals(71.0, s.hr!!.v, 0.0); assertEquals(61, s.hrMin); assertEquals(99, s.hrMax); assertEquals(96.0, s.ox!!.v, 0.0); assertEquals(81.5, s.weight!!.v, .001)
        val n = s.night(now)!!; assertEquals("zdřímnutí noc nepřebije", 360, n.min); assertEquals(120, n.part(3)); assertEquals(60, n.awake)
        assertEquals("run", s.workouts.single().type); assertEquals(3210.0, s.workouts[0].m, .1); assertEquals("svižné kroky a běh", 40, s.active); assertEquals(9100.0, s.days.single().v, 0.0)
    }

    @Test fun zapis() = runBlocking {
        for (r in listOf(Rec("v1", "voda", now, 250.0), Rec("k1", "vaha", now, 80.0), Rec("t1", "tlak", now, 121.0, 80.0), Rec("h1", "tep", now, 64.0))) assertTrue(r.kind, Health.run { check(); write(r) })
        assertTrue("stejný zápis podruhé", Health.write(Rec("v1", "voda", now, 250.0)))
        val f = TimeRangeFilter.between(i(a - Core.DAY), i(now + Core.HOUR))
        assertEquals(1, hc.readRecords(ReadRecordsRequest(HydrationRecord::class, f)).records.size); assertEquals(121.0, hc.readRecords(ReadRecordsRequest(BloodPressureRecord::class, f)).records.single().systolic.inMillimetersOfMercury, 0.0)
        val w = sample(now).workouts[0].copy(id = "hf-1", own = true); assertTrue(Health.write(w)); val e = hc.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, f)).records.single()
        assertEquals(121, (e.exerciseRouteResult as ExerciseRouteResult.Data).exerciseRoute.route.size); assertEquals("hf-1", e.metadata.clientRecordId)
        Health.delete(w); Health.delete(Rec("v1", "voda", now, 250.0)); assertEquals(0, hc.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, f)).records.size); assertEquals(0, hc.readRecords(ReadRecordsRequest(HydrationRecord::class, f)).records.size)
    }

    /** Když systém čtení na pozadí odmítne, ve widgetech zůstanou poslední známé hodnoty. */
    @Test fun odmitnutoNaPozadi() = runBlocking {
        val old = Codec.today(sample(now), Core.day(now)); fun no(): Nothing = throw SecurityException("na pozadí ne")
        hc.overrides.aggregate = stub { no() }; hc.overrides.aggregateGroupByDuration = stub { no() }; hc.overrides.aggregateGroupByPeriod = stub { no() }; hc.overrides.readRecords = stub { no() }
        val s = Health.read(old, now, true); assertEquals(old.steps, s.steps); assertEquals(old.hr, s.hr); assertEquals(old.nights, s.nights); assertEquals(old.weights, s.weights); assertTrue(Health.problem.contains("na pozadí"))
    }
    @Test fun bezPovoleni() = runBlocking { perms.replaceGrantedPermissions(emptySet()); val s = Health.read(sample(now), now, true); assertFalse(Health.connected); assertNull(s.hr); assertEquals(0, s.steps); assertFalse(Health.write(Rec("x", "voda", now, 200.0))) }
    /** Voda se po odeslání nesmí počítat dvakrát: jednou z telefonu a podruhé z Health Connect. */
    @Test fun vodaJednou() = runBlocking { Data.add("voda", 250.0); repeat(60) { if (!Data.records("voda").last().synced) Thread.sleep(50) }; assertTrue(Data.records("voda").last().synced); Data.refresh(true); assertEquals(750, Data.snap.water) }
}
