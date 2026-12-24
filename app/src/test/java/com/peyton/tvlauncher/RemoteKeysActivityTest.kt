package com.peyton.tvlauncher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real MainActivity: app buttons that reach it open their app; keys it doesn't handle are never consumed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RemoteKeysActivityTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private val netflix = ComponentName("com.netflix.ninja", "com.netflix.ninja.MainActivity")

  @Before fun installNetflix() {
    ctx.getSharedPreferences("launcher", 0).edit().clear().putBoolean("seeded", true).commit()
    val spm = shadowOf(ctx.packageManager)
    spm.addActivityIfNotPresent(netflix)
    spm.addIntentFilterForActivity(netflix, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) })
  }

  private fun activity() = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
  private fun press(a: MainActivity, code: Int, scan: Int = 0): Pair<Boolean, Boolean> =
    a.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, 0, 0, scan)) to a.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, 0, 0, scan))

  @Test fun deleteClearsDailyPhotoAndDestroyReleasesIngestCallback() {
    val c = Robolectric.buildActivity(MainActivity::class.java).setup()
    val a = c.get()
    a.st.photoOfDay = androidx.compose.ui.graphics.ImageBitmap(16, 16)
    a.deleteAllPhotos()
    assertNull(a.st.photoOfDay)
    assertNotNull(Ingest.onDone)
    c.pause().stop().destroy()
    assertNull(Ingest.onDone)
  }

  @Test fun cachedBrandedButtonsOpenWithoutWaitingForKeyUp() {
    val a = activity()
    val apps = mapOf(190 to "com.google.android.youtube.tv", 295 to "com.amazon.amazonvideo.livingroom", 607 to "com.disney.disneyplus")
    a.st.updateApps(apps.values.map { pkg ->
      val component = ComponentName(pkg, "$pkg.MainActivity")
      shadowOf(ctx.packageManager).addActivityIfNotPresent(component)
      Apps.entry(pkg, pkg, component, null, null, false, true)
    })
    for ((code, pkg) in apps) {
      assertTrue(a.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
      assertEquals(pkg, shadowOf(a).nextStartedActivity?.component?.packageName)
    }
  }

  @Test fun gesturesRunOnceAndLeaveVolumeAlone() {
    val state = LauncherState(Prefs(ctx))
    val id = RemoteKeys.ButtonId("k265")
    state.bindGesture(id, "Double press", RemoteKeys.INPUTS)
    state.bindGesture(id, "Hold", RemoteKeys.SETTINGS)
    val restored = LauncherState(Prefs(ctx))
    val opened = mutableListOf<String>()
    val gestures = ShortcutGestures { opened.add(it) }
    val loop = shadowOf(android.os.Looper.getMainLooper())
    fun down() = gestures.handle(KeyEvent(KeyEvent.ACTION_DOWN, 265), restored)
    fun up() = gestures.handle(KeyEvent(KeyEvent.ACTION_UP, 265), restored)
    assertTrue(down()); assertTrue(up())
    assertTrue(down()); assertTrue(up())
    loop.idleFor(java.time.Duration.ofMillis(600))
    assertEquals(listOf(RemoteKeys.INPUTS), opened)
    assertTrue(down())
    loop.idleFor(java.time.Duration.ofMillis(600))
    assertTrue(up())
    assertEquals(listOf(RemoteKeys.INPUTS, RemoteKeys.SETTINGS), opened)
    assertFalse(gestures.handle(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP), restored))
    down()
    gestures.cancel()
    loop.idleFor(java.time.Duration.ofMillis(600))
    assertEquals(2, opened.size)
  }

  @Test fun trimKeepsDockAndReloadRestoresTheAppGrid() {
    val state = LauncherState(Prefs(ctx))
    val app = Apps.entry(netflix.packageName, "Netflix", netflix, null, null, false, true)
    state.updateApps(listOf(app))
    state.replaceFavorites(listOf(app.pkg))
    state.releaseArtwork()
    assertFalse(state.appsLoaded)
    assertTrue(state.apps.isEmpty())
    assertEquals(listOf(app), state.favoriteApps)
    state.updateApps(listOf(app))
    assertEquals(listOf(app), state.visibleApps)
  }

  @Test fun inputsShortcutClosesOtherOverlays() {
    val a = activity()
    a.st.bindKey(RemoteKeys.ButtonId("k265"), RemoteKeys.INPUTS)
    a.st.allApps = true
    assertEquals(true to true, press(a, 265))
    assertFalse(a.st.allApps)
    assertTrue(a.st.inputsOpen)
  }

  @Test fun optionalFilterOnlyConsumesHandledStreamingButtonsOutsideHome() {
    val controller = Robolectric.buildService(RemoteShortcutService::class.java).create()
    val service = controller.get()
    fun down(code: Int) = service.routeButton(KeyEvent(KeyEvent.ACTION_DOWN, code))
    try {
      RemoteShortcutService.launcherActive = true
      assertFalse(down(265))
      RemoteShortcutService.launcherActive = false
      for (code in listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_A))
        assertFalse(down(code))
      assertTrue(down(265))
      assertEquals(netflix, shadowOf(ctx).nextStartedActivity?.component)
      assertTrue(service.routeButton(KeyEvent(KeyEvent.ACTION_UP, 265)))
      val state = LauncherState(Prefs(ctx))
      state.bindKey(RemoteKeys.ButtonId("k265"), "missing.streaming.app")
      assertTrue(down(265))
      assertEquals(netflix, shadowOf(ctx).nextStartedActivity?.component)
      state.changeAppKeysOn(false)
      assertFalse(down(265))
    } finally {
      RemoteShortcutService.launcherActive = false
      controller.destroy()
    }
  }

  private val main get() = shadowOf(android.os.Looper.getMainLooper())
  private fun service(block: (RemoteShortcutService) -> Unit) {
    val c = Robolectric.buildService(RemoteShortcutService::class.java).create()
    RemoteShortcutService.launcherActive = false
    try { block(c.get()) } finally { c.destroy() }
  }
  private fun RemoteShortcutService.key(action: Int, code: Int, repeat: Int = 0) = routeButton(KeyEvent(0, 0, action, code, repeat))
  private fun RemoteShortcutService.tap(code: Int) { assertTrue(key(KeyEvent.ACTION_DOWN, code)); assertTrue(key(KeyEvent.ACTION_UP, code)) }

  @Test fun gesturesWorkInOtherApps() = service { s ->
    val id = RemoteKeys.ButtonId("k265")
    LauncherState(Prefs(ctx)).apply { bindGesture(id, "Double press", RemoteKeys.ALL_APPS); bindGesture(id, "Hold", RemoteKeys.SETTINGS) }
    val app = shadowOf(ctx)
    s.tap(265); assertNull(app.nextStartedActivity)
    main.idleFor(java.time.Duration.ofMillis(300))
    assertEquals(netflix, app.nextStartedActivity?.component); assertNull(app.nextStartedActivity)
    s.tap(265); s.tap(265); main.idleFor(java.time.Duration.ofMillis(700))
    assertEquals(RemoteKeys.ALL_APPS, StreamingButtons.menuOf(app.nextStartedActivity)); assertNull(app.nextStartedActivity)
    assertTrue(s.key(KeyEvent.ACTION_DOWN, 265))
    main.idleFor(java.time.Duration.ofMillis(600))
    assertEquals(android.provider.Settings.ACTION_SETTINGS, app.nextStartedActivity?.action)
    // Settings came to the front while the button was still down: its repeats and release must not reach it.
    assertTrue(s.key(KeyEvent.ACTION_DOWN, 265, 5)); assertTrue(s.key(KeyEvent.ACTION_UP, 265))
    main.idleFor(java.time.Duration.ofMillis(700)); assertNull(app.nextStartedActivity)
  }

  @Test fun menuIntentOpensAllAppsOnlyForKnownMenus() {
    fun menu(t: String) = Intent(StreamingButtons.ACTION_MENU).setClass(ctx, MainActivity::class.java).putExtra(StreamingButtons.EXTRA_MENU, t)
    val c = Robolectric.buildActivity(MainActivity::class.java, menu(RemoteKeys.ALL_APPS)).setup()
    assertTrue(c.get().st.allApps)
    c.newIntent(menu(RemoteKeys.INPUTS)); assertTrue(c.get().st.inputsOpen); assertFalse(c.get().st.allApps)
    c.get().st.inputsOpen = false
    c.newIntent(menu("com.netflix.ninja")); assertFalse(c.get().st.inputsOpen); assertNull(shadowOf(c.get()).nextStartedActivity)
    c.pause().stop().destroy()
  }

  @Test fun sleepTimerTurnsTheTvOffAndCanBeCanceled() {
    assertTrue(SleepTimer.cycle().contains("Turn on Settings")); assertEquals(0L, SleepTimer.deadline)
    val off = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
    service { s ->
      val actions = shadowOf(s as android.accessibilityservice.AccessibilityService).globalActionsPerformed
      SleepTimer.attach(s)
      SleepTimer.cycle(); assertEquals(30, SleepTimer.minutesLeft())
      SleepTimer.cycle(); assertEquals(60, SleepTimer.minutesLeft())
      SleepTimer.cycle(); assertEquals(90, SleepTimer.minutesLeft())
      SleepTimer.cycle(); assertEquals(0, SleepTimer.minutesLeft())
      SleepTimer.cycle()
      SleepTimer.onButton(); assertEquals("a press before the warning keeps it", 30, SleepTimer.minutesLeft())
      main.idleFor(java.time.Duration.ofSeconds(29 * 60 + 5)); assertTrue(off !in actions)
      SleepTimer.onButton(); assertEquals(0, SleepTimer.minutesLeft())
      main.idleFor(java.time.Duration.ofMinutes(5)); assertTrue(off !in actions)
      SleepTimer.cycle(); main.idleFor(java.time.Duration.ofMinutes(31))
      assertEquals(1, actions.count { it == off }); assertEquals(0L, SleepTimer.deadline)
      SleepTimer.cycle(); ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF)); main.idle()
      assertEquals("turned off by hand", 0L, SleepTimer.deadline)
      SleepTimer.cycle()
    }
    assertFalse(SleepTimer.available); assertEquals(0L, SleepTimer.deadline)
  }

  /** The whole "Set up from phone" path on the real activity: edits and a restore from a server thread reach the live state. */
  @Test fun phoneSettingsReachTheActivity() {
    org.junit.Assume.assumeTrue("needs a LAN address", PhotoServer.lanAddress() != null)
    val c = Robolectric.buildActivity(MainActivity::class.java).setup(); val a = c.get()
    fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!ok() && System.currentTimeMillis() < end) { main.idle(); Thread.sleep(10) }; assertTrue(ok()) }
    a.st.screen = Screen.PHONE_SETTINGS; a.startPhoneServer(); until { a.st.phoneUi?.url != null }
    val base = a.st.phoneUi!!.url!!
    fun req(path: String, body: ByteArray? = null): ByteArray {
      val f = java.util.concurrent.CompletableFuture.supplyAsync {
        val h = java.net.URL(base + path).openConnection() as java.net.HttpURLConnection
        if (body != null) { h.requestMethod = "POST"; h.doOutput = true; h.setFixedLengthStreamingMode(body.size); h.outputStream.use { it.write(body) } }
        h.inputStream.readBytes()
      }
      until { f.isDone }; return f.get()
    }
    assertTrue(org.json.JSONObject(req("/state").decodeToString()).has("dock"))
    val options = org.json.JSONObject(req("/state").decodeToString()); assertTrue(options.getString("diag").contains("App list refresh")); assertTrue(options.getJSONArray("options").length() > 10)
    req("/save", """{"options":{"layout":"SIDE_RAIL"},"note":"From phone","title":"","date":"","yearly":true,"dock":["com.netflix.ninja"]}""".toByteArray())
    assertEquals("From phone", a.st.note); assertEquals("com.netflix.ninja", a.st.favorites.first()); assertEquals(HomeLayout.SIDE_RAIL, a.st.layout)
    val zip = req("/backup"); a.st.changeNote("changed since")
    req("/restore", zip); until { a.st.phoneUi?.ok == true && a.st.phoneUi?.message == "Settings restored." }
    assertEquals("From phone", a.st.note)
    // A calendar link is tried before it's saved, puts the card on Home and is never sent back.
    val soon = java.time.Instant.now().plusSeconds(3600).toString().take(19).filter { it.isLetterOrDigit() } + "Z"
    CalendarFeed.allowHttp = true
    try { FakeHttp { FakeHttp.Res(200, "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:1\r\nSUMMARY:Dinner\r\nDTSTART:$soon\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n") }.use { web ->
      fun save(link: String, note: String, clear: Boolean = false) = req("/save", """{"note":"$note","dock":["com.netflix.ninja"],"calendar":"$link","calendarClear":$clear}""".toByteArray()).decodeToString()
      assertFalse(org.json.JSONObject(save("ftp://x", "bad")).optBoolean("ok")); assertEquals("nothing else was saved either", "From phone", a.st.note)
      assertTrue(org.json.JSONObject(save("${web.base}/private-token.ics", "ok")).getBoolean("ok"))
      assertEquals(listOf("Dinner"), a.st.calendar?.map { it.title }); assertNotEquals(CardSlot.OFF, a.st.cards[HomeCard.CALENDAR])
      val state = req("/state").decodeToString(); assertTrue(org.json.JSONObject(state).getBoolean("calendar")); assertFalse("private-token" in state)
      assertTrue(save("${web.base}/private-token.ics", "again").contains("already"))
      save("", "gone", clear = true); assertNull(a.st.calendar)
    } } finally { CalendarFeed.allowHttp = false }
    a.st.screen = Screen.SETTINGS; a.stopPhoneServer()
    assertNull(a.st.phoneUi); c.pause().stop().destroy()
  }

  @Test fun calendarRefreshesWhenDue() {
    fun ics(t: String) = FakeHttp.Res(200, "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:1\nSUMMARY:$t\nDTSTART;VALUE=DATE:${java.time.LocalDate.now().toString().filter { it != '-' }}\nEND:VEVENT\nEND:VCALENDAR\n")
    FakeHttp { ics("New") }.use { web ->
      val store = CalendarStore(ctx); store.clear(); store.add("${web.base}/a.ics", listOf(CalEvent("Saved", 0, Long.MAX_VALUE, false))); store.done(0)
      val c = Robolectric.buildActivity(MainActivity::class.java).create(); val st = c.get().st
      assertEquals("the saved events are there before the first frame", listOf("Saved"), st.calendar?.map { it.title })
      c.start().postCreate(null).resume().visible()
      fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { main.idle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); Thread.sleep(10) }; assertTrue(ok()) }
      fun later(ms: Long) { main.idleFor(java.time.Duration.ofMillis(ms)); repeat(30) { main.idle(); Thread.sleep(10) } }
      until { st.calendar?.map { it.title } == listOf("New") && System.currentTimeMillis() - store.at < 60_000 }; assertEquals(1, web.requests.size)
      c.pause().stop(); later(1000); c.restart().resume(); later(1000); assertEquals("not asked again on return", 1, web.requests.size)
      web.route = { FakeHttp.Res(503, "") }; store.done(0); c.pause().stop(); later(100); assertEquals("nothing while off screen", 1, web.requests.size); c.restart().resume(); until { web.requests.size == 2 }; later(100)
      assertEquals("a failed read keeps the events", listOf("New"), st.calendar?.map { it.title })
      web.route = { ics("Newer") }; later(CalendarFeed.RETRY_MS); until { st.calendar?.map { it.title } == listOf("Newer") }
      c.get().removeCalendar(); assertNull(st.calendar); later(CalendarFeed.EVERY_MS * 2); assertEquals("nothing after removing it", 3, web.requests.size)
      c.pause().stop().destroy()
    }
  }

  @Test fun alertsAreCheckedOnlyWhenDue() {
    val alert = """{"features":[{"properties":{"event":"Tornado Warning","severity":"Extreme","status":"Actual","messageType":"Alert","ends":null,"expires":null}}]}"""
    FakeHttp { FakeHttp.Res(200, alert) }.use { web ->
      val before = WxAlerts.base; WxAlerts.base = web.base
      try {
        Prefs(ctx).weatherPlace = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)
        val c = Robolectric.buildActivity(MainActivity::class.java).setup(); val st = c.get().st
        fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { main.idle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); Thread.sleep(10) }; assertTrue(ok()) }
        fun later(ms: Long) { main.idleFor(java.time.Duration.ofMillis(ms)); repeat(30) { main.idle(); Thread.sleep(10) } }
        until { st.alerts.size == 1 }
        assertEquals("/alerts/active?point=40.75,-74", web.requests.single().path)
        c.pause().stop(); later(1000); c.start().resume(); later(1000); assertEquals("not asked again on return", 1, web.requests.size)
        web.route = { FakeHttp.Res(503, "") }; later(WxAlerts.EVERY_MS); until { web.requests.size >= 2 }
        assertEquals("a failed check keeps the alert", 1, st.alerts.size)
        web.route = { FakeHttp.Res(200, """{"features":[]}""") }; later(WxAlerts.RETRY_MS); until { st.alerts.isEmpty() }
        web.route = { FakeHttp.Res(200, alert) }; st.changeAlertsOn(false); st.changeAlertsOn(true); until { st.alerts.size == 1 }
        c.pause().stop().destroy()
      } finally { WxAlerts.base = before }
    }
  }

  @Test fun kidsModeLocksButtonsAndSettings() {
    val a = activity(); val disney = "com.disney.disneyplus"
    a.st.bindKey(RemoteKeys.ButtonId("s333"), RemoteKeys.SETTINGS)
    a.st.toggleKidsApp(disney); a.st.setKidsPin("1234"); a.st.startKids()
    fun asks() { assertTrue(a.st.kidsPrompt); assertNull(shadowOf(a).nextStartedActivity); a.st.kidsPrompt = false }
    press(a, KeyEvent.KEYCODE_STEM_1, 470); asks()                                    // Netflix isn't allowed
    press(a, KeyEvent.KEYCODE_UNKNOWN, 333); asks()                                   // Android settings
    a.systemSettings(); asks(); a.homeSettings(); asks(); a.remoteSettings(); asks()
    a.st.inputsOpen = true; assertFalse(a.st.inputsOpen); asks()
    a.st.screen = Screen.PHONE_SETTINGS; assertEquals(Screen.HOME, a.st.screen); asks()
    enterDockEdit(a.st); assertNull(a.st.dockEdit); asks()
    // From another app: the button service opens nothing either, and it survives a restart.
    assertTrue(StreamingButtons.open(ctx, "com.netflix.ninja")); assertNull(shadowOf(ctx).nextStartedActivity)
    assertTrue(LauncherState(Prefs(ctx)).kidsOn)
    a.st.toggleKidsApp("com.netflix.ninja"); press(a, KeyEvent.KEYCODE_STEM_1, 470)
    assertEquals("com.netflix.ninja", shadowOf(a).nextStartedActivity?.component?.packageName)
    assertNull(a.st.unlockKids("1234")); a.systemSettings(); assertNotNull(shadowOf(a).nextStartedActivity)
  }

  @Test fun buttonTurnsKidsModeOnAndAsksToTurnItOff() {
    val a = activity(); a.st.bindKey(RemoteKeys.ButtonId("k265"), RemoteKeys.KIDS)
    press(a, 265); assertFalse("not set up yet", a.st.kidsOn); assertFalse(a.st.kidsPrompt)
    a.st.toggleKidsApp("com.disney.disneyplus"); a.st.setKidsPin("1234"); a.st.screen = Screen.SETTINGS
    press(a, 265); assertTrue(a.st.kidsOn); assertEquals(Screen.HOME, a.st.screen); assertFalse(a.st.kidsPrompt)
    press(a, 265); assertTrue(a.st.kidsOn); assertTrue(a.st.kidsPrompt)
  }

  @Test fun onlyTheButtonServiceCanTurnKidsModeOn() = service { s ->
    LauncherState(Prefs(ctx)).bindKey(RemoteKeys.ButtonId("k265"), RemoteKeys.KIDS); s.tap(265)
    val i = shadowOf(ctx).nextStartedActivity!!; assertEquals(RemoteKeys.KIDS, StreamingButtons.menuOf(i)); assertNull("another app's copy", StreamingButtons.menuOf(i))
  }

  @Test fun kidsTimeGoesHomeWhenItIsUp() = service { s ->
    val sp = ctx.getSharedPreferences("launcher", 0); val st = LauncherState(Prefs(ctx)); val w = KidsWatch(s)
    fun home() = shadowOf(ctx).nextStartedActivity
    fun wait(sec: Long) = main.idleFor(java.time.Duration.ofSeconds(sec))
    st.toggleKidsApp("com.disney.disneyplus"); st.setKidsPin("1234"); st.changeKidsLimit(15); w.attach()
    try {
      wait(120); assertEquals("off: nothing is counted", 0L, KidsTime.used(sp, java.time.LocalDateTime.now()))
      st.startKids(); wait(600); val used = KidsTime.used(sp, java.time.LocalDateTime.now()); assertTrue("$used", used in 560_000L..600_000L); assertNull(home())
      RemoteShortcutService.launcherActive = true; wait(600); assertTrue("time on Home is free", KidsTime.used(sp, java.time.LocalDateTime.now()) <= used + 20_000L)
      RemoteShortcutService.launcherActive = false; wait(360); assertEquals(ComponentName(ctx, MainActivity::class.java), home()?.component); assertTrue(KidsTime.stopped)
      RemoteShortcutService.launcherActive = true; while (home() != null) Unit; wait(60); assertNull("Home is left alone", home())
      RemoteShortcutService.launcherActive = false; wait(5); assertNotNull("an app opened another way closes again", home())
      val a = activity(); assertTrue(a.st.kidsPrompt); assertFalse(KidsTime.stopped)
      a.launch(a.st.apps.firstOrNull { it.pkg == "com.disney.disneyplus" } ?: Apps.entry("com.disney.disneyplus", "Disney+", null, null, null, false, true)); assertNull(shadowOf(a).nextStartedActivity)
    } finally { w.detach(); KidsTime.stopped = false; RemoteShortcutService.launcherActive = false }
  }

  @Test fun netflixButtonOpensNetflix() {
    val a = activity()
    assertEquals(true to true, press(a, KeyEvent.KEYCODE_STEM_1, 470))
    assertEquals("com.netflix.ninja", shadowOf(a).nextStartedActivity?.component?.packageName)
  }

  @Test fun unknownAndMediaKeysAreNotConsumed() {
    val a = activity()
    listOf(KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_CHANNEL_UP, 4321).forEach {
      assertEquals("$it", false to false, press(a, it))
    }
    assertNull(shadowOf(a).nextStartedActivity)
  }

  @Test fun switchedOffNothingOpens() {
    val a = activity(); a.st.changeAppKeysOn(false)
    assertEquals(false to false, press(a, KeyEvent.KEYCODE_STEM_1))
    assertNull(shadowOf(a).nextStartedActivity)
  }

  @Test fun ambientLetsAppButtonsAndVolumeThroughButEatsOk() {
    val a = activity(); a.st.changeAppKeysOn(false)
    a.st.ambient = true
    assertFalse("app button passes", press(a, KeyEvent.KEYCODE_PROG_RED).first)
    assertFalse("woke up", a.st.ambient)
    a.st.ambient = true
    assertEquals("OK only wakes", true to true, press(a, KeyEvent.KEYCODE_DPAD_CENTER))
    assertFalse(a.st.ambient)
  }

  @Test fun leftAndRightChangeTheAmbientPhoto() {
    val a = activity(); a.st.ambient = true; val s = a.st.ambientStep
    assertEquals(true to true, press(a, KeyEvent.KEYCODE_DPAD_RIGHT)); assertEquals(true to true, press(a, KeyEvent.KEYCODE_DPAD_RIGHT)); assertEquals(s + 2, a.st.ambientStep)
    press(a, KeyEvent.KEYCODE_DPAD_LEFT); assertEquals(s + 1, a.st.ambientStep); assertTrue(a.st.ambient)
    press(a, KeyEvent.KEYCODE_DPAD_UP); assertFalse("any other button returns", a.st.ambient)
    press(a, KeyEvent.KEYCODE_DPAD_RIGHT); assertEquals("only on the ambient screen", s + 1, a.st.ambientStep)
  }

  @Test fun singleTapWithHoldConfiguredWorksDuringReload() {
    val a = activity()
    a.st.bindGesture(RemoteKeys.ButtonId("k265"), "Hold", RemoteKeys.INPUTS)
    a.st.releaseArtwork()
    assertFalse(a.st.appsLoaded)
    assertEquals(true to true, press(a, 265))
    assertEquals(netflix, shadowOf(a).nextStartedActivity?.component)
    assertFalse(a.st.inputsOpen)
  }

  @Test fun keyTestCountsFreshTapsOnly() {
    val a = activity()
    a.st.screen = Screen.REMOTE_KEYS
    repeat(10) { press(a, 265) }
    a.dispatchKeyEvent(KeyEvent(0, 100, KeyEvent.ACTION_DOWN, 265, 1))
    assertEquals(10, a.st.lastKey?.taps)
    press(a, KeyEvent.KEYCODE_DPAD_RIGHT)
    assertEquals(1, a.st.lastKey?.taps)
    assertNull(shadowOf(a).nextStartedActivity)
  }

  @Test fun keyTestScreenRecordsAndDoesNotLaunch() {
    val a = activity(); a.st.screen = Screen.REMOTE_KEYS
    press(a, KeyEvent.KEYCODE_STEM_1, 470)
    assertNull(shadowOf(a).nextStartedActivity)
    assertEquals(KeyEvent.KEYCODE_STEM_1, a.st.lastBindable?.code); assertEquals(470, a.st.lastBindable?.scan)
    press(a, KeyEvent.KEYCODE_DPAD_DOWN)
    assertEquals("navigation doesn't replace the button being set up", KeyEvent.KEYCODE_STEM_1, a.st.lastBindable?.code)
    assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, a.st.lastKey?.code)
  }

  @Test fun userBindingOpensChosenApp() {
    val a = activity()
    a.st.bindKey(RemoteKeys.ButtonId("k${KeyEvent.KEYCODE_PROG_RED}"), "com.netflix.ninja")
    assertTrue(press(a, KeyEvent.KEYCODE_PROG_RED).first)
    assertEquals("com.netflix.ninja", shadowOf(a).nextStartedActivity?.component?.packageName)
    assertEquals("persisted", "k${KeyEvent.KEYCODE_PROG_RED}=com.netflix.ninja", ctx.getSharedPreferences("launcher", 0).getString("appKeys", null))
  }

  /** HOME while the launcher is in front goes to the top; HOME that brings it back from an app keeps the tile. */
  @Test fun homeIntentKeepsFocusWhenComingBackFromAnApp() {
    val c = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
    val a = c.get(); val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val t0 = a.st.homeTick
    c.pause(); a.st.allApps = true
    a.st.dockEdit = DockEditor(emptyList())
    c.newIntent(home)
    assertEquals("from an app: no jump to the first tile", t0, a.st.homeTick); assertFalse(a.st.allApps)
    assertNull(a.st.dockEdit)
    c.resume(); c.newIntent(home)
    assertEquals("already home: back to the top", t0 + 1, a.st.homeTick)
  }

  @Test fun missingAppExplainsThenSecondPressOpensSetup() {
    val a = activity()
    assertEquals("the first press is never swallowed", false to false, press(a, 607))
    assertEquals("Disney+ isn't installed. Press again to choose an app.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    assertEquals(Screen.HOME, a.st.screen)
    press(a, 607)
    assertEquals(Screen.REMOTE_KEYS, a.st.screen)
    assertTrue(a.st.remotePick); assertEquals(607, a.st.lastBindable?.code)
    assertNull(shadowOf(a).nextStartedActivity)
  }

  @Test fun holdOnlyButtonStillWakesAmbient() {
    val a = activity(); a.st.changeAppKeysOn(false)
    a.st.bindGesture(RemoteKeys.ButtonId("k265"), "Hold", RemoteKeys.INPUTS)
    a.st.ambient = true
    press(a, 265)
    assertFalse(a.st.ambient)
  }

  @Test fun serviceTakesOverWhileASystemPanelHasTheKeys() {
    val a = activity()
    try {
      a.onWindowFocusChanged(true); assertTrue(RemoteShortcutService.launcherActive)
      a.onWindowFocusChanged(false); assertFalse(RemoteShortcutService.launcherActive)
    } finally { RemoteShortcutService.launcherActive = false }
  }

  @Test fun serviceOpensButtonsTheUserSetUp() {
    val controller = Robolectric.buildService(RemoteShortcutService::class.java).create()
    val service = controller.get(); RemoteShortcutService.launcherActive = false
    val state = LauncherState(Prefs(ctx))
    state.bindKey(RemoteKeys.ButtonId("k9001"), netflix.packageName); state.bindKey(RemoteKeys.ButtonId("s470"), netflix.packageName)
    for ((code, scan) in listOf(9001 to 0, 0 to 470)) {
      assertTrue(service.routeButton(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, 0, 0, scan)))
      assertEquals(netflix, shadowOf(ctx).nextStartedActivity?.component)
      assertTrue(service.routeButton(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, 0, 0, scan)))
    }
    assertFalse(service.routeButton(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, 0, 0, 0, 0, 471)))
    controller.destroy()
  }

  @Test fun screensaverOpensStreamingButtonsOnly() {
    val dream = Robolectric.buildService(AmbientDream::class.java).create().get()
    dream.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
    assertNull(shadowOf(ctx).nextStartedActivity)
    dream.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, 265))
    assertEquals(netflix, shadowOf(ctx).nextStartedActivity?.component)
  }

  @Test fun keyTestChecksOffStreamingButtons() {
    val a = activity(); a.st.screen = Screen.REMOTE_KEYS
    press(a, 607); press(a, 191)
    assertEquals(setOf("com.disney.disneyplus", "com.netflix.ninja"), a.st.testedBrands)
  }

  @Test fun serviceStatusReadsAndroidSettings() {
    assertFalse(StreamingButtons.serviceOn(ctx))
    android.provider.Settings.Secure.putString(ctx.contentResolver, "enabled_accessibility_services",
      "a.b/.C:" + ComponentName(ctx, RemoteShortcutService::class.java).flattenToShortString())
    assertTrue(StreamingButtons.serviceOn(ctx))
  }
}
