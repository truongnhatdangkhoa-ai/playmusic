
/* ======== phần của app Kỳ Kỳ: chèn vào cuối mã của trang nên dùng được mọi biến của trang ======== */
if(window.KyNative){
const K=window.KyNative;
const KC={den:1,meo:1};                                  /* truyện mẫu có ảnh bìa vẽ sẵn */
const readerOn=()=>!$('#reader').hidden;
const bookOf=s=>{const g=progress(s);return {id:s.id,title:s.title,by:s.by||'',color:s.color||'#0f3b46',pct:g.pct,note:g.txt,ch:(pos[s.id]?.c||0)+1,chs:s.chapters.length,ct:s.chapters[pos[s.id]?.c||0]?.t||''}};

/* ---- phong cách có hình nền của app: màu, font, dải hình ở đầu trang đọc. Người đọc chọn nền Sáng, Giấy, Tối thì thôi theo app ---- */
let kSc=null;
const kSceneOn=()=>!!kSc&&prefs.theme==='auto';
function kSceneMark(){const c=document.documentElement.classList;c.toggle('kscene',kSceneOn());c.toggle('kband',kSceneOn()&&!!kSc.img)}
function kScene(v){
  kSc=v||null;let s=$('#kScene');if(!s){s=document.createElement('style');s.id='kScene';document.head.appendChild(s)}
  s.textContent=v?`@font-face{font-family:kHead;src:url(phong/${v.head}.ttf);font-weight:100 900}@font-face{font-family:kBody;src:url(phong/${v.body}.ttf)}
:root.kscene{--deep:${v.deep};--ondeep:${v.ondeep};--acc:${v.acc};--onacc:${v.onacc};--accd:${v.accd};--hl:${v.hl};--pill:${v.pill}}
:root.kband .reader .top{background:url(nen/${v.img}.webp) 0 -${v.top}px/100vw auto}`:'';
  kSceneMark();
}
{const o=applyLook;applyLook=function(){o();kSceneMark();kState()}}

/* ---- báo trạng thái về app: đang đọc câu nào, tủ truyện có gì ---- */
let kLast='',kLib='',kT=null,kReady=false;
function kState(){
  const s=cur?Object.assign(bookOf(cur),{ch:ch+1,ct:cur.chapters[ch]?.t||'',si,n:sents.length}):null;
  const j=JSON.stringify({playing,reader:readerOn(),bg:getComputedStyle(readerOn()?$('#reader'):document.body).backgroundColor,scene:kSceneOn(),cur:s});
  if(j!==kLast){kLast=j;K.state(j)}
}
function kBooks(){clearTimeout(kT);kT=setTimeout(()=>{if(!kReady)return;const j=JSON.stringify(all().map(bookOf));if(j!==kLib){kLib=j;K.books(j,last&&find(last)?last:'')}},150)}
{const o=ui;ui=function(){o();kState()}}
{const o=mark;mark=function(){o();kState();kBooks()}}
{const o=toast;toast=function(m){o(m);K.toast(String(m))}}

/* ---- tủ truyện theo mẫu của app ---- */
const IC={back:'<path d="M15 5l-7 7 7 7"/>',plus:'<path d="M12 5v14M5 12h14"/>',cloud:'<path d="M7 18h10a4 4 0 0 0 .6-7.96A6 6 0 0 0 6.1 11.1 3.5 3.5 0 0 0 7 18z"/>',
  set:'<path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2.5"/><circle cx="10" cy="17" r="2.5"/>',
  book:'<path d="M12 6.5C10 5 7 4.7 4 5v13c3-.3 6 0 8 1.5 2-1.5 5-1.8 8-1.5V5c-3-.3-6 0-8 1.5zM12 6.5v13"/>',
  more:'<path d="M12 5.5h.01M12 12h.01M12 18.5h.01" stroke-width="3"/>',note:'<path d="M9 18V6l11-2v12"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="17.5" cy="16" r="2.5"/>'};
const ic=n=>'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round">'+IC[n]+'</svg>';
const kCover=s=>KC[s.id]?`<div class="kc" style="background:url(bia/${s.id}.png) center/cover"></div>`:`<div class="kc" style="background:${esc(s.color)}"><i></i><span>${esc(s.title)}</span></div>`;
$('#lib').insertAdjacentHTML('afterbegin',`<header class="ktop"><button class="ib" id="kHome" aria-label="Về Trang chủ">${ic('back')}</button><h1>Tủ truyện</h1>
  <button class="ib" id="kSet" aria-label="Cài đặt truyện">${ic('set')}</button><button class="ib" id="kAdd" aria-label="Thêm truyện">${ic('plus')}</button></header><div class="khero" id="khero"></div>`);
$('#books').insertAdjacentHTML('afterend',`<div class="kbtns"><button id="kAdd2">${ic('plus')}Thêm truyện</button><button id="kKho">${ic('cloud')}Kho trên Drive</button></div>`);
$('#lib .lib h2').textContent='Truyện của bạn';
$('#lib .lib .note').remove();
$('#kHome').onclick=()=>K.home();
$('#kSet').onclick=()=>$('#libSet').click();
$('#kAdd').onclick=$('#kAdd2').onclick=()=>openSheet('#addSheet');
$('#kKho').onclick=()=>$('#khoOpen').click();
let kMenu=null;
renderLib=function(){
  const ls=last&&find(last);
  $('#khero').innerHTML=ls?`${kCover(ls)}<div><b>${esc(ls.title)}</b><small>${esc(ls.chapters[pos[ls.id]?.c||0]?.t||'')}</small><button class="kgo">${ic('book')}Đọc tiếp</button></div>`:'';
  $('#khero').hidden=!ls;
  $('#books').innerHTML=all().map(s=>{const g=progress(s),p=pos[s.id];return `<div class="kb"><button class="kbm" data-open="${esc(s.id)}">${kCover(s)}<div><b>${esc(s.title)}</b><small>${s.loading||!p?esc(g.txt):'Chương '+(p.c+1).toLocaleString('vi-VN')+' / '+s.chapters.length.toLocaleString('vi-VN')}</small>
    <div class="bar"><span style="width:${g.pct}%"></span></div></div></button><button class="ib" data-kmenu="${esc(s.id)}" aria-label="Tùy chọn ${esc(s.title)}">${ic('more')}</button>
    ${kMenu===s.id?`<div class="kmenu">${p?`<button class="chip" data-restart="${esc(s.id)}">Đọc lại từ đầu</button>`:''}<button class="chip" data-del="${esc(s.id)}">Xoá truyện</button></div>`:''}</div>`}).join('');
  /* truyện đang mở vừa bị xoá: dừng đọc */
  if(cur&&!find(cur.id)){stop();cur=null;kState()}
  kBooks();
};
$('#khero').addEventListener('click',()=>$('#resume').click());
$('#books').addEventListener('click',e=>{const b=e.target.closest('[data-kmenu]');if(!b)return;kMenu=kMenu===b.dataset.kmenu?null:b.dataset.kmenu;delArm=null;renderLib()});

/* ---- về tủ truyện mà vẫn nghe tiếp; mở lại đúng truyện đang nghe thì không đọc lại từ đầu câu ---- */
{const o=openStory;openStory=function(id,c,s){
  if(cur&&cur.id===id&&playing&&c===ch){$('#lib').hidden=true;$('#reader').hidden=false;requestAnimationFrame(()=>scrollToSent(false));kState();return}
  if(playing)stop();
  o(id,c,s);kState();
}}
{const o=scrollToSent;scrollToSent=function(x){if(readerOn())o(x)}}
$('#back').addEventListener('click',()=>kState());

/* ---- giọng Piper: bộ đọc của máy hỏng thì chép lại giọng rồi thử tiếp, vẫn hỏng thì tự sang bộ đọc dự phòng trong trang ---- */
{const o=natOpen;natOpen=async function(v,blob){
  try{return await o(v,blob)}catch(e){
    K.log('mở giọng hỏng, chép lại: '+(e&&e.message||e));
    /* chỉ chép lại khi file giọng gốc còn đọc được, kẻo xoá mất bản duy nhất */
    try{await blob.slice(0,1024).arrayBuffer();await blob.slice(-1024).arrayBuffer()}catch(x){throw new Error('file giọng trên máy bị hỏng, hãy xoá giọng rồi tải lại')}
    await NAT.piperDel({id:v.id});
    try{return await o(v,blob)}catch(e2){K.log('bộ đọc của máy không chạy: '+(e2&&e2.message||e2));throw e2}
  }
}}
{const o=pSynth1;pSynth1=async function(text){
  const nat=P.nat;
  try{return await o(text)}catch(e){
    if(!nat||!P.noNat)throw e;                            /* không phải lỗi của bộ đọc của máy */
    P.natErr=String(e&&e.message||e).replace(/\. Bấm Nghe lại.*$/,'');K.log('tạo tiếng hỏng, sang dự phòng: '+P.natErr);
    await ensurePiper();renderPiper();return o(text);
  }
}}
{const o=setPS;setPS=function(m){o(P.noNat&&/^Đang dùng giọng/.test(m)?m+' Đang chạy bằng bộ đọc dự phòng, tạo tiếng chậm hơn. Lý do: '+P.natErr:m)}}
/* trang gốc nạp giọng hai lượt chồng nhau khi bấm Nghe lúc đang nạp ngầm: hai lượt chép xen vào một file nên hỏng cả hai.
   Ở đây mỗi lúc chỉ một lượt nạp, ai gọi thêm thì chờ chung lượt đó */
{const o=ensurePiper;let job=null;ensurePiper=function(){
  const v=curVoice(),id=v&&v.id;
  if(job&&job.id===id)return job.p;
  const prev=job?job.p.catch(()=>{}):Promise.resolve(),me={id};job=me;
  me.p=prev.then(async()=>{const n=P.noNat;await o();if(P.noNat&&!n)renderPiper()}).finally(()=>{if(job===me)job=null});
  return me.p;
}}

/* ---- nút Nhạc nền trên thanh nghe ---- */
$('.pinfo').insertAdjacentHTML('beforeend',`<button id="kBg">${ic('note')}<span>Nhạc nền</span></button>`);
$('#kBg').onclick=()=>K.openBg();

/* ---- hẹn giờ chung với nhạc: đặt ở đâu thì nơi kia cũng thấy ---- */
const kTimer=setTimer;
setTimer=function(m){kTimer(m);K.timer(m)};

/* ---- app gọi vào trang ---- */
/* chương của truyện dài mở chậm một nhịp: chờ có chữ rồi mới đọc */
async function kPlay(){if(!cur)kOpen((last&&find(last)||all()[0]||{}).id);for(let i=0;i<60&&cur&&cur.lazy&&!cur.chapters[ch].p;i++)await new Promise(r=>setTimeout(r,50));if(cur&&!playing)$('#play').click()}
function kOpen(id){if(!id||!find(id))return;if(cur&&cur.id===id){openStory(id,ch,si);return}const p=pos[id]||{c:0,s:0};openStory(id,p.c,p.s)}
window.KY={
  play:()=>{kPlay()},
  pause(){if(playing)stop()},
  open(id){closeSheet();kOpen(id||last)},
  lib(){closeSheet();if(readerOn())goLib();kState()},
  next(){if(cur)$('#nextS').click()},prev(){if(cur)$('#prevS').click()},
  nextCh(){if(cur)$('#nextCh').click()},prevCh(){if(cur)$('#prevCh').click()},
  seek(v){if(!cur)return;const sk=$('#seek');sk.value=String(Math.max(0,Math.min(Number(sk.max)||0,v)));sk.dispatchEvent(new Event('change'))},
  /* nút Back của máy: đóng bảng, rồi về tủ truyện; không còn gì để lùi thì trả về false */
  back(){const p=[...document.querySelectorAll('.pop')].find(x=>!x.hidden);if(p){p.hidden=true;return true}if(openId){closeSheet();return true}if(readerOn()){goLib();kState();return true}return false},
  /* quay lại màn hình truyện: kéo tới câu đang đọc */
  shown(){if(readerOn())requestAnimationFrame(()=>scrollToSent(false))},
  look(v){let s=$('#kLook');if(!s){s=document.createElement('style');s.id='kLook';document.head.appendChild(s)}
    s.textContent=`:root:not([data-theme]){color-scheme:${v.dark?'dark':'light'};--bg:${v.bg};--ink:${v.ink};--mut:${v.mut};--card:${v.card};--line:${v.line};${v.dark?"--deep:#0a2a32;--accd:#ffc76b;--hl:#4a3a1c":""}}`;kScene(v.scene);kState()},
  timer:kTimer,
  bg(t){$('#kBg span').textContent=t},
  settings(){$('#libSet').click()},
  backup(){$('#bkSave').click()},
};
kTimer(0);renderLib();
kCustom.then(()=>{kReady=true;renderLib();kState();K.ready()});
}
