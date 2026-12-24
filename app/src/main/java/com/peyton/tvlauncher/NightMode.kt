package com.peyton.tvlauncher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.LocalDateTime

/** Dims Home and the ambient screen between [start] and [end] (minutes after midnight). */
data class NightLook(val on: Boolean = false, val start: Int = 21 * 60, val end: Int = 6 * 60, val dim: Int = 1, val offerSleep: Boolean = false) {
  private fun minute(t: LocalDateTime) = t.hour * 60 + t.minute
  fun active(t: LocalDateTime): Boolean {
    val m = minute(t)
    return on && start != end && if (start < end) m in start until end else m >= start || m < end
  }
  /** The evening this night began on, so the sleep timer is offered once a night. */
  fun night(t: LocalDateTime): LocalDate = if (start > end && minute(t) < end) t.toLocalDate().minusDays(1) else t.toLocalDate()
  val alpha get() = LEVELS[dim.coerceIn(LEVELS.indices)].second

  companion object {
    val LEVELS = listOf("Light" to 0.3f, "Medium" to 0.5f, "Dark" to 0.68f)
    const val STEP = 30
    fun shift(m: Int, d: Int) = ((m + d * STEP) % 1440 + 1440) % 1440
    fun load(p: Prefs) = NightLook(p.sp.getBoolean("night", false), p.sp.getInt("nightStart", 21 * 60), p.sp.getInt("nightEnd", 6 * 60), p.sp.getInt("nightDim", 1), p.sp.getBoolean("nightOffer", false))
    fun save(p: Prefs, n: NightLook) = p.sp.edit().putBoolean("night", n.on).putInt("nightStart", n.start).putInt("nightEnd", n.end).putInt("nightDim", n.dim).putBoolean("nightOffer", n.offerSleep).apply()
    fun label(m: Int, h24: Boolean) = if (h24) "%02d:%02d".format(m / 60, m % 60) else "${(m / 60 + 11) % 12 + 1}:${"%02d".format(m % 60)} ${if (m < 720) "AM" else "PM"}"
  }
}

/** One translucent rectangle on top: no layer, and nothing at all is drawn by day. */
@Composable
fun NightDim(look: NightLook) {
  if (!look.on) return
  val now = rememberNow()
  val active = remember(now, look) { look.active(LocalDateTime.now()) }
  val a = animateFloatAsState(if (active) look.alpha else 0f, tween(3000), label = "night")
  val visible by remember { derivedStateOf { a.value > 0.002f } }
  if (visible) Canvas(Modifier.fillMaxSize()) { drawRect(Color(0xFF060300), alpha = a.value) }
}

@Composable
fun SleepOffer(st: LauncherState, actions: Actions) {
  val close = { st.sleepOffer = false }
  // It opens by itself, so "Not tonight" is selected: an OK meant for Home must not set a timer.
  OverlayMenu("Set a sleep timer?", "Turns the TV off tonight", null, SleepTimer.STEPS.map { m ->
    MenuItem("$m minutes", Icons.Filled.PlayArrow) { close(); actions.startSleep(m) } } + MenuItem("Not tonight", Icons.Filled.ArrowBack) { close() }, start = SleepTimer.STEPS.size) { close() }
}
