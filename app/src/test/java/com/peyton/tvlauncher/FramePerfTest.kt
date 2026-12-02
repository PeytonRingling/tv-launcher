package com.peyton.tvlauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Idle cost of each styled home, measured the same way before and after a change: after the entry transition has
 * settled, 90 frames at 30 fps (clock + composition + layout + a software draw of the whole window into one reused
 * bitmap), on the test thread. Reports allocated bytes, CPU time and applied recompositions per frame.
 * JVM/Robolectric numbers: only good for comparing two builds on the same box, not for what the TV does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FramePerfTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
  private val ctx get() = RuntimeEnvironment.getApplication()

  private fun state(l: HomeLayout): LauncherState {
    ctx.getSharedPreferences("launcher", 0).edit().clear().commit()
    val st = LauncherState(Prefs(ctx))
    val apps = listOf("com.google.android.youtube.tv" to "YouTube", "com.netflix.ninja" to "Netflix", "com.disney.disneyplus" to "Disney+",
      "com.hulu.livingroomplus" to "Hulu", "com.amazon.amazonvideo.livingroom" to "Prime Video", "com.hbo.hbonow" to "HBO Max",
      "com.plexapp.android" to "Plex", "com.spotify.tv.android" to "Spotify")
      .map { (p, n) -> Apps.entry(p, n, null, null, null, false, true) }
    st.updateApps(apps); st.favorites.forEach { st.toggleFav(it) }; apps.forEach { st.toggleFav(it.pkg) }
    st.weather = Weather(48.0, 2, 61.0, 34.0, true, System.currentTimeMillis())
    st.place = WeatherPlace("10001", "New York City", "NY", 40.7484, -73.9967)
    st.changeLayout(l)
    return st
  }

  private val actions = object : Actions {
    override fun launch(app: AppEntry) {}; override fun appInfo(app: AppEntry) {}; override fun systemSettings() {}; override fun homeSettings() {}
    override fun inputs() = emptyList<MenuItem>(); override fun startAmbient() {}; override fun wallpaperChanged() {}
    override fun startPhotoServer() {}; override fun stopPhotoServer() {}; override fun startUpdateServer() {}; override fun stopUpdateServer() {}
    override fun openInstallPermission() {}; override fun installPending() {}; override fun deletePhoto(p: Photo) {}; override fun deleteAllPhotos() {}
    override fun loadThumb(p: Photo) = null; override fun photoMeta(p: Photo): PhotoMeta? = null; override fun loadCover(p: Photo, w: Int, h: Int) = null
  }

  private fun changes(): Long = androidx.compose.runtime.Recomposer.runningRecomposers.value.sumOf { it.changeCount }

  private fun measure(l: HomeLayout) {
    val st = state(l)
    rule.mainClock.autoAdvance = false
    rule.setContent { Box(Modifier.fillMaxSize()) { LauncherRoot(st, actions) } }
    repeat(8) { rule.mainClock.advanceTimeBy(500) }
    val view = rule.activity.window.decorView
    val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888); val canvas = Canvas(bmp)
    // java.lang.management isn't on the Android compile classpath; the test JVM has it.
    val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    val allocM = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    val cpuM = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
    val tid = Thread.currentThread().id
    fun alloc() = allocM.invoke(bean, tid) as Long
    fun cpu() = cpuM.invoke(bean) as Long
    fun frame() { rule.mainClock.advanceTimeBy(33); view.draw(canvas) }
    repeat(45) { frame() }   // warm-up: caches, baked textures, JIT
    val n = 90
    val b0 = alloc(); val c0 = cpu(); val r0 = changes()
    repeat(n) { frame() }
    val kb = (alloc() - b0) / 1024.0 / n
    val ms = (cpu() - c0) / 1e6 / n
    val rc = (changes() - r0).toDouble() / n
    val line = "PERF %-9s alloc %8.1f KB/frame  cpu %6.2f ms/frame  recompositions %5.2f/frame".format(l.name, kb, ms, rc)
    println(line)
    java.io.File("../screens/perf").mkdirs(); java.io.File("../screens/perf/${l.name}.txt").writeText(line + "\n")
  }

  @Test fun retro() = measure(HomeLayout.RETRO)
  @Test fun console() = measure(HomeLayout.CONSOLE)
  @Test fun magazine() = measure(HomeLayout.MAGAZINE)
  @Test fun neon() = measure(HomeLayout.NEON)
  @Test fun space() = measure(HomeLayout.SPACE)
  @Test fun comic() = measure(HomeLayout.COMIC)
  @Test fun arcade() = measure(HomeLayout.ARCADE)
  @Test fun shelf() = measure(HomeLayout.SHELF)
  @Test fun glass() = measure(HomeLayout.GLASS)
}
