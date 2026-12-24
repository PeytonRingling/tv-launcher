package com.peyton.tvlauncher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** [ends]: epoch ms, 0 = open-ended. */
data class WxAlert(val event: String, val extreme: Boolean, val ends: Long)

/** Severe and extreme alerts from the US National Weather Service (public API, no key). */
object WxAlerts {
  const val EVERY_MS = 5 * 60_000L
  const val RETRY_MS = 60_000L
  internal var base = "https://api.weather.gov"   // replaced in tests
  fun url(p: WeatherPlace) = "$base/alerts/active?point=" + WeatherApi.coarse(p.lat) + "," + WeatherApi.coarse(p.lon)

  /** Null = couldn't be checked (keep what is shown until it ends). */
  fun fetch(p: WeatherPlace): List<WxAlert>? = try {
    val c = URL(url(p)).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 8000
    c.setRequestProperty("User-Agent", "TvLauncher/1.0"); c.setRequestProperty("Accept", "application/geo+json")
    try { if (c.responseCode == 200) parse(c.inputStream.bufferedReader().readText()) else null } finally { c.disconnect() }
  } catch (_: Exception) { null }

  fun parse(json: String): List<WxAlert>? = try {
    val f = JSONObject(json).getJSONArray("features")
    fun time(o: JSONObject, k: String) = if (o.isNull(k)) 0L else runCatching { OffsetDateTime.parse(o.getString(k)).toInstant().toEpochMilli() }.getOrDefault(0L)
    (0 until f.length()).mapNotNull { i ->
      val o = f.getJSONObject(i).optJSONObject("properties") ?: return@mapNotNull null
      val sev = o.optString("severity"); val event = o.optString("event").trim().take(48)
      if (event.isEmpty() || o.optString("status") != "Actual" || o.optString("messageType") == "Cancel" || sev !in setOf("Severe", "Extreme")) null
      else WxAlert(event, sev == "Extreme", time(o, "ends").takeIf { it > 0 } ?: time(o, "expires"))
    }.sortedWith(compareBy({ !it.extreme }, { !it.event.endsWith("Warning") }, { it.ends })).distinctBy { it.event }
  } catch (_: org.json.JSONException) { null }

  fun current(l: List<WxAlert>, now: Long) = l.filter { it.ends == 0L || it.ends > now }

  fun label(l: List<WxAlert>, now: Long, h24: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    val a = l.first()
    val until = if (a.ends == 0L) "" else {
      val t = Instant.ofEpochMilli(a.ends).atZone(zone); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
      " until " + (if (t.toLocalDate() == today) "" else t.format(DateTimeFormatter.ofPattern("EEE ", Locale.US))) + t.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.US))
    }
    return a.event + until + if (l.size > 1) "  ·  ${l.size - 1} more" else ""
  }
}

/** Slim pill at the top of Home and the ambient screen, in every layout. Not focusable. */
@Composable
fun AlertBanner(alerts: List<WxAlert>, h24: Boolean, visible: Boolean, modifier: Modifier = Modifier) {
  // Nothing to keep up to date until the first alert; after that it stays, so the last one can fade out.
  var used by remember { mutableStateOf(false) }
  if (alerts.isNotEmpty()) used = true
  if (!used) return
  val now = rememberNow()
  val live = WxAlerts.current(alerts, now)
  // Keeps its last text while fading out.
  val shown = remember { arrayOfNulls<Pair<String, Boolean>>(1) }
  if (live.isNotEmpty()) shown[0] = WxAlerts.label(live, now, h24) to live.first().extreme
  val shows = remember { MutableTransitionState(false) }   // starts hidden: a new alert fades in
  shows.targetState = visible && live.isNotEmpty()
  AnimatedVisibility(shows, modifier, enter = fadeIn(tween(600)), exit = fadeOut(tween(250))) {
    val (text, extreme) = shown[0] ?: return@AnimatedVisibility
    Row(Modifier.padding(top = 10.dp).widthIn(max = 560.dp).clip(RoundedCornerShape(50)).background(if (extreme) Color(0xFFB3261E) else Color(0xFF9A5B00)).padding(horizontal = 16.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically) {
      T("!", 13.sp, Modifier.padding(end = 9.dp), weight = FontWeight.Bold, color = Color.White)
      T(text, 13.sp, weight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
    }
  }
}
