package com.peyton.tvlauncher

import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDateTime

/** Repeated crashes open the plain Home instead of crashing again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlainHomeTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private val health get() = ctx.getSharedPreferences("health", 0)
  @Before @After fun clear() { health.edit().clear().commit(); ctx.getSharedPreferences("launcher", 0).edit().clear().commit() }
  private fun crash(up: Long) = LauncherHealth.record(health, IllegalStateException("private text"), up)
  private fun open() = Robolectric.buildActivity(MainActivity::class.java).setup()
  private fun sameVersion() { Prefs(ctx).lastVersionCode = BuildConfig.VERSION_CODE.toLong() }

  @Test fun onlyQuickRepeatsCount() {
    crash(3_600_000); assertFalse(LauncherHealth.keepsCrashing(ctx)); crash(3_600_000); assertFalse("hours apart", LauncherHealth.keepsCrashing(ctx))
    crash(5_000); assertTrue(LauncherHealth.keepsCrashing(ctx)); crash(5_000); assertTrue(LauncherHealth.keepsCrashing(ctx))
    assertEquals("IllegalStateException", health.getString("type", null)); assertFalse("only the type is kept", health.all.toString().contains("private text"))
    LauncherHealth.forgive(ctx); assertFalse(LauncherHealth.keepsCrashing(ctx)); assertNotNull(health.getString("type", null))
  }

  @Test fun plainHomeAndBack() {
    val look = "NOTE:LEFT,CALENDAR:RIGHT"; ctx.getSharedPreferences("launcher", 0).edit().putString("cards", look).putString("layout", "CINEMATIC").commit()
    sameVersion(); crash(3_600_000); crash(5_000)
    val c = open(); val a = c.get(); assertTrue(a.st.plain)
    a.startAmbient(); assertFalse(a.st.ambient)
    c.newIntent(android.content.Intent(StreamingButtons.ACTION_MENU).putExtra(StreamingButtons.EXTRA_MENU, RemoteKeys.ALL_APPS)); assertFalse(a.st.allApps)
    shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(90)); assertTrue("stays until asked", LauncherHealth.keepsCrashing(ctx))
    assertEquals(look, Prefs(ctx).sp.getString("cards", null)); assertEquals("CINEMATIC", Prefs(ctx).sp.getString("layout", null))
    a.normalHome(); shadowOf(android.os.Looper.getMainLooper()).idle(); assertFalse(LauncherHealth.keepsCrashing(ctx))
    val b = c.get(); assertNotSame("restarted", a, b); assertFalse(b.st.plain); assertEquals(HomeLayout.CINEMATIC, b.st.layout); c.close()
  }

  @Test fun anUpdateGetsANewChance() {
    Prefs(ctx).lastVersionCode = 1; crash(5_000); crash(5_000)
    open().use { assertFalse(it.get().st.plain) }; assertFalse(LauncherHealth.keepsCrashing(ctx))
  }

  @Test fun aGoodMinuteClearsIt() {
    sameVersion(); crash(5_000)
    open().use { assertFalse(it.get().st.plain); shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(30)); assertEquals(1, health.getInt("streak", 0))
      shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(40)); assertEquals(0, health.getInt("streak", 0)) }
  }

  @Test fun aDamagedBedtimeIsHarmless() {
    val sp = Prefs(ctx).sp; sp.edit().putBoolean(Kids.ON, true).putBoolean(KidsTime.BED, true).putInt(KidsTime.BED_START, 99_999).putInt(KidsTime.BED_END, -5).commit()
    assertNotNull(KidsTime.left(sp, LocalDateTime.of(2027, 1, 5, 12, 0))); KidsTime.stop(sp)
  }
}
