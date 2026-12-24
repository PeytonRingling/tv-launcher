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
    // Weather: refresh about every 25 min while visible.
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        // Restarts immediately when the ZIP changes; nothing to fetch until one is set.
        androidx.compose.runtime.snapshotFlow { st.place.takeIf { st.online(Net.Service.WEATHER) } }.collectLatest { p ->
          var retry = RETRY_MS
          while (p != null) {
            var wait = WeatherApi.freshFor(st.weather?.fetchedAt)
            if (wait == 0L) {
              withContext(Dispatchers.IO) { WeatherApi.fetchJson(p) }?.let { if (st.place == p && st.online(Net.Service.WEATHER)) st.setWeatherJson(it) }
              wait = WeatherApi.freshFor(st.weather?.fetchedAt)
              // Offline (typical right after the TV wakes up, before Wi-Fi is back): try again soon, then back off.
              if (wait == 0L) { wait = retry; retry = (retry * 2).coerceAtMost(15 * 60_000L) } else retry = RETRY_MS
            }
            delay(wait.coerceAtLeast(1000L))
          }
        }
      }
    }
  }

  /** Severe weather alerts, while the launcher is on screen. */
  fun startAlerts() = with(activity) {
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        androidx.compose.runtime.snapshotFlow { st.place.takeIf { st.online(Net.Service.ALERTS) } to st.alertsAsk }.collectLatest { (p, _) ->
          while (p != null) {
            // Coming back to Home doesn't ask again before the last answer is due.
            val now = android.os.SystemClock.elapsedRealtime()
            if (st.alertsAt != 0L && now - st.alertsAt < WxAlerts.EVERY_MS) { delay(WxAlerts.EVERY_MS - (now - st.alertsAt)); continue }
            val l = withContext(Dispatchers.IO) { WxAlerts.fetch(p) }
            if (l != null) { st.alerts = l; st.alertsAt = android.os.SystemClock.elapsedRealtime().coerceAtLeast(1) } else delay(WxAlerts.RETRY_MS)
          }
        }
      }
    }
  }

  private companion object { const val RETRY_MS = 30_000L }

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
