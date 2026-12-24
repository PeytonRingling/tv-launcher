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
    assertEquals("https://api.weather.gov/alerts/active?point=40.7484,-73.9967", WxAlerts.url(WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)))
  }

  @Test fun smoothnessCounts() {
    repeat(40) { FrameStats.add("Home", 8_000_000, 16_000_000) }; repeat(30) { FrameStats.add("All apps", if (it < 3) 50_000_000 else 1, 16_000_000) }; FrameStats.add("Clock", 90_000_000, 1)
    assertEquals(listOf("Smoothness · All apps" to "10.0% late of 30 · worst 50 ms", "Smoothness · Home" to "No late frames of 40"), FrameStats.read())
  }
}
