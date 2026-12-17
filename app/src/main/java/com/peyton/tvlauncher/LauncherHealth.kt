package com.peyton.tvlauncher

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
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
        prefs.edit().putString("type", error.javaClass.simpleName.take(64))
          .putLong("at", System.currentTimeMillis()).commit()
      } finally { previous.uncaughtException(thread, error) }
    }
    installed = true
  }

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
      rows = withContext(Dispatchers.IO) { LauncherHealth.read(ctx) }
      delay(5000)
    }
  }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 70.dp, vertical = 36.dp)) {
      T("Diagnostics", 36.sp)
      SettingRow("TV Launcher", st.versionLabel, { st.screen = Screen.SETTINGS }, fr = first)
      SettingRow("Activity creation to first draw", st.drawMs?.let { "$it ms" } ?: "Measuring", {})
      SettingRow("App list refresh", st.refreshMs?.let { "$it ms · ${st.apps.size} apps" } ?: "Loading", {})
      rows.forEach { (label, value) -> SettingRow(label, value, {}) }
      SettingRow("Clear crash record", "Stored on this TV", {
        ctx.getSharedPreferences("health", Context.MODE_PRIVATE).edit().clear().apply()
        rows = rows.map { if (it.first == "Last crash") it.first to "None recorded" else it }
      })
    }
  }
}
