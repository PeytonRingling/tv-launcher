package com.peyton.tvlauncher

import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Calendar card: iCalendar reading, repeats, what the card shows and where the private link is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarTest {
  private val ctx get() = RuntimeEnvironment.getApplication()
  private val ny = ZoneId.of("America/New_York")
  private fun clear() { ctx.getSharedPreferences(CalendarStore.FILE, 0).edit().clear().commit(); ctx.getSharedPreferences("launcher", 0).edit().clear().commit(); CalendarFeed.allowHttp = false }
  @Before fun setup() = clear()
  @After fun done() = clear()

  private fun cal(vararg events: String) = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\n" + events.joinToString("") { "BEGIN:VEVENT\r\n${it.trimIndent().replace("\n", "\r\n")}\r\nEND:VEVENT\r\n" } + "END:VCALENDAR\r\n"
  private fun read(text: String, from: String = "2027-03-01", to: String = "2027-04-01") = Ics.read(text.byteInputStream(), LocalDate.parse(from), LocalDate.parse(to), ny)
  private fun at(e: CalEvent) = Instant.ofEpochMilli(e.start).atZone(ny).toLocalDateTime().toString()
  /** Days of the month a rule falls on. */
  private fun days(rule: String, start: String = "20270301T090000", from: String = "2027-03-01", to: String = "2027-04-01", more: String = "") =
    read(cal("UID:r\nSUMMARY:R\nDTSTART;TZID=America/New_York:$start\nRRULE:$rule" + if (more.isEmpty()) "" else "\n$more"), from, to).map { Instant.ofEpochMilli(it.start).atZone(ny).dayOfMonth }

  @Test fun readsTimesZonesAndText() {
    val l = read(cal(
      "UID:1\nSUMMARY:Dentist\\, both kids\\nBring\n  forms\nDTSTART:20270305T150000Z\nDTEND:20270305T160000Z",
      "UID:2\nSUMMARY;LANGUAGE=en:Call\nDTSTART;TZID=\"Pacific Standard Time\":20270305T090000\nDURATION:PT1H30M",
      "UID:3\nSUMMARY:Trip\nDTSTART;VALUE=DATE:20270305\nDTEND;VALUE=DATE:20270308",
      "UID:4\nDTSTART:20270305T200000\nBEGIN:VALARM\nSUMMARY:Alarm text\nEND:VALARM",
      "UID:5\nSUMMARY:Off\nSTATUS:CANCELLED\nDTSTART:20270305T200000",
      "UID:6\nSUMMARY:Bad\nDTSTART:soon"))
    assertEquals(listOf("Trip", "Dentist, both kids Bring forms", "Call", "Busy"), l.map { it.title })
    assertEquals(listOf("2027-03-05T00:00", "2027-03-05T10:00", "2027-03-05T12:00", "2027-03-05T20:00"), l.map(::at))
    assertEquals(90 * 60_000L, l[2].end - l[2].start); assertTrue(l[0].allDay); assertEquals(3 * 86_400_000L, l[0].end - l[0].start)
  }

  @Test fun repeats() {
    assertEquals(listOf(1, 3, 5, 8), days("FREQ=WEEKLY;BYDAY=MO,WE,FR;COUNT=4"))
    assertEquals(listOf(1, 15, 29), days("FREQ=WEEKLY;INTERVAL=2"))
    assertEquals(listOf(9), days("FREQ=MONTHLY;BYDAY=2TU")); assertEquals(listOf(26), days("FREQ=MONTHLY;BYDAY=-1FR"))
    assertEquals(listOf(31), days("FREQ=MONTHLY;BYMONTHDAY=-1")); assertEquals(listOf(31), days("FREQ=MONTHLY;BYSETPOS=-1;BYDAY=MO,TU,WE,TH,FR"))
    assertEquals(listOf(1, 2, 3), days("FREQ=DAILY;UNTIL=20270303T140000Z")); assertEquals(listOf(1, 2), days("FREQ=DAILY;UNTIL=20270303T135959Z"))
    assertEquals(listOf(1, 3), days("FREQ=DAILY;COUNT=3", more = "EXDATE;TZID=America/New_York:20270302T090000"))
    assertEquals("months without a 31st are skipped", listOf(31), days("FREQ=MONTHLY", "20270131T090000", to = "2027-05-01"))
    assertEquals("old birthday", listOf(14), days("FREQ=YEARLY", "19800314T090000"))
    assertEquals("COUNT ran out long ago", emptyList<Int>(), days("FREQ=DAILY;COUNT=500", "20200101T090000"))
    assertEquals("an unknown rule keeps its first date", listOf(1), days("FREQ=YEARLY;BYWEEKNO=9"))
    // The clock change on March 14 keeps 9 AM at 9 AM.
    assertEquals(setOf("09:00"), read(cal("UID:r\nSUMMARY:R\nDTSTART;TZID=America/New_York:20270301T090000\nRRULE:FREQ=DAILY")).map { at(it).takeLast(5) }.toSet())
  }

  @Test fun movedAndCancelledOccurrences() {
    val l = read(cal(
      "UID:s\nSUMMARY:Practice\nDTSTART;TZID=America/New_York:20270301T170000\nDTEND;TZID=America/New_York:20270301T180000\nRRULE:FREQ=WEEKLY;COUNT=4",
      "UID:s\nSUMMARY:Practice (moved)\nRECURRENCE-ID;TZID=America/New_York:20270308T170000\nDTSTART;TZID=America/New_York:20270309T190000",
      "UID:s\nSTATUS:CANCELLED\nRECURRENCE-ID:20270315T210000Z\nDTSTART:20270315T210000Z"))
    assertEquals(listOf("2027-03-01T17:00", "2027-03-09T19:00", "2027-03-22T17:00"), l.map(::at))
  }

  @Test fun notACalendar() {
    for (bad in listOf("", "<html>Sign in</html>", "BEGIN:HTML\nx", cal("UID:1\nDTSTART:20270305").removeSuffix("END:VCALENDAR\r\n")))
      assertThrows(bad.take(12), IOException::class.java) { read(bad) }
    assertEquals(emptyList<CalEvent>(), read(cal()))
  }

  @Test fun cardShowsWhatIsNext() {
    fun ms(s: String) = LocalDateTime.parse(s).atZone(ny).toInstant().toEpochMilli()
    fun e(t: String, a: String, b: String, all: Boolean = false) = CalEvent(t, ms(a), ms(b), all)
    val l = listOf(e("Over", "2027-03-05T08:00", "2027-03-05T09:00"), e("Now", "2027-03-05T09:30", "2027-03-05T11:00"), e("Trip", "2027-03-04T00:00", "2027-03-07T00:00", true),
      e("Late", "2027-03-05T18:15", "2027-03-05T19:00"), e("Next", "2027-03-06T00:00", "2027-03-07T00:00", true), e("Sunday", "2027-03-07T13:00", "2027-03-07T13:00"), e("Far", "2027-03-12T13:00", "2027-03-12T14:00"))
    fun show(at: String, h24: Boolean = false) = Agenda.items(l, ms(at), h24, 9, ny).map { "${it.title}: ${it.whenText}" }
    assertEquals(listOf("Trip: All day", "Now: Now · until 11:00 AM", "Late: 6:15 PM", "Next: Tomorrow", "Sunday: Sunday · 1:00 PM"), show("2027-03-05T10:00"))
    assertEquals(listOf("Sunday: 13:00", "Far: Friday · 13:00"), show("2027-03-07T12:00", true))
    assertEquals(3, Agenda.items(l, ms("2027-03-05T10:00"), false, zone = ny).size)
  }

  @Test fun linkStaysPrivate() {
    assertEquals("https://example.com/a.ics", CalendarFeed.clean(" webcal://example.com/a.ics ")); assertNull(CalendarFeed.clean("http://example.com/a.ics")); assertNull(CalendarFeed.clean("file:///etc/hosts")); assertNull(CalendarFeed.clean("hello"))
    val prefs = Prefs(ctx); assertNull(prefs.calendar.events())
    prefs.calendar.add("https://example.com/private-abc/basic.ics", listOf(CalEvent("Lunch", 5, 6, false))); prefs.calendar.add("https://example.com/two.ics", listOf(CalEvent("Early", 1, 2, false)))
    assertEquals(listOf("Early", "Lunch"), prefs.calendar.events()!!.map { it.title }); assertEquals(2, prefs.calendar.links.size)
    val st = LauncherState(prefs); assertEquals(2, st.calendar!!.size)
    val out = java.io.ByteArrayOutputStream(); Backup.write(ctx, prefs.sp, out)
    val zip = java.util.zip.ZipInputStream(out.toByteArray().inputStream()); val text = StringBuilder()
    while (zip.nextEntry != null) text.append(String(zip.readBytes()))
    for (t in listOf(text.toString(), PhoneEdit.state(st).toString(), LauncherHealth.report(ctx, st))) for (secret in listOf("private-abc", "example.com", "Lunch")) assertFalse(secret, secret in t)
    for (x in listOf("backup_rules", "data_extraction_rules")) assertTrue(x, "${CalendarStore.FILE}.xml" in java.io.File("src/main/res/xml/$x.xml").readText())
    prefs.calendar.clear(); assertNull(prefs.calendar.events())
  }

  /** A new server or a cloud backup must be a decision, not an accident. Update README › What leaves the TV with it. */
  @Test fun nothingElseLeavesTheTv() {
    val hosts = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f -> Regex("https?://([a-z0-9-]+(?:\\.[a-z0-9-]+)+)").findAll(f.readText()).map { it.groupValues[1] } }.toSortedSet()
    assertEquals(sortedSetOf("api.github.com", "api.open-meteo.com", "api.weather.gov", "api.zippopotam.us", "fums.api.bible", "rest.api.bible"), hosts)
    assertEquals(hosts + "github.com", Net.Service.values().flatMap { it.hosts }.toSet())
    assertEquals("every request goes through Net.open", listOf("Net.kt"), java.io.File("src/main/java").walk().filter { it.extension == "kt" && Regex("openConnection|openStream|DatagramSocket|SSLSocket|WebView\\b").containsMatchIn(it.readText()) }.map { it.name }.toList())
    assertEquals(0, ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP)
  }

  @Test fun fetchAndErrors() = FakeHttp().use { h ->
    val link = "${h.base}/secret-token/basic.ics"; val day = LocalDate.of(2027, 3, 5)
    fun error() = assertThrows(CalendarFeed.Bad::class.java) { CalendarFeed.fetch(link, day, ny) }.message!!.also { assertFalse(it, "secret-token" in it) }
    h.route = { FakeHttp.Res(200, cal("UID:1\nSUMMARY:Soon\nDTSTART:20270306T150000Z", "UID:2\nSUMMARY:Later\nDTSTART:20270506T150000Z")) }
    assertEquals(listOf("Soon"), CalendarFeed.fetch(link, day, ny).map { it.title })
    h.route = { FakeHttp.Res(404, "") }; assertTrue(error().contains("refused (404)"))
    h.route = { FakeHttp.Res(200, "<html>") }; assertTrue(error().contains("didn't open as a calendar"))
    // A port nobody listens on; closing the fake server here would race with its accept thread.
    val dead = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }
    val e = assertThrows(CalendarFeed.Bad::class.java) { CalendarFeed.fetch("http://127.0.0.1:$dead/secret-token/basic.ics", day, ny) }
    assertEquals("The TV couldn't reach that calendar. Check the link and the TV's internet.", e.message)
  }
}
