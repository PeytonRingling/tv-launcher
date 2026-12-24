package com.peyton.tvlauncher

import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate

/** Settings › System › Privacy: the switches stop the requests themselves, not only what is on screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private fun clear() { for (f in listOf("launcher", VerseStore.SECRET, VerseStore.CACHE, CalendarStore.FILE)) ctx.getSharedPreferences(f, 0).edit().clear().commit(); Net.forget() }
  private val alertsBase = WxAlerts.base; private val zipBase = ZipLookup.apiBase; private val verseBase = VerseApi.apiBase; private val fumsBase = VerseApi.fumsBase; private val ghBase = GitHubReleases.apiBase
  @Before fun setup() = clear()
  @After fun done() { clear(); WxAlerts.base = alertsBase; ZipLookup.apiBase = zipBase; VerseApi.apiBase = verseBase; VerseApi.fumsBase = fumsBase; GitHubReleases.apiBase = ghBase }
  private val place = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)

  @Test fun onlyListedServersOverHttps() {
    Prefs(ctx)
    for ((s, url) in listOf(Net.Service.WEATHER to "https://example.com/", Net.Service.WEATHER to "http://api.open-meteo.com/", Net.Service.ALERTS to "https://api.open-meteo.com/",
      Net.Service.VERSE to "https://rest.api.bible.example.com/", Net.Service.CALENDAR to "http://example.com/a.ics", Net.Service.UPDATES to "https://example.com/x.apk"))
      assertThrows("$s $url", IOException::class.java) { Net.open(s, url) }
    assertTrue(Net.Service.values().all { Net.lastUsed(it) == null })
    Net.check(Net.Service.WEATHER, "https://api.open-meteo.com/v1"); Net.check(Net.Service.CALENDAR, "https://example.com/a.ics")
    FakeHttp().use { Net.open(Net.Service.WEATHER, it.base).disconnect() }
    assertNotNull(Net.lastUsed(Net.Service.WEATHER)); assertNull(Net.lastUsed(Net.Service.ALERTS))
  }

  @Test fun redirectsAreCheckedToo() {
    Prefs(ctx)
    val gh = java.net.URL("https://github.com/a"); val cdn = "https://release-assets.githubusercontent.com/x.apk"
    Net.check(Net.Service.UPDATES, cdn, gh)
    for ((s, url) in listOf(Net.Service.UPDATES to "https://example.com/x.apk", Net.Service.UPDATES to "https://githubusercontent.com.example.com/x", Net.Service.UPDATES to cdn.replace("https", "http"),
      Net.Service.WEATHER to "https://example.com/", Net.Service.WEATHER to cdn, Net.Service.CALENDAR to "http://example.com/a.ics", Net.Service.CALENDAR to "http://127.0.0.1:8765/"))
      assertThrows("$s $url", IOException::class.java) { Net.check(s, url, gh) }
    assertThrows("only as a redirect", IOException::class.java) { Net.check(Net.Service.UPDATES, cdn) }
    FakeHttp().use { h ->
      h.route = { r -> when (r.path) { "/a" -> FakeHttp.Res(302, "", "/b"); "/b" -> FakeHttp.Res(200, "ok"); "/out" -> FakeHttp.Res(302, "", "https://example.com/"); else -> FakeHttp.Res(301, "", "/loop") } }
      val c = Net.open(Net.Service.WEATHER, "${h.base}/a", headers = mapOf("Accept" to "x/y")); assertEquals("ok", c.inputStream.bufferedReader().readText())
      assertEquals("x/y", h.requests.last().headers["accept"])
      assertThrows(IOException::class.java) { Net.open(Net.Service.WEATHER, "${h.base}/out") }
      h.requests.clear(); assertThrows(IOException::class.java) { Net.open(Net.Service.WEATHER, "${h.base}/loop") }; assertEquals(6, h.requests.size)
      h.requests.clear(); assertEquals(302, Net.open(Net.Service.VERSE, "${h.base}/a", headers = mapOf("api-key" to "k")).responseCode); assertEquals(1, h.requests.size)
    }
  }

  @Test fun theMainSwitchStopsEveryRequest() = FakeHttp().use { h ->
    WxAlerts.base = h.base; ZipLookup.apiBase = h.base; VerseApi.apiBase = h.base; VerseApi.fumsBase = h.base; GitHubReleases.apiBase = h.base
    val st = LauncherState(Prefs(ctx))
    fun all(): List<String> {
      val alerts = WxAlerts.fetch(place); val zip = ZipLookup.lookup("10001"); val key = VerseApi.validate("0123456789abcdef"); VerseApi.reportFums("t", "d", "s")
      val gh = GitHubReleases.fetchLatest("a/b", "x", 1); val cal = runCatching { CalendarFeed.fetch("${h.base}/a.ics") }.exceptionOrNull()!!.message!!
      assertNull(alerts); return listOf((zip as ZipResult.Failed).reason, (key as KeyCheck.Invalid).reason, (gh as GhCheck.Failed).reason, cal)
    }
    st.changeNet(false); val said = all(); assertEquals("not one request", emptyList<Any>(), h.requests.toList())
    for (i in listOf(0, 2, 3)) assertEquals("Internet use is off in Settings › System › Privacy.", said[i])
    assertNull(WeatherApi.fetchJson(place)); assertFalse(LauncherState(Prefs(ctx)).netOn)
    st.changeNet(true); all(); assertEquals(6, h.requests.size)
  }

  @Test fun oneServiceAtATime() = FakeHttp().use { h ->
    ZipLookup.apiBase = h.base; WxAlerts.base = h.base
    val st = LauncherState(Prefs(ctx)); st.toggleService(Net.Service.WEATHER)
    assertEquals("Weather is off in Settings › System › Privacy.", (ZipLookup.lookup("10001") as ZipResult.Failed).reason); assertEquals(0, h.requests.size)
    WxAlerts.fetch(place); assertEquals(1, h.requests.size)
    assertFalse(LauncherState(Prefs(ctx)).online(Net.Service.WEATHER)); st.toggleService(Net.Service.WEATHER); assertTrue(st.online(Net.Service.WEATHER))
  }

  @Test fun whatIsShownFollows() {
    val prefs = Prefs(ctx); prefs.verse.cred = VerseCred("0123456789abcdef", "id", "NIV")
    prefs.verse.put(Verse(LocalDate.now().toString(), "JHN.3.16", "John 3:16", "Sample text", "", "token", System.currentTimeMillis()))
    prefs.calendar.add("https://example.com/a.ics", listOf(CalEvent("Lunch", 5, 6, false)))
    val st = LauncherState(prefs); assertNotNull(st.verse)
    st.changeNet(false); assertNull("a verse isn't shown without its report", st.verse); assertEquals(VerseStatus.OFF, st.verseStatus); assertNotNull("saved events stay", st.calendar)
    st.verse = prefs.verse.get(LocalDate.now()); assertNull(st.verse)
    val again = LauncherState(Prefs(ctx)); assertNull(again.verse); assertEquals(VerseStatus.OFF, again.verseStatus)
    st.changeNet(true); assertNull(st.verseStatus); st.verse = prefs.verse.get(LocalDate.now()); assertNotNull(st.verse)
  }

  @Test fun aRestoredBackupNeverSwitchesThemOn() {
    val sp = Prefs(ctx).sp; val out = java.io.ByteArrayOutputStream(); Backup.write(ctx, sp, out)
    val st = LauncherState(Prefs(ctx)); st.changeNet(false); st.toggleService(Net.Service.CALENDAR)
    Backup.read(ctx, out.toByteArray().inputStream(), { o -> Backup.apply(sp, o) }) {}
    st.reload(); assertFalse(st.netOn); assertFalse(st.wants(Net.Service.CALENDAR))
  }
}
