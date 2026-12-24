package com.peyton.tvlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** Kids mode's daily time limit and bedtime. Time counts while another app is in front and kids mode is on. */
object KidsTime {
  const val LIMIT = "kidsLimit"; const val BED = "kidsBed"; const val BED_START = "kidsBedStart"; const val BED_END = "kidsBedEnd"
  private const val DAY = "kidsDay"; private const val USED = "kidsUsed"; private const val UNTIL = "kidsUntil"
  val LIMITS = listOf(0, 15, 30, 45, 60, 90, 120, 180, 240)

  enum class Stop(val title: String) { LIMIT("Time's up for today"), BEDTIME("It's bedtime") }

  fun limit(sp: SharedPreferences) = sp.getInt(LIMIT, 0)
  fun bed(sp: SharedPreferences) = NightLook(sp.getBoolean(BED, false), sp.getInt(BED_START, 20 * 60).coerceIn(0, 1439), sp.getInt(BED_END, 7 * 60).coerceIn(0, 1439))
  /** Is there anything to watch the clock for? */
  fun counts(sp: SharedPreferences) = Kids.on(sp) && (limit(sp) > 0 || sp.getBoolean(BED, false))
  internal fun used(sp: SharedPreferences, now: LocalDateTime) = if (sp.getLong(DAY, -1L) == now.toLocalDate().toEpochDay()) sp.getLong(USED, 0L) else 0L
  internal fun add(sp: SharedPreferences, ms: Long, now: LocalDateTime = LocalDateTime.now()) {
    val u = used(sp, now) + ms; sp.edit().putLong(DAY, now.toLocalDate().toEpochDay()).putLong(USED, u).apply()
  }

  private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
  /** Extra time a parent gave, in ms. More than a day means the clock was wrong. */
  private fun extra(sp: SharedPreferences, now: LocalDateTime) = (sp.getLong(UNTIL, 0L) - ms(now)).takeIf { it in 1..86_400_000L } ?: 0L
  fun extend(sp: SharedPreferences, minutes: Int, now: LocalDateTime = LocalDateTime.now()) = sp.edit().putLong(UNTIL, ms(now) + minutes * 60_000L).apply()
  fun clearExtra(sp: SharedPreferences) = sp.edit().remove(UNTIL).apply()

  private fun due(sp: SharedPreferences, now: LocalDateTime): Stop? = when {
    bed(sp).active(now) -> Stop.BEDTIME
    limit(sp) > 0 && used(sp, now) >= limit(sp) * 60_000L -> Stop.LIMIT
    else -> null
  }
  /** Why apps are closed right now, or null. */
  fun stop(sp: SharedPreferences, now: LocalDateTime = LocalDateTime.now()): Stop? = if (!Kids.on(sp) || extra(sp, now) > 0) null else due(sp, now)

  /** Whole minutes until apps close, or null when nothing is set. */
  fun left(sp: SharedPreferences, now: LocalDateTime = LocalDateTime.now()): Int? {
    if (!counts(sp)) return null
    val b = bed(sp)
    val toBed = if (!b.on || b.start == b.end) null else {
      val at = now.toLocalDate().atTime(b.start / 60, b.start % 60); Duration.between(now, if (at > now) at else at.plusDays(1)).toMillis()
    }
    val toLimit = if (limit(sp) > 0) limit(sp) * 60_000L - used(sp, now) else null
    val own = if (due(sp, now) != null) 0L else listOfNotNull(toBed, toLimit).minOrNull() ?: return null
    return ((maxOf(own, extra(sp, now)) + 59_999) / 60_000).toInt()
  }

  /** Set when the watch below sent the TV Home, so Home can say why. */
  @Volatile var stopped = false
}

/** Lives in the optional button service: counts the time and goes Home when it's up. Idle unless kids mode has a limit or bedtime. */
internal class KidsWatch(private val ctx: Context) {
  private val sp = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)
  private val handler = Handler(Looper.getMainLooper())
  private var running = false; private var last = 0L; private var warned = 0
  private var dreaming = false

  private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
    if (k == Kids.ON || k == KidsTime.LIMIT || k == KidsTime.BED) handler.post(::check)
  }
  private val dreams = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { dreaming = i.action == Intent.ACTION_DREAMING_STARTED } }

  fun attach() {
    sp.registerOnSharedPreferenceChangeListener(changed)
    ctx.registerReceiver(dreams, IntentFilter(Intent.ACTION_DREAMING_STARTED).apply { addAction(Intent.ACTION_DREAMING_STOPPED) })
    check()
  }
  fun detach() {
    sp.unregisterOnSharedPreferenceChangeListener(changed); runCatching { ctx.unregisterReceiver(dreams) }
    handler.removeCallbacksAndMessages(null); running = false
  }
  private fun check() { if (KidsTime.counts(sp) && !running) { running = true; last = 0L; warned = 0; tick.run() } }

  private val tick = object : Runnable {
    override fun run() {
      handler.removeCallbacks(this)
      if (!KidsTime.counts(sp)) { running = false; return }
      val now = SystemClock.elapsedRealtime()
      val watching = !RemoteShortcutService.launcherActive && !dreaming && !AmbientDream.showing && ctx.getSystemService(PowerManager::class.java).isInteractive
      if (watching && last != 0L) KidsTime.add(sp, (now - last).coerceIn(0L, 2 * TICK_MS))
      last = if (watching) now else 0L
      val over = KidsTime.stop(sp) != null
      if (watching && over) {
        KidsTime.stopped = true
        runCatching { ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
      } else if (watching) KidsTime.left(sp)?.let { m ->
        val step = if (m <= 1) 1 else if (m <= 5) 5 else 0
        if (step != 0 && step != warned) Toast.makeText(ctx, if (m <= 1) "1 minute left" else "$m minutes left", Toast.LENGTH_LONG).show()
        warned = step
      }
      // Once time is up, an app opened some other way closes again quickly.
      handler.postDelayed(this, if (over) OVER_MS else TICK_MS)
    }
  }
  companion object { const val TICK_MS = 20_000L; const val OVER_MS = 4_000L }
}
