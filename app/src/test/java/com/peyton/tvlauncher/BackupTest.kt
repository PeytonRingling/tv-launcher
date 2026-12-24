package com.peyton.tvlauncher

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BackupTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private val sp get() = ctx.getSharedPreferences("launcher", 0)
  private val key = "SECRETKEY1234567890"

  @Before fun setup() { Ingest.faces = FaceFinder { emptyList() }; sp.edit().clear().commit(); clearPhotos() }
  private fun clearPhotos() { MyPhotos.list(ctx).forEach { MyPhotos.delete(ctx, it) }; MyPhotos.resetCount() }
  private fun addPhoto(asset: String) = File.createTempFile("pic", ".jpg", ctx.cacheDir).let { f ->
    f.writeBytes(ctx.assets.open("wallpapers/$asset.jpg").readBytes()); MyPhotos.store(ctx, f).file!! }
  private fun configured() = LauncherState(Prefs(ctx)).apply {
    replaceFavorites(listOf("a.one", "b.two")); changeNote("Pizza — Friday"); changeCountdown(Countdown("Trip", 3, 4, 2031, false))
    changeLayout(HomeLayout.values()[3]); changeCards(mapOf(HomeCard.SLEEP to CardSlot.LEFT)); setIdle(15); set24h(true); sp.edit().putBoolean("seeded", true).commit()
    bindKey(RemoteKeys.ButtonId("s470"), "c.three"); bindGesture(RemoteKeys.ButtonId("k265"), "Hold", RemoteKeys.SLEEP)
    ctx.getSharedPreferences("apibible_secret", 0).edit().putString("key", key).commit()
    sp.edit().putString("recents", "private.app").putLong("ghLastCheck", 5).putStringSet("hidden", setOf("h.app")).commit()
  }
  private fun backup() = ByteArrayOutputStream().also { Backup.write(ctx, sp, it) }.toByteArray()

  @Test fun roundTripRestoresSettingsAndPhotosWithoutSecrets() {
    configured().apply { setKidsPin("1357"); toggleKidsApp("k.app"); startKids(); changeNight(NightLook(true, 1290, 420, 2, true)); changeAlertsOn(false) }; val before = Backup.settings(sp).toString()
    assertFalse(before.contains("kidsPin")); assertFalse(before.contains("kidsOn"))
    val photo = addPhoto("fjord"); val bytes = photo.readBytes(); val zip = backup()
    val z = ZipInputStream(ByteArrayInputStream(zip)); z.nextEntry; val text = z.readBytes().decodeToString()
    assertFalse(text.contains(key)); assertFalse(text.contains("private.app")); assertFalse(text.contains("ghLastCheck"))
    assertFalse(String(zip, Charsets.ISO_8859_1).contains(key))

    sp.edit().clear().putInt("wallpaper", 4).putString("recents", "keep").commit(); clearPhotos()
    val st = LauncherState(Prefs(ctx))
    val r = Backup.read(ctx, ByteArrayInputStream(zip), { Backup.apply(sp, it) }, {})
    st.reload()
    assertEquals(Backup.Restored(1, 0, null), r)
    assertEquals(before, Backup.settings(sp).toString()); assertEquals("keep", sp.getString("recents", null))
    assertEquals(listOf("a.one", "b.two"), st.favorites.toList()); assertEquals("Pizza — Friday", st.note)
    assertEquals(Countdown("Trip", 3, 4, 2031, false), st.countdown); assertEquals(15, st.idleMinutes); assertTrue(st.use24h)
    assertEquals(RemoteKeys.SLEEP, st.holdKeys[RemoteKeys.ButtonId("k265")]); assertEquals(CardSlot.LEFT, st.cards[HomeCard.SLEEP])
    assertEquals(NightLook(true, 1290, 420, 2, true), st.night); assertFalse(st.alertsOn); assertEquals(setOf("k.app"), st.kidsApps); assertFalse(st.kidsOn); assertFalse(st.kidsHasPin)
    val back = MyPhotos.list(ctx).single(); assertEquals(photo.name, File(back.file!!).name); assertArrayEquals(bytes, File(back.file!!).readBytes())
    // Restoring again adds nothing.
    assertEquals(1, Backup.read(ctx, ByteArrayInputStream(zip), { Backup.apply(sp, it) }, {}).photos); assertEquals(1, MyPhotos.list(ctx).size)
  }

  @Test fun badFilesChangeNothing() {
    configured(); val before = sp.all.toString(); val good = Backup.settings(sp)
    fun zip(vararg e: Pair<String, String>) = ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { z -> e.forEach { z.putNextEntry(java.util.zip.ZipEntry(it.first)); z.write(it.second.toByteArray()) } } }.toByteArray()
    fun refused(b: ByteArray) { try { Backup.read(ctx, ByteArrayInputStream(b), { Backup.apply(sp, it) }, {}); fail("accepted") } catch (_: IOException) {} ; assertEquals(before, sp.all.toString()) }
    refused("not a zip".toByteArray()); refused(zip("other.txt" to "x")); refused(zip("settings.json" to "{oops")); refused(zip("settings.json" to "{}"))
    refused(zip("settings.json" to JSONObject(good.toString()).put("format", 2).toString()))
    refused(zip("settings.json" to "x".repeat(300_000)))
    // Names that could leave the photo folder are ignored, and wrong types never reach the prefs.
    val odd = JSONObject(good.toString()).apply { getJSONObject("settings").put("idle", "soon").put("note", 7).put("evil", "x") }
    val r = Backup.read(ctx, ByteArrayInputStream(zip("settings.json" to odd.toString(), "photos/../../evil.jpg" to "x", "../x.jpg" to "x", "photos/1_1_100.jpg" to "not an image")), { Backup.apply(sp, it) }, {})
    assertEquals(0, r.photos); assertEquals(1, r.failed); assertEquals(0, MyPhotos.list(ctx).size)
    assertFalse(sp.contains("evil")); LauncherState(Prefs(ctx))
  }

  @Test fun incompleteBackupKeepsWhatArrived() {
    configured(); addPhoto("fjord"); addPhoto("coast"); val zip = backup(); clearPhotos()
    val r = Backup.read(ctx, ByteArrayInputStream(zip.copyOf(zip.size * 3 / 5)), { Backup.apply(sp, it) }, {})
    assertEquals(1, r.failed); assertEquals(MyPhotos.list(ctx).size, r.photos); assertNotNull(r.photoError)
  }

  @Test fun phoneEdits() {
    val st = configured()
    fun send(vararg p: Pair<String, Any>) = PhoneEdit.save(st, JSONObject(mapOf("note" to "Hi\n there", "title" to "Party", "date" to "2032-05-06", "yearly" to false, "dock" to listOf("b.two")) + p))
    assertNotNull(send("date" to "2032-13-40")); assertNotNull(send("dock" to listOf("a,b"))); assertNotNull(send("dock" to (0..MAX_DOCK).map { "p.a$it" }))
    assertEquals("Pizza — Friday", st.note)
    assertNull(send()); assertEquals("Hi there", st.note); assertEquals(Countdown("Party", 5, 6, 2032, false), st.countdown)
    // Not installed, so the phone never saw them: they stay.
    assertEquals(listOf("b.two", "a.one"), st.favorites.toList())
    // Look options: every listed choice is accepted, anything else changes nothing.
    val opts = PhoneOptions.list(st)
    assertTrue(opts.all { o -> o.choices.any { it.first == o.value } })
    opts.forEach { o -> o.choices.forEach { c -> assertNull(send("options" to mapOf(o.key to c.first))); assertEquals(o.key, c.first, PhoneOptions.list(st).first { it.key == o.key }.value) } }
    assertNull(send("options" to mapOf("layout" to "GLASS", "card.SLEEP" to "RIGHT", "night" to "true", "later" to "x")))
    assertNotNull(send("note" to "No", "options" to mapOf("layout" to "SIDE_RAIL", "idle" to "7"))); assertEquals(HomeLayout.GLASS, st.layout); assertEquals("Hi there", st.note)
    assertEquals(CardSlot.RIGHT, st.cards[HomeCard.SLEEP]); assertTrue(LauncherState(Prefs(ctx)).night.on)
    st.changeCountdown(Countdown("Leap", 2, 29)); assertNull(send("date" to st.countdown.next(LocalDate.now()).toString(), "yearly" to true)); assertEquals(29, st.countdown.day)
    assertNull(send("date" to "")); assertFalse(st.countdown.isSet)
  }

  @Test fun phoneServer() {
    configured(); addPhoto("fjord"); var saved: JSONObject? = null; val progress = mutableListOf<Pair<String, Boolean>>()
    val srv = PhotoServer.startPhone(ctx, object : PhoneHooks {
      override fun state() = "{\"note\":\"x\"}"
      override fun save(o: JSONObject): String? { saved = o; return if (o.optString("note") == "bad") "No \"good\"" else null }
      override fun restoreSettings(o: JSONObject) = Backup.apply(sp, o)
      override fun onProgress(message: String, done: Boolean) { synchronized(progress) { progress += message to done } }
    })!!
    try {
      fun req(path: String, body: ByteArray? = null, pin: String = srv.pin): Pair<Int, ByteArray> {
        val c = URL("http://127.0.0.1:${srv.listeningPort}/$pin$path").openConnection() as HttpURLConnection
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.readBytes() ?: ByteArray(0))
      }
      fun msg(b: ByteArray) = JSONObject(b.decodeToString())
      assertEquals(403, req("/backup", pin = "000000").first); assertEquals(403, req("/restore", ByteArray(9), "000000").first); assertEquals(404, req("/upload", ByteArray(9)).first)
      val page = req("").second.decodeToString(); assertTrue(page.contains("Download backup")); assertFalse(page.contains("{{PIN}}"))
      assertEquals("x", msg(req("/state").second).getString("note"))
      assertTrue(msg(req("/save", "{\"note\":\"é\"}".toByteArray()).second).getBoolean("ok")); assertEquals("é", saved!!.getString("note"))
      assertEquals("No \"good\"", msg(req("/save", "{\"note\":\"bad\"}".toByteArray()).second).getString("message"))
      assertFalse(msg(req("/save", "nope".toByteArray()).second).getBoolean("ok"))
      val zip = req("/backup").second; assertTrue(zip.size > 100_000)
      sp.edit().clear().commit(); clearPhotos()
      val r = msg(req("/restore", zip).second); assertTrue(r.toString(), r.getBoolean("ok")); assertEquals("Settings restored, with 1 photo.", r.getString("message"))
      assertEquals("Pizza — Friday", sp.getString("note", null)); assertEquals(1, MyPhotos.list(ctx).size)
      assertEquals("That isn't a TV Launcher backup.", msg(req("/restore", ByteArray(400_000)).second).getString("message"))
      assertEquals("Settings restored, with 1 photo." to true, progress.filter { it.second }.last())
    } finally { srv.stop() }
  }
}
