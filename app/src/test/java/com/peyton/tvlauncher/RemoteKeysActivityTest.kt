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
    c.newIntent(home)
    assertEquals("from an app: no jump to the first tile", t0, a.st.homeTick); assertFalse(a.st.allApps)
    c.resume(); c.newIntent(home)
    assertEquals("already home: back to the top", t0 + 1, a.st.homeTick)
  }
}
