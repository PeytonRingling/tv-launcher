// Checks the phone page's encryption (Seal.JS in Seal.kt) against SealTest's vector and Node's own SHA-256. Run: node tools/check-seal.js
const fs = require('fs'), path = require('path'), crypto = require('crypto'), assert = require('assert');
const src = f => fs.readFileSync(path.join(__dirname, '../app/src', f), 'utf8');
const js = src('main/java/com/peyton/tvlauncher/Seal.kt').match(/const val JS = """([\s\S]*?)"""/)[1];
const vector = src('test/java/com/peyton/tvlauncher/SealTest.kt').match(/VECTOR = "([^"]+)"/)[1];
const load = hash => new Function('location', 'crypto', js + ';return {sha,seal,SAFE};')({ hash }, crypto.webcrypto);
const bytes = (n, f) => Uint8Array.from({ length: n }, (_, i) => f(i));
const p = load('#' + Buffer.from(bytes(16, i => i)).toString('base64url'));
for (let n = 0; n < 200; n++) assert.strictEqual(Buffer.from(p.sha(bytes(n, i => i * 7 + n))).toString('hex'), crypto.createHash('sha256').update(bytes(n, i => i * 7 + n)).digest('hex'));
const text = 'https://example.com/caf\u00e9/basic.ics?token=0123456789abcdef';
assert.strictEqual(p.seal('calendar', text, bytes(16, i => 100 + i)), vector);
assert.notStrictEqual(p.seal('calendar', text), p.seal('calendar', text));
assert.strictEqual(p.seal('calendar', ''), '');
for (const h of ['', '#', '#AAAA', '#***']) { const q = load(h); assert.strictEqual(q.seal('key', text), text); assert.ok(q.SAFE.startsWith('Not encrypted')); }
console.log('Seal OK');
