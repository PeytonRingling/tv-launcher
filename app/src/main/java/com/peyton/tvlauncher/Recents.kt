package com.peyton.tvlauncher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * Recently used apps from the system, available only after usage access is granted once over adb:
 *   adb shell appops set com.peyton.tvlauncher GET_USAGE_STATS allow
 * Returns null when access isn't granted (the card then uses apps opened from the launcher).
 */
object Recents {
  fun granted(ctx: Context): Boolean = try {
    val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
      else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    mode == AppOpsManager.MODE_ALLOWED
  } catch (_: Throwable) { false }

  private const val WINDOW = 3L * 86_400_000L
  /** Re-read a little before the last query, in case events were recorded late. */
  private const val OVERLAP = 5L * 60_000L
  private val last = HashMap<String, Long>()
  private var readTo = 0L

  /** Called on every return home: the first call walks three days of events, later ones only what happened since. */
  @Synchronized fun query(ctx: Context): List<String>? {
    if (!granted(ctx)) { last.clear(); readTo = 0L; return null }
    return try {
      val um = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
      val end = System.currentTimeMillis()
      if (end < readTo) { last.clear(); readTo = 0L }   // clock went backwards
      val ev = um.queryEvents(maxOf(end - WINDOW, readTo - OVERLAP), end) ?: return emptyList()
      val e = UsageEvents.Event()
      val skip = setOf(ctx.packageName, "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.android.systemui")
      while (ev.hasNextEvent()) { ev.getNextEvent(e)
        @Suppress("DEPRECATION") if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && e.packageName !in skip) last[e.packageName] = e.timeStamp }
      readTo = end; last.values.removeAll { it < end - WINDOW }
      last.entries.sortedByDescending { it.value }.map { it.key }.take(8)
    } catch (_: Throwable) { emptyList() }
  }
}
