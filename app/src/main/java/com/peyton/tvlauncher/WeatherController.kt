package com.peyton.tvlauncher

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal class WeatherController(private val activity: MainActivity, private val st: LauncherState) {
  fun start() = with(activity) {
    // Weather: refresh every 30 min while visible.
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        // Restarts immediately when the ZIP changes; nothing to fetch until one is set.
        androidx.compose.runtime.snapshotFlow { st.place }.collectLatest { p ->
          while (p != null) {
            val stale = st.weather?.let { System.currentTimeMillis() - it.fetchedAt > 25 * 60_000 } ?: true
            if (stale) withContext(Dispatchers.IO) { WeatherApi.fetchJson(p) }?.let { if (st.place == p) st.setWeatherJson(it) }
            delay(30 * 60_000L)
          }
        }
      }
    }
  }

  fun cancel() {
    zipJob?.cancel()
    st.zipStatus = null
  }

  private var zipJob: Job? = null
  fun submit(zip: String) {
    if (zipJob?.isActive == true) return
    st.zipStatus = "…"
    zipJob = activity.lifecycleScope.launch {
      val r = withContext(Dispatchers.IO) { ZipLookup.lookup(zip) }
      if (st.screen != Screen.WEATHER_ZIP) { st.zipStatus = null; return@launch }
      when (r) {
        is ZipResult.Found -> { st.changePlace(r.place); st.zipStatus = null; st.screen = Screen.SETTINGS }
        is ZipResult.Failed -> st.zipStatus = r.reason   // the old location stays as it was
      }
    }
  }
}
