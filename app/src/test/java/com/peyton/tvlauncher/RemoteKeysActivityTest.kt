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
