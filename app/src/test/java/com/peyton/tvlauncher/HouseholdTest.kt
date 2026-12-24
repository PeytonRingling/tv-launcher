package com.peyton.tvlauncher

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Kids mode, night mode, weather alerts and smoothness counts, without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HouseholdTest {
  private val sp get() = RuntimeEnvironment.getApplication().getSharedPreferences("launcher", 0)
  @Before fun setup() { sp.edit().clear().commit(); Kids.resetTries(); FrameStats.clear() }

  @Test fun pinIsHashedAndLocksOut() {
    Kids.setPin(sp, "0420")
    assertFalse(sp.all.values.any { it.toString().contains("0420") })
    repeat(4) { assertEquals(Kids.Check.WRONG, Kids.check(sp, "1111", 1000)) }
    assertEquals(Kids.Check.LOCKED, Kids.check(sp, "1111", 1000))
    assertEquals("the right PIN waits too", Kids.Check.LOCKED, Kids.check(sp, "0420", 60_000))
    assertEquals(Kids.Check.OK, Kids.check(sp, "0420", 61_001))
  }

  @Test fun pinEntryTypesAndPicks() {
    val e = PinEntry()
    listOf(KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_3, KeyEvent.KEYCODE_DPAD_UP).forEach { assertEquals(false, e.key(it)) }
    assertEquals(false, e.key(KeyEvent.KEYCODE_DPAD_CENTER)); assertEquals(false, e.key(KeyEvent.KEYCODE_DPAD_DOWN))
    assertEquals(true, e.key(KeyEvent.KEYCODE_DPAD_CENTER)); assertEquals("7319", e.pin)
    assertNull(e.key(KeyEvent.KEYCODE_MENU)); e.clear(); assertEquals("0000", e.pin)
  }

  @Test fun kidsHomeShowsOnlyChosenApps() {
    val st = LauncherState(Prefs(RuntimeEnvironment.getApplication()))
    st.updateApps(listOf("a", "b", "c", "d").map { Apps.entry("p.$it", it.uppercase(), null, null, null, false, true) })
    st.replaceFavorites(listOf("p.c", "p.a")); st.hide("p.b")
    st.startKids(); assertFalse("needs a PIN and an app", st.kidsOn)
    st.setKidsPin("1234"); st.startKids(); assertFalse(st.kidsOn)
    st.toggleKidsApp("p.b"); st.toggleKidsApp("p.c"); st.startKids(); assertTrue(st.kidsOn)
    assertEquals(listOf("p.b", "p.c"), st.visibleApps.map { it.pkg }.sorted()); assertEquals(listOf("p.c", "p.b"), st.favoriteApps.map { it.pkg })
    assertNotNull(st.unlockKids("9999")); assertTrue(st.kidsOn); assertNull(st.unlockKids("1234"))
    assertEquals(listOf("p.c", "p.a"), st.favoriteApps.map { it.pkg }); assertEquals(listOf("p.c", "p.a"), st.favorites.toList())
  }

  @Test fun kidsTimeLimitAndBedtime() {
    fun at(h: Int, m: Int = 0, d: Int = 5) = LocalDateTime.of(2027, 3, d, h, m)
    val min = 60_000L
    assertNull(KidsTime.stop(sp, at(12))); sp.edit().putInt(KidsTime.LIMIT, 30).commit()
    assertFalse("only while kids mode is on", KidsTime.counts(sp)); KidsTime.add(sp, 40 * min, at(12)); assertNull(KidsTime.stop(sp, at(12)))
    sp.edit().clear().putInt(KidsTime.LIMIT, 30).putBoolean(Kids.ON, true).putStringSet(Kids.APPS, setOf("p.a")).commit()
    KidsTime.add(sp, 29 * min, at(12)); assertNull(KidsTime.stop(sp, at(12))); assertEquals(1, KidsTime.left(sp, at(12)))
    KidsTime.add(sp, min, at(12)); assertEquals(KidsTime.Stop.LIMIT, KidsTime.stop(sp, at(12))); assertEquals(0, KidsTime.left(sp, at(12)))
    KidsTime.extend(sp, 15, at(12)); assertNull(KidsTime.stop(sp, at(12, 14))); assertEquals(1, KidsTime.left(sp, at(12, 14))); assertEquals(KidsTime.Stop.LIMIT, KidsTime.stop(sp, at(12, 15)))
    assertNull("a new day starts over", KidsTime.stop(sp, at(8, d = 6))); assertEquals(30, KidsTime.left(sp, at(8, d = 6)))
    sp.edit().putBoolean(KidsTime.BED, true).commit()
    assertEquals(10, KidsTime.left(sp, at(19, 50, 6))); assertEquals(KidsTime.Stop.BEDTIME, KidsTime.stop(sp, at(20, d = 6))); assertEquals(KidsTime.Stop.BEDTIME, KidsTime.stop(sp, at(6, 59, 6))); assertNull(KidsTime.stop(sp, at(7, d = 6)))
  }

  @Test fun moreKidsTimeNeedsThePin() {
    val st = LauncherState(Prefs(RuntimeEnvironment.getApplication())); st.toggleKidsApp("p.a"); st.setKidsPin("1234"); st.changeKidsLimit(15); st.startKids()
    assertTrue(Kids.allows(sp, "p.a")); KidsTime.add(sp, 15 * 60_000L); assertFalse(Kids.allows(sp, "p.a")); assertTrue(Kids.allows(sp, RemoteKeys.KIDS))
    assertNotNull(st.unlockKids("0000")); assertFalse(st.kidsMore)
    assertNull(st.unlockKids("1234")); assertTrue(st.kidsMore); assertTrue("still on until a choice is made", st.kidsOn)
    st.giveKids(15); assertFalse(st.kidsMore); assertTrue(Kids.allows(sp, "p.a"))
    assertNull(st.unlockKids("1234")); assertFalse(st.kidsOn)
    st.startKids(); assertNotNull("turning it on again ends the extra time", st.kidsStop()); st.unlockKids("1234"); st.stopKids(); assertFalse(st.kidsOn)
  }

  @Test fun removingTheLocationDeletesIt() {
    val st = LauncherState(Prefs(RuntimeEnvironment.getApplication())); st.changePlace(WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)); st.setWeatherJson("{}")
    assertTrue(sp.all.values.any { "10001" in it.toString() })
    st.changePlace(null); assertNull(st.place); assertNull(st.weather); assertNull(sp.getString("weatherPlace", null)); assertNull(sp.getString("weatherJson", null)); assertNull(LauncherState(Prefs(RuntimeEnvironment.getApplication())).place)
  }

  @Test fun allAppsOrderFollowsUse() {
    val st = LauncherState(Prefs(RuntimeEnvironment.getApplication()))
    st.updateApps(('a'..'l').map { Apps.entry("p.$it", it.uppercase(), null, null, null, false, true) }); fun order() = st.drawerApps.take(3).map { it.pkg }
    repeat(2) { st.noteLaunch("p.c") }; st.noteLaunch("p.k"); assertEquals(listOf("p.a", "p.b", "p.c"), order())
    st.changeDrawer(byUse = true); assertEquals(listOf("p.c", "p.k", "p.a"), order()); assertEquals(listOf("p.k", "p.c"), st.drawerRecent.map { it.pkg })
    st.allApps = true; repeat(3) { st.noteLaunch("p.k") }; assertEquals("nothing moves while it's open", listOf("p.c", "p.k", "p.a"), order())
    st.allApps = false; st.refreshDrawer(); assertEquals(listOf("p.k", "p.c", "p.a"), order())
    st.hide("p.k"); assertEquals(listOf("p.c"), st.drawerRecent.map { it.pkg }); st.changeDrawer(recentRow = false); assertTrue(st.drawerRecent.isEmpty())
    val again = LauncherState(Prefs(RuntimeEnvironment.getApplication())); again.updateApps(st.apps); assertTrue(again.drawerByUse); assertEquals("p.c", again.drawerApps[0].pkg)
    assertEquals(mapOf("x" to 100, "y" to 5), Drawer.count(mapOf("x" to 199, "y" to 10, "z" to 1), "x"))
  }

  @Test fun newAppsComeFirstUntilOpened() {
    val ctx = RuntimeEnvironment.getApplication(); fun app(c: Char) = Apps.entry("p.$c", c.uppercase(), null, null, null, false, true)
    val apps = ('a'..'l').map(::app)
    val st = LauncherState(Prefs(ctx)); st.updateApps(apps); assertTrue("the first look only takes stock", st.drawerNew.isEmpty())
    st.noteLaunch("p.c"); st.updateApps(apps + app('x')); assertEquals(setOf("p.x"), st.drawerNew); assertEquals(listOf("p.x", "p.c"), st.drawerRecent.map { it.pkg })
    val again = LauncherState(Prefs(ctx)); again.updateApps(apps + app('x')); assertEquals("kept over a restart", setOf("p.x"), again.drawerNew)
    again.allApps = true; again.noteLaunch("p.x"); assertEquals("nothing changes while it's open", setOf("p.x"), again.drawerNew)
    again.allApps = false; again.refreshDrawer(); assertTrue(again.drawerNew.isEmpty())
    again.updateApps(apps); again.updateApps(apps + app('x')); assertTrue("gone for a moment during an update", again.drawerNew.isEmpty())
    again.updateApps(apps + app('x') + app('y')); assertEquals(setOf("p.y"), again.drawerNew); again.opened(listOf("p.y")); assertTrue(LauncherState(Prefs(ctx)).drawerNew.isEmpty())
    assertEquals(setOf("t", "w"), NewApps.current(mapOf("t" to 100, "w" to 94, "old" to 93, "future" to 101), 100).keys)
  }

  @Test fun nightWindow() {
    fun at(h: Int, m: Int = 0) = LocalDateTime.of(2027, 3, 5, h, m)
    val n = NightLook(true, 21 * 60, 6 * 60)
    assertFalse(n.active(at(20, 59))); assertTrue(n.active(at(21))); assertTrue(n.active(at(5, 59))); assertFalse(n.active(at(6)))
    assertEquals(LocalDate.of(2027, 3, 5), n.night(at(23))); assertEquals(LocalDate.of(2027, 3, 4), n.night(at(2)))
    val day = NightLook(true, 60, 300); assertTrue(day.active(at(1))); assertFalse(day.active(at(5))); assertFalse(day.active(at(23)))
    assertFalse(n.copy(on = false).active(at(23))); assertFalse(NightLook(true, 60, 60).active(at(1)))
    assertEquals(0, NightLook.shift(1410, 1)); assertEquals(1410, NightLook.shift(0, -1))
    assertEquals("12:00 AM", NightLook.label(0, false)); assertEquals("12:30 PM", NightLook.label(750, false)); assertEquals("9:00 PM", NightLook.label(1260, false)); assertEquals("21:00", NightLook.label(1260, true))
  }

  private fun alert(event: String, sev: String, ends: String?, expires: String = "2027-03-05T20:00:00-05:00", status: String = "Actual", type: String = "Alert") =
    """{"properties":{"event":"$event","severity":"$sev","status":"$status","messageType":"$type","ends":${ends?.let { "\"$it\"" }},"expires":"$expires"}}"""

  @Test fun alertsKeepOnlySevereOnes() {
    val l = WxAlerts.parse("""{"features":[${listOf(alert("Flood Watch", "Severe", null), alert("Wind Advisory", "Moderate", null), alert("Test Warning", "Extreme", null, status = "Test"),
      alert("Severe Thunderstorm Warning", "Severe", "2027-03-05T18:30:00-05:00"), alert("Gone Warning", "Severe", null, type = "Cancel"), alert("Tornado Warning", "Extreme", "2027-03-05T18:00:00-05:00"),
      alert("Tornado Warning", "Extreme", "2027-03-05T18:15:00-05:00")).joinToString(",")}]}""")!!
    assertEquals(listOf("Tornado Warning", "Severe Thunderstorm Warning", "Flood Watch"), l.map { it.event })
    val z = ZoneId.of("America/New_York"); val now = java.time.OffsetDateTime.parse("2027-03-05T17:00:00-05:00").toInstant().toEpochMilli()
    assertEquals("Tornado Warning until 6:00 PM  ·  2 more", WxAlerts.label(l, now, false, z))
    assertEquals("Flood Watch until Fri 20:00", WxAlerts.label(l.takeLast(1), now - 86_400_000, true, z))
    assertEquals(listOf("Severe Thunderstorm Warning", "Flood Watch"), WxAlerts.current(l, now + 3_600_000).map { it.event })
    assertEquals(emptyList<WxAlert>(), WxAlerts.parse("""{"features":[]}""")); assertNull(WxAlerts.parse("<html>")); assertNull(WxAlerts.parse("""{"status":500}"""))
    assertEquals("https://api.weather.gov/alerts/active?point=40.75,-74", WxAlerts.url(WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)))
  }

  @Test fun smoothnessCounts() {
    repeat(40) { FrameStats.add("Home", 8_000_000, 16_000_000) }; repeat(30) { FrameStats.add("All apps", if (it < 3) 50_000_000 else 1, 16_000_000) }; FrameStats.add("Clock", 90_000_000, 1)
    assertEquals(listOf("Smoothness · All apps" to "10.0% late of 30 · worst 50 ms", "Smoothness · Home" to "No late frames of 40"), FrameStats.read())
  }
}
