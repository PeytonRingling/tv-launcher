package com.peyton.tvlauncher

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Epoch ms. All-day events run from local midnight to local midnight. */
data class CalEvent(val title: String, val start: Long, val end: Long, val allDay: Boolean)

/**
 * Reads the part of iCalendar (RFC 5545) that Google, iCloud and Outlook links use, as a stream: only events that touch
 * the window are kept, so a calendar with years of history costs little memory. Rules it can't read show the first date only.
 */
object Ics {
  private const val MAX_LINE = 4000
  private const val MAX_EVENTS = 300
  private val WANTED = setOf("BEGIN", "END", "UID", "SUMMARY", "DTSTART", "DTEND", "DURATION", "RRULE", "EXDATE", "RECURRENCE-ID", "STATUS")

  private class Prop(val name: String, val params: String, val value: String)
  /** A date, or a date and time in a zone. */
  private class When(val date: LocalDate, val time: LocalTime?, val zone: ZoneId) {
    fun ms() = (if (time == null) date.atStartOfDay(zone) else LocalDateTime.of(date, time).atZone(zone)).toInstant().toEpochMilli()
    fun on(d: LocalDate) = When(d, time, zone)
  }
  private class Found(val uid: String, val occurrence: Long, val override: Boolean, val event: CalEvent)

  /** Events that overlap [from, to), in order. Throws [IOException] when it isn't a complete calendar. */
  fun read(input: InputStream, from: LocalDate, to: LocalDate, home: ZoneId): List<CalEvent> {
    val found = ArrayList<Found>(); val moved = HashSet<Pair<String, Long>>()
    var ev: ArrayList<Prop>? = null; var nested = 0; var begun = false; var ended = false
    lines(input.bufferedReader()) { p ->
      when {
        p.name == "BEGIN" && p.value.equals("VCALENDAR", true) -> begun = true
        !begun -> throw IOException("not a calendar")
        p.name == "END" && p.value.equals("VCALENDAR", true) -> ended = true
        p.name == "BEGIN" && p.value.equals("VEVENT", true) -> { ev = ArrayList(); nested = 0 }
        p.name == "BEGIN" -> nested++
        p.name == "END" && p.value.equals("VEVENT", true) -> { ev?.let { e -> runCatching { event(e, from, to, home, found, moved) } }; ev = null }
        p.name == "END" -> nested--
        nested == 0 -> ev?.add(p)
      }
    }
    if (!begun || !ended) throw IOException("not a complete calendar")
    return found.filter { it.override || (it.uid to it.occurrence) !in moved }.map { it.event }.distinct()
      .sortedWith(compareBy({ it.start }, { !it.allDay }, { it.title })).take(MAX_EVENTS)
  }

  /** Unfolds continued lines. Long text (descriptions, attachments) is skipped without being collected. */
  private fun lines(r: BufferedReader, each: (Prop) -> Unit) {
    var cur: StringBuilder? = null
    fun flush() { cur?.let { prop(it.toString())?.let(each) }; cur = null }
    while (true) {
      val l = r.readLine() ?: break
      if (l.startsWith(" ") || l.startsWith("\t")) { cur?.let { if (it.length < MAX_LINE) it.append(l, 1, l.length) }; continue }
      flush()
      val name = l.takeWhile { it != ':' && it != ';' }.trim().trimStart('\uFEFF').uppercase()
      if (name in WANTED) cur = StringBuilder(l.trimStart('\uFEFF'))
    }
    flush()
  }

  private fun prop(l: String): Prop? {
    var quoted = false
    val colon = l.indices.firstOrNull { i -> if (l[i] == '"') quoted = !quoted; l[i] == ':' && !quoted } ?: return null
    val head = l.substring(0, colon); val semi = head.indexOf(';')
    return Prop((if (semi < 0) head else head.substring(0, semi)).trim().uppercase(), if (semi < 0) "" else head.substring(semi + 1), l.substring(colon + 1).trim())
  }

  private fun zone(name: String, home: ZoneId): ZoneId {
    val n = name.trim('"')
    WINDOWS[n]?.let { return ZoneId.of(it) }
    // Some apps write "/vendor/version/America/New_York".
    val parts = n.split('/')
    for (i in parts.indices) runCatching { return ZoneId.of(parts.drop(i).joinToString("/")) }
    return home
  }

  private fun at(params: String, raw: String, home: ZoneId): When {
    val v = raw.trim(); val d = LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE)
    if (v.length < 15) return When(d, null, home)
    val t = LocalTime.of(v.substring(9, 11).toInt(), v.substring(11, 13).toInt(), v.substring(13, 15).toInt().coerceAtMost(59))
    if (v.endsWith("Z")) return When(d, t, ZoneOffset.UTC)
    val tz = params.split(';').firstOrNull { it.startsWith("TZID=", true) }?.substring(5)
    return When(d, t, if (tz == null) home else zone(tz, home))
  }

  private fun event(ps: List<Prop>, from: LocalDate, to: LocalDate, home: ZoneId, out: MutableList<Found>, moved: MutableSet<Pair<String, Long>>) {
    fun one(n: String) = ps.firstOrNull { it.name == n }
    val start = one("DTSTART")?.let { at(it.params, it.value, home) } ?: return
    val uid = one("UID")?.value.orEmpty()
    val changed = one("RECURRENCE-ID")?.let { at(it.params, it.value, home).ms() }
    if (changed != null) moved += uid to changed
    if (one("STATUS")?.value.equals("CANCELLED", true)) return
    val allDay = start.time == null
    val days = if (!allDay) 0L else (one("DTEND")?.let { ChronoUnit.DAYS.between(start.date, at(it.params, it.value, home).date) } ?: one("DURATION")?.let { duration(it.value) / 86_400_000L } ?: 1L).coerceAtLeast(1L)
    val length = if (allDay) 0L else (one("DTEND")?.let { at(it.params, it.value, home).ms() - start.ms() } ?: one("DURATION")?.let { duration(it.value) } ?: 0L).coerceAtLeast(0L)
    val title = unescape(one("SUMMARY")?.value.orEmpty()).replace(Regex("\\s+"), " ").trim().take(120).ifEmpty { "Busy" }
    val lo = from.atStartOfDay(home).toInstant().toEpochMilli(); val hi = to.atStartOfDay(home).toInstant().toEpochMilli()
    fun add(w: When) {
      val s = w.ms(); val e = if (allDay) w.on(w.date.plusDays(days)).ms() else s + length
      if (s < hi && (e > lo || s >= lo)) out += Found(uid, s, changed != null, CalEvent(title, s, e, allDay))
    }
    val rule = if (changed == null) one("RRULE")?.value else null
    if (rule == null) { add(start); return }
    val skip = ps.filter { it.name == "EXDATE" }.flatMap { p -> p.value.split(',').mapNotNull { v -> runCatching { at(p.params, v, home).ms() }.getOrNull() } }.toSet()
    val before = if (allDay) days else length / 86_400_000L + 2
    dates(start, rule, from.minusDays(before), to.plusDays(1)).forEach { d -> val w = start.on(d); if (w.ms() !in skip) add(w) }
  }

  private class ByDay(val nth: Int, val day: DayOfWeek)

  /** Dates of [rule] in [lo, hi]. */
  private fun dates(start: When, rule: String, lo: LocalDate, hi: LocalDate): List<LocalDate> {
    val r = rule.split(';').mapNotNull { e -> e.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().uppercase() to it[1].trim().uppercase() } }.toMap()
    val s = start.date
    fun ints(k: String) = r[k]?.split(',')?.map { it.toInt() }
    val every = (r["INTERVAL"]?.toLong() ?: 1L).coerceIn(1L, 10_000L)
    val count = r["COUNT"]?.toInt()
    val until = r["UNTIL"]?.let { at("", it, start.zone) }
    val months = ints("BYMONTH"); val monthDays = ints("BYMONTHDAY"); val pos = ints("BYSETPOS")
    val byDay = r["BYDAY"]?.split(',')?.map { d -> ByDay(d.dropLast(2).ifEmpty { "0" }.toInt(), DOW.getValue(d.takeLast(2))) }
    val freq = r["FREQ"]
    if (freq !in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY") || r.keys.any { it in setOf("BYWEEKNO", "BYYEARDAY", "BYHOUR", "BYMINUTE", "BYSECOND") }) return listOf(s)
    val week = TemporalAdjusters.previousOrSame(DOW[r["WKST"]] ?: DayOfWeek.MONDAY)

    /** Every day in the range that matches BYDAY, with "2MO" / "-1FR" counted inside the range. */
    fun weekdays(a: LocalDate, b: LocalDate) = byDay!!.flatMap { w ->
      val all = generateSequence(a.with(TemporalAdjusters.nextOrSame(w.day))) { it.plusWeeks(1) }.takeWhile { it <= b }.toList()
      if (w.nth == 0) all else listOfNotNull(all.getOrNull(if (w.nth > 0) w.nth - 1 else all.size + w.nth))
    }
    fun month(m: YearMonth): List<LocalDate> {
      val byDate = monthDays?.mapNotNull { d -> (if (d > 0) d else m.lengthOfMonth() + 1 + d).takeIf { it in 1..m.lengthOfMonth() }?.let(m::atDay) }
      val byWeek = if (byDay != null) weekdays(m.atDay(1), m.atEndOfMonth()) else null
      return when {
        byDate != null && byWeek != null -> byDate.filter { it in byWeek }
        else -> byDate ?: byWeek ?: listOfNotNull(if (s.dayOfMonth <= m.lengthOfMonth()) m.atDay(s.dayOfMonth) else null)
      }
    }
    fun period(i: Long): Pair<LocalDate, List<LocalDate>> = when (freq) {
      "DAILY" -> s.plusDays(i * every).let { d -> d to listOf(d).filter { (byDay == null || byDay.any { w -> w.day == it.dayOfWeek }) && (monthDays == null || it.dayOfMonth in monthDays || it.dayOfMonth - it.lengthOfMonth() - 1 in monthDays) } }
      "WEEKLY" -> s.with(week).plusWeeks(i * every).let { w -> w to if (byDay == null) listOf(w.with(TemporalAdjusters.nextOrSame(s.dayOfWeek))) else weekdays(w, w.plusDays(6)) }
      "MONTHLY" -> YearMonth.from(s).plusMonths(i * every).let { it.atDay(1) to month(it) }
      else -> LocalDate.of((s.year + i * every).toInt(), 1, 1).let { y ->
        y to if (months == null && byDay != null && monthDays == null) weekdays(y, y.with(TemporalAdjusters.lastDayOfYear()))
          else (months ?: listOf(s.monthValue)).flatMap { month(YearMonth.of(y.year, it)) }
      }
    }
    // Without COUNT nothing before the window matters: start just ahead of it.
    var i = if (count != null) 0L else (when (freq) {
      "DAILY" -> ChronoUnit.DAYS.between(s, lo); "WEEKLY" -> ChronoUnit.WEEKS.between(s, lo); "MONTHLY" -> ChronoUnit.MONTHS.between(s, lo); else -> ChronoUnit.YEARS.between(s, lo)
    } / every - 1).coerceAtLeast(0L)
    val out = ArrayList<LocalDate>(); var made = 0; val limit = until?.let { if (it.time == null) null else it.ms() }
    while (true) {
      val (first, raw) = period(i++)
      if (first > hi) return out
      var set = raw.filter { months == null || it.monthValue in months }.distinct().sorted()
      if (pos != null) set = pos.mapNotNull { p -> set.getOrNull(if (p > 0) p - 1 else set.size + p) }.distinct().sorted()
      for (d in set) {
        if (d < s) continue
        if (until != null && (if (limit == null) d > until.date else start.on(d).ms() > limit)) return out
        if (count != null && made++ >= count) return out
        if (d in lo..hi) out += d
      }
    }
  }

  private val LENGTH = Regex("([+-]?)P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?")
  private fun duration(v: String): Long {
    val g = LENGTH.matchEntire(v.uppercase())?.groupValues ?: return 0L
    fun n(i: Int) = g[i].toLongOrNull() ?: 0L
    return if (g[1] == "-") 0L else ((n(2) * 7 + n(3)) * 86_400 + n(4) * 3600 + n(5) * 60 + n(6)) * 1000
  }
  private fun unescape(s: String) = Regex("\\\\(.)").replace(s) { m -> if (m.groupValues[1].equals("n", true)) " " else m.groupValues[1] }

  private val DOW = mapOf("MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY, "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY)
  /** Outlook's zone names. Anything else unknown counts as the TV's own time. */
  private val WINDOWS = mapOf("Eastern Standard Time" to "America/New_York", "Central Standard Time" to "America/Chicago", "Mountain Standard Time" to "America/Denver",
    "US Mountain Standard Time" to "America/Phoenix", "Pacific Standard Time" to "America/Los_Angeles", "Alaskan Standard Time" to "America/Anchorage", "Hawaiian Standard Time" to "Pacific/Honolulu",
    "Atlantic Standard Time" to "America/Halifax", "GMT Standard Time" to "Europe/London", "W. Europe Standard Time" to "Europe/Berlin", "Romance Standard Time" to "Europe/Paris", "India Standard Time" to "Asia/Kolkata",
    "Tokyo Standard Time" to "Asia/Tokyo", "AUS Eastern Standard Time" to "Australia/Sydney", "UTC" to "UTC")
}

/**
 * Calendar links are secrets: whoever has one can read the calendar. They live in their own prefs file, which Android's
 * backup and the phone backup both leave out, and are never logged or sent back to the phone page.
 */
class CalendarStore(ctx: Context) {
  private val sp = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
  val links: List<String> get() = sp.getString("links", "")!!.split('\n').filter { it.isNotBlank() }
  /** When every link was last read, epoch ms. */
  val at: Long get() = sp.getLong("at", 0L)

  /** Null = no calendar set up. */
  fun events(): List<CalEvent>? = links.takeIf { it.isNotEmpty() }?.indices?.flatMap { i -> load(sp.getString("ev$i", null)) }?.distinct()?.sortedWith(compareBy({ it.start }, { !it.allDay }))
  fun add(link: String, events: List<CalEvent>) { val l = links; sp.edit().putString("links", (l + link).joinToString("\n")).putString("ev${l.size}", save(events)).putLong("at", System.currentTimeMillis()).apply() }
  fun update(i: Int, link: String, events: List<CalEvent>) { if (links.getOrNull(i) == link) sp.edit().putString("ev$i", save(events)).apply() }
  fun done(now: Long) = sp.edit().putLong("at", now).apply()
  fun clear() = sp.edit().clear().apply()

  private fun save(l: List<CalEvent>) = JSONArray(l.map { JSONObject().put("t", it.title).put("s", it.start).put("e", it.end).put("d", it.allDay) }).toString()
  private fun load(s: String?): List<CalEvent> = runCatching { JSONArray(s ?: "[]").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { CalEvent(it.getString("t"), it.getLong("s"), it.getLong("e"), it.getBoolean("d")) } } } }.getOrDefault(emptyList())
  companion object { const val FILE = "calendar_secret"; const val MAX_LINKS = 4 }
}

object CalendarFeed {
  const val EVERY_MS = 30 * 60_000L
  const val RETRY_MS = 5 * 60_000L
  /** Kept two weeks ahead, so a TV without internet still knows this week. */
  const val AHEAD_DAYS = 14L
  private const val MAX_BYTES = 40L * 1024 * 1024
  internal var allowHttp = false   // tests only

  /** "webcal://" is https by another name. Null = not a link we can use. */
  fun clean(raw: String): String? {
    val s = raw.trim().replace(Regex("^webcals?://", RegexOption.IGNORE_CASE), "https://")
    if (s.length > 2000 || s.any { it.isWhitespace() }) return null
    val u = runCatching { java.net.URI(s) }.getOrNull() ?: return null
    return s.takeIf { !u.host.isNullOrBlank() && (u.scheme.equals("https", true) || (allowHttp && u.scheme == "http")) }
  }

  class Bad(message: String) : IOException(message)
  /** Blocking. [Bad] messages are safe to show; nothing here ever contains the link. */
  fun fetch(link: String, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<CalEvent> {
    val c = try { Net.open(Net.Service.CALENDAR, link, readMs = 15_000, headers = mapOf("Accept" to "text/calendar, */*", "User-Agent" to "TvLauncher/1.0")) }
      catch (e: Net.Off) { throw Bad(e.message!!) } catch (_: Exception) { throw Bad("The TV couldn't reach that calendar. Check the link and the TV's internet.") }
    try {
      val code = c.responseCode
      if (code != 200) throw Bad(if (code == 401 || code == 403 || code == 404) "That calendar link was refused ($code). Copy the private iCal link again." else "The calendar's server answered with an error ($code). Try again later.")
      return try { Ics.read(limited(c.inputStream), today, today.plusDays(AHEAD_DAYS), zone) }
        catch (_: Exception) { throw Bad("That link didn't open as a calendar. Use the private iCal link, which usually ends in .ics.") }
    } finally { c.disconnect() }
  }
  private fun limited(i: InputStream) = object : java.io.FilterInputStream(i) {
    private var left = MAX_BYTES
    private fun use(n: Int): Int { if (n > 0) { left -= n; if (left < 0) throw IOException("too large") }; return n }
    override fun read() = super.read().also { if (it >= 0) use(1) }
    override fun read(b: ByteArray, off: Int, len: Int) = use(super.read(b, off, len))
  }
}

/** What the card shows: the next events that haven't ended, today first. */
object Agenda {
  data class Item(val title: String, val whenText: String, val today: Boolean)
  fun items(events: List<CalEvent>, now: Long, h24: Boolean, max: Int = 3, zone: ZoneId = ZoneId.systemDefault()): List<Item> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val clock = DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", Locale.US)
    fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(clock)
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    return events.filter { maxOf(it.end, it.start + 1) > now && day(it.start) <= today.plusDays(6) }
      .sortedWith(compareBy({ maxOf(day(it.start), today) }, { !it.allDay }, { it.start })).take(max).map { e ->
        val d = day(e.start)
        val label = when { d <= today -> null; d == today.plusDays(1) -> "Tomorrow"; else -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.US) }
        val t = when {
          e.allDay -> if (label == null) "All day" else ""
          e.start <= now -> if (day(e.end) == today) "Now · until ${time(e.end)}" else "Now"
          else -> time(e.start)
        }
        Item(e.title, listOfNotNull(label, t.ifEmpty { null }).joinToString(" · "), label == null)
      }
  }
}

/** Keeps the calendar card current while the launcher is on screen. */
internal class CalendarController(private val activity: MainActivity, private val st: LauncherState, private val store: CalendarStore) {
  fun start() = with(activity) {
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        androidx.compose.runtime.snapshotFlow { st.calendar != null && st.online(Net.Service.CALENDAR) }.collectLatest { on ->
          while (on) {
            val wait = store.at + CalendarFeed.EVERY_MS - System.currentTimeMillis()
            if (wait in 1..CalendarFeed.EVERY_MS) { delay(wait); continue }
            val links = store.links
            val (ok, events) = withContext(Dispatchers.IO) { links.withIndex().map { (i, l) -> runCatching { store.update(i, l, CalendarFeed.fetch(l)) }.isSuccess }.all { it } to store.events() }
            if (store.links != links) continue   // changed on the phone meanwhile, which already showed its events
            if (st.calendar != null) st.calendar = events
            if (ok) store.done(System.currentTimeMillis()) else delay(CalendarFeed.RETRY_MS)
          }
        }
      }
    }
  }
}
