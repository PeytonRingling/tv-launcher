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
  var gesture by remember { mutableStateOf("Press") }
  val first = remember { FocusRequester() }
  LaunchedEffect(st.remotePick) { delay(50); tryFocus(first) }
  DisposableEffect(Unit) { onDispose { st.remotePick = false; st.lastKey = null; st.testedBrands = emptySet() } }
  val last = st.lastKey; val bind = st.lastBindable
  fun appLabel(t: String) = when (t) {
    RemoteKeys.INPUTS -> "TV inputs"; RemoteKeys.ALL_APPS -> "All apps"; RemoteKeys.SETTINGS -> "Android TV settings"; RemoteKeys.SLEEP -> "Sleep timer"; RemoteKeys.KIDS -> "Kids mode"
    else -> st.apps.firstOrNull { it.pkg == t }?.label ?: "$t (not installed)"
  }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 48.dp)) {
      Column(Modifier.width(430.dp)) {
        T("Remote buttons", 40.sp, weight = FontWeight.Light)
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0x26FFFFFF)).padding(24.dp)) {
          T(last?.let { "LAST BUTTON  ·  ${it.taps}×" } ?: "LAST BUTTON", 11.sp, weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.55f), spacing = 1.5.sp)
          Spacer(Modifier.height(6.dp))
          T(last?.let { RemoteKeys.name(it.code) } ?: "Press any button", 30.sp, weight = FontWeight.Medium)
          Spacer(Modifier.height(6.dp))
          T(last?.let { "keycode ${it.code}  ·  scancode ${it.scan}" } ?: "Its keycode and scancode show up here.", 17.sp, color = Ink.copy(alpha = 0.8f))
          last?.deliveryMs?.let { T("Android event to launcher  ·  $it ms", 13.sp, color = Ink.copy(alpha = 0.7f)) }
          if (!last?.device.isNullOrBlank()) T("from ${last!!.device}", 13.sp, Modifier.padding(top = 4.dp), color = Ink.copy(alpha = 0.55f))
        }
        Spacer(Modifier.height(14.dp))
        T("STREAMING BUTTONS", 11.sp, weight = FontWeight.SemiBold, color = Ink.copy(alpha = 0.55f), spacing = 1.5.sp)
        Spacer(Modifier.height(4.dp))
        RemoteKeys.BRANDS.chunked(2).forEach { pair ->
          Row(Modifier.fillMaxWidth()) {
            pair.forEach { (name, pkg) ->
              val seen = pkg in st.testedBrands
              val missing = st.appsLoaded && st.apps.none { it.pkg == pkg }
              T((if (seen) "✓ " else "○ ") + name + if (missing) " · no app" else if (seen) " · received" else "", 14.sp,
                Modifier.weight(1f), color = Ink.copy(alpha = if (seen) 1f else 0.6f), maxLines = 1)
            }
          }
        }
        Spacer(Modifier.height(14.dp))
        T("Tap the same button 10 times. The count shows how many taps reached the launcher.", 14.sp, color = Ink.copy(alpha = 0.7f), maxLines = 2)
        Spacer(Modifier.height(10.dp))
        T("If a button shows nothing at all, the TV handles it before any app sees it. That can happen when Google TV " +
          "Home is disabled. See docs/REMOTE_KEYS.md.",
          14.sp, color = Ink.copy(alpha = 0.7f), maxLines = 4)
        Spacer(Modifier.height(10.dp))
        T("Press BACK to return to Settings.", 13.sp, color = Ink.copy(alpha = 0.55f))
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if (st.remotePick && bind != null) {
          val id = RemoteKeys.ButtonId.of(bind.code, bind.scan)!!
          SectionLabel("$gesture · ${buttonLabel(bind.code, bind.scan)}")
          SettingRow("Reset", null, { st.bindGesture(id, gesture, null); st.remotePick = false }, fr = first)
          SettingRow("TV inputs / HDMI", null, { st.bindGesture(id, gesture, RemoteKeys.INPUTS); st.remotePick = false })
          SettingRow("All apps", null, { st.bindGesture(id, gesture, RemoteKeys.ALL_APPS); st.remotePick = false })
          SettingRow("Sleep timer", null, { st.bindGesture(id, gesture, RemoteKeys.SLEEP); st.remotePick = false })
          SettingRow("Kids mode on / off", null, { st.bindGesture(id, gesture, RemoteKeys.KIDS); st.remotePick = false })
          SettingRow("Android TV settings", null, { st.bindGesture(id, gesture, RemoteKeys.SETTINGS); st.remotePick = false })
          st.visibleApps.sortedBy { it.label.lowercase() }.forEach { a -> SettingRow(a.label, null, { st.bindGesture(id, gesture, a.pkg); st.remotePick = false }) }
        } else {
          SectionLabel("This button")
          if (bind == null) SettingRow("Press a remote button to set it up", null, {}, fr = first)
          else {
            // Display the same fallback policy used when the button is pressed.
            val now = RemoteKeys.target(bind.code, bind.scan, st.appKeys, st.appKeysOn) { pkg -> st.apps.any { it.pkg == pkg } }
            SettingRow("Open with ${buttonLabel(bind.code, bind.scan)}", now?.let { appLabel(it) } ?: "Choose", { gesture = "Press"; st.remotePick = true }, fr = first)
            val id = RemoteKeys.ButtonId.of(bind.code, bind.scan)!!
            SettingRow("Double press", st.doubleKeys[id]?.let { appLabel(it) } ?: "Off", { gesture = "Double press"; st.remotePick = true })
            SettingRow("Hold", st.holdKeys[id]?.let { appLabel(it) } ?: "Off", { gesture = "Hold"; st.remotePick = true })
            T("Double press and hold make this button's single press a little slower.", 13.sp, maxLines = 2)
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
