package com.peyton.tvlauncher

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Owns the phone connection. Changing the QR code must never reset an install in progress. */
internal class UpdateServer(
  private val activity: MainActivity,
  private val hooks: UpdateHooks,
  private val publish: ((UpdateUi) -> UpdateUi) -> Unit,
) {
  private var server: PhotoServer? = null
  private var generation = 0
  private var starting = false

  fun start() {
    if (server != null || starting) return
    starting = true
    val ticket = generation
    activity.lifecycleScope.launch {
      // Always collect and close a late socket, including during activity destruction.
      withContext(NonCancellable) {
        val (srv, ip) = withContext(Dispatchers.IO) {
          PhotoServer.startUpdate(activity, hooks) to PhotoServer.lanAddress()
        }
        if (ticket != generation || activity.isDestroyed || activity.st.screen != Screen.UPDATE) {
          srv?.stop()
          if (ticket == generation) starting = false
          return@withContext
        }
        starting = false
        if (ip == null) srv?.stop() else server = srv
        publish { state ->
          when {
            srv == null -> state.copy(url = null, pin = "", serverError = "Couldn't start sharing on this TV (ports 8765-8775 busy).")
            ip == null -> state.copy(url = null, pin = "", serverError = "The TV isn't connected to a network.")
            else -> state.copy(url = "http://$ip:${srv.listeningPort}/${srv.pin}", pin = srv.pin, serverError = null)
          }
        }
      }
    }
  }

  fun stop() {
    generation++
    starting = false
    server?.stop()
    server = null
  }
}
