package com.peyton.tvlauncher

import android.view.KeyEvent as NKey
import org.junit.Assert.*
import org.junit.Test

/** Remote key policy: what the launcher may consume, the app-button fallback, and the user's bindings. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class RemoteKeysTest {
  private val NETFLIX = "com.netflix.ninja"
  private val YOUTUBE = "com.google.android.youtube.tv"
  private val all: (String) -> Boolean = { true }
  private val none: (String) -> Boolean = { false }
  private fun id(s: String) = RemoteKeys.ButtonId(s)

  @Test fun onlyNavigationKeysCountAsNav() {
    listOf(NKey.KEYCODE_DPAD_UP, NKey.KEYCODE_DPAD_CENTER, NKey.KEYCODE_ENTER, NKey.KEYCODE_BACK, NKey.KEYCODE_MENU).forEach { assertTrue(RemoteKeys.isNav(it)) }
    listOf(NKey.KEYCODE_VOLUME_UP, NKey.KEYCODE_STEM_1, NKey.KEYCODE_BUTTON_3, NKey.KEYCODE_PROG_RED, NKey.KEYCODE_MEDIA_PLAY_PAUSE, 607, 4062)
      .forEach { assertFalse("$it", RemoteKeys.isNav(it)) }
  }

  @Test fun builtInMapOpensInstalledApps() {
    assertEquals(NETFLIX, RemoteKeys.target(NKey.KEYCODE_STEM_1, 470, emptyMap(), true, all))
    assertEquals(NETFLIX, RemoteKeys.target(NKey.KEYCODE_BUTTON_4, 0, emptyMap(), true, all))
    assertEquals(YOUTUBE, RemoteKeys.target(NKey.KEYCODE_BUTTON_3, 0, emptyMap(), true, all))
    assertEquals("com.amazon.amazonvideo.livingroom", RemoteKeys.target(295, 0, emptyMap(), true, all))
    assertEquals(RemoteKeys.ALL_APPS, RemoteKeys.target(NKey.KEYCODE_ALL_APPS, 0, emptyMap(), true, none))
  }

  @Test fun failurePaths_unknownKeyMissingAppOrSwitchedOff() {
    assertNull("unknown key passes", RemoteKeys.target(NKey.KEYCODE_PROG_RED, 0, emptyMap(), true, all))
    assertNull("app not installed", RemoteKeys.target(NKey.KEYCODE_STEM_1, 0, emptyMap(), true, none))
    assertNull("built-ins off", RemoteKeys.target(NKey.KEYCODE_STEM_1, 0, emptyMap(), false, all))
  }

  @Test fun userBindingsWinAndWorkWithBuiltInsOff() {
    val user = mapOf(id("k265") to YOUTUBE)
    assertEquals(YOUTUBE, RemoteKeys.target(NKey.KEYCODE_STEM_1, 0, user, true, all))
    assertEquals(YOUTUBE, RemoteKeys.target(NKey.KEYCODE_STEM_1, 0, user, false, all))
    // a binding to an app that's gone falls back to the built-in map
    assertEquals(NETFLIX, RemoteKeys.target(NKey.KEYCODE_STEM_1, 0, user, true) { it == NETFLIX })
  }

  @Test fun scancodeBindingForKeysAndroidCannotName() {
    val user = mapOf(id("s470") to NETFLIX)
    assertEquals(NETFLIX, RemoteKeys.target(NKey.KEYCODE_UNKNOWN, 470, user, true, all))
    assertNull(RemoteKeys.target(NKey.KEYCODE_UNKNOWN, 471, user, true, all))
    assertEquals(id("s470"), RemoteKeys.ButtonId.of(0, 470)); assertEquals(id("k265"), RemoteKeys.ButtonId.of(265, 470))
    assertNull(RemoteKeys.ButtonId.of(0, 0))
  }

  @Test fun reservedKeysCanNeverOpenAnApp() {
    val user = mapOf(id("k${NKey.KEYCODE_VOLUME_UP}") to NETFLIX, id("k${NKey.KEYCODE_DPAD_CENTER}") to NETFLIX, id("k${NKey.KEYCODE_HOME}") to NETFLIX)
    listOf(NKey.KEYCODE_VOLUME_UP, NKey.KEYCODE_DPAD_CENTER, NKey.KEYCODE_HOME).forEach { assertNull(RemoteKeys.target(it, 0, user, true, all)) }
  }

  @Test fun keyNames() {
    assertEquals("STEM_1", RemoteKeys.name(NKey.KEYCODE_STEM_1)); assertEquals("Key 4062", RemoteKeys.name(4062))
    assertEquals("STEM_1 (265)", buttonLabel(265, 470)); assertEquals("scancode 470", buttonLabel(0, 470))
  }

  @Test fun bindingsRoundTripAndJunkIsIgnored() {
    val m = mapOf(id("k265") to NETFLIX, id("s470") to RemoteKeys.ALL_APPS)
    assertEquals(m, RemoteKeys.parse(RemoteKeys.format(m)))
    assertEquals(mapOf(id("k190") to YOUTUBE), RemoteKeys.parse("k190=$YOUTUBE,=x,zz=1,kabc=y,k5=,garbage"))
    assertEquals(emptyMap<RemoteKeys.ButtonId, String>(), RemoteKeys.parse(null))
  }

  // ---- KeyPolicy: the whole dispatchKeyEvent decision
  private fun KeyPolicy.down(code: Int, ambient: Boolean = false, test: Boolean = false, repeat: Int = 0, map: Map<Int, String> = emptyMap()) =
    route(code, 0, true, repeat, ambient, test) { c, _ -> map[c] }
  private fun KeyPolicy.up(code: Int, ambient: Boolean = false, map: Map<Int, String> = emptyMap()) =
    route(code, 0, false, 0, ambient, false) { c, _ -> map[c] }

  @Test fun unhandledKeysPassThrough() {
    val p = KeyPolicy()
    listOf(NKey.KEYCODE_STEM_1, NKey.KEYCODE_PROG_RED, NKey.KEYCODE_VOLUME_UP, NKey.KEYCODE_DPAD_LEFT).forEach {
      assertEquals(KeyRoute.Pass, p.down(it)); assertEquals(KeyRoute.Pass, p.up(it))
    }
  }

  @Test fun ambientWakesOnAnyKeyButOnlyEatsNavigation() {
    val p = KeyPolicy()
    assertEquals(KeyRoute.WakeAndPass, p.down(NKey.KEYCODE_VOLUME_UP, ambient = true))
    assertEquals(KeyRoute.WakeAndPass, p.down(NKey.KEYCODE_STEM_1, ambient = true))
    assertEquals(KeyRoute.Pass, p.up(NKey.KEYCODE_STEM_1))
    assertEquals(KeyRoute.WakeAndSwallow, p.down(NKey.KEYCODE_DPAD_CENTER, ambient = true))
    assertEquals("its UP after waking", KeyRoute.Swallow, p.up(NKey.KEYCODE_DPAD_CENTER))
    assertEquals("the next press is normal", KeyRoute.Pass, p.down(NKey.KEYCODE_DPAD_CENTER))
  }

  @Test fun mappedButtonOpensOnceAndItsUpAndRepeatsAreConsumed() {
    val p = KeyPolicy(); val m = mapOf(NKey.KEYCODE_STEM_1 to NETFLIX)
    assertEquals(KeyRoute.Open(NETFLIX), p.down(NKey.KEYCODE_STEM_1, map = m))
    assertEquals(KeyRoute.Swallow, p.down(NKey.KEYCODE_STEM_1, repeat = 1, map = m))
    assertEquals(KeyRoute.Swallow, p.up(NKey.KEYCODE_STEM_1, map = m))
    assertEquals("also from ambient", KeyRoute.Open(NETFLIX), p.down(NKey.KEYCODE_STEM_1, ambient = true, map = m))
  }

  @Test fun lostUpDoesNotBlockTheNextLaunch() {
    val p = KeyPolicy()
    val map = mapOf(265 to NETFLIX, 190 to YOUTUBE)
    assertEquals(KeyRoute.Open(NETFLIX), p.down(265, map = map))
    assertEquals(KeyRoute.Open(NETFLIX), p.down(265, map = map))
    assertEquals(KeyRoute.Open(YOUTUBE), p.down(190, map = map))
    assertEquals(KeyRoute.Swallow, p.up(265))
    assertEquals(KeyRoute.Swallow, p.up(190))
  }

  @Test fun differentUnknownButtonsHaveIndependentReleases() {
    val p = KeyPolicy()
    fun press(scan: Int, down: Boolean) = p.route(0, scan, down, 0, false, false) { _, _ -> NETFLIX }
    assertEquals(KeyRoute.Open(NETFLIX), press(470, true))
    assertEquals(KeyRoute.Pass, press(471, false))
    assertEquals(KeyRoute.Swallow, press(470, false))
  }

  @Test fun keyTestScreenNeverOpensAnything() {
    val p = KeyPolicy(); val m = mapOf(NKey.KEYCODE_STEM_1 to NETFLIX)
    assertEquals(KeyRoute.Pass, p.down(NKey.KEYCODE_STEM_1, test = true, map = m))
  }

  @Test fun outsideHomeOnlyStreamingAndUserSetButtons() {
    val user = mapOf(id("k9001") to YOUTUBE, id("s470") to YOUTUBE, id("k${NKey.KEYCODE_BUTTON_7}") to YOUTUBE,
      id("k${NKey.KEYCODE_PROG_RED}") to YOUTUBE, id("k${NKey.KEYCODE_MEDIA_PLAY_PAUSE}") to YOUTUBE)
    fun works(code: Int, scan: Int = 0) = RemoteKeys.worksOutsideHome(code, scan, user)
    listOf(265, 190, 295, 607, 9001, NKey.KEYCODE_BUTTON_7).forEach { assertTrue("$it", works(it)) }
    assertTrue(works(0, 470)); assertFalse(works(0, 471)); assertFalse(works(9002))
    listOf(NKey.KEYCODE_PROG_RED, NKey.KEYCODE_MEDIA_PLAY_PAUSE, NKey.KEYCODE_DPAD_CENTER, NKey.KEYCODE_VOLUME_UP, NKey.KEYCODE_ALL_APPS)
      .forEach { assertFalse("$it stays with the app in front", works(it)) }
  }

  @Test fun setupHintsOnlyForStreamingButtons() {
    listOf(265, 190, 295, 607, 4099, NKey.KEYCODE_BUTTON_5, 289).forEach { assertTrue("$it", RemoteKeys.isStreamingButton(it)) }
    listOf(NKey.KEYCODE_BUTTON_A, NKey.KEYCODE_TV_INPUT, NKey.KEYCODE_1, NKey.KEYCODE_MEDIA_PLAY, 9001, 0).forEach { assertFalse("$it", RemoteKeys.isStreamingButton(it)) }
    RemoteKeys.BRANDS.forEach { b -> assertTrue(b.first, RemoteKeys.DEFAULTS.values.any { b.second in it }) }
  }
}
