package com.peyton.tvlauncher

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup file made and restored on the phone page: a ZIP with settings.json first, then the uploaded photos.
 * Only the settings listed here travel. The API.Bible key and the verse cache live in other prefs files and never do.
 */
object Backup {
  private const val FORMAT = 1
  private const val SETTINGS = "settings.json"
  private const val MAX_SETTINGS = 256 * 1024
  private const val MAX_PHOTO = 60L * 1024 * 1024
  private val STRINGS = listOf("fav", "layout", "cards", "clockStyle", "clockFont", "clockWeight", "cdTitle", "note", "appKeys", "doubleKeys", "holdKeys", "weatherPlace")
  private val INTS = listOf("idle", "wallpaper", "ambientSource", "cdMonth", "cdDay", "cdYear", "nightStart", "nightEnd", "nightDim", KidsTime.LIMIT, KidsTime.BED_START, KidsTime.BED_END)
  private val FLAGS = listOf("24h", "celsius", "weather", "clockAmbient", "cdYearly", "enhance", "appKeysOn", VerseSeed.NOTICE, "seeded", "night", "nightOffer", "wxAlerts", KidsTime.BED, "drawerByUse", "drawerRecents", "ghAuto")
  /** Kids mode travels as its app list only: never the PIN, never switched on. */
  private val SETS = listOf("hidden", Kids.APPS)

  fun settings(sp: SharedPreferences): JSONObject {
    val o = JSONObject(); val all = sp.all
    (STRINGS + INTS + FLAGS).forEach { k -> all[k]?.let { o.put(k, it) } }
    SETS.forEach { k -> (all[k] as? Set<*>)?.let { o.put(k, JSONArray(it.toList())) } }
    return JSONObject().put("app", "tv-launcher").put("format", FORMAT).put("settings", o)
  }

  /** Replaces the backed-up settings with the ones in [root]. Returns why it was refused, or null. All or nothing. */
  fun apply(sp: SharedPreferences, root: JSONObject): String? {
    if (root.optString("app") != "tv-launcher") return "That isn't a TV Launcher backup."
    if (root.optInt("format") != FORMAT) return "That backup was made by a newer TV Launcher. Update this TV first."
    val o = root.optJSONObject("settings") ?: return "That backup has no settings in it."
    val e = sp.edit()
    STRINGS.forEach { k -> val v = o.opt(k); if (v is String && v.length <= 8_000) e.putString(k, v) else e.remove(k) }
    INTS.forEach { k -> val v = o.opt(k); if (v is Int) e.putInt(k, v) else e.remove(k) }
    FLAGS.forEach { k -> val v = o.opt(k); if (v is Boolean) e.putBoolean(k, v) else e.remove(k) }
    if (o.opt("fav") is String) e.putBoolean("seeded", true)   // never replaced by the first-run dock
    SETS.forEach { k ->
      val a = o.optJSONArray(k)
      if (a != null) e.putStringSet(k, (0 until a.length()).mapTo(HashSet()) { a.optString(it) }) else e.remove(k)
    }
    if (o.optString("weatherPlace") != sp.getString("weatherPlace", "")) e.remove("weatherJson").remove("weatherAt")   // forecast of the old place
    return if (e.commit()) null else "The TV couldn't save the settings."
  }

  fun write(ctx: Context, sp: SharedPreferences, out: OutputStream) = ZipOutputStream(out).use { z ->
    z.setLevel(Deflater.NO_COMPRESSION)   // photos are JPEGs already
    z.putNextEntry(ZipEntry(SETTINGS)); z.write(settings(sp).toString().toByteArray()); z.closeEntry()
    MyPhotos.list(ctx).forEach { p ->
      val f = File(p.file!!)
      val inp = try { f.inputStream() } catch (_: IOException) { return@forEach }   // deleted meanwhile
      inp.use { z.putNextEntry(ZipEntry("photos/${f.name}")); it.copyTo(z, 128 * 1024); z.closeEntry() }
    }
  }

  data class Restored(val photos: Int, val failed: Int, val photoError: String?)

  /** Reads a backup as it streams in: settings are applied first, then photos one by one (ones already here are skipped). */
  fun read(ctx: Context, input: InputStream, onSettings: (JSONObject) -> String?, onPhoto: (Int) -> Unit): Restored {
    val z = ZipInputStream(input)
    if (z.nextEntry?.name != SETTINGS) throw IOException("That isn't a TV Launcher backup.")
    val buf = java.io.ByteArrayOutputStream(); copy(z, buf, MAX_SETTINGS.toLong())
    val root = try { JSONObject(buf.toString("UTF-8")) } catch (_: org.json.JSONException) { throw IOException("That backup is damaged.") }
    onSettings(root)?.let { throw IOException(it) }
    var ok = 0; var failed = 0; var why: String? = null
    try { while (true) {
      val name = z.nextEntry?.name ?: break
      val photo = name.removePrefix("photos/")
      if (!name.startsWith("photos/") || !MyPhotos.NAME.matches(photo)) continue
      if (MyPhotos.has(ctx, photo)) { onPhoto(++ok); continue }
      val tmp = File.createTempFile("restore", ".bin", ctx.cacheDir)
      try {
        tmp.outputStream().use { copy(z, it, MAX_PHOTO) }
        val r = MyPhotos.store(ctx, tmp, photo)
        if (r.file != null) { Ingest.enqueue(ctx, Photo(file = r.file.absolutePath)); onPhoto(++ok) } else { failed++; why = why ?: r.error }
      } finally { tmp.delete() }
    } } catch (_: IOException) { failed++; why = why ?: "the backup is incomplete or the TV is out of space." }   // the settings are in
    return Restored(ok, failed, why)
  }

  private fun copy(from: InputStream, to: OutputStream, max: Long) {
    val b = ByteArray(128 * 1024); var n = 0L
    while (true) { val r = from.read(b); if (r < 0) return; n += r; if (n > max) throw IOException("That backup is damaged."); to.write(b, 0, r) }
  }
}
