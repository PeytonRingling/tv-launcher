package com.peyton.tvlauncher

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Store only a timestamp and exception type locally. Never persist messages, stacks or input. */
object LauncherHealth {
  private var installed = false
  @Synchronized fun install(ctx: Context) {
    if (installed) return
    val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
    val prefs = ctx.applicationContext.getSharedPreferences("health", Context.MODE_PRIVATE)
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
      try {
        record(prefs, error, SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis())
      } finally { previous.uncaughtException(thread, error) }
    }
    installed = true
  }

  private const val STREAK = "streak"
  const val QUICK_MS = 60_000L
  /** [up]: how long the process had been running. Only a crash soon after starting continues a streak. */
  internal fun record(p: SharedPreferences, error: Throwable, up: Long) = p.edit().putString("type", error.javaClass.simpleName.take(64)).putLong("at", System.currentTimeMillis())
    .putInt(STREAK, if (up < QUICK_MS) p.getInt(STREAK, 0) + 1 else 1).commit()
  private fun sp(ctx: Context) = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)
  /** It crashed, started again and soon crashed again: open [PlainHome] instead of crashing forever. */
  fun keepsCrashing(ctx: Context) = sp(ctx).getInt(STREAK, 0) >= 2
  /** Ran well for a while, a new version, or the user wants the normal Home back. */
  fun forgive(ctx: Context) { if (sp(ctx).contains(STREAK)) sp(ctx).edit().remove(STREAK).apply() }

  /** Everything on the Diagnostics screen as text, for the phone page. */
  fun report(ctx: Context, st: LauncherState): String = (listOf("TV Launcher" to st.versionLabel, "Android" to "${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}",
    "Activity creation to first draw" to (st.drawMs?.let { "$it ms" } ?: "-"), "Process start to first draw" to (st.processMs?.let { "$it ms" } ?: "already running"),
    "App list refresh" to (st.refreshMs?.let { "$it ms, ${st.apps.size} apps" } ?: "-"), "Home layout" to st.layout.title) + FrameStats.read() + read(ctx)).joinToString("\n") { "${it.first}: ${it.second}" }

  fun read(ctx: Context): List<Pair<String, String>> {
    val info = ActivityManager.MemoryInfo()
    ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
    val runtime = Runtime.getRuntime()
    val network = runCatching {
      val cm = ctx.getSystemService(ConnectivityManager::class.java)
      val caps = cm.getNetworkCapabilities(cm.activeNetwork)
      when {
        caps == null -> "Offline"
        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Internet unverified"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet connected"
        else -> "Connected"
      }
    }.getOrDefault("Unavailable")
    val prefs = ctx.getSharedPreferences("health", Context.MODE_PRIVATE)
    val at = prefs.getLong("at", 0L)
    fun mb(bytes: Long) = "${bytes / 1048576} MiB"
    return listOf(
      "Network" to network,
      "Free storage" to mb(ctx.filesDir.usableSpace),
      "Available RAM" to mb(info.availMem),
      "Java heap" to "${mb(runtime.totalMemory() - runtime.freeMemory())} / ${mb(runtime.maxMemory())}",
      "Last crash" to if (at == 0L) "None recorded" else "${prefs.getString("type", "")} · ${java.text.DateFormat.getDateInstance().format(java.util.Date(at))}"
    )
  }
}

@Composable
fun HealthScreen(st: LauncherState) {
  val ctx = LocalContext.current
  val first = remember { FocusRequester() }
  var rows by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
  LaunchedEffect(Unit) {
    delay(50)
    tryFocus(first)
    while (true) {
      rows = withContext(Dispatchers.IO) { FrameStats.read() + LauncherHealth.read(ctx) }
      delay(5000)
    }
  }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 70.dp, vertical = 36.dp)) {
      T("Diagnostics", 36.sp)
      SettingRow("TV Launcher", st.versionLabel, { st.screen = Screen.SETTINGS }, fr = first)
      SettingRow("Activity creation to first draw", st.drawMs?.let { "$it ms" } ?: "Measuring", {})
      SettingRow("Process start to first draw", st.processMs?.let { "$it ms" } ?: "Already running", {})
      SettingRow("App list refresh", st.refreshMs?.let { "$it ms · ${st.apps.size} apps" } ?: "Loading", {})
      rows.forEach { (label, value) -> SettingRow(label, value, {}) }
      SettingRow("Restart smoothness count", "Since the launcher started", { FrameStats.clear(); rows = rows.filterNot { it.first.startsWith("Smoothness") } })
      T("Late frames are ones that missed the screen's refresh. Move around Home and All apps first, then compare screens here. Copy this page from your phone with Settings › System › Back up, restore & edit from phone.",
        12.5.sp, Modifier.padding(start = 20.dp, top = 8.dp, bottom = 8.dp), color = Ink.copy(alpha = 0.6f), maxLines = 3)
      SettingRow("Clear crash record", "Stored on this TV", {
        ctx.getSharedPreferences("health", Context.MODE_PRIVATE).edit().clear().apply()
        rows = rows.map { if (it.first == "Last crash") it.first to "None recorded" else it }
      })
    }
  }
}

/**
 * Shown instead of Home after repeated crashes. Shares as little as possible with it: no cards, artwork, wallpaper or
 * background work, only a list. Kids mode still applies, and nothing the user set is changed.
 */
@Composable
fun PlainHome(st: LauncherState, actions: Actions) {
  val first = remember { FocusRequester() }
  LaunchedEffect(st.homeTick, st.kidsPrompt, st.kidsMore) { if (!st.kidsPrompt && !st.kidsMore) { delay(50); tryFocus(first) } }
  Box(Modifier.fillMaxSize()) {
    Backdrop(null)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 44.dp)) {
      Column(Modifier.width(300.dp)) {
        T("Plain Home", 42.sp, weight = FontWeight.ExtraLight)
        T("TV Launcher closed unexpectedly more than once, so it opened without cards, wallpaper and background updates.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 6)
        T("Your settings are unchanged. If your normal Home closes again, install an update.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 5)
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SettingRow("Open my normal Home", "Try again", { actions.normalHome() }, fr = first)
        SettingRow("Update launcher", st.versionLabel, { st.screen = Screen.UPDATE })
        SettingRow("Diagnostics", "Last crash", { st.screen = Screen.HEALTH })
        SettingRow("TV Launcher settings", "", { st.screen = Screen.SETTINGS })
        SettingRow("Android settings", "", { actions.systemSettings() })
        T("APPS", 12.sp, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp), weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.5f), spacing = 2.sp)
        st.visibleApps.forEach { a -> key(a.pkg) { SettingRow(a.label, "", { actions.launch(a) }) } }
        Spacer(Modifier.height(40.dp))
      }
    }
  }
}
