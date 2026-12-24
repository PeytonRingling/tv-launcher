package com.peyton.tvlauncher

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Hides a secret typed on the phone (API.Bible key, calendar link) from anyone listening on the Wi-Fi. The phone page is
 * plain HTTP, where browsers offer no encryption of their own, so the page does it: the TV shows a random key in the QR
 * code, after the '#', a part browsers never send. It lasts as long as the screen is open.
 *
 * Format: "v1." + base64url(nonce 16 · text · tag 32). HMAC-SHA256 in counter mode, then HMAC-SHA256 over the label, nonce
 * and text, each with its own derived key. It can't protect against someone who can change the page itself on the way.
 */
class Seal(private val key: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }) {
  /** For the QR code. */
  val code: String get() = Base64.encodeToString(key, FLAGS)
  private val used = HashSet<String>()

  /** Null when it was changed, made with another code, or already used. */
  @Synchronized fun open(label: String, sealed: String): String? {
    if (!isSealed(sealed)) return null
    val b = try { Base64.decode(sealed.substring(PREFIX.length), FLAGS) } catch (_: IllegalArgumentException) { return null }
    if (b.size < 48) return null
    val nonce = b.copyOf(16); val text = b.copyOfRange(16, b.size - 32)
    if (!MessageDigest.isEqual(tag(label, nonce, text), b.copyOfRange(b.size - 32, b.size))) return null
    if (!used.add(Base64.encodeToString(nonce, FLAGS))) return null
    return String(stream(nonce, text), Charsets.UTF_8)
  }

  /** What the phone page does; here for the tests. */
  internal fun seal(label: String, text: String, nonce: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }): String {
    val c = stream(nonce, text.toByteArray()); return PREFIX + Base64.encodeToString(nonce + c + tag(label, nonce, c), FLAGS)
  }

  private fun hmac(k: ByteArray, vararg parts: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); parts.forEach { update(it) }; doFinal() }
  private fun tag(label: String, nonce: ByteArray, text: ByteArray) = hmac(hmac(key, "mac".toByteArray()), label.toByteArray(), byteArrayOf(0), nonce, text)
  private fun stream(nonce: ByteArray, text: ByteArray): ByteArray {
    val k = hmac(key, "enc".toByteArray()); val out = text.copyOf()
    for (block in 0..(text.size - 1) / 32) {
      val pad = hmac(k, nonce, byteArrayOf((block shr 24).toByte(), (block shr 16).toByte(), (block shr 8).toByte(), block.toByte()))
      for (i in 0 until minOf(32, text.size - block * 32)) out[block * 32 + i] = (out[block * 32 + i].toInt() xor pad[i].toInt()).toByte()
    }
    return out
  }

  companion object {
    private const val PREFIX = "v1."
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
    fun isSealed(s: String) = s.startsWith(PREFIX)

    /** The same in the browser: seal(label, text) or the plain text when the page wasn't opened with the QR code. */
    internal const val JS = """
const unb=t=>Uint8Array.from(atob(t.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0)),SK=(()=>{try{const k=unb(location.hash.slice(1));return k.length==16?k:null;}catch(e){return null;}})();
const cat=(...a)=>{const o=new Uint8Array(a.reduce((n,x)=>n+x.length,0));let i=0;a.forEach(x=>{o.set(x,i);i+=x.length;});return o;},utf=t=>new TextEncoder().encode(t);
const RK=[],RH=[];for(let n=2;RK.length<64;n++){let p=true;for(let d=2;d*d<=n;d++)if(n%d==0)p=false;if(!p)continue;const f=x=>((x-Math.floor(x))*4294967296)|0;if(RH.length<8)RH.push(f(Math.sqrt(n)));RK.push(f(Math.cbrt(n)));}
function sha(m){const l=m.length,b=new Uint8Array(((l+72)>>6)<<6),v=new DataView(b.buffer),h=RH.slice(),w=new Int32Array(64),r=(x,n)=>(x>>>n)|(x<<(32-n));b.set(m);b[l]=128;v.setUint32(b.length-4,l*8);
  for(let o=0;o<b.length;o+=64){for(let i=0;i<64;i++)w[i]=i<16?v.getInt32(o+i*4):w[i-16]+(r(w[i-15],7)^r(w[i-15],18)^(w[i-15]>>>3))+w[i-7]+(r(w[i-2],17)^r(w[i-2],19)^(w[i-2]>>>10));
    let [a,c,d,e,f,g,j,k]=h;for(let i=0;i<64;i++){const t=(k+(r(f,6)^r(f,11)^r(f,25))+((f&g)^(~f&j))+RK[i]+w[i])|0,u=((r(a,2)^r(a,13)^r(a,22))+((a&c)^(a&d)^(c&d)))|0;k=j;j=g;g=f;f=(e+t)|0;e=d;d=c;c=a;a=(t+u)|0;}
    [a,c,d,e,f,g,j,k].forEach((x,i)=>h[i]=(h[i]+x)|0);}
  const o=new Uint8Array(32),q=new DataView(o.buffer);h.forEach((x,i)=>q.setInt32(i*4,x));return o;}
function hmac(k,...p){const a=new Uint8Array(64);a.set(k);return sha(cat(a.map(x=>x^92),sha(cat(a.map(x=>x^54),...p))));}
function seal(label,text,nonce){if(!SK||!text)return text;const n=nonce||crypto.getRandomValues(new Uint8Array(16)),k=hmac(SK,utf('enc')),t=utf(text);
  for(let i=0;i<t.length;i+=32){const b=i/32,p=hmac(k,n,new Uint8Array([b>>>24,b>>>16,b>>>8,b]));for(let j=0;j<32&&i+j<t.length;j++)t[i+j]^=p[j];}
  const g=hmac(hmac(SK,utf('mac')),utf(label),new Uint8Array(1),n,t);return 'v1.'+btoa(String.fromCharCode(...cat(n,t,g))).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');}
const SAFE=SK?'Encrypted between this phone and the TV.':'Not encrypted on your Wi-Fi. Scan the code on the TV instead to encrypt it.';
"""
  }
}
