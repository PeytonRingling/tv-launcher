package com.peyton.tvlauncher

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.FrameMetrics
import android.view.Window

/**
 * How smooth each screen really is on this TV, for Diagnostics. Android reports every frame's duration on a background
 * thread; only counters are kept, in memory. A frame is late when it finished after its deadline (Android 12+) or took longer
 * than two screen refreshes (older versions, which don't report the deadline).
 */
object FrameStats {
  class Row(val name: String) { var frames = 0; var late = 0; var worstMs = 0L }
  private val rows = LinkedHashMap<String, Row>()
  @Volatile private var current = "Home"
  private val handler by lazy { Handler(HandlerThread("frame-stats", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper) }

  fun screen(name: String) { current = name }

  fun attach(window: Window, refreshRate: Float): Window.OnFrameMetricsAvailableListener? {
    val limit = (2e9 / refreshRate.coerceIn(24f, 240f)).toLong()
    val l = Window.OnFrameMetricsAvailableListener { _, m, _ ->
      if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
      val deadline = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE) else 0L
      add(current, m.getMetric(FrameMetrics.TOTAL_DURATION), if (deadline > 0) deadline else limit)
    }
    return runCatching { window.addOnFrameMetricsAvailableListener(l, handler) }.fold({ l }, { null })
  }

  @Synchronized internal fun add(screen: String, ns: Long, limit: Long) {
    val r = rows.getOrPut(screen) { Row(screen) }
    r.frames++
    if (ns > limit) { r.late++; r.worstMs = maxOf(r.worstMs, ns / 1_000_000) }
  }
  @Synchronized fun clear() = rows.clear()

  /** Roughest screens first. */
  @Synchronized fun read(): List<Pair<String, String>> = rows.values.filter { it.frames >= 30 }.sortedByDescending { it.late.toFloat() / it.frames }.take(8)
    .map { "Smoothness · ${it.name}" to if (it.late == 0) "No late frames of ${it.frames}" else "%.1f%% late of %d · worst %d ms".format(java.util.Locale.US, 100f * it.late / it.frames, it.frames, it.worstMs) }
}
