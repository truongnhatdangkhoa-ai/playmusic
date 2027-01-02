// Thử trang đã ghép bằng trình duyệt, giả phần Android. Chạy: node truyen-web/thu.mjs (cần playwright)
import { createRequire } from 'node:module';
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'; import os from 'node:os'; import assert from 'node:assert';
const { chromium } = createRequire(import.meta.url)('playwright');
const root = path.join(path.dirname(new URL(import.meta.url).pathname), '../app/src/main/assets/truyen');
const shots = process.env.SHOTS || ''; if (shots) fs.mkdirSync(shots, { recursive: true });
const mime = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.png': 'image/png', '.wasm': 'application/wasm' };
// như TruyenBridge: nen/... và phong/... lấy từ tài nguyên của app, theo bảng trong Scenes.kt
const kt = fs.readFileSync(path.join(root, '../../java/com/playmusic/app/ui/theme/Scenes.kt'), 'utf8');
const sceneFile = u => { const n = path.basename(u).replace(/\.\w+$/, ''), m = kt.match(new RegExp(`"${n}" to R\\.font\\.(\\w+)`)); return path.join(root, '../../res', u.startsWith('/nen/') ? `drawable-nodpi/nen_${n}.webp` : `font/${m ? m[1] : 'khong-co'}.ttf`) };
const srv = http.createServer((q, s) => { const u = decodeURI(q.url.split('?')[0]).replace(/\/$/, '/index.html'); const f = /^\/(nen|phong)\//.test(u) ? sceneFile(u) : path.join(root, u); if (!fs.existsSync(f)) { s.writeHead(404); return s.end() } s.writeHead(200, { 'content-type': mime[path.extname(f)] || 'application/octet-stream' }); fs.createReadStream(f).pipe(s) }).listen(0);
const b = await chromium.launchPersistentContext(fs.mkdtempSync(path.join(os.tmpdir(), 'truyen-')), { viewport: { width: 412, height: 820 }, deviceScaleFactor: 2 }); const ctx = b;  // lưu đĩa như WebView thật
const errs = [];
async function open() {
  const p = await ctx.newPage(); p.on('pageerror', e => errs.push(e.stack));
  await p.addInitScript(() => {
    const L = window.__log = []; window.__st = null; window.__say = []; window.__slow = 60;
    window.KyNative = {
      loadKv: () => localStorage.getItem('__kv') || '{}', saveKv(k, v) { const o = JSON.parse(localStorage.getItem('__kv') || '{}'); o[k] = v; localStorage.setItem('__kv', JSON.stringify(o)) },
      state: j => { window.__st = JSON.parse(j) }, books: (j, l) => { window.__books = JSON.parse(j); window.__last = l }, ready: () => { window.__ready = true },
      toast: m => L.push('toast:' + m), log: m => L.push('log:' + m), home: () => L.push('home'), openBg: () => L.push('openBg'), timer: m => L.push('timer:' + m),
      call(id, m, a) { a = JSON.parse(a); const ok = v => window.__ky.done(id, true, v);
        if (m.startsWith('piper')) { L.push(m); const F = window.__f ||= { size: 0, part: 0 };
          if (!localStorage.getItem('__hong')) return setTimeout(() => { const no = e => window.__ky.done(id, false, e);
            if (m === 'piperInfo') return ok({ size: F.size });
            if (m === 'piperPut') { const n = atob(a.data).length; F.part = a.first ? n : F.part + n; if (a.last) { if (F.part !== a.size) return no('chép thiếu (' + F.part + '/' + a.size + ')'); F.size = F.part } return ok({}) }
            if (m === 'piperDel') F.size = 0;
            if (m === 'piperOpen' && !F.size) return no('chưa có file giọng');
            if (m === 'piperRun') return ok({ pcm: btoa('\0'.repeat(22050)) }); ok({}) }, 15); const bad = (localStorage.getItem('__hong') || '').split(',').includes(m); return setTimeout(() => window.__ky.done(id, !bad, bad ? 'thử hỏng' : m === 'piperInfo' ? { size: 0 } : {}), 5) } if (m === 'ttsSpeak') { window.__say.push(a.text); setTimeout(ok, window.__slow) } else if (m === 'ttsVoices') setTimeout(() => ok({ voices: [{ voiceURI: 'vi1', name: 'vi-vn-x', lang: 'vi-VN' }] }), 10); else if (m === 'saveOpen' || m === 'saveChunk' || m === 'saveClose') { L.push(m); if (m === 'saveChunk') (window.__bak ||= []).push(a.data); setTimeout(ok, 5) } else setTimeout(ok, 5) }
    };
  });
  await p.goto('http://localhost:' + srv.address().port + '/'); await p.waitForFunction(() => window.__ready); return p;
}
const wait = (p, f, a) => p.waitForFunction(f, a, { timeout: 5000 });
const shot = async (p, n) => { if (shots) await p.screenshot({ path: `${shots}/${n}.png` }) };
const ok = m => console.log('OK   ' + m);
let p = await open();
await p.evaluate(() => KY.look({ dark: true, bg: '#101014', ink: '#ffffff', mut: '#a5a5b2', card: '#252532', line: '#33333f' }));
await wait(p, () => window.__books?.length === 2); ok('tủ truyện báo về app');
await p.evaluate(() => KY.play()); await wait(p, () => __st.playing && __st.cur.si >= 2); ok('bấm phát từ Trang chủ: đọc truyện đầu');
await p.evaluate(() => { __slow = 300 }); await shot(p, 'doc');
await p.click('#back'); const n0 = await p.evaluate(() => __say.length); await wait(p, n => __say.length > n + 1 && __st.playing && !__st.reader, n0); ok('về tủ truyện vẫn đọc tiếp');
await p.waitForTimeout(300); await shot(p, 'tu');
const si = await p.evaluate(() => __st.cur.si); await p.click('[data-open="den"]'); assert(await p.evaluate(s => __st.reader && __st.playing && (__st.cur.ch > 1 || __st.cur.si >= s), si)); ok('mở lại truyện đang nghe: không đọc lại từ đầu');
await p.click('#kBg'); assert(await p.evaluate(() => __log.includes('openBg'))); ok('nút Nhạc nền');
await p.evaluate(() => KY.bg('Yêu thích')); await p.click('#openSet'); await p.click('#timers [data-t="15"]'); assert(await p.evaluate(() => __log.at(-1) === 'timer:15')); ok('hẹn giờ báo về app'); await shot(p, 'caidat');
assert.equal(await p.evaluate(() => KY.back()), true); assert.equal(await p.evaluate(() => KY.back()), true); assert.equal(await p.evaluate(() => KY.back()), false); ok('nút Back: đóng bảng, về tủ, ra Trang chủ');
await p.evaluate(() => KY.pause()); const c = await p.evaluate(() => __say.length); await p.waitForTimeout(700); assert.equal(await p.evaluate(() => __say.length), c); assert.equal(await p.evaluate(() => __st.playing), false); ok('tạm dừng');
// thêm truyện dài, mở lại app, đọc tiếp đúng chỗ
const txt = Array.from({ length: 30 }, (_, i) => `Chương ${i + 1}: Thử ${i + 1}\nĐây là câu một của chương ${i + 1}. Đây là câu hai. Đây là câu ba.\n`).join('\n');
await p.click('#kAdd2'); await p.setInputFiles('#addFile', { name: 'Kiếm khách.txt', mimeType: 'text/plain', buffer: Buffer.from(txt) });
await wait(p, () => window.__books?.length === 3 && __books[2].chs === 30); ok('thêm truyện từ file TXT');
await p.evaluate(() => KY.open(__books[2].id)); await p.evaluate(() => KY.nextCh()); await p.waitForTimeout(200); await p.evaluate(() => KY.next()); await wait(p, () => __st.cur.ch === 2 && __st.cur.si === 1);
await p.evaluate(() => KY.backup()); await wait(p, () => __log.includes('saveClose')); ok('sao lưu truyện');
const bak = Buffer.concat((await p.evaluate(() => __bak)).map(x => Buffer.from(x, 'base64')));
await p.close(); p = await open(); await wait(p, () => window.__last && __books.length === 3); await p.evaluate(() => KY.play());
await wait(p, () => __st.playing && __st.cur.title === 'Kiếm khách'); assert(await p.evaluate(() => __st.cur.ch === 2 && __say[0] === 'Đây là câu hai.'), await p.evaluate(() => __say[0])); ok('mở lại app: đọc tiếp đúng câu, truyện dài');
await p.evaluate(() => KY.lib()); await p.click('.kb:nth-child(3) [data-kmenu]'); await shot(p, 'menu'); await p.click('[data-del]'); await p.click('[data-del]'); await wait(p, () => __books.length === 2 && !__st.playing && !__st.cur); ok('xoá truyện đang nghe thì dừng');
await p.click('#kSet'); await p.setInputFiles('#bkFile', { name: 'cu.dtbak', mimeType: 'application/octet-stream', buffer: bak }); await wait(p, () => __books.length === 3 && __last === __books[2].id);
await p.evaluate(() => KY.play()); await wait(p, () => __st.playing && __st.cur.ch === 2 && __say.at(-1).startsWith('Đây là câu')); ok('khôi phục file .dtbak: đủ truyện, đúng chỗ đang đọc'); await p.evaluate(() => { KY.pause(); KY.lib() });
await p.click('[data-open="meo"]'); await p.waitForTimeout(200); await p.emulateMedia({ colorScheme: 'light' }); await p.evaluate(() => KY.look({ dark: false, bg: '#fcf9ff', ink: '#17151f', mut: '#5e5c6e', card: '#f8f2ff', line: '#e0d0f0' })); await shot(p, 'sang');
// 10 phong cách có hình nền: màu, font, dải hình đầu trang; chọn nền Giấy thì thôi theo app
for (const b of kt.split('AppStyle("').slice(1)) {
  const hx = x => '#' + x.slice(4).toLowerCase(), cs = b.match(/0xFF[0-9A-F]{6}/g).map(hx), g = k => (b.match(new RegExp(k + ' = c\\(0x(\\w{8})')) || [])[1], key = b.match(/Scene\("(\w+)"/)[1], light = /Scene\("\w+", true/.test(b);
  await p.evaluate(v => KY.look(v), { dark: !light, bg: '#' + b.split('\n')[1].match(/c\(0x\w{8}\)|Color\.White/g)[3].replace('Color.White', 'c(0xFFFFFFFF)').slice(6, 12), ink: light ? '#1d2827' : '#ffffff', mut: '#888888', card: '#8884', line: '#8888',
    scene: { img: key, top: 0, deep: '#' + g('bar').slice(2), ondeep: g('onBar') ? '#' + g('onBar').slice(2) : '#ffffff', acc: cs[0], onacc: '#111111', accd: cs[0], hl: '#' + g('mark').slice(2), pill: '#ffffffc0', head: b.match(/headFile = "([\w-]+)"/)[1], body: b.match(/bodyFile = "([\w-]+)"/)[1] } });
  await p.evaluate(() => document.fonts.ready);
  const r = await p.evaluate(async k => { const f = [...document.fonts].filter(x => /^k(Head|Body)$/.test(x.family)).map(x => x.status); const i = new Image(); i.src = 'nen/' + k + '.webp'; await i.decode(); return [f.length === 2 && f.every(x => x === 'loaded'), i.width, __st.scene, getComputedStyle(document.querySelector('#reader .top')).backgroundImage.includes('nen/' + k)] }, key);
  assert.deepEqual(r, [true, 1080, true, true], key + JSON.stringify(r)); await shot(p, 'phong-cach-' + key);
}
await p.click('#openSet'); await p.click('[data-th="paper"]'); assert.deepEqual(await p.evaluate(() => [__st.scene, getComputedStyle(document.querySelector('#reader .top')).backgroundImage]), [false, 'none']);
await p.click('[data-th="auto"]'); assert(await p.evaluate(() => __st.scene)); await p.evaluate(() => KY.back());
await p.evaluate(() => KY.look({ dark: false, bg: '#fcf9ff', ink: '#17151f', mut: '#5e5c6e', card: '#f8f2ff', line: '#e0d0f0' })); assert(!(await p.evaluate(() => __st.scene))); ok('phong cách có hình nền: đủ font và hình, nền Giấy vẫn chọn riêng được, về màu thường được');
// giọng Piper: bộ đọc của máy hỏng lúc mở, hoặc hỏng lúc tạo tiếng, thì tự đọc bằng bộ dự phòng trong trang
const voice = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../../app-doc-truyen/voices/ngochuyennew.onnx');
if (fs.existsSync(voice)) {
  await ctx.route('https://huggingface.co/**', r => r.fulfill({ path: r.request().url().endsWith('.json') ? voice + '.json' : voice, headers: { 'access-control-allow-origin': '*' } }));
  await p.click('#openSet'); await p.click('[data-en="piper"]'); await p.click('.prow .on[data-pdl="ngochuyennew"]');
  await p.waitForFunction(() => /Đang dùng giọng/.test(document.querySelector('#pStatus').textContent), null, { timeout: 30000 });
  // mở app, mở truyện rồi bấm Nghe ngay khi giọng đang được chép vào máy: chỉ chép một lần, không hỏng
  await p.close(); p = await open(); await p.evaluate(() => KY.open('den')); await p.waitForTimeout(300); await p.click('#play'); await p.waitForTimeout(700); await p.evaluate(() => { KY.pause(); KY.play() });
  const s1 = await p.evaluate(() => __st.cur.ch * 1000 + __st.cur.si); await p.waitForFunction(s => __st.playing && __st.cur.ch * 1000 + __st.cur.si > s, s1, { timeout: 30000 });
  assert.deepEqual(await p.evaluate(() => [__log.filter(x => x === 'piperOpen').length, __log.filter(x => x.startsWith('log:'))]), [1, []]); ok('giọng Piper: bấm Nghe khi đang chép giọng vẫn đọc bằng bộ đọc của máy');
  for (const bad of ['piperOpen', 'piperRun', 'piperPut']) {
    await p.evaluate(x => localStorage.setItem('__hong', x), bad); await p.close(); p = await open();
    await p.evaluate(() => KY.open('meo')); await p.waitForTimeout(bad === 'piperPut' ? 0 : 1500); await p.click('#play');
    const t0 = Date.now(), s0 = await p.evaluate(() => __st.cur.ch * 1000 + __st.cur.si); await p.waitForFunction(s => __st.playing && __st.cur.ch * 1000 + __st.cur.si > s, s0, { timeout: 60000 }).catch(async e => { console.log(await p.evaluate(() => JSON.stringify([__log, __st]))); throw e });
    assert(!(await p.evaluate(() => __log.some(x => x.startsWith('toast:Không')))));
    await p.evaluate(() => KY.pause()); await p.click('#openSet'); const t = await p.textContent('#pStatus'); assert(/dự phòng/.test(t), t); await shot(p, 'du-phong');
    ok(`giọng Piper khi ${bad} hỏng: vẫn đọc, sang câu sau ${Math.round((Date.now() - t0) / 1000)}s`);
  }
  console.log('     ' + await p.textContent('#pStatus'));
}
assert.deepEqual(errs, []); ok('không có lỗi trang');
await b.close(); srv.close();
