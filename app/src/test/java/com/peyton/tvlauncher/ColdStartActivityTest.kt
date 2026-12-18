package com.peyton.tvlauncher

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real MainActivity has the cached dock in its state when onCreate returns, i.e. before the first frame is drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ColdStartActivityTest {
  @Test fun dockIsReadyWhenOnCreateReturns() {
    val ctx = RuntimeEnvironment.getApplication()
    val pkgs = listOf("com.google.android.youtube.tv", "com.netflix.ninja", "com.disney.disneyplus")
    ctx.getSharedPreferences("launcher", 0).edit().clear().putString("fav", pkgs.joinToString(",")).putBoolean("seeded", true).commit()
    fun tile(c: Int) = Bitmap.createBitmap(138, 138, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
    DockCache.save(ctx, pkgs.mapIndexed { i, p -> AppEntry(p, "App $i", null, null, null, Color(0xFF3A3F66), true, tile(0xFF000000.toInt() or (i * 0x404040)).asImageBitmap()) })
    DockCache.saveBackdrop(ctx, tile(0xFF336699.toInt()))
    val act = Robolectric.buildActivity(MainActivity::class.java).create().get()   // no looper idle, no resume
    assertEquals(pkgs, act.st.favoriteApps.map { it.pkg })
    assertEquals(listOf("App 0", "App 1", "App 2"), act.st.favoriteApps.map { it.label })
    act.st.favoriteApps.forEach { assertNotNull(it.tile) }
    assertNotNull(act.st.backdrop); assertNotNull(act.st.wallpaper)
  }

  @Test fun onlyCompleteCurrentArtworkIsReused() {
    val ctx = RuntimeEnvironment.getApplication()
    val pkg = "fixture.app"
    val component = android.content.ComponentName(pkg, "fixture.app.Main")
    val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).asImageBitmap()
    DockCache.save(ctx, listOf(AppEntry(pkg, "Fixture", component, image, null, Color.Blue, true, image, "current")))
    val cached = DockCache.load(ctx).single()
    assertEquals(listOf(pkg to "current"), DockCache.keys(listOf(cached)))
    org.junit.Assert.assertNull(DockCache.keys(listOf(cached.copy(artworkKey = null))))
    org.junit.Assert.assertNull(DockCache.keys(listOf(cached.copy(tile = null))))
    org.junit.Assert.assertSame(cached, Apps.reuse(cached, pkg, component, "current"))
    org.junit.Assert.assertNull(Apps.reuse(cached, pkg, component, "updated"))
    org.junit.Assert.assertNull(Apps.reuse(cached, pkg, component, null))
    org.junit.Assert.assertNull(Apps.reuse(cached.copy(tile = null), pkg, component, "current"))
    java.io.File(ctx.filesDir, "dock_v1/$pkg.b.png").delete()
    org.junit.Assert.assertNull(Apps.reuse(DockCache.load(ctx).single(), pkg, component, "current"))
  }

  @Test fun backdropIsTaggedOnlyAfterSaving() {
    val ctx = RuntimeEnvironment.getApplication()
    val bitmap = Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
    DockCache.storeBackdrop(ctx, bitmap, "day-one")
    assertEquals("day-one", Prefs(ctx).sp.getString("backdropKey", null))
    assertNotNull(DockCache.loadBackdrop(ctx))
    java.io.File(ctx.filesDir, "backdrop_v1.png.tmp").mkdirs()
    DockCache.storeBackdrop(ctx, bitmap, "day-two")
    org.junit.Assert.assertNull(Prefs(ctx).sp.getString("backdropKey", null))
  }

  @Test fun cancelledRefreshStopsBeforeQueryingMorePackages() {
    val ctx = RuntimeEnvironment.getApplication()
    org.junit.Assert.assertThrows(kotlinx.coroutines.CancellationException::class.java) {
      Apps.load(ctx) { throw kotlinx.coroutines.CancellationException() }
    }
  }
}
