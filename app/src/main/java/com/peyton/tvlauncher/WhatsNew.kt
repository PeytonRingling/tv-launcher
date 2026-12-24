package com.peyton.tvlauncher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** One feature worth finding: [build] added it, and OK opens [row] in [tab]. Built in, so nothing is fetched. */
data class News(val build: Long, val title: String, val text: String, val tab: SettingsTab, val row: String) {
  companion object {
    /** Newest first. Only what someone would go and use; the README has the full history. */
    val all = listOf(
      News(34, "New apps stand out", "An app you just installed comes first in All apps, tagged NEW, until you open it.", SettingsTab.HOME, "Recent row in All apps"),
      News(33, "Change the ambient photo", "Left and Right move between photos on the ambient screen.", SettingsTab.AMBIENT, "Start ambient now"),
      News(28, "Privacy", "See everything the launcher contacts and turn any of it off.", SettingsTab.SYSTEM, "Privacy"),
      News(27, "Calendar card", "Your next events on Home, from a private calendar link.", SettingsTab.HOME, "Calendar"),
      News(27, "Recent apps in All apps", "A row of recent apps on top. You can also sort by most used.", SettingsTab.HOME, "Recent row in All apps"),
      News(27, "Kids mode", "Choose the apps, a PIN, a daily time limit and a bedtime.", SettingsTab.APPS, "Kids mode"),
      News(26, "Night mode", "Dims Home and the ambient screen on a schedule.", SettingsTab.NIGHT, "Dim at night"),
      News(26, "Severe weather alerts", "US National Weather Service alerts for your ZIP code.", SettingsTab.DISPLAY, "Severe weather alerts"),
      News(25, "Set up from your phone", "Edit Home from your phone, or back up and restore everything.", SettingsTab.SYSTEM, "Back up, restore & edit from phone"),
      News(25, "Sleep timer", "Turns the TV off in 30, 60 or 90 minutes.", SettingsTab.SYSTEM, "Sleep timer"),
      News(25, "Double press and hold", "Give a remote button more than one app, inside other apps too.", SettingsTab.REMOTE, "Remote key test"),
    )
    fun since(build: Long) = all.filter { it.build > build }
  }
}

@Composable
fun WhatsNewScreen(st: LauncherState) {
  val first = remember { FocusRequester() }
  val from = remember { st.newsFrom }   // the marks stay while the screen is open
  LaunchedEffect(Unit) { delay(50); tryFocus(first); st.newsSeen() }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 44.dp)) {
      Column(Modifier.width(270.dp)) {
        T("What's new", 40.sp, weight = FontWeight.ExtraLight)
        T("TV Launcher ${st.versionLabel}", 14.sp, Modifier.padding(top = 10.dp), color = Ink.copy(alpha = 0.75f))
        T("Press OK on a feature to go to its setting.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 3)
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        News.all.forEachIndexed { i, n ->
          SettingRow(n.title, if (from != null && n.build > from) "●  New" else null, { st.settings.go(n.tab, n.row); st.screen = Screen.SETTINGS }, fr = if (i == 0) first else null)
          T(n.text, 12.5.sp, Modifier.padding(start = 20.dp, bottom = 8.dp), color = Ink.copy(alpha = 0.6f))
        }
      }
    }
  }
}
