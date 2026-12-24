package com.peyton.tvlauncher

import android.service.dreams.DreamService
import android.view.KeyEvent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Optional: the same ambient screen as a system screensaver ("Daydream"), so it also appears while other
 * apps are idle. Google TV hides third-party screensavers from Settings; enable with adb (see README).
 */
class AmbientDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
  private val registry = LifecycleRegistry(this)
  private val saved = SavedStateRegistryController.create(this)
  override val lifecycle: Lifecycle get() = registry
  override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

  override fun onCreate() {
    super.onCreate()
    saved.performRestore(null)
    registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    isInteractive = false
    isFullscreen = true
    val prefs = Prefs(this)
    val view = ComposeView(this)
    view.setViewTreeLifecycleOwner(this)
    view.setViewTreeSavedStateRegistryOwner(this)
    window?.decorView?.let { it.setViewTreeLifecycleOwner(this); it.setViewTreeSavedStateRegistryOwner(this) }
    view.setContent {
      val place = remember { prefs.weatherPlace }
      var weather by remember { mutableStateOf(if (prefs.showWeather && place != null) WeatherApi.parse(prefs.weatherJson, prefs.weatherAt) else null) }
      var photos by remember { mutableStateOf(listOf<Photo>()) }
      LaunchedEffect(Unit) {
        photos = withContext(Dispatchers.IO) { Photos.forAmbient(prefs.ambientSource, MyPhotos.list(this@AmbientDream), Photos.builtins(this@AmbientDream)) }
      }
      if (prefs.showWeather && place != null) LaunchedEffect(place) {
        while (true) {   // the screensaver can run for hours: keep the forecast current
          if (WeatherApi.freshFor(weather?.fetchedAt) == 0L) withContext(Dispatchers.IO) { WeatherApi.fetchJson(place) }?.let { j ->
            WeatherApi.parse(j)?.let { weather = it; prefs.weatherJson = j }
          }
          delay(WeatherApi.freshFor(weather?.fetchedAt).coerceAtLeast(2 * 60_000L))
        }
      }
      val src = remember { object : AmbientSource {
        override fun photoMeta(p: Photo) = PhotoMetaStore.get(this@AmbientDream, p)
        override fun loadCover(p: Photo, w: Int, h: Int) = Photos.decodeCover(this@AmbientDream, p, w, h)
      } }
      val look = remember { Look.clock(prefs) }
      AmbientScreen(photos, src, weather, prefs.use24h, prefs.celsius, look.takeIf { it.inAmbient }, prefs.sp.getBoolean("enhance", false), place?.label ?: "")
      if (place != null && prefs.sp.getBoolean("wxAlerts", true)) {
        var alerts by remember { mutableStateOf(emptyList<WxAlert>()) }
        LaunchedEffect(place) { while (true) { val l = withContext(Dispatchers.IO) { WxAlerts.fetch(place) }; if (l != null) alerts = l; delay(if (l != null) WxAlerts.EVERY_MS else WxAlerts.RETRY_MS) } }
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), androidx.compose.ui.Alignment.TopCenter) { AlertBanner(alerts, prefs.use24h, true) }
      }
      NightDim(remember { NightLook.load(prefs) })
    }
    setContentView(view)
    registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
  }

  companion object { @Volatile internal var showing = false; private set }

  /** A streaming button opens its app straight from the screensaver. Every other key just wakes the TV, as before. */
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0)
      StreamingButtons.buttons(this, event.keyCode, event.scanCode)?.let { b ->
        StreamingButtons.single(this, b, event.keyCode, event.scanCode)?.let { StreamingButtons.open(this, it) }
      }
    return super.dispatchKeyEvent(event)
  }

  override fun onDreamingStarted() { super.onDreamingStarted(); showing = true; registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
  override fun onDreamingStopped() { showing = false; registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE); super.onDreamingStopped() }
  override fun onDetachedFromWindow() {
    showing = false
    registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    super.onDetachedFromWindow()
  }
}
