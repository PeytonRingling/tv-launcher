package com.peyton.tvlauncher

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * The only way out of the TV. Every request the launcher makes goes through [open], which checks the switches in
 * Settings › System › Privacy, insists on HTTPS and refuses any server that isn't on the service's list.
 */
object Net {
  /** [hosts] empty = the host in the user's own link. */
  enum class Service(val title: String, val sends: String, val hosts: Set<String>) {
    WEATHER("Weather", "Your ZIP code once, then your location to about 1 km", setOf("api.open-meteo.com", "api.zippopotam.us")),
    ALERTS("Severe weather alerts", "Your location to about 1 km", setOf("api.weather.gov")),
    VERSE("Verse of the day", "Your API key, and an anonymous report each time a verse is shown", setOf("rest.api.bible", "fums.api.bible")),
    CALENDAR("Calendar", "Your private link, to your calendar's own server. Events are only read", emptySet()),
    UPDATES("Daily update check", "Nothing about you. Update launcher still checks when you open it", setOf("api.github.com", "github.com")),
  }

  class Off(message: String) : IOException(message)
  /** Not in phone backups: restoring one must never switch something back on. */
  const val ON = "netOn"; const val OFF_LIST = "netOff"

  /** Set by [Prefs], which everything that can start a request creates first. */
  @Volatile internal var sp: SharedPreferences? = null
  private val last = ConcurrentHashMap<Service, Long>()
  /** When a service was last contacted since the launcher started, or null. Kept in memory only. */
  fun lastUsed(s: Service): Long? = last[s]
  internal fun forget() = last.clear()

  private val LOOPBACK = setOf("127.0.0.1", "localhost")   // never leaves the TV; the tests' fake servers

  private const val MAX_HOPS = 5
  /** GitHub keeps release files on its own download servers, which change names. */
  private const val GITHUB_FILES = ".githubusercontent.com"

  /**
   * Sends a GET and returns the answered connection. Throws [Off] when the user switched this off, or [IOException] when it
   * can't be reached or the server isn't allowed. Redirects get the same checks, and none are followed with an API key.
   */
  fun open(s: Service, url: String, connectMs: Int = 8000, readMs: Int = 8000, headers: Map<String, String> = mapOf("User-Agent" to "TvLauncher/1.0")): HttpURLConnection {
    var u = check(s, url); var hops = 0
    last[s] = System.currentTimeMillis()
    while (true) {
      val c = u.openConnection() as HttpURLConnection
      c.connectTimeout = connectMs; c.readTimeout = readMs; c.instanceFollowRedirects = false
      headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
      val next = try { c.responseCode.takeIf { it in REDIRECTS && "api-key" !in headers }?.let { c.getHeaderField("Location") } } catch (e: Exception) { c.disconnect(); throw if (e is IOException) e else IOException(e) }
      if (next == null) return c
      c.disconnect()
      if (++hops > MAX_HOPS) throw IOException("too many redirects")
      u = check(s, URL(u, next).toString(), u)
    }
  }
  private val REDIRECTS = setOf(301, 302, 303, 307, 308)

  /** [from]: the page that redirected here. Only a test server on this device may point back at the device. */
  internal fun check(s: Service, url: String, from: URL? = null): URL {
    val p = sp
    if (p != null && !p.getBoolean(ON, true)) throw Off("Internet use is off in Settings › System › Privacy.")
    if (p != null && s.name in p.getStringSet(OFF_LIST, emptySet())!!) throw Off("${s.title} is off in Settings › System › Privacy.")
    val u = URL(url); val host = u.host.lowercase()
    if (host !in LOOPBACK || (from != null && from.host.lowercase() !in LOOPBACK)) {
      if (u.protocol != "https") throw IOException("not https")
      if (s.hosts.isNotEmpty() && host !in s.hosts && !(from != null && s == Service.UPDATES && host.endsWith(GITHUB_FILES))) throw IOException("server not allowed")
    }
    return u
  }
}

@Composable
fun PrivacyScreen(st: LauncherState, actions: Actions) {
  val first = remember { FocusRequester() }
  LaunchedEffect(Unit) { delay(50); tryFocus(first) }
  val now = rememberNow() / 60_000
  fun ago(s: Net.Service): String = Net.lastUsed(s)?.let { t ->
    val m = (now - t / 60_000).coerceAtLeast(0); if (m == 0L) "just now" else if (m < 60) "$m min ago" else "${m / 60} h ago"
  } ?: "not used yet"
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 44.dp)) {
      Column(Modifier.width(300.dp)) {
        T("Privacy", 42.sp, weight = FontWeight.ExtraLight)
        T("These are the only services TV Launcher contacts, and when it last did since it started.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 5)
        T("There are no accounts, ads, analytics or crash reports. Each service still sees your home's internet address.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 5)
        T("Your apps, kids mode, notes, photos and calendar events stay on this TV.", 14.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.75f), maxLines = 4)
        T("Other apps and Google TV have their own settings.", 13.sp, Modifier.padding(top = 12.dp), color = Ink.copy(alpha = 0.55f), maxLines = 3)
      }
      Spacer(Modifier.width(36.dp))
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        val all = { st.changeNet(!st.netOn); actions.netChanged() }
        SettingRow("Internet use", if (st.netOn) "On" else "Off for everything", all, all, all, first)
        Net.Service.values().forEach { s ->
          val flip = {
            when (s) {
              Net.Service.ALERTS -> st.changeAlertsOn(!st.alertsOn)
              Net.Service.UPDATES -> st.changeAutoCheck(!st.autoCheck)
              else -> { st.toggleService(s); actions.netChanged() }
            }
          }
          val setUp = when (s) { Net.Service.WEATHER, Net.Service.ALERTS -> st.place != null; Net.Service.VERSE -> st.verseKey; Net.Service.CALENDAR -> st.calendar != null; Net.Service.UPDATES -> true }
          SettingRow(s.title, if (!st.wants(s)) "Off" else if (!st.netOn) "Paused" else if (!setUp) "On · not set up" else "On · ${ago(s)}", flip, flip, flip)
          T(s.sends, 12.5.sp, Modifier.padding(start = 20.dp, bottom = 8.dp), color = Ink.copy(alpha = 0.6f), maxLines = 1)
        }
        Spacer(Modifier.height(40.dp))
      }
    }
  }
}
