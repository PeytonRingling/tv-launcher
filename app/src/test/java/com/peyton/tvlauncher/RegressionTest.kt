package com.peyton.tvlauncher

import android.content.ComponentName
import android.content.Intent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.Socket
import java.time.LocalDate

/** One test per bug found in the 4.6.3 audit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RegressionTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private val forecast = """{"current":{"time":"2026-01-01T10:00","temperature_2m":50.0,"weather_code":1,"is_day":1},
    "daily":{"time":["2026-01-01"],"weather_code":[1],"temperature_2m_max":[60.0],"temperature_2m_min":[40.0]}}"""

  @Before fun clean() { listOf("launcher", VerseStore.SECRET, VerseStore.CACHE).forEach { ctx.getSharedPreferences(it, 0).edit().clear().commit() } }
  @After fun reset() { VerseApi.apiBase = "https://rest.api.bible" }

  private fun app(pkg: String) = Apps.entry(pkg, pkg, null, null, null, false, true)

  // ---- weather

  @Test fun restoredForecastKeepsItsAge() {
    val prefs = Prefs(ctx); prefs.weatherPlace = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)
    prefs.weatherJson = forecast
    val old = System.currentTimeMillis() - 3 * 60 * 60_000L
    prefs.sp.edit().putLong("weatherAt", old).commit()
    val restored = LauncherState(Prefs(ctx)).weather!!
    assertEquals(old, restored.fetchedAt)
    assertEquals("three hours old: refresh now", 0L, WeatherApi.freshFor(restored.fetchedAt))
    prefs.sp.edit().remove("weatherAt").commit()   // saved by an older version
    assertEquals(0L, WeatherApi.freshFor(LauncherState(Prefs(ctx)).weather!!.fetchedAt))
  }

  @Test fun forecastFreshness() {
    val now = 1_800_000_000_000L
    assertEquals(0L, WeatherApi.freshFor(null, now))
    assertEquals(WeatherApi.FRESH_MS, WeatherApi.freshFor(now, now))
    assertEquals(60_000L, WeatherApi.freshFor(now - WeatherApi.FRESH_MS + 60_000L, now))
    assertEquals("clock went backwards", 0L, WeatherApi.freshFor(now + 1, now))
  }

  // ---- dock

  @Test fun movingSkipsFavouritesThatAreNotShown() {
    val st = LauncherState(Prefs(ctx)); st.updateApps(listOf(app("a"), app("b"), app("c"), app("d")))
    st.replaceFavorites(listOf("a", "gone", "b", "c", "d")); st.hide("c")
    st.moveFav("a", 1); assertEquals(listOf("b", "a", "d"), st.favoriteApps.map { it.pkg })
    st.moveFav("a", 1); assertEquals(listOf("b", "d", "a"), st.favoriteApps.map { it.pkg })
    st.moveFav("a", 1); assertEquals("already last", listOf("b", "d", "a"), st.favoriteApps.map { it.pkg })
    st.moveFav("a", -1); assertEquals(listOf("b", "a", "d"), st.favoriteApps.map { it.pkg })
    assertEquals("nothing lost", setOf("a", "gone", "b", "c", "d"), st.favorites.toSet())
  }

  @Test fun hiddenFavouritesDoNotFillTheDock() {
    val pkgs = (1..MAX_DOCK).map { "p$it" }
    val st = LauncherState(Prefs(ctx)); st.updateApps((pkgs + "new").map { app(it) }); st.replaceFavorites(pkgs)
    assertTrue(st.dockFull)
    st.toggleFav("new"); assertEquals("full: refused", pkgs, st.favorites)
    st.hide("p3"); assertFalse(st.dockFull)
    st.toggleFav("new")
    assertTrue(st.isFav("new")); assertFalse(st.isFav("p3")); assertEquals(MAX_DOCK, st.favorites.size)
  }

  // ---- install prompt (MainActivity is exported)

  @Test fun onlyTheSystemInstallPromptIsOpened() {
    val self = ctx.packageName
    val ok = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage("com.google.android.packageinstaller")
      .putExtra("sessionId", 7).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val out = Updater.confirmIntent(ok, self)
    assertNotNull(out); assertEquals(7, out!!.getIntExtra("sessionId", 0)); assertEquals(0, out.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
    assertNull(Updater.confirmIntent(Intent(Intent.ACTION_VIEW), self))
    assertNull(Updater.confirmIntent(Intent().setComponent(ComponentName("evil", "evil.Main")), self))
    assertNull(Updater.confirmIntent(Intent(ok).setComponent(ComponentName(self, "$self.MainActivity")), self))
  }

  // ---- verse sync

  @Test fun removedKeyStopsTheSync() { FakeHttp { FakeHttp.Res(200, fixture("verse_short.json")) }.use { s ->
    VerseApi.apiBase = s.base; val store = VerseStore(ctx); var active = true
    s.route = { if (s.requests.size == 3) active = false; FakeHttp.Res(200, fixture("verse_short.json")) }
    assertNull(VerseSync.run(store, VerseCred("0123456789abcdef0123456789abcdef", "fixture-niv-01", "NIV"), LocalDate.of(2026, 10, 21), 1_800_000_000_000L) { active })
    assertEquals("no more requests", 3, s.requests.size); assertEquals("the answer that came too late isn't stored", 2, store.dates().size)
  } }

  // ---- phone server

  private fun raw(port: Int, req: String): String = Socket("127.0.0.1", port).use { k ->
    k.soTimeout = 3000; k.getOutputStream().apply { write(req.toByteArray()); flush() }
    val sb = StringBuilder(); val r = k.getInputStream().reader()
    try { while (true) { val c = r.read(); if (c < 0) break; sb.append(c.toChar()) } } catch (_: java.io.IOException) { sb.append("<open or reset>") }
    sb.toString()
  }

  @Test fun unreadUploadBodyIsNeverParsedAsARequest() {
    val srv = PhotoServer.start(ctx) { _, _ -> }!!
    try {
      val wrong = if (srv.pin == "123456") "654321" else "123456"
      val smuggled = "GET /${srv.pin} HTTP/1.1\r\nHost: tv\r\n\r\n"
      val out = raw(srv.listeningPort, "POST /$wrong/upload HTTP/1.1\r\nHost: tv\r\nContent-Length: ${smuggled.length}\r\n\r\n$smuggled")
      assertTrue(out, out.startsWith("HTTP/1.1 403")); assertEquals(out, 1, Regex("HTTP/1\\.1 ").findAll(out).count())
      assertFalse(out, out.contains("Send photos"))
    } finally { srv.stop() }
  }

  @Test fun onlyPinGuessesLockTheServer() {
    val srv = PhotoServer.start(ctx) { _, _ -> }!!
    fun code(path: String) = raw(srv.listeningPort, "GET /$path HTTP/1.1\r\nHost: tv\r\nConnection: close\r\n\r\n").substringAfter(' ').take(3).toInt()
    try {
      repeat(20) { assertEquals(403, code("apple-touch-icon.png")) }
      assertEquals("icon requests don't lock out the right code", 200, code(srv.pin))
      val wrong = if (srv.pin == "123456") "654321" else "123456"
      repeat(15) { assertEquals(403, code(wrong)) }
      assertEquals("locked after 15 guesses", 403, code(srv.pin))
    } finally { srv.stop() }
  }
}
