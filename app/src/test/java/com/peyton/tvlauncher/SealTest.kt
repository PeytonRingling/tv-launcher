package com.peyton.tvlauncher

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

/** Secrets typed on the phone are encrypted on the way to the TV. tools/check-seal.js checks the phone page's half against [VECTOR]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SealTest {
  private val text = "https://example.com/café/basic.ics?token=0123456789abcdef"

  @Test fun matchesTheOtherImplementations() {
    val s = Seal(ByteArray(16) { it.toByte() })
    assertEquals(VECTOR, s.seal("calendar", text, ByteArray(16) { (100 + it).toByte() })); assertEquals(text, s.open("calendar", VECTOR))
  }

  @Test fun refusesAnythingElse() {
    val s = Seal(); val sealed = s.seal("key", text); assertFalse(sealed.contains("example"))
    assertNull("another screen's code", Seal().open("key", sealed)); assertNull("another field", s.open("calendar", sealed))
    for (i in listOf(3, 30, sealed.length - 5)) assertNull("changed at $i", s.open("key", sealed.replaceRange(i, i + 1, if (sealed[i] == 'A') "B" else "A")))
    for (bad in listOf("", "v1.", "v1.AAAA", "v1.***", sealed.dropLast(8), text)) assertNull(bad, s.open("key", bad))
    assertEquals(text, s.open("key", sealed)); assertNull("only once", s.open("key", sealed))
    for (n in listOf(1, 31, 32, 33, 64, 500)) assertEquals("x".repeat(n), s.open("key", s.seal("key", "x".repeat(n))))
    assertNotEquals(Seal().code, Seal().code)
  }

  @Test fun theServerOpensThem() {
    val ctx = RuntimeEnvironment.getApplication(); val got = java.util.concurrent.CopyOnWriteArrayList<String>()
    fun post(srv: PhotoServer, path: String, body: String): String {
      val c = URL("http://127.0.0.1:${srv.listeningPort}/${srv.pin}/$path").openConnection() as HttpURLConnection
      c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) }; return c.inputStream.bufferedReader().readText()
    }
    fun phone(srv: PhotoServer) = Seal(android.util.Base64.decode(srv.sealCode, android.util.Base64.URL_SAFE))
    val keys = PhotoServer.startKey(ctx, object : KeyHooks { override fun onKey(key: String) = true.also { got += key } to "Saved." })!!
    try {
      assertTrue(post(keys, "key", phone(keys).seal("key", "0123456789abcdef")).contains("true")); assertEquals(listOf("0123456789abcdef"), got)
      assertTrue(post(keys, "key", Seal().seal("key", "0123456789abcdef")).contains("Scan the code")); assertEquals(1, got.size)
      val page = URL("http://127.0.0.1:${keys.listeningPort}/${keys.pin}").readText(); assertTrue(page.contains("function seal(")); assertFalse("the page must not hold the code", page.contains(keys.sealCode))
    } finally { keys.stop() }
    got.clear()
    val srv = PhotoServer.startPhone(ctx, object : PhoneHooks {
      override fun state() = "{}"
      override fun save(o: org.json.JSONObject): String? { got += o.optString("calendar"); return null }
      override fun restoreSettings(o: org.json.JSONObject): String? = null
      override fun onProgress(message: String, done: Boolean) {}
    })!!
    try {
      fun save(v: String) = post(srv, "save", org.json.JSONObject().put("calendar", v).toString())
      save(phone(srv).seal("calendar", text)); save(text); save(""); assertEquals(listOf(text, text, ""), got)
      assertTrue(save(Seal().seal("calendar", text)).contains("Scan the code")); assertEquals(3, got.size)
    } finally { srv.stop() }
  }

  private companion object { const val VECTOR = "v1.ZGVmZ2hpamtsbW5vcHFyc7Ht4SEfVS9bQDg2ZDhO29g5wQ_WuBzeZ6KqRNpUFgjWUf8RZvxwMdTg_EeoSpyp9eAZFvmdNDr8b1f2voFnbwBuU7UWLj-GSae4U7pidRu6uA6KpNNPC0wyrg" }
}
