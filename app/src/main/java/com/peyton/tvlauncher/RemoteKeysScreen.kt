package com.peyton.tvlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** "Remote key test": shows what the last button sent and lets a button open an app (Settings › Remote). */
@Composable
fun RemoteKeysScreen(st: LauncherState) {
  val first = remember { FocusRequester() }
  LaunchedEffect(st.remotePick) { delay(50); tryFocus(first) }
  DisposableEffect(Unit) { onDispose { st.remotePick = false } }
  val last = st.lastKey; val bind = st.lastBindable
  fun appLabel(t: String) = when (t) {
    RemoteKeys.ALL_APPS -> "All apps"; RemoteKeys.SETTINGS -> "Android TV settings"
    else -> st.apps.firstOrNull { it.pkg == t }?.label ?: "$t (not installed)"
  }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 48.dp)) {
      Column(Modifier.width(430.dp)) {
        T("Remote buttons", 40.sp, weight = FontWeight.Light)
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0x26FFFFFF)).padding(24.dp)) {
          T("LAST BUTTON", 11.sp, weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.55f), spacing = 1.5.sp)
          Spacer(Modifier.height(6.dp))
          T(last?.let { RemoteKeys.name(it.code) } ?: "Press any button", 30.sp, weight = FontWeight.Medium)
          Spacer(Modifier.height(6.dp))
          T(last?.let { "keycode ${it.code}  ·  scancode ${it.scan}" } ?: "Its keycode and scancode show up here.", 17.sp, color = Ink.copy(alpha = 0.8f))
          if (!last?.device.isNullOrBlank()) T("from ${last!!.device}", 13.sp, Modifier.padding(top = 4.dp), color = Ink.copy(alpha = 0.55f))
        }
        Spacer(Modifier.height(18.dp))
        T("Buttons pressed here never open anything, so you can test them safely.", 14.sp, color = Ink.copy(alpha = 0.7f), maxLines = 2)
        Spacer(Modifier.height(10.dp))
        T("If a button like Netflix shows nothing at all, the TV handles it before any app sees it. On Google TV that " +
          "usually means it is waiting for the Google TV home, which may be turned off. TV Launcher can't catch those buttons.",
          14.sp, color = Ink.copy(alpha = 0.7f), maxLines = 5)
        Spacer(Modifier.height(10.dp))
        T("Press BACK to return to Settings.", 13.sp, color = Ink.copy(alpha = 0.55f))
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if (st.remotePick && bind != null) {
          val id = RemoteKeys.ButtonId.of(bind.code, bind.scan)!!
          SectionLabel("Open with ${buttonLabel(bind.code, bind.scan)}")
          SettingRow("All apps", null, { st.bindKey(id, RemoteKeys.ALL_APPS); st.remotePick = false }, fr = first)
          SettingRow("Android TV settings", null, { st.bindKey(id, RemoteKeys.SETTINGS); st.remotePick = false })
          st.visibleApps.sortedBy { it.label.lowercase() }.forEach { a -> SettingRow(a.label, null, { st.bindKey(id, a.pkg); st.remotePick = false }) }
        } else {
          SectionLabel("This button")
          if (bind == null) SettingRow("Press a remote button to set it up", null, {}, fr = first)
          else {
            val id = RemoteKeys.ButtonId.of(bind.code, bind.scan)!!
            val now = st.appKeys[id] ?: RemoteKeys.DEFAULTS[id]?.firstOrNull()
            SettingRow("Open with ${buttonLabel(bind.code, bind.scan)}", now?.let { appLabel(it) } ?: "Choose", { st.remotePick = true }, fr = first)
          }
          val flip = { st.changeAppKeysOn(!st.appKeysOn) }
          SettingRow("Built-in app buttons", if (st.appKeysOn) "On" else "Off", flip, flip, flip)
          SectionLabel("Your buttons")
          if (st.appKeys.isEmpty()) T("None yet.", 14.sp, Modifier.padding(start = 20.dp, bottom = 6.dp), color = Ink.copy(alpha = 0.6f))
          st.appKeys.entries.sortedBy { it.key.id }.forEach { (id, t) ->
            SettingRow("${idLabel(id)} → ${appLabel(t)}", "Remove", { st.bindKey(id, null) })
          }
          SectionLabel("Built in")
          T("Netflix: keycodes 265, 191, 4062 · YouTube: 190, 4065 · Prime Video: 295, 4099 · Disney+: 607 · Apps: 284. " +
            "They only work for buttons that reach TV Launcher (they show up on the left).", 13.sp,
            Modifier.padding(start = 20.dp, end = 12.dp), color = Ink.copy(alpha = 0.6f), maxLines = 4)
          Spacer(Modifier.height(40.dp))
        }
      }
    }
  }
}

@Composable
private fun SectionLabel(title: String) {
  T(title.uppercase(), 12.sp, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp), weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.5f), spacing = 2.sp)
}

fun buttonLabel(code: Int, scan: Int) = if (code != 0) "${RemoteKeys.name(code)} ($code)" else "scancode $scan"
private fun idLabel(id: RemoteKeys.ButtonId): String {
  val n = id.id.substring(1).toInt()
  return if (id.id[0] == 'k') buttonLabel(n, 0) else "scancode $n"
}
