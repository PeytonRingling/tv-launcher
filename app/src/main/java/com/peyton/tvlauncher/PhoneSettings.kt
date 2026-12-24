package com.peyton.tvlauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Hooks for the "Set up from phone" mode of [PhotoServer]. All are called on server threads. */
interface PhoneHooks {
  /** What the phone page shows: note, countdown, dock and the apps it can hold. */
  fun state(): String
  /** Saves the note, countdown and dock; returns why not, or null. */
  fun save(o: JSONObject): String?
  /** Applies the settings of a backup; returns why not, or null. */
  fun restoreSettings(o: JSONObject): String?
  fun onProgress(message: String, done: Boolean)
}

/** Live info for the "Set up from phone" screen. */
data class PhoneUi(val url: String? = null, val pin: String = "", val message: String = "Waiting for your phone.", val ok: Boolean = false, val error: String? = null)

object PhoneEdit {
  private val PKG = Regex("[A-Za-z0-9_.]{1,200}")

  fun state(st: LauncherState): JSONObject {
    val c = st.countdown
    val date = c.next(LocalDate.now())?.toString() ?: ""
    fun app(a: AppEntry) = JSONObject().put("pkg", a.pkg).put("label", a.label)
    return JSONObject().put("note", st.note).put("title", c.title).put("date", date).put("yearly", c.yearly)
      .put("dock", JSONArray(st.favoriteApps.map(::app)))
      .put("apps", JSONArray((if (st.appsLoaded) st.visibleApps else st.favoriteApps).sortedBy { it.label.lowercase() }.map(::app)))
      .put("photos", st.myPhotos.size).put("max", MAX_DOCK)
  }

  /** Checks everything before changing anything. Main thread. */
  fun save(st: LauncherState, o: JSONObject): String? {
    val date = o.optString("date")
    val day = if (date.isBlank()) null else runCatching { LocalDate.parse(date) }.getOrNull() ?: return "That date isn't valid."
    val arr = o.optJSONArray("dock") ?: return "Nothing was sent. Reload the page and try again."
    val dock = (0 until arr.length()).map { arr.optString(it) }.distinct()
    if (dock.size > MAX_DOCK) return "The dock holds $MAX_DOCK apps."
    if (dock.any { !PKG.matches(it) }) return "Reload the page and try again."
    st.changeNote(o.optString("note").replace(Regex("\\s+"), " ").trim().take(140))
    val title = o.optString("title").trim().take(40)
    val yearly = o.optBoolean("yearly", true)
    val old = st.countdown
    // Untouched date: keep it as stored (February 29 shows as the 28th in most years).
    st.changeCountdown(if (day == null) Countdown(title) else if (yearly == old.yearly && day == old.next(LocalDate.now())) old.copy(title = title) else Countdown(title, day.monthValue, day.dayOfMonth, if (yearly) 0 else day.year, yearly))
    // Favorites the phone can't see (hidden or not installed) keep their place at the end.
    val shown = st.favoriteApps.mapTo(HashSet()) { it.pkg }
    st.replaceFavorites(dock + st.favorites.filter { it !in shown })
    return null
  }
}

/** QR + PIN page for editing and backing up the launcher on the phone. The LAN server runs only while this screen is open. */
@Composable
fun PhoneSettingsScreen(st: LauncherState, actions: Actions) {
  DisposableEffect(Unit) { actions.startPhoneServer(); onDispose { actions.stopPhoneServer() } }
  val p = st.phoneUi ?: PhoneUi()
  val done = remember { FocusRequester() }
  LaunchedEffect(Unit) { delay(50); tryFocus(done) }
  val qr = remember(p.url) { p.url?.let { PhotoServer.qr(it, 480).asImageBitmap() } }
  Box(Modifier.fillMaxSize()) {
    Backdrop(st.backdrop)
    Row(Modifier.fillMaxSize().padding(horizontal = 72.dp, vertical = 36.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        T("Set up from your phone", 34.sp, weight = FontWeight.Light, spacing = (-0.5).sp, maxLines = 2)
        Spacer(Modifier.height(12.dp))
        Step("1", "Connect your phone to the same Wi-Fi as the TV.")
        Step("2", "Scan the code with your phone's camera.")
        Step("3", "Edit the note, countdown and dock, or back up and restore.")
        Spacer(Modifier.height(14.dp))
        if (p.url != null) {
          T("Or open in a browser", 13.sp, color = Ink.copy(alpha = 0.65f), weight = FontWeight.SemiBold, spacing = 1.sp)
          Spacer(Modifier.height(4.dp))
          T(p.url, 24.sp, weight = FontWeight.Medium)
          Spacer(Modifier.height(4.dp))
          T("Code  ${p.pin}", 16.sp, color = Ink.copy(alpha = 0.75f), spacing = 2.sp)
        } else T(p.error ?: "Starting…", 18.sp, color = if (p.error != null) Color(0xFFFFB4A8) else Ink.copy(alpha = 0.75f), maxLines = 3)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(if (p.url != null) Color(0xFF7BE0A0) else Color(0x66FFFFFF)))
          Spacer(Modifier.width(10.dp))
          T(p.message, 16.sp, color = if (p.ok) Color(0xFF7BE0A0) else Ink, weight = FontWeight.Medium, maxLines = 2)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.width(200.dp)) { SettingRow("Done", null, { st.screen = Screen.SETTINGS }, fr = done) }
        Spacer(Modifier.height(8.dp))
        T("Keep this screen open until your phone says it's finished. Your API.Bible key is never in a backup.", 13.sp, color = Ink.copy(alpha = 0.6f), maxLines = 2)
      }
      Spacer(Modifier.width(48.dp))
      Box(Modifier.size(320.dp).clip(RoundedCornerShape(28.dp)).background(Color.White).padding(18.dp), Alignment.Center) {
        if (qr != null) Image(qr, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
      }
    }
  }
}

internal const val PHONE_PAGE = """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1"><title>TV Launcher</title><style>${PhotoServer.CSS}
.card{margin-top:14px}h2{font-size:17px;font-weight:600;margin:0 0 10px}.card p{font-size:14px;margin:0 0 12px}
input.t,select{width:100%;font-size:17px;padding:13px;border-radius:14px;border:1px solid rgba(255,255,255,.2);background:#1b1e2a;color:#fff;margin-bottom:10px;color-scheme:dark}
label.c{display:flex;gap:10px;align-items:center;font-size:16px;margin:2px 0 4px}label.c input{width:20px;height:20px}
.app{display:flex;align-items:center;gap:8px;padding:6px 0;border-bottom:1px solid rgba(255,255,255,.1)}.app span{flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.app button{width:42px;height:42px;border:0;border-radius:12px;background:rgba(255,255,255,.12);color:#fff;font-size:16px}.app button:disabled{opacity:.3}
#add{margin:12px 0 0}a.btn{text-decoration:none}.ph{font-size:15px;margin-top:12px;min-height:20px}.err{color:#ffb4a8}.ok{color:#7be0a0}</style></head>
<body><div class=w><h1>TV Launcher</h1><p>Changes show up on the TV when you save.</p>
<div class=card><h2>Note</h2><input class=t id=note maxlength=140 placeholder="A short message for the home screen">
<h2>Countdown</h2><input class=t id=title maxlength=40 placeholder="Event"><input class=t id=date type=date><label class=c><input type=checkbox id=yearly> Repeats every year</label></div>
<div class=card><h2>Dock</h2><div id=dock></div><select id=add></select></div>
<div class=card><button class=btn id=save disabled>Save to TV</button><div class=ph id=ph>Loading…</div></div>
<div class=card><h2>Backup</h2><p>Saves your settings, dock, buttons, ZIP code and uploaded photos to this phone. Your API.Bible key is left out.</p>
<a class=btn id=bk href="/{{PIN}}/backup" download>Download backup</a><label class="btn alt" for=f>Restore a backup</label><input id=f type=file accept=".zip,application/zip">
<div class=bar><i id=b></i></div><div class=ph id=rs></div></div></div>
<script>
const PIN='{{PIN}}',el=i=>document.getElementById(i);let dock=[],apps=[],max=24;
function show(i,t,c){el(i).textContent=t;el(i).className='ph'+(c?' '+c:'');}
function btn(t,name,off,fn){const x=document.createElement('button');x.textContent=t;x.setAttribute('aria-label',name);x.disabled=off;x.onclick=fn;return x;}
function draw(){const d=el('dock');d.innerHTML='';dock.forEach((a,i)=>{const r=document.createElement('div');r.className='app';const s=document.createElement('span');s.textContent=a.label;
  const mv=n=>()=>{dock.splice(i,1);dock.splice(i+n,0,a);draw();};
  r.append(s,btn('▲','Move up',i==0,mv(-1)),btn('▼','Move down',i==dock.length-1,mv(1)),btn('✕','Remove',false,()=>{dock.splice(i,1);draw();}));d.append(r);});
  const q=el('add');q.innerHTML='';const o=document.createElement('option');o.textContent=dock.length<max?'Add an app…':'The dock is full';o.value='';q.append(o);q.disabled=dock.length>=max;
  apps.filter(a=>!dock.some(x=>x.pkg==a.pkg)).forEach(a=>{const o=document.createElement('option');o.value=a.pkg;o.textContent=a.label;q.append(o);});}
el('add').onchange=e=>{const a=apps.find(x=>x.pkg==e.target.value);if(a)dock.push(a);draw();};
async function load(){try{const s=await(await fetch('/'+PIN+'/state',{cache:'no-store'})).json();dock=s.dock;apps=s.apps;max=s.max;
  ['note','title','date'].forEach(k=>el(k).value=s[k]);el('yearly').checked=s.yearly;draw();el('save').disabled=false;show('ph','');}
  catch(e){show('ph','Couldn\'t reach the TV. Same Wi-Fi?','err');}}
el('save').onclick=async()=>{el('save').disabled=true;show('ph','Saving…');
  try{const r=await fetch('/'+PIN+'/save',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({note:el('note').value,title:el('title').value,date:el('date').value,yearly:el('yearly').checked,dock:dock.map(a=>a.pkg)})});
    const j=await r.json();show('ph',j.message,j.ok?'ok':'err');}catch(e){show('ph','Couldn\'t reach the TV. Same Wi-Fi?','err');}
  el('save').disabled=false;};
el('f').onchange=()=>{const file=el('f').files[0];el('f').value='';if(!file)return;
  if(!confirm('Replace the settings on this TV with the ones in this backup? Photos already on the TV stay.'))return;
  const x=new XMLHttpRequest();x.open('POST','/'+PIN+'/restore');x.setRequestHeader('Content-Type','application/octet-stream');
  x.upload.onprogress=e=>{if(e.lengthComputable){el('b').style.width=Math.round(e.loaded/e.total*100)+'%';show('rs','Sending '+Math.round(e.loaded/e.total*100)+'%…');}};
  x.onload=()=>{try{const j=JSON.parse(x.responseText);show('rs',j.message,j.ok?'ok':'err');if(j.ok)load();}catch(e){show('rs','Unexpected reply from the TV.','err');}};
  x.onerror=()=>show('rs','The connection was lost. Keep the TV on this screen and try again.','err');show('rs','Sending…');x.send(file);};
load();
</script></body></html>"""
