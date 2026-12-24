package com.peyton.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * "Turn the TV off in 30 / 60 / 90 minutes". Runs in the optional button service, the only part of the launcher that stays
 * alive while another app plays and that Android lets switch the screen off. Main thread only.
 */
object SleepTimer {
  val STEPS = listOf(30, 60, 90)
  private const val WARN_MS = 60_000L
  private val handler = Handler(Looper.getMainLooper())
  private var service: AccessibilityService? = null
  private var step = 0
  private var warned = false

  /** [SystemClock.elapsedRealtime] when the TV turns off; 0 = off. */
  var deadline by mutableLongStateOf(0L)
    private set
  val available: Boolean get() = service != null
  fun minutesLeft(): Int = if (deadline == 0L) 0 else ((deadline - SystemClock.elapsedRealtime() + 59_999) / 60_000).toInt().coerceAtLeast(1)

  /** Off → 30 → 60 → 90 → off. Returns what to tell the user. */
  fun cycle(): String {
    val next = if (deadline == 0L) STEPS.first() else STEPS.firstOrNull { it > step } ?: 0
    if (next == 0) { cancel(); return "Sleep timer off" }
    return start(next)
  }

  fun start(minutes: Int): String {
    if (service == null) return "Turn on Settings › Remote › Streaming buttons in other apps to use the sleep timer."
    cancel()
    step = minutes
    val ms = minutes * 60_000L
    deadline = SystemClock.elapsedRealtime() + ms
    handler.postDelayed(warn, ms - WARN_MS)
    handler.postDelayed(fire, ms)
    return "The TV turns off in $minutes minutes"
  }

  fun cancel() { handler.removeCallbacks(warn); handler.removeCallbacks(fire); deadline = 0L; step = 0; warned = false }

  /** Any button in the last minute means someone is still watching. The button itself still does its job. */
  internal fun onButton() { if (warned) { cancel(); toast("Sleep timer canceled") } }

  private val warn = Runnable { warned = true; toast("The TV turns off in 1 minute. Press any button to keep watching.") }
  private val fire = Runnable {
    cancel()
    val off = Build.VERSION.SDK_INT >= 28 && service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true
    if (!off) toast("This TV didn't let the sleep timer turn it off.")
  }

  /** Turned off by hand: forget the timer, or it would switch the TV off again after the next power-on. */
  private val screenOff = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = cancel() }

  internal fun attach(s: AccessibilityService) {
    if (service != null) return
    service = s
    s.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
  }
  internal fun detach(s: AccessibilityService) {
    if (service !== s) return
    cancel(); service = null
    runCatching { s.unregisterReceiver(screenOff) }
  }
  private fun toast(t: String) { service?.let { Toast.makeText(it, t, Toast.LENGTH_LONG).show() } }
}
