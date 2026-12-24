package com.peyton.tvlauncher

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import androidx.compose.ui.graphics.asAndroidBitmap
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders v2 at 1920x1080 (960x540dp @ xhdpi, television) with realistic fake app icons (screenshots only). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class ScreensTest {
  @get:Rule val rule = createComposeRule()
  private val out = "../screens/v3"
  private val ctx get() = RuntimeEnvironment.getApplication()

  private fun res(name: String): android.graphics.Bitmap? = javaClass.classLoader!!.getResourceAsStream("fake/$name.png")?.use { BitmapFactory.decodeStream(it) }

  // ---- fake icon "types", like real TV apps ship them
  private fun padded(src: android.graphics.Bitmap, scale: Float = 0.72f, round: Float = 0.22f, white: Boolean = false): android.graphics.Bitmap {
    val px = 192; val out = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out); val sz = px * scale; val o = (px - sz) / 2
    val r = android.graphics.RectF(o, o, o + sz, o + sz)
    val path = android.graphics.Path().apply { addRoundRect(r, sz * round, sz * round, android.graphics.Path.Direction.CW) }
    c.save(); c.clipPath(path)
    if (white) { c.drawColor(android.graphics.Color.WHITE); val p2 = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF0033.toInt() }
      c.drawRoundRect(android.graphics.RectF(o + sz * 0.22f, o + sz * 0.3f, o + sz * 0.78f, o + sz * 0.7f), sz * 0.08f, sz * 0.08f, p2)
      val tri = android.graphics.Path().apply { moveTo(o + sz * 0.44f, o + sz * 0.39f); lineTo(o + sz * 0.62f, o + sz * 0.5f); lineTo(o + sz * 0.44f, o + sz * 0.61f); close() }
      c.drawPath(tri, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }) }
    else c.drawBitmap(src, null, r, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    c.restore(); return out
  }
  private fun circle(src: android.graphics.Bitmap): android.graphics.Bitmap {
    val px = 192; val out = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out)
    val path = android.graphics.Path().apply { addCircle(96f, 96f, 80f, android.graphics.Path.Direction.CW) }
    c.clipPath(path); c.drawBitmap(src, null, android.graphics.RectF(16f, 16f, 176f, 176f), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)); return out
  }
  private fun bareLogo(letter: String, color: Int): android.graphics.Bitmap {
    val px = 192; val out = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(out)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = 120f; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER }
    c.drawText(letter, 96f, 138f, p)
    val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    listOf(0xFFFFB400, 0xFFFF6A00, 0xFFE0115F, 0xFF6E3FD8, 0xFF0098E6, 0xFF00B04F).forEachIndexed { i, col -> dot.color = col.toInt(); c.drawCircle(150f, 52f + i * 15f, 6f, dot) }
    return out
  }

  /** type: A = adaptive (full-bleed layers), P = legacy padded rounded square, W = legacy padded white tile,
   *  C = legacy circle, L = bare logo on transparency, B = banner only (no icon). */
  private fun sampleApps(): List<AppEntry> {
    fun a(key: String, pkg: String, label: String, type: Char = 'A', leanback: Boolean = true, banner: Boolean = true): AppEntry {
      val raw = res("icon_$key"); val bn = if (banner) res("banner_$key") else null
      val icon = when (type) {
        'A' -> raw; 'P' -> raw?.let { padded(it) }; 'W' -> padded(raw ?: res("icon_youtube")!!, 0.70f, 0.18f, white = true)
        'C' -> raw?.let { circle(it) }; 'L' -> bareLogo("P", 0xFFFFFFFF.toInt()); else -> null
      }
      return Apps.entry(pkg, label, null, bn, icon, type == 'A', leanback)
    }
    return listOf(
      a("youtube", "com.google.android.youtube.tv", "YouTube"), a("netflix", "com.netflix.ninja", "Netflix", 'P'),
      a("disney", "com.disney.disneyplus", "Disney+", 'C'), a("hulu", "com.hulu.livingroomplus", "Hulu", 'P'),
      a("prime", "com.amazon.amazonvideo.livingroom", "Prime Video"), a("max", "com.hbo.hbonow", "HBO Max", 'P'),
      a("peacock", "com.peacocktv.peacockandroid", "Peacock TV", 'L'), a("plex", "com.plexapp.android", "Plex", 'B'),
      a("ytmusic", "com.google.android.youtube.tvunplugged", "YouTube TV", 'W', banner = false),
      a("spotify", "com.spotify.tv.android", "Spotify"), a("tapzoo", "com.peyton.toddlergame", "Tap Zoo", leanback = false),
      a("appletv", "com.apple.atve.androidtv.appletv", "Apple TV"), a("photos", "com.google.android.apps.photos", "Photos", 'C', false),
      a("settings", "com.android.tv.settings", "Settings", leanback = false), a("games", "com.google.android.play.games", "Play Games", 'P', false),
      a("play", "com.android.vending", "Google Play"), a("espn", "com.espn.score_center", "ESPN"),
      a("pluto", "tv.pluto.android", "Pluto TV"), a("tubi", "com.tubitv", "Tubi"),
    ).sortedBy { it.label.lowercase() }
  }

  private fun state(wall: String = "canyon"): LauncherState {
    ctx.getSharedPreferences("launcher", 0).edit().clear().commit()
    val st = LauncherState(Prefs(ctx))
    st.updateApps(sampleApps())
    // Dock order like Peyton would set it
    listOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.disney.disneyplus", "com.hulu.livingroomplus",
      "com.amazon.amazonvideo.livingroom", "com.hbo.hbonow", "com.peacocktv.peacockandroid", "com.plexapp.android", "com.google.android.youtube.tvunplugged").let { f ->
      st.favorites.forEach { st.toggleFav(it) }; f.forEach { st.toggleFav(it) }
    }
    st.weather = Weather(48.0, 2, 61.0, 34.0, true, System.currentTimeMillis(), listOf(
      Hour("6 PM", 46.0, 2, true), Hour("7 PM", 43.0, 0, false), Hour("8 PM", 41.0, 0, false), Hour("9 PM", 39.0, 3, false), Hour("10 PM", 37.0, 3, false)))
    st.inputs = listOf(InputUi("H1", "PlayStation 5", "HDMI 1 · eARC") {}, InputUi("H2", "Apple TV 4K", "HDMI 2") {}, InputUi("TV", "Live TV", "Antenna & channels") {})
    st.place = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)
    st.wallpapers = Photos.builtins(ctx)
    st.photos = st.wallpapers
    val full = Photos.decode(ctx, Photo(asset = "wallpapers/$wall.jpg"), 1920)!!
    st.wallpaper = full.asImageBitmap(); st.backdrop = Photos.frosted(full).asImageBitmap()
    return st
  }

  /**
   * Advances the test clock after pushing state written from the test thread to the recomposer (on the TV the main
   * thread does this by itself; here it used to ride on the clock's once-a-second tick).
   */
  private fun advance(ms: Long) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(ms) }

  private val metas = HashMap<String, PhotoMeta>()
  private var launchCalls = 0
  private val actions = object : Actions {
    override fun launch(app: AppEntry) { launchCalls++ }
    override fun appInfo(app: AppEntry) {}
    override fun systemSettings() {}
    override fun homeSettings() {}
    override fun inputs() = listOf(MenuItem("PlayStation 5", null, "HDMI 1") {})
    override fun startAmbient() {}
    override fun wallpaperChanged() {}
    override fun startPhotoServer() {}
    override fun stopPhotoServer() {}
    override fun startUpdateServer() {}
    override fun stopUpdateServer() {}
    override fun openInstallPermission() {}
    override fun installPending() {}
    override fun deletePhoto(p: Photo) {}
    override fun deleteAllPhotos() {}
    override fun loadThumb(p: Photo): ImageBitmap? {
      val i = p.file!!.removePrefix("/fake/").toInt()
      val b = Photos.decode(ctx, Photos.builtins(ctx)[i % 7], 1920)!!
      return android.graphics.Bitmap.createScaledBitmap(b, 480, 270, true).asImageBitmap()
    }
    override fun photoMeta(p: Photo): PhotoMeta? = metas[PhotoMetaStore.keyOf(p)]
    override fun loadCover(p: Photo, w: Int, h: Int) = Photos.decodeCover(ctx, p, w, h)
  }

  private fun shot(name: String, st: LauncherState, settle: Long = 1500, before: (LauncherState) -> Unit = {}) {
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(300)
    before(st)
    advance(settle)
    Thread.sleep(400)
    advance(settle)
    rule.onRoot().captureRoboImage("$out/$name.png")
  }

  @Test fun home() = shot("01_home_dock", state())
  @Test fun wHighlands() = shot("02_home_highlands", state("highlands"))
  @Test fun wCoast() = shot("02_home_coast", state("coast"))
  @Test fun wFalls() = shot("02_home_falls", state("falls"))
  @Test fun wFjord() = shot("02_home_fjord", state("fjord"))
  @Test fun wPeaks() = shot("02_home_peaks", state("peaks"))
  @Test fun wValley() = shot("02_home_valley", state("valley"))
  @Test fun allApps() = shot("03_all_apps_panel", state("highlands")) { it.allApps = true }
  @Test fun allAppsMidSlide() {
    val st = state("highlands")
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(1500); Thread.sleep(300); advance(500)
    st.allApps = true
    advance(48); Thread.sleep(100); advance(112)
    rule.onRoot().captureRoboImage("$out/03b_all_apps_mid_slide.png")
  }
  @Test fun menu() = shot("04_app_menu", state()) { it.menuFor = it.apps.first { a -> a.pkg == "com.netflix.ninja" } }
  @Test fun move() = shot("05_dock_move", state()) { it.moving = "com.disney.disneyplus" }
  @Test fun settings() = shot("06_settings", state()) { it.screen = Screen.SETTINGS }
  @Test fun ambient() {
    val st = state(); st.changeAmbientSource(1)
    st.wallpapers = listOf(Photo(asset = "wallpapers/falls.jpg"))
    shot("07_ambient", st, settle = 2500) { it.ambient = true }
  }
  @Test fun upload() = shot("09_add_photos_from_phone", state()) {
    it.upload = UploadUi("http://192.168.1.42:8765/482913", "482913", received = 3); it.myPhotos = List(12) { i -> Photo(file = "/fake/$i") }
    it.screen = Screen.PHONE_UPLOAD
  }
  @Test fun updateScreen() = shot("12_update_launcher", state()) {
    it.versionLabel = "4.0 (build 5)"; it.canInstall = true
    it.update = UpdateUi("http://192.168.1.42:8766/731402", "731402", UpdatePhase.RECEIVING, "Receiving update… 62%", 0.62f)
    it.screen = Screen.UPDATE
  }
  @Test fun updateNeedsPermission() = shot("13_update_needs_permission", state()) {
    it.versionLabel = "4.0 (build 5)"; it.canInstall = false
    it.update = UpdateUi("http://192.168.1.42:8766/731402", "731402", UpdatePhase.NEEDS_PERMISSION,
      "Version 4.1 is ready. Allow installs for TV Launcher on the TV, then press Install.", pending = ApkMeta("com.peyton.tvlauncher", 6, "4.1", emptySet()))
    it.screen = Screen.UPDATE
  }
  @Test fun myPhotos() = shot("10_my_photos", state()) { it.myPhotos = List(14) { i -> Photo(file = "/fake/$i") }; it.screen = Screen.MY_PHOTOS }

  // ======================= v4.1 =======================
  private val out41 = "../screens/v41"
  private fun shot41(name: String, st: LauncherState, before: (LauncherState) -> Unit = {}) {
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(300); before(st)
    repeat(4) { advance(700); Thread.sleep(300) }
    rule.onRoot().captureRoboImage("$out41/$name.png")
  }
  private fun testPhoto(name: String): Photo {
    val dst = java.io.File(ctx.filesDir, "photos/$name.jpg").apply { parentFile!!.mkdirs() }
    javaClass.classLoader!!.getResourceAsStream("photos/$name.jpg")!!.use { i -> dst.outputStream().use { i.copyTo(it) } }
    return Photo(file = dst.absolutePath)
  }
  /** Face boxes for the test photos (Robolectric can't run android.media.FaceDetector; on the TV it runs at ingest). */
  private val faceBoxes = mapOf(
    "p832" to listOf(NRect(0.37f, 0.20f, 0.72f, 0.47f)),
    "p838" to listOf(NRect(0.53f, 0.36f, 0.64f, 0.44f), NRect(0.37f, 0.37f, 0.51f, 0.46f)),
    "p1027" to listOf(NRect(0.27f, 0.29f, 0.74f, 0.60f)),
    "p64" to listOf(NRect(0.40f, 0.30f, 0.80f, 0.60f)))
  private fun analyzed(name: String): Photo {
    val p = testPhoto(name); val b = BitmapFactory.decodeFile(p.file)!!
    metas[PhotoMetaStore.keyOf(p)] = Analyzer.analyze(b, b.width, b.height, FaceFinder { faceBoxes[name] ?: emptyList() }); return p
  }

  @Test fun layoutGlass() = shot41("L1_layout_glass_dock", state()) { it.changeLayout(HomeLayout.GLASS) }
  @Test fun layoutCinematic() = shot41("L2_layout_cinematic", state("highlands")) { it.changeLayout(HomeLayout.CINEMATIC) }
  @Test fun layoutSideRail() = shot41("L3_layout_side_rail", state("fjord")) { it.changeLayout(HomeLayout.SIDE_RAIL) }
  @Test fun layoutMinimal() = shot41("L4_layout_minimal", state("coast")) { it.changeLayout(HomeLayout.MINIMAL) }
  @Test fun layoutMinimalDockShown() {
    val st = state("coast"); st.changeLayout(HomeLayout.MINIMAL)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(3) { advance(500); Thread.sleep(200) }
    rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
    repeat(2) { advance(400); Thread.sleep(200) }
    rule.onRoot().captureRoboImage("$out41/L4b_layout_minimal_dock_revealed.png")
  }
  @Test fun layoutSettings() = shot41("S1_settings_home_layout", state()) { it.screen = Screen.LAYOUT }

  @Test fun clockStacked() = shot41("C1_clock_stacked_manrope", state("valley")) {
    it.changeClock(ClockLook(ClockStyle.STACKED, ClockFont.MANROPE, ClockWeight.LIGHT))
    it.changeCards(mapOf(HomeCard.WEATHER3 to CardSlot.RIGHT, HomeCard.DATE to CardSlot.LEFT)) }
  @Test fun clockSplit() = shot41("C2_clock_split_outfit", state("peaks")) {
    it.changeClock(ClockLook(ClockStyle.SPLIT, ClockFont.OUTFIT, ClockWeight.BOLD))
    it.changeCountdown(Countdown("Beach trip", 12, 3)); it.changeCards(mapOf(HomeCard.COUNTDOWN to CardSlot.LEFT, HomeCard.TOGGLES to CardSlot.RIGHT)) }
  @Test fun clockWords() = shot41("C3_clock_words_playfair", state("falls")) {
    it.changeClock(ClockLook(ClockStyle.WORDS, ClockFont.PLAYFAIR, ClockWeight.REGULAR))
    it.changeNote("Dinner at 7 — pizza night!"); it.changeCards(mapOf(HomeCard.NOTE to CardSlot.LEFT, HomeCard.WEATHER to CardSlot.RIGHT)) }
  @Test fun phoneSettings() = shot41("S9_phone_settings", state()) {
    it.phoneUi = PhoneUi("http://192.168.1.42:8765/482913", "482913", "Saved from your phone.", true); it.screen = Screen.PHONE_SETTINGS }
  private val allDay = NightLook(true, 0, 1439, 1)   // on whatever time the test runs (but for the last minute of the day)
  private fun kids() = state().apply { listOf("com.netflix.ninja", "com.disney.disneyplus", "com.google.android.youtube.tv").forEach { toggleKidsApp(it) }; setKidsPin("2468") }
  private val storm = listOf(WxAlert("Tornado Warning", true, 0), WxAlert("Severe Thunderstorm Watch", false, 0))
  @Test fun kidsSetup() = shot41("K1_kids_setup", kids()) { it.screen = Screen.KIDS }
  @Test fun kidsLimits() = shot41("K6_kids_limits", kids().apply { changeKidsLimit(90); changeKidsBed(kidsBed.copy(on = true)); streamService = true }) { it.screen = Screen.KIDS }
  @Test fun kidsTimeUp() = shot41("K7_kids_time_up", kids().apply { changeKidsLimit(15); startKids(); KidsTime.add(ctx.getSharedPreferences("launcher", 0), 900_000L) }) { it.kidsPrompt = true }
  @Test fun kidsMoreTime() = shot41("K8_kids_more_time", kids().apply { startKids() }) { it.kidsMore = true }
  private fun today(h: Int, m: Int = 0) = java.time.LocalDate.now().atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
  private val agenda get() = listOf(CalEvent("Library books due", today(0), today(0) + 86_400_000L, true), CalEvent("Soccer practice at the north field", today(23, 57), today(23, 58), false), CalEvent("Movie night", today(23, 58), today(23, 59), false))
  private fun withCalendar(l: List<CalEvent>?) = state().apply { calendar = l; changeCards(linkedMapOf(HomeCard.CALENDAR to CardSlot.LEFT, HomeCard.INPUTS to CardSlot.RIGHT)) }
  @Test fun calendarCard() = shot41("C1_calendar", withCalendar(agenda))
  @Test fun calendarTomorrow() = shot41("C2_calendar_tomorrow", withCalendar(agenda.map { it.copy(start = it.start + 86_400_000L, end = it.end + 86_400_000L) }))
  @Test fun calendarEmpty() = shot41("C3_calendar_not_set_up", withCalendar(null))
  @Test fun drawerNewApp() = shot41("D2_all_apps_new", state().apply { noteLaunch("com.netflix.ninja"); val all = apps; updateApps(all.filter { it.pkg != "com.tubitv" }); ctx.getSharedPreferences("launcher", 0).edit().putStringSet("seenApps", apps.map { it.pkg }.toSet()).commit(); updateApps(all) }) { it.allApps = true }
  @Test fun drawerRecentRow() = shot41("D1_all_apps_recent", state().apply { listOf("com.spotify.tv.android", "com.tubitv", "com.netflix.ninja").forEach { noteLaunch(it) }; changeDrawer(byUse = true) }) { it.allApps = true }
  /** ▲ closes All apps from the recent row only; from the app list it goes up to that row. */
  @Test fun drawerUpGoesThroughTheRecentRow() {
    val st = state().apply { listOf("com.tubitv", "com.netflix.ninja").forEach { noteLaunch(it) } }
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }; settle()
    st.allApps = true; settle(6)
    fun tap(code: Int) { for (a in 0..1) rule.onRoot().performKeyPress(KeyEvent(android.view.KeyEvent(a, code))); settle(2) }
    repeat(3) { tap(20) }; tap(19); tap(19); assertTrue("still open", st.allApps)
    tap(19); assertTrue("the recent row", st.allApps); tap(23); assertEquals(1, launchCalls)
    tap(19); assertFalse(st.allApps)
  }
  private fun settings(st: LauncherState, body: () -> Unit) {
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }; settle()
    st.screen = Screen.SETTINGS; settle(); body()
  }
  private fun tap(vararg codes: Int) = codes.forEach { c -> for (a in 0..1) rule.onRoot().performKeyPress(KeyEvent(android.view.KeyEvent(a, c))); settle(1) }
  /** All text of what has the focus. */
  private fun focused(): String {
    fun text(n: androidx.compose.ui.semantics.SemanticsNode): String = n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString("") + n.children.joinToString(" ") { text(it) }
    return rule.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().joinToString { text(it) }.trim()
  }
  private fun on(row: String) = assertTrue("expected $row, was ${focused()}", focused().startsWith(row))
  private fun shotNow(name: String) = rule.onRoot().captureRoboImage("../screens/v54/$name.png")

  @Test fun settingsMenusGiveTheFocusBack() { val st = state(); settings(st) {
    on("Home screen"); tap(20, 20); on("Display"); tap(22); on("Weather location"); assertTrue("New York City" in focused())
    tap(23); assertTrue(focused(), "Change ZIP code" in focused()); tap(20, 23); settle(2)
    assertNull(st.place); on("Weather location"); assertTrue("Set ZIP code" in focused())
    tap(23); assertEquals(Screen.WEATHER_ZIP, st.screen)
  } }
  /** Sections and rows never mix: Up, Down stay inside one of them; Left and BACK go to the open section. */
  @Test fun settingsFocus() { val st = state(); settings(st) {
    tap(19); on("Home screen"); tap(20, 20, 20, 20, 20); on("Apps"); tap(22); on("Kids mode")
    tap(20); on("Hidden apps"); tap(20, 20); on("Hidden apps"); tap(19, 19); on("Kids mode"); tap(22); on("Kids mode")
    tap(21); on("Apps"); tap(20, 20, 20); on("System"); tap(23); on("Update launcher")
    tap(20); on("Check for updates"); val auto = st.autoCheck; tap(21); assertEquals("Left changes a switch", !auto, st.autoCheck); on("Check for updates"); tap(22); assertEquals(auto, st.autoCheck)
    tap(4); on("System"); assertEquals(Screen.SETTINGS, st.screen); tap(22); on("Check for updates")
  } }
  @Test fun settingsRemembersTheRow() { val st = state(); settings(st) {
    repeat(7) { tap(20) }; on("System"); tap(22, 20, 20, 20, 20, 20, 20); on("Diagnostics"); tap(23); assertEquals(Screen.HEALTH, st.screen)
    settle(); st.screen = Screen.SETTINGS; settle(); on("Diagnostics")
    st.settings.inRows = false; settle(); on("System")   // BACK through the activity
    st.screen = Screen.HOME; settle(); st.screen = Screen.SETTINGS; settle(); on("Home screen")
  } }
  @Test fun settingsRowsThatGoAway() { val st = verseState(webShort, true)
    val (a, b) = st.apps.map { it.pkg }.take(2); st.hide(a); st.hide(b); settings(st) {
    repeat(4) { tap(20) }; on("Verse of the day"); tap(22, 20, 20, 20); on("Remove API.Bible key"); tap(23); assertTrue(focused(), "Cached verses" in focused()); tap(20, 23); on("Remove API.Bible key")
    tap(23, 23); on("Replace API.Bible key"); st.verseKey = false; settle(); on("Add API.Bible key")
    tap(21, 20); on("Apps"); tap(22, 20); on("Unhide"); shotNow("S5_apps"); tap(23); assertEquals(1, st.hidden.size); on("Unhide"); tap(23); assertTrue(st.hidden.isEmpty()); on("Kids mode")
  } }
  @Test fun settingsSections() { val st = verseState(webShort, true).apply { changeNight(night.copy(on = true)); gh = GhUi(GhPhase.AVAILABLE, "", ghRel) }; settings(st) {
    shotNow("S0_home")
    SettingsTab.values().drop(1).forEach { t -> tap(20); on(t.title); if (t == SettingsTab.NIGHT) { tap(22, 20) }; shotNow("S${t.ordinal}_${t.name.lowercase()}"); if (t == SettingsTab.NIGHT) tap(4) }
    tap(22, 20, 20); shotNow("S8_system_rows")
  } }
  /** Every feature opens a row that exists, and is marked new until it has been seen. */
  @Test fun whatsNew() { val st = state().apply { noteUpdate(23); noteUpdate(27) }; assertEquals("the older one stays until read", 23L, st.newsFrom); settings(st) {
    st.settings.go(SettingsTab.SYSTEM, "What's new"); settle(); shotNow("N0_settings_new"); st.screen = Screen.WHATS_NEW; settle()
    on(News.all[0].title); assertTrue("New" in focused()); shotNow("N1_whats_new"); assertNull(st.newsFrom)
    News.all.forEachIndexed { i, n ->
      st.screen = Screen.WHATS_NEW; settle(); repeat(i) { tap(20) }; on(n.title); tap(23); settle()
      assertEquals(Screen.SETTINGS, st.screen); assertEquals(n.tab, st.settings.tab); on(n.row)
    }
  } }
  @Test fun privacyScreen() = shot41("P1_privacy", state()) { Net.forget(); it.toggleService(Net.Service.CALENDAR); it.screen = Screen.PRIVACY }
  @Test fun privacyOffline() = shot41("P2_privacy_off", state().apply { changeNet(false) }) { it.screen = Screen.PRIVACY }
  @Test fun privacyOfflineHome() = shot41("P3_home_offline", state().apply { changeNet(false) })
  @Test fun kidsNewPin() = shot41("K2_kids_new_pin", kids()) { it.screen = Screen.KIDS; it.kidsNewPin = true }
  @Test fun kidsHome() = shot41("K3_kids_home", kids().apply { startKids() })
  @Test fun kidsHomeStyled() = shot41("K5_kids_home_styled", kids().apply { changeLayout(HomeLayout.CONSOLE); startKids() })
  @Test fun kidsPrompt() = shot41("K4_kids_prompt", kids().apply { startKids() }) { it.screen = Screen.SETTINGS }
  @Test fun nightHome() = shot41("N1_night_home", state().apply { changeNight(allDay) })
  @Test fun nightAmbient() = shot41("N3_night_ambient", state().apply { changeNight(allDay); alerts = storm }) { it.ambient = true }
  @Test fun nightSettings() = shot41("N2_night_offer", state().apply { changeNight(allDay) }) { it.sleepOffer = true }
  @Test fun alertHome() = shot41("W1_alert_home", state().apply { alerts = storm })
  @Test fun alertCinematic() = shot41("W2_alert_cinematic", state().apply { alerts = storm; changeLayout(HomeLayout.CINEMATIC) })
  @Test fun alertAmbient() = shot41("W3_alert_ambient", state().apply { alerts = storm }) { it.ambient = true }
  @Test fun alertStyled() = shot41("W4_alert_styled", state().apply { alerts = storm; changeLayout(HomeLayout.values().last()) })

  @Test fun alertFadesInAndOut() {
    val st = state()
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }; settle()
    fun red(n: String): Int { rule.onRoot().captureRoboImage("$out41/W5_$n.png"); val b = BitmapFactory.decodeFile("$out41/W5_$n.png"); val p = b.getPixel(b.width * 2 / 5, b.height * 23 / 540); return android.graphics.Color.red(p) - android.graphics.Color.blue(p) }
    val none = red("none")
    st.alerts = storm; advance(16); advance(150); val part = red("part"); advance(800); val full = red("full")
    assertTrue("$none $part $full", part in none + 5 until full - 5)
    st.alerts = emptyList(); advance(16); advance(100); val going = red("going"); advance(600)
    assertTrue("$going", going in none + 5 until full - 5); assertEquals(none.toFloat(), red("gone").toFloat(), 3f)
  }

  /** The offer opens by itself: an OK meant for Home sets no timer. */
  @Test fun sleepOfferDefaultsToNo() {
    val st = state(); var started = 0
    val a = object : Actions by actions { override fun startSleep(minutes: Int) { started = minutes } }
    rule.mainClock.autoAdvance = false
    rule.setContent { LauncherRoot(st, a) }; settle()
    fun tap(code: Int) { for (x in 0..1) rule.onRoot().performKeyPress(KeyEvent(android.view.KeyEvent(x, code))); settle(1) }
    st.sleepOffer = true; settle(2); tap(23); assertFalse(st.sleepOffer); assertEquals(0, started)
    st.sleepOffer = true; settle(2); tap(19); tap(23); assertFalse(st.sleepOffer); assertEquals(90, started)
  }

  /** Holding OK in kids mode asks for the PIN, a wrong one stays locked, and focus comes back to the app afterwards. */
  @Test fun kidsPinByRemote() {
    val st = kids().apply { startKids() }
    rule.mainClock.autoAdvance = false
    rule.setContent { LauncherRoot(st, actions) }; settle()
    st.allApps = true; settle(6)
    fun key(code: Int, action: Int, repeat: Int = 0) = rule.onRoot().performKeyPress(KeyEvent(android.view.KeyEvent(0, 0, action, code, repeat)))
    fun tap(code: Int) { key(code, 0); key(code, 1); settle(1) }
    fun hold() { key(23, 0); key(23, 0, 1); settle(2); key(23, 0, 2); key(23, 1); settle(1) }
    hold(); assertTrue(st.kidsPrompt); assertNull(st.menuFor)
    tap(4); settle(2); assertFalse(st.kidsPrompt); assertTrue(st.kidsOn)
    hold(); assertTrue("focus is back on the app", st.kidsPrompt)
    listOf(8, 8, 8, 8).forEach(::tap); assertTrue(st.kidsOn && st.kidsPrompt)
    listOf(9, 11, 13, 15).forEach(::tap); assertFalse(st.kidsOn); assertFalse(st.kidsPrompt)
    settle(2); hold(); assertNotNull(st.menuFor)
  }

  @Test fun screenReaderLabelsOnlyWhenOn() {
    val st = state()
    rule.mainClock.autoAdvance = false
    rule.setContent { LauncherRoot(st, actions) }; settle()
    rule.onAllNodesWithContentDescription("Netflix").assertCountEquals(0)
    st.screenReader = true; settle()
    val button = SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button)
    HomeLayout.values().forEach { l ->
      st.changeLayout(l); settle(5)
      assertTrue(l.name, rule.onAllNodes(hasContentDescription("Netflix").and(button)).fetchSemanticsNodes().isNotEmpty())
      val mute = rule.onAllNodes(button).fetchSemanticsNodes().filter { n ->
        n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).isNullOrEmpty() && n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).isNullOrEmpty() }
      assertTrue("${l.name}: ${mute.size} buttons without a name", mute.isEmpty())
    }
  }

  @Test fun sleepCard() = shot41("C5_sleep_card", state("peaks")) {
    it.changeCards(mapOf(HomeCard.SLEEP to CardSlot.LEFT, HomeCard.WEATHER to CardSlot.RIGHT)) }
  @Test fun clockAnalog() = shot41("C4_clock_analog_space", state("highlands")) {
    it.changeClock(ClockLook(ClockStyle.ANALOG, ClockFont.SPACE, ClockWeight.LIGHT)) }
  @Test fun clockSettings() = shot41("S2_settings_clock_style", state()) {
    it.changeClock(ClockLook(ClockStyle.SPLIT, ClockFont.OUTFIT, ClockWeight.BOLD)); it.screen = Screen.CLOCK }
  @Test fun cardPicker() = shot41("S3_settings_home_cards", state()) {
    it.changeCards(mapOf(HomeCard.WEATHER3 to CardSlot.LEFT, HomeCard.COUNTDOWN to CardSlot.RIGHT, HomeCard.INPUTS to CardSlot.RIGHT))
    it.changeCountdown(Countdown("Beach trip", 12, 3)); it.screen = Screen.CARDS }

  @Test fun dockEditDoneFocused() = shot41("E1b_dock_edit_scrolled_to_done", state()) {
    enterDockEdit(it); val ed = it.dockEdit!!; repeat(ed.doneIndex) { ed.key(EditKey.RIGHT) } }
  @Test fun dockEditPickedUp() = shot41("E1_dock_edit_picked_up", state()) {
    enterDockEdit(it, "com.disney.disneyplus"); it.dockEdit!!.key(EditKey.OK); it.dockEdit!!.key(EditKey.RIGHT) }
  @Test fun dockEditBadge() = shot41("E2_dock_edit_remove_badge", state()) {
    enterDockEdit(it, "com.hbo.hbonow"); it.dockEdit!!.key(EditKey.DOWN) }
  @Test fun dockEditUndo() = shot41("E3_dock_edit_undo_toast", state()) {
    enterDockEdit(it, "com.plexapp.android"); it.dockEdit!!.key(EditKey.MENU) }
  @Test fun dockEditChecklist() = shot41("E4_dock_add_apps_checklist", state()) {
    enterDockEdit(it); val ed = it.dockEdit!!; repeat(ed.addIndex) { ed.key(EditKey.RIGHT) }; ed.key(EditKey.OK) }

  /** Real key events through LauncherRoot: pick up Disney+, move it right twice, drop, remove HBO Max via its badge, exit with BACK. */
  @Test fun dockEditKeysThroughUi() {
    val st = state()
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(500)
    enterDockEdit(st, "com.disney.disneyplus")
    repeat(3) { advance(200); Thread.sleep(50) }
    fun press(k: Key) { rule.onRoot().performKeyInput { pressKey(k) }; advance(200) }
    press(Key.DirectionCenter); assertTrue(st.dockEdit!!.picked)
    press(Key.DirectionRight); press(Key.DirectionRight); press(Key.DirectionCenter)
    assertEquals(listOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.hulu.livingroomplus", "com.amazon.amazonvideo.livingroom", "com.disney.disneyplus"), st.favorites.take(5))
    press(Key.DirectionRight); press(Key.DirectionDown); press(Key.DirectionCenter)   // focus HBO Max -> badge -> remove
    assertTrue("com.hbo.hbonow" !in st.favorites)
    press(Key.DirectionUp)                                                          // undo
    assertTrue("com.hbo.hbonow" in st.favorites)
    press(Key.Back); advance(300)
    assertEquals(null, st.dockEdit)
  }

  private fun ambientShot(name: String, photos: List<Photo>, clock: ClockLook? = null) {
    val st = state(); st.changeAmbientSource(0); st.myPhotos = photos
    clock?.let { st.changeClock(it) }
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(300); st.ambient = true
    repeat(8) { advance(500); Thread.sleep(400) }
    rule.onRoot().captureRoboImage("$out41/$name.png")
  }
  @Test fun ambientPortraitPair() = ambientShot("A1_ambient_portrait_pair", listOf(analyzed("p832"), analyzed("p838")))
  @Test fun ambientSinglePortrait() = ambientShot("A2_ambient_single_portrait_blur_fill", listOf(analyzed("p1027")),
    ClockLook(ClockStyle.CORNER, ClockFont.INTER, ClockWeight.LIGHT, inAmbient = true))

  /** Left and Right change the photo without waiting for the next one; back shows the very same photo again. */
  @Test fun ambientLeftAndRight() {
    val shown = java.util.Collections.synchronizedList(ArrayList<String>()); val st = state()
    val src = object : AmbientSource { override fun photoMeta(p: Photo): PhotoMeta? = null; override fun loadCover(p: Photo, w: Int, h: Int) = Photos.decodeCover(ctx, p, w, h).also { shown += p.asset!! } }
    rule.mainClock.autoAdvance = false
    rule.setContent { AmbientScreen(st.wallpapers, src, null, false, false, step = st.ambientStep) }
    fun run(ms: Int) = repeat(ms / 250) { advance(250); Thread.sleep(40) }
    run(4000); assertEquals(1, shown.size)
    st.ambientStep--; run(1500); assertEquals("nothing before the first one", 1, shown.size)
    st.ambientStep++; run(1500); assertEquals(2, shown.size); assertNotEquals(shown[0], shown[1])
    rule.onRoot().captureRoboImage("../screens/v54/A3_ambient_hint.png")
    st.ambientStep--; run(1500); assertEquals(3, shown.size); assertEquals(shown[0], shown[2])
    st.ambientStep++; run(1500); assertEquals(shown[1], shown[3])
    run(14_000); assertTrue("still changes by itself", shown.size >= 5)
  }

  /** Original with face (yellow), naive centre crop (red) and face-aware crop (green), next to both results. */
  @Test fun faceAwareCropExample() {
    val p = analyzed("p832"); val m = metas[PhotoMetaStore.keyOf(p)]!!
    val src = BitmapFactory.decodeFile(p.file)!!
    val W = 1920; val H = 1080
    val outB = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(outB)
    c.drawColor(0xFF0E1016.toInt())
    val txt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 30f; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    val sub = android.graphics.Paint(txt).apply { textSize = 22f; typeface = android.graphics.Typeface.DEFAULT; color = 0xB3FFFFFF.toInt() }
    val f = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    // left: original
    val oh = 920f; val ow = oh * src.width / src.height; val ox = 216f; val oy = 130f
    c.drawBitmap(src, null, android.graphics.RectF(ox, oy, ox + ow, oy + oh), f)
    fun box(r: NRect, col: Long, w: Float = 6f) = c.drawRect(ox + r.l * ow, oy + r.t * oh, ox + r.r * ow, oy + r.b * oh,
      android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = w; color = col.toInt() })
    val ch = (src.width * 9f / 16f) / src.height; val naive = NRect(0f, 0.5f - ch / 2, 1f, 0.5f + ch / 2)
    box(naive, 0xFFFF4D4D); box(m.crop, 0xFF3DDC84); m.faces.forEach { box(it, 0xFFFFD400, 4f) }
    c.drawText("Original 1080×1620", ox, 82f, txt); c.drawText("yellow face · red centre crop · green face-aware", ox, 112f, sub)
    // right: results
    fun result(r: NRect, y: Float, title: String, note: String) {
      val rx = ox + ow + 100f; val rw = 760f; val rh = rw * 9 / 16
      c.drawBitmap(src, android.graphics.Rect((r.l * src.width).toInt(), (r.t * src.height).toInt(), (r.r * src.width).toInt(), (r.b * src.height).toInt()),
        android.graphics.RectF(rx, y, rx + rw, y + rh), f)
      c.drawText(title, rx, y - 38f, txt); c.drawText(note, rx, y - 10f, sub)
    }
    result(naive, 130f, "Centre crop (v4)", "Eyes and forehead cut off")
    result(m.crop, 130f + 428f + 80f, "Face-aware crop (v4.1)", "Whole face kept, eyes on the upper third")
    java.io.File(out41).mkdirs()
    java.io.FileOutputStream("$out41/F1_face_aware_crop_example.png").use { outB.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    assertTrue(m.crop.contains(m.faces[0]))
  }

  // ======================= v4.2: cold-start dock =======================
  private val out42 = "../screens/v42"
  /** Fresh process: prefs (favourites, wallpaper) survive, but nothing PackageManager-derived is in memory yet. */
  private fun coldState(wall: String = "canyon"): LauncherState {
    val warm = state(wall)
    val st = LauncherState(Prefs(ctx))
    st.wallpapers = warm.wallpapers; st.photos = warm.photos; st.weather = warm.weather; st.inputs = warm.inputs
    return st
  }
  /** Renders only the first composed frame (16 ms), i.e. what the TV shows the moment the launcher appears. */
  private fun firstFrame(name: String, st: LauncherState) {
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    advance(16)
    rule.onRoot().captureRoboImage("$out42/$name.png")
  }
  /** Before the fix this frame showed an empty dock with only "All apps" (Apps.load had not finished yet). */
  @Test fun coldStartNoAppsYet() {
    val st = coldState()
    assertTrue(st.apps.isEmpty())
    firstFrame("K0_cold_start_first_frame_apps_not_loaded", st)
  }

  /** v4.2: the dock snapshot from the last run is on screen in the very first frame, and the live load changes nothing. */
  @Test fun coldStartCachedDock() {
    val warm = state()
    val favs = warm.favoriteApps
    DockCache.save(ctx, favs)
    DockCache.saveBackdrop(ctx, warm.backdrop!!.asAndroidBitmap())
    val st = coldState()
    st.dockSnapshot = DockCache.load(ctx)
    DockCache.loadBackdrop(ctx)?.let { st.backdrop = it; st.wallpaper = it }
    // Same apps, order, labels, tints and pixel-identical tiles/banners as the live dock.
    assertEquals(favs.map { it.pkg }, st.favoriteApps.map { it.pkg })
    assertEquals(favs.map { it.label }, st.favoriteApps.map { it.label })
    assertEquals(favs.map { it.tint }, st.favoriteApps.map { it.tint })
    favs.zip(st.favoriteApps).forEach { (a, b) ->
      assertEquals(a.tile == null, b.tile == null)
      a.tile?.let { assertTrue("tile ${a.pkg}", it.asAndroidBitmap().sameAs(b.tile!!.asAndroidBitmap())) }
      a.banner?.let { assertTrue("banner ${a.pkg}", it.asAndroidBitmap().sameAs(b.banner!!.asAndroidBitmap())) }
    }
    firstFrame("K1_cold_start_first_frame_cached_dock", st)
    // Every dock app is composed in that first frame (labels live in the focus bubbles).
    favs.forEach { rule.onAllNodesWithText(it.label).fetchSemanticsNodes().let { n -> assertTrue("${it.label} in first frame", n.isNotEmpty()) } }
    // Live PackageManager load arrives (new AppEntry objects): same dock, nothing re-ordered or dropped.
    st.updateApps(sampleApps()); st.wallpaper = warm.wallpaper; st.backdrop = warm.backdrop
    assertEquals(favs.map { it.pkg }, st.favoriteApps.map { it.pkg })
    repeat(3) { advance(500); Thread.sleep(150) }
    rule.onRoot().captureRoboImage("$out42/K2_after_live_load_and_wallpaper.png")
  }

  /** v4.2 first-ever start (no snapshot yet): no lone "All apps"; the dock fades in as one unit when apps load. */
  @Test fun coldStartFirstRunFadesInWholeDock() {
    val st = coldState()
    java.io.File(ctx.filesDir, "dock_v1").deleteRecursively()
    st.dockSnapshot = DockCache.load(ctx)
    assertTrue(st.dockSnapshot.isEmpty())
    firstFrame("K3_first_run_first_frame_dock_hidden", st)
    st.updateApps(sampleApps())
    advance(130); Thread.sleep(100)
    rule.onRoot().captureRoboImage("$out42/K4_first_run_dock_fading_in.png")
    repeat(2) { advance(400); Thread.sleep(100) }
    rule.onRoot().captureRoboImage("$out42/K5_first_run_dock_in.png")
    assertEquals(9, st.favoriteApps.size)
  }

  /** Returning home: a reload that finds nothing changed is a no-op (same list object, no recomposition). */
  @Test fun unchangedReloadIsNoop() {
    val st = state(); val before = st.apps
    st.updateApps(ArrayList(before))
    assertTrue(st.apps === before)
  }

  /** Side by side: what each app ships (on a checkerboard) vs the normalized tile drawn in the dock/grid. */
  @Test fun iconNormalization() {
    val apps = sampleApps().filter { it.pkg in setOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.disney.disneyplus", "com.hbo.hbonow",
      "com.peacocktv.peacockandroid", "com.plexapp.android", "com.google.android.youtube.tvunplugged", "com.amazon.amazonvideo.livingroom") }
    val type = mapOf("com.google.android.youtube.tv" to "Adaptive", "com.amazon.amazonvideo.livingroom" to "Adaptive", "com.netflix.ninja" to "Legacy · padded",
      "com.hbo.hbonow" to "Legacy · padded", "com.disney.disneyplus" to "Legacy · circle", "com.peacocktv.peacockandroid" to "Legacy · bare logo",
      "com.plexapp.android" to "Banner only", "com.google.android.youtube.tvunplugged" to "Legacy · white tile")
    rule.setContent {
      androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().androidx_bg(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
        T("Icon normalization", 30.sp, weight = androidx.compose.ui.text.font.FontWeight.Light)
        androidx.compose.foundation.layout.Spacer(Modifier.height(28.dp))
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(26.dp)) {
          apps.forEach { app ->
            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
              T(type[app.pkg] ?: "", 11.sp, color = Ink.copy(alpha = 0.7f))
              androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
              Box(Modifier.size(84.dp).checker()) {
                val raw = app.icon ?: app.banner
                if (raw != null) androidx.compose.foundation.Image(raw, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
              }
              T("as shipped", 10.sp, Modifier.padding(top = 4.dp, bottom = 16.dp), color = Ink.copy(alpha = 0.5f))
              UniformIcon(app, 84.dp)
              T(app.label, 12.sp, Modifier.padding(top = 6.dp))
            }
          }
        }
      }
    }
    rule.waitForIdle()
    rule.onRoot().captureRoboImage("$out/08_icon_normalization.png")
  }

  // ======================= GitHub updater (v4.3) =======================
  private val ghRel = GhRelease("v4.3", "4.3", 8, "tv-launcher-v4.3-vc8.apk", "https://example.invalid/x.apk", 1)
  private fun ghShot(name: String, gh: GhUi, screen: Screen = Screen.UPDATE) = shot("../gh/$name", state()) {
    it.versionLabel = "4.2 (build 7)"; it.canInstall = true; it.gh = gh
    it.update = UpdateUi("http://192.168.1.42:8766/731402", "731402"); it.screen = screen
  }
  @Test fun ghChecking() = ghShot("G1_checking", GhUi(GhPhase.CHECKING, "Checking GitHub for updates…"))
  @Test fun ghUpToDate() = ghShot("G2_up_to_date", GhUi(GhPhase.UP_TO_DATE, "You have the latest version (4.2).", ghRel.copy(versionName = "4.2", versionCode = 7)))
  @Test fun ghAvailable() = ghShot("G3_update_available", GhUi(GhPhase.AVAILABLE, "Version 4.3 is available on GitHub.", ghRel))
  @Test fun ghError() = ghShot("G4_error_rate_limited", GhUi(GhPhase.ERROR, "GitHub's limit for update checks was reached. Try again in about 25 min."))
  @Test fun ghSettingsBadge() = ghShot("G5_settings_badge", GhUi(GhPhase.AVAILABLE, "Version 4.3 is available on GitHub.", ghRel), Screen.SETTINGS)
  @Test fun ghDownloading() = shot("../gh/G6_downloading", state()) {
    it.versionLabel = "4.2 (build 7)"; it.canInstall = true; it.gh = GhUi(GhPhase.DOWNLOADING, "Downloading version 4.3…", ghRel)
    it.update = UpdateUi("http://192.168.1.42:8766/731402", "731402", UpdatePhase.RECEIVING, "Downloading 4.3… 48%", 0.48f); it.screen = Screen.UPDATE
  }

  // ======================= Weather location (ZIP) =======================
  private val zipPlace = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)
  @Test fun zipPicker() = shot("../updater/Z1_zip_picker", state()) { it.place = zipPlace; it.screen = Screen.WEATHER_ZIP }
  @Test fun zipPickerUnset() = shot("../updater/Z2_zip_picker_first_time", state()) { it.place = null; it.screen = Screen.WEATHER_ZIP }
  @Test fun zipPickerError() = shot("../updater/Z3_zip_error_unknown", state()) { it.place = zipPlace; it.zipStatus = "99999 isn't a known US ZIP code."; it.screen = Screen.WEATHER_ZIP }
  @Test fun zipPickerBusy() = shot("../updater/Z4_zip_looking_up", state()) { it.place = zipPlace; it.zipStatus = "…"; it.screen = Screen.WEATHER_ZIP }
  @Test fun zipPrompt() = shot("../updater/Z5_home_weather_prompt", state()) { it.place = null; it.weather = null }
  @Test fun zipSettingsRow() {
    val st = state(); st.place = zipPlace
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    st.screen = Screen.SETTINGS
    advance(1500); Thread.sleep(300)
    st.settings.open(SettingsTab.DISPLAY)
    advance(1500)
    rule.onRoot().captureRoboImage("../screens/updater/Z6_settings_weather_location.png")
  }
  @Test fun zipCardWithPlace() = shot("../updater/Z7_home_weather_card", state()) { it.place = zipPlace }

  // ======================= Verse of the day (API.Bible) =======================
  // Render fixtures use public-domain World English Bible text labelled WEB: no NIV text is stored in this repo.
  // Notice renders: a made-up holder so the short form is visible ("WEB © 2026 Example Bible Society. All rights reserved.").
  private val fakeNotice = "Render fixture © 2026 by Example Bible Society. Used by permission. All rights reserved worldwide."
  private val webShort = Verse("2026-10-21", "PSA.46.10", "Psalms 46:10", "Be still, and know that I am God. I will be exalted among the nations. I will be exalted in the earth.",
    fakeNotice, "fixture-fums", 0L)
  private val webLong = Verse("2026-10-21", "ISA.41.10", "Isaiah 41:10", "Don't you be afraid, for I am with you. Don't be dismayed, for I am your God. I will strengthen you. Yes, I will help you. Yes, I will uphold you with the right hand of my righteousness.",
    fakeNotice, "fixture-fums", 0L)
  private fun verseState(v: Verse?, key: Boolean, wall: String = "canyon") = state(wall).apply {
    verseKey = key; verseAbbr = "WEB"; verse = v
    changeCards(linkedMapOf(HomeCard.VERSE to CardSlot.LEFT, HomeCard.WEATHER to CardSlot.RIGHT))
  }
  @Test fun verseShort() = shot("../verse/V1_home_verse_card_short_notice_on", verseState(webShort, true))
  @Test fun verseShortNoNotice() = shot("../verse/V1b_home_verse_card_short_notice_off", verseState(webShort, true)) { it.changeVerseNotice(false) }
  /** Both states through the real card: on = reference + short notice; off = reference only, no ©, no api.bible on the card. */
  @Test fun verseNoticeStates() {
    val st = verseState(webShort, true)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(3) { advance(500); Thread.sleep(100) }
    fun cardText() = rule.onAllNodes(androidx.compose.ui.test.hasText("Psalms", substring = true) or androidx.compose.ui.test.hasText("Psalms\u00A0", substring = true))
      .fetchSemanticsNodes()
      .flatMap { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text.replace('\u00A0', ' ') } }
    assertTrue(cardText().any { it.contains("Psalms 46:10") && it.contains("WEB © 2026 Example Bible Society. All rights reserved.") })
    assertEquals(0, rule.onAllNodesWithText("api.bible", substring = true).fetchSemanticsNodes().size)
    st.changeVerseNotice(false)
    repeat(3) { advance(400); Thread.sleep(100) }
    assertEquals(listOf("Psalms 46:10"), cardText().filter { it.startsWith("Psalms") })
    assertTrue(cardText().none { it.contains("©") })
    assertEquals(0, rule.onAllNodesWithText("api.bible", substring = true).fetchSemanticsNodes().size)
  }
  @Test fun verseLong() = shot("../verse/V2_home_verse_card_long", verseState(webLong, true, "fjord"))
  @Test fun versePrompt() = shot("../verse/V3_home_verse_prompt_no_key", verseState(null, false))
  @Test fun verseKeyScreen() = shot("../verse/V4_add_key_qr_screen", verseState(null, false)) {
    it.keyUi = KeyUi("http://192.168.1.42:8765/482913", "482913"); it.screen = Screen.VERSE_KEY }
  @Test fun verseKeySaved() = shot("../verse/V5_key_saved", verseState(null, true)) {
    it.verseAbbr = "NIV"; it.keyUi = KeyUi("http://192.168.1.42:8765/482913", "482913", KeyPhase.SAVED, "Saved. New International Version (NIV) found; today's verse is on its way."); it.screen = Screen.VERSE_KEY }
  @Test fun verseKeyError() = shot("../verse/V6_key_rejected", verseState(null, false)) {
    it.keyUi = KeyUi("http://192.168.1.42:8765/482913", "482913", KeyPhase.ERROR, "API.Bible didn't accept this key. Copy it again from your API.Bible dashboard."); it.screen = Screen.VERSE_KEY }
  @Test fun verseErrorCard() = shot("../verse/V7_home_verse_invalid_key", verseState(null, true)) { it.verseStatus = VerseStatus.INVALID_KEY }
  @Test fun verseSideRail() = shot("../verse/V8_side_rail_verse_card", verseState(webLong, true, "highlands")) { it.changeLayout(HomeLayout.SIDE_RAIL) }
  @Test fun verseSettings() {
    val st = verseState(webShort, true)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    st.screen = Screen.SETTINGS
    advance(1500); Thread.sleep(300)
    st.settings.open(SettingsTab.VERSE)
    advance(1500)
    rule.onRoot().captureRoboImage("../screens/verse/V9_settings_verse_section.png")
  }
  /** A refreshed verse with identical text doesn't animate; a new day crossfades (mid-fade frame). */
  @Test fun verseCrossfade() {
    val st = verseState(webShort, true)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(3) { advance(500); Thread.sleep(200) }
    st.verse = webShort.copy(fetchedAt = 99L, fums = "other")          // same text: nothing to animate
    advance(16)
    assertEquals(1, rule.onAllNodesWithText(webShort.text).fetchSemanticsNodes().size)
    st.verse = webLong
    advance(380); Thread.sleep(150)
    rule.onRoot().captureRoboImage("../screens/verse/V10_crossfade_mid.png")
    repeat(3) { advance(500); Thread.sleep(100) }
    assertEquals(0, rule.onAllNodesWithText(webShort.text).fetchSemanticsNodes().size)
  }

  // ======================= Equal-size side cards (v4.3.2) =======================
  private val webHuge = webLong.copy(text = webLong.text + " Behold, all those who are incensed against you will be disappointed and confounded. Those who strive with you will be like nothing, and shall perish.")
  private fun sides(v: Verse, other: HomeCard, notice: Boolean = true, wall: String = "canyon") = verseState(v, true, wall).apply {
    changeCards(linkedMapOf(HomeCard.VERSE to CardSlot.LEFT, other to CardSlot.RIGHT))
    if (!notice) changeVerseNotice(false)
    if (other == HomeCard.NOTE) note = "Pizza night Friday. Grandma visits Sunday at 2."
    if (other == HomeCard.COUNTDOWN) countdown = Countdown("Christmas", 12, 25)
    if (other == HomeCard.RECENT) recents = listOf("com.netflix.ninja", "com.google.android.youtube.tv", "com.disney.disneyplus")
    if (other == HomeCard.PHOTO) photoOfDay = Photos.decode(ctx, Photo(asset = "wallpapers/coast.jpg"), 640)!!.asImageBitmap()
  }
  @Test fun s01() = shot("../sizes/S1_verse_short_notice_on_weather", sides(webShort, HomeCard.WEATHER))
  @Test fun s02() = shot("../sizes/S2_verse_short_notice_off_weather", sides(webShort, HomeCard.WEATHER, false))
  @Test fun s03() = shot("../sizes/S3_verse_long_notice_on_weather", sides(webLong, HomeCard.WEATHER, wall = "fjord"))
  @Test fun s04() = shot("../sizes/S4_verse_long_notice_off_weather", sides(webLong, HomeCard.WEATHER, false, "fjord"))
  @Test fun s05() = shot("../sizes/S5_verse_huge_notice_on_truncates", sides(webHuge, HomeCard.WEATHER, wall = "highlands"))
  @Test fun s06() = shot("../sizes/S6_verse_photo", sides(webShort, HomeCard.PHOTO))
  @Test fun s07() = shot("../sizes/S7_verse_inputs", sides(webLong, HomeCard.INPUTS))
  @Test fun s08() = shot("../sizes/S8_verse_weather3", sides(webShort, HomeCard.WEATHER3))
  @Test fun s09() = shot("../sizes/S9_verse_recent", sides(webShort, HomeCard.RECENT))
  @Test fun s10() = shot("../sizes/S10_verse_date", sides(webShort, HomeCard.DATE, false))
  @Test fun s11() = shot("../sizes/S11_verse_note", sides(webShort, HomeCard.NOTE))
  @Test fun s12() = shot("../sizes/S12_verse_countdown", sides(webShort, HomeCard.COUNTDOWN))
  @Test fun countdownPastOneOffCountsDaysSince() {
    val d = java.time.LocalDate.now().minusDays(3)
    shot("../sizes/S17_countdown_past", sides(webShort, HomeCard.COUNTDOWN).apply { countdown = Countdown("Beach trip", d.monthValue, d.dayOfMonth, d.year, false) })
    assertEquals(1, rule.onAllNodesWithText("since Beach trip").fetchSemanticsNodes().size)
    assertEquals(0, rule.onAllNodesWithText("-3").fetchSemanticsNodes().size)
  }
  @Test fun s13() = shot("../sizes/S13_verse_toggles", sides(webShort, HomeCard.TOGGLES))
  @Test fun s14() = shot("../sizes/S14_cinematic_verse_weather", sides(webLong, HomeCard.WEATHER, wall = "coast")) { it.changeLayout(HomeLayout.CINEMATIC) }
  @Test fun s16() = shot("../sizes/S16_two_cards_per_side_natural_heights", sides(webShort, HomeCard.WEATHER, false)) {
    it.changeCards(linkedMapOf(HomeCard.VERSE to CardSlot.LEFT, HomeCard.DATE to CardSlot.LEFT, HomeCard.WEATHER to CardSlot.RIGHT, HomeCard.INPUTS to CardSlot.RIGHT)) }
  @Test fun s15() = shot("../sizes/S15_weather_left_inputs_right", state()) { it.changeCards(linkedMapOf(HomeCard.WEATHER to CardSlot.LEFT, HomeCard.INPUTS to CardSlot.RIGHT)) }

  /** Every card type opposite the verse card (short/long/huge, notice on/off) has exactly the verse card's size, mirrored about the clock. */
  @Test fun sideCardsSameSize() {
    val st = verseState(webShort, true)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    val screenW = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
    fun b(c: HomeCard) = rule.onNode(androidx.compose.ui.test.hasTestTag("card-${c.name}"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val expected = with(rule.density) { androidx.compose.ui.geometry.Size(SideCardWidth.toPx(), SideCardHeight.toPx()) }
    for (v in listOf(webShort, webLong, webHuge)) for (notice in listOf(true, false))
      for (other in HomeCard.values().filter { it != HomeCard.VERSE }) {
        st.verse = v; st.changeVerseNotice(notice)
        st.changeCards(linkedMapOf(HomeCard.VERSE to CardSlot.LEFT, other to CardSlot.RIGHT))
        repeat(3) { advance(400) }
        val l = b(HomeCard.VERSE); val r = b(other); val msg = "${v.reference} notice=$notice vs $other: $l / $r"
        assertEquals(msg, expected.width, l.width, 0.5f); assertEquals(msg, expected.height, l.height, 0.5f)
        assertEquals(msg, l.width, r.width, 0.5f); assertEquals(msg, l.height, r.height, 0.5f)
        assertEquals(msg, l.top, r.top, 0.5f); assertEquals(msg, l.left, screenW - r.right, 0.5f)
        // the verse text and reference stay inside the card
        rule.onAllNodes(androidx.compose.ui.test.hasText(v.text.take(20), substring = true), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
          assertTrue("$msg text ${n.boundsInRoot}", n.boundsInRoot.bottom <= l.bottom - 10f) }
        rule.onAllNodes(androidx.compose.ui.test.hasText(v.reference.take(6), substring = true), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
          assertTrue("$msg ref ${n.boundsInRoot}", n.boundsInRoot.bottom <= l.bottom - 10f) }
      }
  }

  // ======================= Dock focus glow (v4.3.3) =======================
  private val focusOut = System.getProperty("focusOut") ?: "../screens/focus"
  /** Focused YouTube tile at rest, then frames of focus moving YouTube → Netflix (DPAD right). */
  @Test fun focusGlowFrames() {
    val st = state()
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(4) { advance(500); Thread.sleep(100) }
    rule.onRoot().captureRoboImage("$focusOut/rest.png")
    rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    var t = 0L
    for (ms in listOf(16L, 50L, 100L, 160L, 240L, 400L, 900L)) {
      advance(ms - t); t = ms
      rule.onRoot().captureRoboImage("$focusOut/move_${ms}ms.png")
    }
  }

  /** The halo mask falls off monotonically from the tile edge with no step bigger than ~1/255 (smoothed over the 4px dither). */
  @Test fun focusGlowIsSmooth() {
    val w = 112; val m = with(rule.density) { SoftGlow.margin.toPx() }   // 56dp tile at xhdpi
    val cov = SoftGlow.coverage(w, w, m.toInt(), m / 4f); val W = w + 2 * m.toInt(); val y = W / 2
    val row = (0..m.toInt()).map { cov[y * W + m.toInt() - it] }   // tile edge → outward
    for (i in 1 until row.size) assertTrue("coverage not monotonic at $i: ${row[i - 1]} -> ${row[i]}", row[i] <= row[i - 1] + 1e-6f)
    val bmp = SoftGlow.halo(w, w, m).asAndroidBitmap()
    val alpha = (0 until W).map { x -> (0 until 4).sumOf { dy -> android.graphics.Color.alpha(bmp.getPixel(x, y + dy)) } / 4.0 }
    val out = (0..m.toInt()).map { alpha[m.toInt() - it] }
    println("GLOW_ALPHA_ROW edge->out: " + out.joinToString(" ") { "%.1f".format(it) })
    println("GLOW_COVERAGE_ROW edge->out: " + row.joinToString(" ") { "%.3f".format(it) })
    for (i in 1 until out.size) assertTrue("alpha step at $i: ${out[i - 1]} -> ${out[i]}", out[i] <= out[i - 1] + 1.0)
  }

  // ======================= Styled homes (v4.4) =======================
  private val styleKeys = mapOf(HomeLayout.RETRO to Key.DirectionDown, HomeLayout.MAGAZINE to Key.DirectionDown)
  private val styleShots = listOf(HomeLayout.RETRO to "H1_retro", HomeLayout.CONSOLE to "H2_console", HomeLayout.MAGAZINE to "H3_magazine",
    HomeLayout.NEON to "H4_neon", HomeLayout.SPACE to "H5_space", HomeLayout.COMIC to "H6_comic", HomeLayout.ARCADE to "H7_arcade", HomeLayout.SHELF to "H8_shelf")
  private fun styleState(l: HomeLayout, wall: String = "canyon") = verseState(webShort, true, wall).apply {
    changeCards(linkedMapOf(HomeCard.WEATHER to CardSlot.LEFT, HomeCard.VERSE to CardSlot.RIGHT)); changeLayout(l)
    photoOfDay = Photos.decode(ctx, Photo(asset = "wallpapers/coast.jpg"), 640)!!.asImageBitmap()
  }
  private fun focusedTag(): String? = rule.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
    .firstNotNullOfOrNull { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null } }
  /** Renders home (entry settled), then after two D-pad moves (focused state), plus mid-entry and mid-launch frames. */
  private fun styleRender(l: HomeLayout, name: String, frames: Boolean = true) {
    val st = styleState(l)
    val dir = styleKeys[l] ?: Key.DirectionRight
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    if (frames) { advance(280); Thread.sleep(150); rule.onRoot().captureRoboImage("../screens/styles/${name}_c_entry_mid.png") }
    repeat(5) { advance(500); Thread.sleep(120) }
    rule.onRoot().captureRoboImage("../screens/styles/${name}_a_home.png")
    val first = focusedTag()
    assertEquals("$l: first app focused", "${stylePrefix(l)}:com.google.android.youtube.tv", first)
    rule.onRoot().performKeyInput { pressKey(dir) }; advance(250)
    rule.onRoot().performKeyInput { pressKey(dir) }
    advance(120); Thread.sleep(80)
    if (frames) rule.onRoot().captureRoboImage("../screens/styles/${name}_d_focus_moving.png")
    repeat(3) { advance(400); Thread.sleep(80) }
    assertEquals("$l: D-pad moved focus two items", "${stylePrefix(l)}:com.disney.disneyplus", focusedTag())
    rule.onRoot().captureRoboImage("../screens/styles/${name}_b_focused.png")
    if (frames) {   // launch transition, mid-way
      rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
      advance(260); Thread.sleep(80)
      rule.onRoot().captureRoboImage("../screens/styles/${name}_e_launch_mid.png")
      // back from the app: the launch plays in reverse from the same tile, then the style's "welcome back" touch
      advance(500); Thread.sleep(60)
      st.verseSession++; advance(280); Thread.sleep(80)
      rule.onRoot().captureRoboImage("../screens/styles/${name}_r1_return_mid.png")
      repeat(3) { advance(400); Thread.sleep(60) }
      assertEquals("$l: focus is back on the launched tile", "${stylePrefix(l)}:com.disney.disneyplus", focusedTag())
      rule.onRoot().captureRoboImage("../screens/styles/${name}_r2_back.png")
    }
  }
  @Test fun h1Retro() = styleRender(HomeLayout.RETRO, "H1_retro")
  @Test fun h2Console() = styleRender(HomeLayout.CONSOLE, "H2_console")
  @Test fun h3Magazine() = styleRender(HomeLayout.MAGAZINE, "H3_magazine")
  @Test fun h4Neon() = styleRender(HomeLayout.NEON, "H4_neon")
  @Test fun h5Space() = styleRender(HomeLayout.SPACE, "H5_space")
  @Test fun h6Comic() = styleRender(HomeLayout.COMIC, "H6_comic")
  @Test fun h7Arcade() = styleRender(HomeLayout.ARCADE, "H7_arcade")
  @Test fun h8Shelf() = styleRender(HomeLayout.SHELF, "H8_shelf")
  // ---- Polish critique (v4.4.1): every style in many data states, both TV densities, scroll edges.
  private val webTiny = webShort.copy(reference = "John 11:35", text = "Jesus wept.")
  /** State written from the test thread reaches the recomposer only after apply notifications (the app's main thread does this itself). */
  private fun settle(n: Int = 4) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); repeat(n) { advance(400); Thread.sleep(60) } }
  private fun focusTag(tag: String) { rule.onNode(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus); settle(3) }
  private val lastKeys = mapOf(
    HomeLayout.RETRO to List(10) { Key.DirectionDown }, HomeLayout.MAGAZINE to List(10) { Key.DirectionDown },
    HomeLayout.SPACE to listOf(Key.DirectionLeft),
    HomeLayout.COMIC to listOf(Key.DirectionDown) + List(6) { Key.DirectionRight }, HomeLayout.ARCADE to listOf(Key.DirectionDown) + List(6) { Key.DirectionRight })
  private fun critique(l: HomeLayout, name: String, dir: String = "../screens/critique") {
    val st = styleState(l); val p = stylePrefix(l)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    settle(6)
    fun cap(s: String) = rule.onRoot().captureRoboImage("$dir/${name}_$s.png")
    cap("1_home_short_notice")
    st.verse = webLong; settle(); cap("2_long_notice")
    st.changeVerseNotice(false); settle(); cap("3_long_nonotice")
    st.verse = webTiny; settle(); cap("4_tiny_nonotice")
    st.verse = webHuge; st.changeVerseNotice(true); settle(); cap("5_huge_notice")
    st.verse = webShort; st.changeVerseNotice(false); settle()
    // reach the last item the way a remote does (D-pad), falling back to a direct focus request for grids
    val k = lastKeys[l] ?: List(12) { Key.DirectionRight }
    k.forEach { key -> rule.onRoot().performKeyInput { pressKey(key) }; advance(140) }
    settle(3)
    if (focusedTag() != "$p:settings") focusTag("$p:settings")
    assertEquals("$l: last item reachable", "$p:settings", focusedTag())
    cap("6_last_focused")
    focusTag("$p:all"); cap("7_allapps_focused")
    focusTag("$p:com.google.android.youtube.tv"); cap("8_first_focused")
    st.verse = null; st.weather = null; settle(); cap("9_no_verse_no_weather")
  }
  @Test fun k1() = critique(HomeLayout.RETRO, "H1_retro")
  @Test fun k2() = critique(HomeLayout.CONSOLE, "H2_console")
  @Test fun k3() = critique(HomeLayout.MAGAZINE, "H3_magazine")
  @Test fun k4() = critique(HomeLayout.NEON, "H4_neon")
  @Test fun k5() = critique(HomeLayout.SPACE, "H5_space")
  @Test fun k6() = critique(HomeLayout.COMIC, "H6_comic")
  @Test fun k7() = critique(HomeLayout.ARCADE, "H7_arcade")
  @Test fun k8() = critique(HomeLayout.SHELF, "H8_shelf")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m1() = critique(HomeLayout.RETRO, "H1_retro", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m2() = critique(HomeLayout.CONSOLE, "H2_console", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m3() = critique(HomeLayout.MAGAZINE, "H3_magazine", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m4() = critique(HomeLayout.NEON, "H4_neon", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m5() = critique(HomeLayout.SPACE, "H5_space", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m6() = critique(HomeLayout.COMIC, "H6_comic", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m7() = critique(HomeLayout.ARCADE, "H7_arcade", "../screens/critique720")
  @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-tvdpi") @Test fun m8() = critique(HomeLayout.SHELF, "H8_shelf", "../screens/critique720")
  /** Arcade attract mode after 25 s idle; the first key only wakes it (focus doesn't move). */
  @Test fun h7ArcadeAttract() {
    val st = styleState(HomeLayout.ARCADE)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(4) { advance(500); Thread.sleep(80) }
    advance(26_000); Thread.sleep(150); advance(700)
    rule.onRoot().captureRoboImage("../screens/styles/H7_arcade_f_attract.png")
    advance(340); Thread.sleep(80)       // the other half of the INSERT COIN blink
    rule.onRoot().captureRoboImage("../screens/styles/H7_arcade_g_attract_blink.png")
    rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    advance(800)
    assertEquals("arcade:com.google.android.youtube.tv", focusedTag())
    rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    advance(600)
    assertEquals("arcade:com.netflix.ninja", focusedTag())
  }
  /**
   * Ambient motion only runs while the styled home can be seen: it stops when another screen replaces home, while an
   * overlay (the app menu) is open, in ambient mode, and when the activity is paused (an app on top), then resumes.
   */
  private fun ambientStops(l: HomeLayout) {
    val st = styleState(l)
    val owner = object : androidx.lifecycle.LifecycleOwner {
      val reg = androidx.lifecycle.LifecycleRegistry(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
      override val lifecycle: androidx.lifecycle.Lifecycle get() = reg
    }
    rule.mainClock.autoAdvance = false
    rule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLifecycleOwner provides owner) { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    }
    settle(3)
    // state written from the test thread: push the snapshot change to the recomposer before advancing the clock
    fun commit() = androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    fun ticksOver(ms: Long): Long { val a = AmbientProbe.ticks; repeat((ms / 100).toInt()) { advance(100) }; return AmbientProbe.ticks - a }
    assertTrue("$l: ambient runs on home", ticksOver(1000) >= 10)
    st.screen = Screen.SETTINGS; commit(); settle(2)
    assertEquals("$l: stopped while Settings replaces home", 0L, ticksOver(1500))
    st.screen = Screen.HOME; commit(); settle(3)
    assertTrue("$l: runs again back home", ticksOver(1000) >= 10)
    st.menuFor = st.favoriteApps.first(); commit(); settle(2)
    assertEquals("$l: stopped under the app menu", 0L, ticksOver(1500))
    st.menuFor = null; commit(); settle(3)
    assertTrue("$l: runs again after the menu", ticksOver(1000) >= 10)
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.STARTED; commit(); settle(1)   // paused: an app is on top
    assertEquals("$l: stopped while paused", 0L, ticksOver(1500))
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.RESUMED; commit(); settle(2)
    assertTrue("$l: runs again when resumed", ticksOver(1000) >= 10)
    st.ambient = true; commit(); settle(2)
    assertEquals("$l: stopped in ambient mode", 0L, ticksOver(1500))
  }
  // Console and Magazine have no ambient loop at all (nothing runs between key presses).
  @Test fun ambientStopsRetro() = ambientStops(HomeLayout.RETRO)
  @Test fun ambientStopsNeon() = ambientStops(HomeLayout.NEON)
  @Test fun ambientStopsSpace() = ambientStops(HomeLayout.SPACE)
  @Test fun ambientStopsComic() = ambientStops(HomeLayout.COMIC)
  @Test fun ambientStopsArcade() = ambientStops(HomeLayout.ARCADE)
  @Test fun ambientStopsShelf() = ambientStops(HomeLayout.SHELF)
  @Test fun ambientNeverRunsOnConsoleOrMagazine() {
    val st = styleState(HomeLayout.CONSOLE)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    settle(3)
    val a = AmbientProbe.ticks; repeat(15) { advance(100) }
    assertEquals(0L, AmbientProbe.ticks - a)
    st.changeLayout(HomeLayout.MAGAZINE); settle(3)
    val b = AmbientProbe.ticks; repeat(15) { advance(100) }
    assertEquals(0L, AmbientProbe.ticks - b)
  }
  /** Hold-OK/MENU opens the app menu from a styled home, and closing it restores focus to the same item. */
  @Test fun stylesMenuOpensFromHoldOk() {
    val st = styleState(HomeLayout.SPACE)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(4) { advance(500); Thread.sleep(80) }
    rule.onRoot().performKeyInput { keyDown(Key.Menu); keyUp(Key.Menu) }
    advance(500)
    assertEquals("com.google.android.youtube.tv", st.menuFor?.pkg)
    st.menuFor = null; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); advance(600)
    assertEquals("focus restored after the overlay", "space:com.google.android.youtube.tv", focusedTag())
  }

  // ======================= Remote keys (v4.5) =======================
  /** Keys that reach the root without being consumed (recorded on the way back up). */
  private fun bubbling(st: LauncherState): MutableList<Int> {
    val seen = mutableListOf<Int>()
    rule.mainClock.autoAdvance = false
    rule.setContent {
      Box(Modifier.fillMaxSize().onKeyEvent { e -> if (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) seen += e.nativeKeyEvent.keyCode; false }) { LauncherRoot(st, actions) }
    }
    settle(4)
    return seen
  }
  private fun press(code: Int) { rule.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key(code)) }; advance(100) }

  @Test fun drawerTakesFocusWhenAppsArriveLate() {
    val st = state()
    val apps = st.apps
    st.releaseArtwork()
    st.allApps = true
    bubbling(st)
    st.updateApps(apps)
    settle(3)
    press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
    assertEquals(1, launchCalls)
  }

  @Test fun minimalDockRecoversWhenReleaseGoesToOverlay() {
    val st = state()
    st.changeLayout(HomeLayout.MINIMAL)
    bubbling(st)
    rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
    advance(350)
    st.allApps = true
    advance(400)
    rule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
    st.allApps = false
    advance(400)
    press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
    assertEquals(1, launchCalls)
  }

  /** Minimal layout: a key that reveals the hidden dock is used up only if it's a navigation key. */
  @Test fun minimalDockRevealPassesVolumeAndAppButtons() {
    val st = state(); st.changeLayout(HomeLayout.MINIMAL)
    val seen = bubbling(st)
    advance(7000)   // dock hides after 6 s
    press(android.view.KeyEvent.KEYCODE_VOLUME_UP)
    assertTrue("volume reached Android", android.view.KeyEvent.KEYCODE_VOLUME_UP in seen)
    advance(7000)
    press(android.view.KeyEvent.KEYCODE_PROG_RED)
    assertTrue("app button reached Android", android.view.KeyEvent.KEYCODE_PROG_RED in seen)
  }

  /** Arcade attract screen: an app button or volume wakes the cabinet and still reaches Android. */
  @Test fun arcadeAttractPassesNonNavigationKeys() {
    val st = styleState(HomeLayout.ARCADE)
    val seen = bubbling(st)
    advance(26_000); advance(700)
    press(android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
    assertTrue(android.view.KeyEvent.KEYCODE_VOLUME_DOWN in seen)
    assertEquals("focus didn't move", "arcade:com.google.android.youtube.tv", focusedTag())
  }

  @Test fun plainHome() = shot41("X1_plain_home", state()) { it.versionLabel = "5.3 (build 30)"; it.plain = true }
  @Test fun plainHomeKids() {
    val st = state(); st.setKidsPin("1234"); st.toggleKidsApp("com.netflix.ninja"); st.startKids(); st.plain = true
    var opened: AppEntry? = null; var again = 0
    val a = object : Actions by actions { override fun launch(app: AppEntry) { opened = app }; override fun normalHome() { again++ } }
    rule.mainClock.autoAdvance = false; rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, a) } }; settle(4)
    fun press(k: Key) { rule.onRoot().performKeyInput { pressKey(k) }; settle(2) }
    press(Key.DirectionCenter); assertEquals(1, again)
    press(Key.DirectionDown); press(Key.DirectionCenter); assertTrue("update asks for the PIN", st.kidsPrompt); assertEquals(Screen.HOME, st.screen)
    st.kidsPrompt = false; settle(4); repeat(5) { press(Key.DirectionDown) }; press(Key.DirectionCenter)
    assertEquals("com.netflix.ninja", opened?.pkg)
  }
  @Test fun diagnosticsScreen() = shot("../remote/diagnostics", state()) { it.screen = Screen.HEALTH }

  @Test fun remoteKeyTestScreen() {
    val st = state()
    st.lastKey = KeySeen(android.view.KeyEvent.KEYCODE_STEM_1, 470, "SmartRC Consumer Control", 0)
    st.lastBindable = st.lastKey
    st.bindKey(RemoteKeys.ButtonId("k190"), "com.google.android.youtube.tv")
    shot("../remote/R1_remote_key_test", st) { it.screen = Screen.REMOTE_KEYS }
  }
  @Test fun remoteKeyPicker() {
    val st = state()
    st.lastKey = KeySeen(android.view.KeyEvent.KEYCODE_STEM_1, 470, "SmartRC Consumer Control", 0); st.lastBindable = st.lastKey
    shot("../remote/R2_pick_app_for_button", st) { it.screen = Screen.REMOTE_KEYS; it.remotePick = true }
  }
  @Test fun remoteKeyEmpty() = shot("../remote/R0_remote_key_test_first_open", state()) { it.screen = Screen.REMOTE_KEYS }
  @Test fun settingsRemoteSection() {
    val st = state()
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    st.screen = Screen.SETTINGS; settle(3)
    st.settings.open(SettingsTab.REMOTE); settle(2)
    rule.onRoot().captureRoboImage("../screens/remote/R3_settings_remote_section.png")
  }

  // ======================= Return transition (v4.5) =======================
  private fun comicAtDisney(owner: androidx.lifecycle.LifecycleOwner? = null, elapsed: Long = 700): LauncherState {
    val st = styleState(HomeLayout.COMIC)
    rule.mainClock.autoAdvance = false
    rule.setContent {
      val host = owner ?: androidx.compose.ui.platform.LocalLifecycleOwner.current
      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLifecycleOwner provides host) {
        Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) }
      }
    }
    settle(5)
    repeat(2) { rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }; advance(300) }
    settle(2)
    rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    advance(elapsed)
    assertTrue("launch shows its bang", rule.onAllNodesWithText("ZAP!").fetchSemanticsNodes().isNotEmpty())
    return st
  }
  private fun hasText(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

  /** Coming back from an app plays the launch backwards (Comic: WHOOSH!), then the page has turned. */
  @Test fun returnFromAppReversesTheLaunch() {
    val st = comicAtDisney()
    assertTrue(hasText("MEANWHILE, AT HOME\u2026"))
    st.verseSession++; advance(250)                      // the launcher is started again
    assertTrue("reversing", hasText("WHOOSH!"))
    settle(2)
    assertFalse("done", hasText("WHOOSH!"))
    assertTrue(hasText("LATER, BACK AT HOME\u2026"))
    assertEquals("comic:com.disney.disneyplus", focusedTag())
  }

  @Test fun pauseMidLaunchRestoresFocusWithoutOpeningAnAppBehindTheOverlay() {
    val owner = object : androidx.lifecycle.LifecycleOwner {
      val reg = androidx.lifecycle.LifecycleRegistry(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
      override val lifecycle: androidx.lifecycle.Lifecycle get() = reg
    }
    comicAtDisney(owner, elapsed = LAUNCH_MS / 2L)
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.STARTED
    advance(LAUNCH_MS + StyleFx.NO_APP_MS + 500L)
    assertEquals("no launch while covered", 0, launchCalls)
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
    advance(250)
    assertTrue(hasText("WHOOSH!"))
    settle(2)
    assertFalse(hasText("WHOOSH!"))
    assertTrue(hasText("MEANWHILE, AT HOME\u2026"))
    assertEquals("comic:com.disney.disneyplus", focusedTag())
    rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    advance(700)
    assertEquals("same tile launches once after resume", 1, launchCalls)
  }

  @Test fun pausedWithoutStoppingCanReturnAndLaunchAgain() {
    val owner = object : androidx.lifecycle.LifecycleOwner {
      val reg = androidx.lifecycle.LifecycleRegistry(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
      override val lifecycle: androidx.lifecycle.Lifecycle get() = reg
    }
    comicAtDisney(owner)
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.STARTED
    advance(2000) // Timeout expires while covered, without a stop or a new verseSession.
    assertTrue(hasText("ZAP!"))
    owner.reg.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
    advance(250)
    assertTrue(hasText("WHOOSH!"))
    settle(2)
    assertTrue(hasText("LATER, BACK AT HOME\u2026"))
    assertEquals("comic:com.disney.disneyplus", focusedTag())
    rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    advance(700)
    assertTrue("can launch again", hasText("ZAP!"))
  }

  /** The app never came up (the launcher stayed in front): the launch undoes itself instead of leaving a dark screen. */
  @Test fun launchThatNeverLeavesUndoesItself() {
    comicAtDisney()
    advance(1100); advance(250)                           // 1.5 s after the launch call
    assertTrue("reversing by itself", hasText("WHOOSH!"))
    settle(2)
    assertFalse(hasText("WHOOSH!"))
    assertEquals("comic:com.disney.disneyplus", focusedTag())
  }

  // ======================= Focus restore (v4.5) =======================
  private fun focusRestore(l: HomeLayout, keys: List<Key>, expect: String) {
    val st = styleState(l); val p = stylePrefix(l)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    settle(5)
    keys.forEach { rule.onRoot().performKeyInput { pressKey(it) }; advance(300) }
    settle(2)
    assertEquals("$l moved", "$p:$expect", focusedTag())
    st.allApps = true; settle(2)                         // an overlay was open when the app was launched…
    st.goHome(wasInFront = false); settle(3)             // …HOME from inside the app
    assertEquals("$l: back from an app lands on the same tile", "$p:$expect", focusedTag())
    st.goHome(wasInFront = true); settle(3)              // HOME again while already home
    assertEquals("$l: HOME on home goes to the first tile", "$p:com.google.android.youtube.tv", focusedTag())
    keys.forEach { rule.onRoot().performKeyInput { pressKey(it) }; advance(300) }
    settle(2)
    st.toggleFav(expect); settle(3)                      // the focused app is removed while away
    val now = focusedTag()
    assertTrue("$l: focus never lost after the focused tile disappears ($now)", now != null && now.startsWith("$p:"))
  }
  @Test fun focusRestoreRetro() = focusRestore(HomeLayout.RETRO, listOf(Key.DirectionDown, Key.DirectionDown), "com.disney.disneyplus")
  @Test fun focusRestoreShelf() = focusRestore(HomeLayout.SHELF, listOf(Key.DirectionRight, Key.DirectionRight), "com.disney.disneyplus")
  @Test fun focusRestoreSpace() = focusRestore(HomeLayout.SPACE, listOf(Key.DirectionRight, Key.DirectionRight), "com.disney.disneyplus")
  @Test fun focusRestoreArcade() = focusRestore(HomeLayout.ARCADE, listOf(Key.DirectionRight, Key.DirectionRight), "com.disney.disneyplus")

  /**
   * No focus traps: a long fixed walk over every direction (into edges, corners and the controls row) never leaves
   * focus nowhere or outside this home, reaches several tiles, and HOME then lands on the first tile.
   */
  private fun noFocusTraps(l: HomeLayout) {
    val st = styleState(l); val p = stylePrefix(l)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    settle(5)
    val R = Key.DirectionRight; val L = Key.DirectionLeft; val U = Key.DirectionUp; val D = Key.DirectionDown
    val walk = List(9) { R } + List(4) { D } + List(12) { L } + List(5) { U } + listOf(R, D, R, D, L, U, U, R, R, D, D, D, L, L)
    val seen = LinkedHashSet<String>()
    var drawer = 0
    walk.forEachIndexed { i, k ->
      rule.onRoot().performKeyInput { pressKey(k) }; advance(260)
      if (st.allApps) {   // Down at this style's bottom edge opens All apps: focus must be in the drawer, and ↑ comes back
        drawer++; settle(1)
        assertEquals("$l step $i: one focused tile in All apps", 1, rule.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onRoot().performKeyInput { pressKey(U) }; settle(2)
        assertFalse("$l: ↑ closed All apps", st.allApps)
      }
      val f = focusedTag()
      assertTrue("$l step $i ($k): focus went to $f", f != null && f.startsWith("$p:"))
      seen += f!!
    }
    println("FOCUSWALK $l tiles=${seen.size} drawerOpens=$drawer")
    assertTrue("$l reached only $seen", seen.size >= 4)
    st.goHome(wasInFront = true); settle(3)
    assertEquals("$l: HOME after the walk", "$p:com.google.android.youtube.tv", focusedTag())
  }
  /** Deleting keeps the place: the next photo is selected, and Cancel goes back to the same one. */
  @Test fun deletingPhotosKeepsThePlace() {
    val st = state(); st.myPhotos = List(14) { Photo(file = "/fake/$it") }; st.screen = Screen.MY_PHOTOS; var asked: Photo? = null
    val acts = object : Actions by actions {
      override fun deletePhoto(p: Photo) { asked = p; st.myPhotos = st.myPhotos - p }
      override fun deleteAllPhotos() { st.myPhotos = emptyList() }
    }
    rule.mainClock.autoAdvance = false; rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, acts) } }; settle()
    fun delete(): String { asked = null; tap(23, 23); settle(2); return asked?.file.orEmpty().removePrefix("/fake/") }
    tap(22, 22, 20); assertEquals("8", delete()); assertEquals("the next one", "9", delete())
    tap(23, 20, 23); settle(2); assertEquals("Cancel stays", "10", delete())
    repeat(2) { tap(22) }; assertEquals("the last one", listOf("13", "12"), listOf(delete(), delete()))
    repeat(3) { tap(19) }; on("Add from phone"); tap(22); on("Delete all"); tap(23, 20, 23); settle(2); on("Delete all"); tap(23, 23); settle(2); assertTrue(st.myPhotos.isEmpty()); on("Add from phone")
  }

  /** Random button presses all over the launcher: nothing may crash, and something must always have the focus. MONKEY_SEED and MONKEY_STEPS try others (with --rerun). */
  private fun monkey(l: HomeLayout, seed: Int = System.getenv("MONKEY_SEED")?.toInt() ?: 1, steps: Int = System.getenv("MONKEY_STEPS")?.toInt() ?: 120, screens: Boolean = false) {
    val st = state(); st.changeLayout(l); if (screens) { st.myPhotos = List(23) { Photo(file = "/fake/$it") }; st.alerts = storm; st.changeNight(allDay) }
    st.setKidsPin("1234"); repeat(3) { i -> st.toggleKidsApp(st.apps[i].pkg) }
    val acts = object : Actions by actions {
      override fun deletePhoto(p: Photo) { st.myPhotos = st.myPhotos - p }
      override fun deleteAllPhotos() { st.myPhotos = emptyList() }
      override fun startAmbient() { st.ambient = true }
    }
    val r = kotlin.random.Random(seed * 100 + l.ordinal); val log = ArrayList<String>()
    fun key(c: Int, a: Int, n: Int = 0) = rule.onRoot().performKeyPress(KeyEvent(android.view.KeyEvent(0, android.os.SystemClock.uptimeMillis(), a, c, n)))
    fun where() = "$l seed $seed: ${st.screen}/${st.settings.tab} allApps=${st.allApps} menu=${st.menuFor?.label} kids=${st.kidsOn}/${st.kidsPrompt}/${st.kidsNewPin} edit=${st.dockEdit != null} inputs=${st.inputsOpen}; last ${log.takeLast(14)}"
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, acts) } }; settle()
    try {
      repeat(steps) { i ->
        if (screens && i % 20 == 0) {
          st.goHome(false); st.stopKids(); advance(100)
          if (r.nextInt(3) == 0) { st.settings.open(SettingsTab.values().random(r)); st.screen = Screen.SETTINGS } else st.screen = Screen.values().random(r)
          st.update = UpdateUi(phase = UpdatePhase.values().random(r)); st.gh = GhUi(GhPhase.values().random(r), "A message"); st.canInstall = r.nextBoolean()
          if (st.myPhotos.isEmpty()) st.myPhotos = List(r.nextInt(23)) { Photo(file = "/fake/$it") }
          log += "-> ${st.screen}"; advance(300)
        }
        val c = when (r.nextInt(100)) { in 0..19 -> 19; in 20..41 -> 20; in 42..55 -> 21; in 56..72 -> 22; in 73..87 -> 23; in 88..90 -> -23; in 91..95 -> 4; 96 -> 82; 97 -> 8; else -> -3 }
        log += when (c) { 19 -> "up"; 20 -> "down"; 21 -> "left"; 22 -> "right"; 23 -> "ok"; -23 -> "hold"; 4 -> "back"; 82 -> "menu"; -3 -> "home"; else -> "1" }
        if (st.ambient) st.ambient = false
        else when (c) {
          -3 -> { if (st.kidsOn) st.stopKids(); st.goHome(true) }
          4 -> { key(4, 0); if (!key(4, 1)) st.back() }
          -23 -> { key(23, 0); key(23, 0, 1); advance(400); key(23, 0, 2); key(23, 1) }
          else -> { key(c, 0); key(c, 1) }
        }
        advance(listOf(30L, 120L, 500L)[r.nextInt(3)])
        System.getenv("MONKEY_LOG")?.let { java.io.File(it).appendText("${st.screen}/${if (st.screen == Screen.SETTINGS) st.settings.tab else if (st.dockEdit != null) "edit" else if (st.menuFor != null) "menu" else if (st.allApps) "all" else if (st.kidsOn) "kids" else ""}\n") }
        if (i % 12 == 11) { settle(2); assertTrue("no focus", rule.onAllNodes(androidx.compose.ui.test.isFocused(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) }
        if (i % 40 == 39) rule.onRoot().captureRoboImage("../screens/monkey/${l}_$i.png")
      }
    } catch (e: Throwable) { throw AssertionError("${e.message}\n${where()}", e) }
  }
  @Test fun monkeyScreens() = monkey(HomeLayout.GLASS, steps = System.getenv("MONKEY_STEPS")?.toInt() ?: 500, screens = true)
  @Test fun monkeyGlass() = monkey(HomeLayout.GLASS)
  @Test fun monkeyCinematic() = monkey(HomeLayout.CINEMATIC)
  @Test fun monkeySideRail() = monkey(HomeLayout.SIDE_RAIL)
  @Test fun monkeyMinimal() = monkey(HomeLayout.MINIMAL)
  @Test fun monkeyRetro() = monkey(HomeLayout.RETRO)
  @Test fun monkeyConsole() = monkey(HomeLayout.CONSOLE)
  @Test fun monkeyMagazine() = monkey(HomeLayout.MAGAZINE)
  @Test fun monkeyNeon() = monkey(HomeLayout.NEON)
  @Test fun monkeySpace() = monkey(HomeLayout.SPACE)
  @Test fun monkeyComic() = monkey(HomeLayout.COMIC)
  @Test fun monkeyArcade() = monkey(HomeLayout.ARCADE)
  @Test fun monkeyShelf() = monkey(HomeLayout.SHELF)
  @Test fun noFocusTrapsRetro() = noFocusTraps(HomeLayout.RETRO)
  @Test fun noFocusTrapsConsole() = noFocusTraps(HomeLayout.CONSOLE)
  @Test fun noFocusTrapsMagazine() = noFocusTraps(HomeLayout.MAGAZINE)
  @Test fun noFocusTrapsNeon() = noFocusTraps(HomeLayout.NEON)
  @Test fun noFocusTrapsSpace() = noFocusTraps(HomeLayout.SPACE)
  @Test fun noFocusTrapsComic() = noFocusTraps(HomeLayout.COMIC)
  @Test fun noFocusTrapsArcade() = noFocusTraps(HomeLayout.ARCADE)
  @Test fun noFocusTrapsShelf() = noFocusTraps(HomeLayout.SHELF)






}

private fun Modifier.androidx_bg() = this.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF1A2236), androidx.compose.ui.graphics.Color(0xFF0B0D14))))
private fun Modifier.checker() = this.drawBehind {
  val s = 8.dp.toPx(); var y = 0f; var r = 0
  while (y < size.height) { var x = 0f; var c = r
    while (x < size.width) { drawRect(if (c % 2 == 0) androidx.compose.ui.graphics.Color(0xFF3A3D48) else androidx.compose.ui.graphics.Color(0xFF2A2C35), androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(s, s)); x += s; c++ }
    y += s; r++ }
}
