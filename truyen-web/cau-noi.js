/* Cầu nối giữa trang đọc truyện và app Kỳ Kỳ (Kotlin: truyen/Truyen.kt). Chạy trước mọi mã của trang.
   Trang vốn chạy trong Capacitor nên ở đây dựng lại đúng những phần Capacitor mà trang dùng. */
(function(){
  const N=window.KyNative;if(!N)return;
  /* gọi hàm của app, nhận kết quả sau */
  let seq=0;const wait=new Map();
  const call=(m,a)=>new Promise((res,rej)=>{const id=++seq;wait.set(id,[res,rej]);N.call(id,m,JSON.stringify(a||{}))});
  window.__ky={done(id,ok,v){const w=wait.get(id);if(!w)return;wait.delete(id);ok?w[0](v||{}):w[1](new Error(String(v)))}};
  const plug=names=>{const o={};for(const n of names)o[n]=a=>call(n,a);return o};
  const DT=plug(['piperInfo','piperPut','piperOpen','piperRun','piperDel','saveOpen','saveChunk','saveClose']);
  window.Capacitor={isNativePlatform:()=>true,Plugins:{DocTruyen:DT}};

  /* chỗ đang đọc được ghi thêm một bản vào bộ nhớ app, phòng khi app bị tắt đột ngột */
  const KV=new Set(['dt_pos','dt_last','dt_prefs']);
  try{const v=JSON.parse(N.loadKv());for(const k in v)if(KV.has(k))localStorage.setItem(k,v[k])}catch(e){}
  const set=Storage.prototype.setItem;
  Storage.prototype.setItem=function(k,v){set.call(this,k,v);if(this===window.localStorage&&KV.has(k))N.saveKv(k,String(v))};

  /* speechSynthesis: WebView không có sẵn, dùng bộ đọc của Android */
  let voices=[],sq=0;
  const synth={
    speaking:false,pending:false,paused:false,onvoiceschanged:null,
    getVoices:()=>voices,
    speak(u){
      const id=++sq;synth.speaking=true;
      const end=(f,e)=>{if(id!==sq)return;synth.speaking=false;try{f&&f.call(u,Object.assign({utterance:u},e))}catch(x){console.error(x)}};
      call('ttsSpeak',{text:String(u.text||''),lang:u.lang||'vi-VN',rate:u.rate||1,voice:u.voice?u.voice.voiceURI:''})
        .then(()=>end(u.onend),err=>end(u.onerror,{error:String(err&&err.message||'synthesis-failed')}));
    },
    cancel(){sq++;synth.speaking=false;call('ttsStop')},
    pause(){synth.cancel()},resume(){},addEventListener(){},removeEventListener(){}
  };
  Object.defineProperty(window,'speechSynthesis',{value:synth,configurable:true,writable:true});
  window.SpeechSynthesisUtterance=function(t){this.text=t||'';this.lang='vi-VN';this.rate=1;this.voice=null;this.onend=this.onerror=null};
  call('ttsVoices').then(r=>{voices=r.voices||[];if(synth.onvoiceschanged)synth.onvoiceschanged()}).catch(()=>{});
})();
