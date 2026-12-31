package cz.marek.healthforge

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Nakreslí widgety a obrazovky se smyšlenými údaji a vyzkouší cesty obnovy. Obrázky ukládá do složky z vlastnosti „obrazky“. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "cs-rCZ-w411dp-h891dp-420dpi")
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val out = System.getProperty("obrazky").orEmpty()
    // pásmo, ve kterém je právě po třetí odpoledne, aby denní údaje seděly k hodinám
    init { val h = java.time.Instant.now().atZone(java.time.ZoneOffset.UTC).hour; val o = (15 - h).let { if (it < -11) it + 24 else it }; java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT%+03d:00".format(o))) }
    private val now = System.currentTimeMillis()
    private fun save(b: Bitmap, n: String) { if (out.isNotEmpty()) File(out, "$n.png").also { it.parentFile!!.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Before fun data() { Opt.put("hcOk", true); Data.fake(sample(now), sampleDigi(now)); Perm.usage = true; Perm.steps = true; Perm.notes = true; Perm.free = true; Perm.over = true; Opt.put("bezPruvodce", true); Opt.put("obnoveno", System.currentTimeMillis()) }

    private fun draw(k: Kind, bg: String, w: Float, h: Float, op: Int = 100, pal: Pal = PALETTES[0], s: Snap = sample(now), d: Digi = sampleDigi(now), z: Float = 2f) = BitmapPen(w, h, z).also { Widgets.paint(k.id, it, Widgets.look(bg, op, pal), WData(s, d, Goals(), now, if (bg == "barva") now + 20 * 60_000 else 0), pal) }.bitmap!!

    @Test fun volbyWidgetu() {
        val data = WData(sample(now), sampleDigi(now), Goals(), now)
        val empty = WData(Snap(), Digi(allowed = false), Goals(), now)
        val look = Widgets.look("tmavy", 100)
        for (k in Draw.KINDS) {
            val defaults = WidgetContent.defaults(k.id)
            assertTrue(k.id, defaults.isNotEmpty())
            assertEquals(defaults, WidgetContent.decode(k.id, ""))
            assertEquals(defaults, WidgetContent.decode(k.id, "unknown"))
            WidgetContent.slots(k.id).forEachIndexed { i, slot ->
                assertTrue(slot.initial in slot.choices)
                for (key in slot.choices) {
                    assertTrue(key, key in WidgetContent.names)
                    val selected = WidgetContent.choose(k.id, defaults, i, key)
                    assertEquals(key, selected[i])
                    assertEquals(selected, WidgetContent.decode(k.id, selected.joinToString(",")))
                    for (d in listOf(data, empty)) {
                        val pen = BitmapPen(k.w * 80f, k.h * 74f, .5f)
                        Draw.paint(k.id, pen, look, d, selected)
                        Draw.summary(k.id, d, selected)
                        pen.bitmap?.recycle()
                    }
                }
            }
        }
    }

    @Test fun rozlozeniKaret() {
        for ((tab, ids) in Dashboard.layouts) {
            assertEquals(ids, Dashboard.decode(tab, ""))
            assertTrue(ids.all { Dashboard.label(tab, it).isNotBlank() })
            val custom = ids.reversed().mapIndexed { i, id -> if (i == 1) "-$id" else id }
            assertEquals(custom, Dashboard.decode(tab, custom.joinToString(",") + ",unknown," + ids.first()))
            assertEquals(ids, Dashboard.decode(tab, ids.joinToString(",") { "-$it" }))
        }
    }

    @Test fun volitelneKruhy() {
        val old = listOf("hr", "steps", "weight", "ox")
        val keys = WidgetContent.decode("z_radek", old.joinToString(","))
        assertEquals(old, WidgetContent.mainFields("z_radek", keys))
        assertTrue(WidgetContent.ringFields("z_radek", keys).isEmpty())
        for (id in listOf("z_radek", "d_radek", "z_graf", "d_hodiny")) {
            val defaults = WidgetContent.defaults(id)
            val enabled = WidgetContent.choose(id, defaults, defaults.size - 4, "ringsOn")
            val custom = WidgetContent.choose(id, enabled, enabled.lastIndex, "water")
            assertEquals(listOf("steps", "active", "water"), WidgetContent.ringFields(id, custom))
            assertEquals(custom, WidgetContent.decode(id, custom.joinToString(",")))
            val d = WData(sample(now), sampleDigi(now), Goals(), now)
            fun image(keys: List<String>) = BitmapPen(320f, if (id.endsWith("radek")) 62f else 150f, 1f).also {
                Draw.paint(id, it, Look(), d, keys)
            }.bitmap!!
            assertFalse(image(defaults).sameAs(image(custom)))
        }
    }

    @Test fun nezavisleKopie() {
        val original = WidgetContent.defaults("z_radek")
        val swapped = WidgetContent.choose("z_radek", original, 0, "hr")
        assertEquals(listOf("hr", "steps", "sleep", "water"), WidgetContent.mainFields("z_radek", swapped))
        assertEquals(original, WidgetContent.decode("z_radek", "hr,hr,sleep,water"))
        WidgetPrefs.set(801, "tmavy", 80, swapped)
        WidgetPrefs.set(802, "svetly", 100, original)
        assertEquals(swapped, WidgetContent.decode("z_radek", WidgetPrefs.content(801)))
        WidgetPrefs.forget(801)
        assertEquals("", WidgetPrefs.content(801))
        assertEquals(original.joinToString(","), WidgetPrefs.content(802))
        WidgetPrefs.forget(802)
    }

    @Test fun nahledy() { for (k in Draw.KINDS) save(draw(k, "tmavy", if (k.w == 4) 320f else 152f, if (k.h == 1) 68f else if (k.h == 2) 152f else if (k.h == 3) 236f else 320f), "nahledy/nahled_${k.id}") }

    @Test fun prehledy() {
        val pal = mapOf("tmavy" to 0, "svetly" to 1, "sklo" to 0, "barva" to 0, "motiv" to 2)
        for ((bg, i) in pal) {
            val c = Bitmap.createBitmap(1060 * 2, 1560 * 2, Bitmap.Config.ARGB_8888); val g = Canvas(c)
            g.drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 900f, 3000f, 0xFF1B2A6B.toInt(), 0xFF1E7F8C.toInt(), android.graphics.Shader.TileMode.CLAMP) })
            var x = 20f; var y = 20f
            for (k in Draw.KINDS.sortedBy { it.w * 10 + it.h }) { val w = if (k.w == 4) 320f else 152f; val h = if (k.h == 1) 68f else if (k.h == 2) 152f else if (k.h == 3) 236f else 320f
                if (x + w > 1050) { x = 20f; y += if (y < 340) 172 else if (k.h > 2) 172 else 172 }
                g.drawBitmap(draw(k, bg, w, h, 100, PALETTES[i]), x * 2, y * 2, null); x += w + 20 }
            save(c, "widgety-$bg")
        }
    }

    /** Každý widget se musí nakreslit v každé velikosti, i bez údajů. */
    @Test fun velikosti() { for (k in Draw.KINDS) for (s in listOf(sample(now), Snap(day = Core.day(now)), sample(now).copy(nights = listOf(Night(now - 14 * Core.HOUR, now - 7 * Core.HOUR, est = true))))) for (d in listOf(sampleDigi(now), Digi(allowed = false), Digi(day = Core.day(now)))) for (w in listOf(70f, 110f, 180f, 260f, 420f)) for (h in listOf(40f, 62f, 110f, 150f, 230f, 400f)) draw(k, "svetly", w, h, 100, PALETTES[0], s, d, .5f) }

    @Test fun mrizkaPrazdna() { val c = Bitmap.createBitmap(1000, 1500, Bitmap.Config.ARGB_8888); val g = Canvas(c); g.drawColor(0xFF345); Draw.KINDS.forEachIndexed { i, k -> g.drawBitmap(draw(k, "tmavy", if (k.w == 4) 250f else 118f, if (k.h == 1) 50f else 112f, 100, PALETTES[0], if (i % 2 == 0) Snap(day = Core.day(now)) else sample(now).copy(steps = 112_842, m = 88_000.0), if (i % 2 == 0) Digi(allowed = false) else sampleDigi(now).copy(min = 754)), (i % 4) * 250f, i / 4 * 200f, android.graphics.Paint().apply { }) }; save(c, "krajni") }

    @Test fun vzdalenePohledy() = runBlocking {
        for (k in Draw.KINDS) { val v = Widgets.views(k, 5, if (k.w == 4) 320f else 152f, k.h * 80f - 12, WData(Data.snap, Data.digi, Goals(), now)).apply(ctx, FrameLayout(ctx))
            assertEquals(k.id, k.act.isNotEmpty(), v.findViewById<View>(R.id.w_tlacitko).visibility == View.VISIBLE)
            v.measure(View.MeasureSpec.makeMeasureSpec(if (k.w == 4) 840 else 400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(k.h * 200, View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); if (k.act.isNotEmpty() || k.id == "z_prehled") save(b, "remote-${k.id}") }
    }

    private fun shot(n: String, theme: String, tall: Int = 2300, f: () -> Unit) {
        Nav.go("home"); Opt.put("motiv", theme); f()
        rule.setContent { ForgeTheme(theme) { Root() } }
        rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle()
        val v = rule.activity.window.decorView; v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1080, tall); rule.waitForIdle()
        val b = Bitmap.createBitmap(1080, tall, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, "obrazovka-$n")
    }
    @Test fun domu() = shot("domu", "dark", 4200) {}
    @Test fun domuMusle() = shot("domu-musle", "mussel") {}
    @Test fun pruvodce() = shot("pruvodce", "light") { Opt.put("bezPruvodce", false); Perm.usage = false; Perm.steps = false; Perm.notes = false; Perm.free = false }
    @Test fun zdravi() = shot("zdravi", "mussel", 4600) { Nav.go("health"); Health.fake = androidx.health.connect.client.testing.FakeHealthConnectClient(permissionController = androidx.health.connect.client.testing.FakePermissionController(false).apply { replaceGrantedPermissions(Health.wanted() + "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND") }); runBlocking { Health.check() }; assertTrue(Health.connected); Health.fake = null }
    @Test fun rovnovaha() = shot("rovnovaha", "dark", 5400) { Nav.go("well"); Opt.put("vecerka", true); Opt.put("limit:yt", 45) }
    @Test fun cviceni() = shot("cviceni", "amber") { Nav.go("sport") }
    @Test fun widgety() = shot("widgety", "neon", 3200) { Nav.go("widgets") }
    @Test fun nastaveni() = shot("nastaveni", "mussel", 5800) { Nav.settings = true }
    @Test fun spanek() = shot("spanek", "dark") { Nav.go("sleep") }
    @Test fun tep() = shot("tep", "light") { Nav.go("hr") }
    @Test fun kroky() = shot("kroky", "retro") { Nav.go("steps") }
    @Test fun vaha() = shot("vaha", "dark") { Nav.go("weight") }
    @Test fun voda() = shot("voda", "dark") { Nav.go("water") }
    @Test fun tlak() = shot("tlak", "dark") { Nav.go("bp") }
    @Test fun kyslik() = shot("kyslik", "dark") { Nav.go("ox") }
    @Test fun hrv() = shot("hrv", "dark") { Nav.go("hrv") }
    @Test fun trasa() = shot("trasa", "mussel") { Nav.workout = Data.snap.workouts[0] }
    @Test fun dech() = shot("dech", "dark") { Nav.breath = true }
    @Test fun bezi() = shot("bezi", "dark") { Nav.go("sport"); Workout.live = Live("walk", System.currentTimeMillis() - 1_934_000, m = 2710.0, up = 38.0, steps = 3550, path = Data.snap.workouts[0].path.take(80), fix = true) }.also { Workout.live = null }
}

/** Obnova na pozadí a data bez Health Connect. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class BackTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun clean() { Guard.running = false }
    private fun wait(what: String, f: () -> Boolean) { repeat(100) { shadowOf(android.os.Looper.getMainLooper()).idle(); if (f()) return; Thread.sleep(50) }; fail(what) }

    @Test fun widgetBudiObnovu() {
        val m = AppWidgetManager.getInstance(ctx); val ids = shadowOf(m).createWidgets(WZKroky::class.java, R.layout.widget, 1)
        Opt.put("obnoveno", 0L)
        WZKroky().onUpdate(ctx, m, ids)
        wait("widget údaje neobnovil") { Opt.long("obnoveno", 0) > 0 }
        val al = shadowOf(ctx.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms
        assertTrue("budík widgetů není naplánovaný", al.isNotEmpty())
        assertEquals(Guard::class.java.name, shadowOf(ctx as android.app.Application).nextStartedService?.component?.className)
        // budík se po probuzení naplánuje znovu a údaje obnoví
        Opt.put("obnoveno", 0L); Tick().onReceive(ctx, Intent()); wait("budík neobnovil") { Opt.long("obnoveno", 0) > 0 }
        Opt.put("obnoveno", 0L); Boot().onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED)); wait("po startu se neobnovilo") { Opt.long("obnoveno", 0) > 0 }
    }
    @Test fun sluzba() {
        Opt.put("obnoveno", 0L); val s = Robolectric.buildService(Guard::class.java).create().startCommand(0, 1)
        assertTrue(Guard.running); assertNotNull(shadowOf(s.get()).lastForegroundNotification); wait("služba neobnovila") { Opt.long("obnoveno", 0) > 0 }
        s.destroy(); assertFalse(Guard.running)
    }
    @Test fun vodaZWidgetu() {
        WPVoda().onReceive(ctx, Intent(Widgets.ACT)); wait("voda se nepřičetla") { Data.snap.water == 250 }
        Data.add("voda", 300.0); assertEquals(550, Data.snap.water); Data.undo("voda"); assertEquals(250, Data.snap.water)
        wait("neuloženo") { App.file("vlastni.json").exists() }; Data.load(); assertEquals(250, Data.snap.water)
    }
    @Test fun krokyZCidla() {
        val now = System.currentTimeMillis(); Steps.add(1000, now); Steps.add(1500, now); assertEquals(500, Steps.hours(Core.day(now)).sum()); Steps.add(30, now); assertEquals(530, Data.merge(Snap(), now).steps)
        assertEquals("hodinky i telefon dohromady jen jednou", 900, Data.merge(Snap(hours = List(24) { if (it == 0) 900 else 0 }), now).steps)
    }
    @Test fun limity() {
        val now = System.currentTimeMillis(); Data.fake(Snap(), Digi(now, Core.day(now), apps = listOf(App1("x", "X", 31, 2)))); assertNull(Limits.why("x", now)); Limits.set("x", 30); assertNotNull(Limits.why("x", now)); Limits.more("x", now); assertNull(Limits.why("x", now))
        Focus.apps = setOf("y"); assertNull(Limits.why("y", now)); Focus.start(25); assertNotNull(Limits.why("y", now)); Focus.stop(); assertNull(Limits.why("y", now))
    }
    @Test fun cviceni() {
        Workout.start("run"); Workout.live = Workout.live!!.let { it.copy(from = it.from - 1_800_000, since = it.since - 1_800_000) }
        fun loc(la: Double, sec: Long) = android.location.Location("gps").apply { latitude = la; longitude = 16.4; accuracy = 5f; elapsedRealtimeNanos = sec * 1_000_000_000 }
        Workout.at(loc(49.3500, 1)); Workout.at(loc(49.35001, 2)); assertEquals("stání", 0.0, Workout.live!!.m, .1); Workout.at(loc(49.3501, 5)); assertEquals(11.1, Workout.live!!.m, .3); Workout.at(loc(49.40, 6)); assertEquals("skok GPS", 11.1, Workout.live!!.m, .3)
        Workout.pause(); assertTrue(Workout.live!!.paused); Workout.pause(); val w = Workout.finish()!!; assertEquals(1_800_000.0, w.moving.toDouble(), 5_000.0); assertTrue(w.kcal > 100); assertNull(Workout.live); assertEquals(w.id, Data.workouts().last().id)
    }
}
