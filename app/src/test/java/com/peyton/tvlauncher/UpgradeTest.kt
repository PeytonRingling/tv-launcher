package com.peyton.tvlauncher

import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Settings exactly as 4.7 (build 23, the version on TVs before 5.x) stored them have to survive the update. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class UpgradeTest {
  private val sp get() = RuntimeEnvironment.getApplication().getSharedPreferences("launcher", 0)
  @Before @After fun clear() { sp.edit().clear().commit() }

  @Test fun from47() {
    sp.edit().putLong("lastVersionCode", 23).putBoolean("seeded", true).putString("fav", "com.netflix.ninja,com.disney.disneyplus").putStringSet("hidden", setOf("com.example.hidden"))
      .putInt("idle", 15).putBoolean("24h", true).putBoolean("celsius", true).putBoolean("weather", false).putInt("wallpaper", 2).putInt("ambientSource", 1)
      .putString("weatherPlace", "10001|New York City|NY|40.7484|-73.9967").putString("layout", "CINEMATIC").putString("cards", "WEATHER:OFF,NOTE:LEFT,INPUTS:RIGHT").putString("note", "Trash day")
      .putString("recents", "com.netflix.ninja").putBoolean("enhance", false).putBoolean("appKeysOn", true)
      .putString("appKeys", "k265=com.netflix.ninja,s470=@allapps").putString("doubleKeys", "k265=com.disney.disneyplus").putString("holdKeys", "k265=@inputs").commit()
    val before = HashMap(sp.all)
    Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
      shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
      val st = c.get().st; assertFalse(st.plain); assertFalse(st.kidsOn); assertFalse(st.night.on)
      assertEquals(listOf("com.netflix.ninja", "com.disney.disneyplus"), st.favorites); assertEquals(setOf("com.example.hidden"), st.hidden)
      assertEquals(HomeLayout.CINEMATIC, st.layout); assertEquals(CardSlot.LEFT, st.cards[HomeCard.NOTE]); assertEquals(CardSlot.RIGHT, st.cards[HomeCard.INPUTS]); assertEquals(CardSlot.OFF, st.cards[HomeCard.WEATHER] ?: CardSlot.OFF)
      assertEquals("Trash day", st.note); assertEquals(15, st.idleMinutes); assertTrue(st.use24h && st.celsius && !st.showWeather && !st.autoEnhance)
      assertEquals("New York City", st.place?.city); assertEquals(2, st.wallpaperChoice); assertEquals(1, st.ambientSource)
      val red = RemoteKeys.ButtonId.of(KeyEvent.KEYCODE_STEM_1, 0)!!
      assertEquals("com.netflix.ninja", st.appKeys[red]); assertEquals("com.disney.disneyplus", st.doubleKeys[red]); assertEquals(2, st.appKeys.size); assertEquals("@inputs", st.holdKeys[red])
      assertEquals("told what's new", 23L, st.newsFrom)
    }
    assertEquals(BuildConfig.VERSION_CODE.toLong(), sp.getLong("lastVersionCode", 0))
    before.filterKeys { it != "lastVersionCode" }.forEach { (k, v) -> assertEquals(k, v, sp.all[k]) }
  }

  @Test fun aFirstInstallHasNoNews() { Robolectric.buildActivity(MainActivity::class.java).setup().use { assertNull(it.get().st.newsFrom) } }
}
