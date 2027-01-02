// nền minh hoạ 390x844
let s=7; const R=(a=1,b=0)=>{s=(s*16807)%2147483647;return b+(a-b)*(s/2147483647)};
const f=n=>+n.toFixed(1), rep=(n,g)=>Array.from({length:n},(_,i)=>g(i)).join('');
const seed=n=>{s=n};
const note=(x,y,k,c,o=1,r=0)=>`<g transform="translate(${f(x)} ${f(y)}) rotate(${r}) scale(${k})" fill="${c}" opacity="${o}"><ellipse cx="0" cy="20" rx="6.5" ry="4.8" transform="rotate(-20 0 20)"/><rect x="4.4" y="-8" width="2.6" height="28"/><path d="M4.4-8c3 7 12 7 10 18 0-7-7-8-10-9z"/></g>`;
const note2=(x,y,k,c,o=1,r=0)=>`<g transform="translate(${f(x)} ${f(y)}) rotate(${r}) scale(${k})" fill="${c}" opacity="${o}"><ellipse cx="0" cy="20" rx="6.5" ry="4.8" transform="rotate(-20 0 20)"/><ellipse cx="20" cy="16" rx="6.5" ry="4.8" transform="rotate(-20 20 16)"/><path d="M4.2-6 26.8-10.500V16h-2.600V-3L6.800.5V20H4.200z"/></g>`;
const book=(x,y,k,a,b,o=1,r=0)=>`<g transform="translate(${x} ${y}) rotate(${r}) scale(${k})" opacity="${o}"><path d="M0 6C-12-4-30-4-40 1V34C-30 29-12 29 0 38 12 29 30 29 40 34V1C30-4 12-4 0 6z" fill="${a}"/><path d="M0 6V38M-32 9q14-4 25 3M-32 17q14-4 25 3M32 9q-14-4-25 3M32 17q-14-4-25 3" stroke="${b}" stroke-width="2" fill="none"/></g>`;
const ridge=(y,a,c,n=6,o=1)=>{let d=`M0 844V${f(y+R(a,-a))}`;const w=390/n;for(let i=0;i<n;i++){const x=i*w;d+=`Q${f(x+w/2)} ${f(y-a*1.6+R(a,-a))} ${f(x+w)} ${f(y+R(a,-a))}`}return `<path d="${d}V844z" fill="${c}" opacity="${o}"/>`};
const lg=(id,...c)=>`<linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1">${c.map((k,i)=>`<stop offset="${f(i/(c.length-1))}" stop-color="${k}"/>`).join('')}</linearGradient>`;
const rg=(id,a,o=1)=>`<radialGradient id="${id}"><stop offset="0" stop-color="${a}" stop-opacity="${o}"/><stop offset="1" stop-color="${a}" stop-opacity="0"/></radialGradient>`;
const full=c=>`<rect width="390" height="844" fill="${c}"/>`;
const pine=(x,y,h,c)=>`<path d="M${f(x)} ${f(y-h)}l${f(h*.2)} ${f(h*.38)}h-${f(h*.08)}l${f(h*.16)} ${f(h*.3)}h-${f(h*.1)}l${f(h*.16)} ${f(h*.32)}h-${f(h*.68)}l${f(h*.16)}-${f(h*.32)}h-${f(h*.1)}l${f(h*.16)}-${f(h*.3)}h-${f(h*.08)}z" fill="${c}"/>`;
const B={
dem(){seed(11);return `<defs>${lg('g','#0b1440','#1d2c72','#4b4a9c','#8c6fb0')}${rg('m','#ffe9b0',.5)}</defs>${full('url(#g)')}
${rep(80,()=>`<circle cx="${f(R(390))}" cy="${f(R(520))}" r="${f(R(1.7,.5))}" fill="#fff" opacity="${f(R(1,.3))}"/>`)}
<path d="M-20 360C80 250 190 400 410 210" stroke="#ffe3a0" stroke-opacity=".5" fill="none"/><path d="M-20 374C80 264 190 414 410 224" stroke="#ffe3a0" stroke-opacity=".5" fill="none"/><path d="M-20 388C80 278 190 428 410 238" stroke="#ffe3a0" stroke-opacity=".5" fill="none"/>
${note(30,300,1,'#ffe3a0')}${note2(336,110,.95,'#ffe3a0')}${note(352,330,.8,'#ffe3a0',.8)}
${ridge(560,34,'#38408c',4)}${ridge(640,30,'#252e70',5)}${ridge(740,20,'#151c4e',4)}`},
muc(){seed(23);return `<defs>${lg('g','#e4e8e2','#d3dad5','#eceee8')}${lg('a','#4b5c5e','#d3dad5')}${lg('b','#2b3a3d','#b5c1be')}</defs>${full('url(#g)')}
<circle cx="316" cy="118" r="44" fill="#c8402f" opacity=".92"/>
<path d="M0 330Q30 250 62 200 84 165 98 212 120 262 150 250 185 226 206 282 240 340 290 300 330 262 352 286 372 300 390 292V844H0z" fill="url(#a)" opacity=".5"/>
<path d="M0 420Q40 380 66 330 84 300 104 346 140 410 190 400 250 380 292 330 318 296 340 342 366 390 390 372V844H0z" fill="url(#b)" opacity=".5"/>
<path d="M-10 384q60-14 130 0t150-4 130 2v14q-70 10-140 2t-140 4-130-2z" fill="#eef1ec" opacity=".75"/>
<g stroke="#26302f" fill="none" stroke-width="2" stroke-linecap="round"><path d="M176 92q8-9 14 0 7-9 15-1M214 112q6-7 11 0 6-7 11 0M150 120q5-5 8 0 5-5 9 0"/></g>
<g stroke="#26302f" stroke-linecap="round" fill="none"><path d="M-6 250C10 190 8 120 34 60" stroke-width="7"/><path d="M14 168Q50 140 74 148M20 120Q46 92 82 96M6 210Q34 200 52 206" stroke-width="3"/></g>
<g fill="#c8402f">${[[74,148],[82,96],[56,142],[60,97],[52,206],[36,60],[44,106],[34,202]].map(p=>`<circle cx="${p[0]}" cy="${p[1]}" r="5"/>`).join('')}</g>
<path d="M0 760Q100 720 200 756T390 740V844H0z" fill="#9fafab" opacity=".6"/><path d="M0 800Q120 770 240 800T390 790V844H0z" fill="#5f7371" opacity=".5"/>`},
cassette(){return `${full('#f2b632')}
${['#e2702a','#c6402b','#7c2438','#1f5c63'].map((c,i)=>`<path d="M${-40+i*26} -10V${300-i*26}A${190-i*26} ${190-i*26} 0 0 0 ${150} ${490-i*52}H400" stroke="${c}" stroke-width="26" fill="none"/>`).join('')}
<circle cx="338" cy="92" r="60" fill="#fbe3a2"/>
<path d="M0 640L390 560V844H0z" fill="#e2702a"/><path d="M0 700L390 620V844H0z" fill="#c6402b"/><path d="M0 760L390 680V844H0z" fill="#7c2438"/>`},
neon(){return `<defs>${lg('g','#12022f','#3a0a5e','#a3175f')}${lg('sun','#ffe14d','#ff5f6d','#ff2e93')}${rg('r','#ff2e93',.55)}</defs>${full('#12022f')}<rect width="390" height="470" fill="url(#g)"/>
<circle cx="195" cy="330" r="220" fill="url(#r)"/><circle cx="195" cy="300" r="150" fill="url(#sun)"/>${rep(8,i=>`<rect x="40" y="${300+i*19}" width="310" height="${3+i*1.6}" fill="#5e0f5f"/>`)}
<g fill="#1a0538">${[[0,70,44],[40,110,30],[66,52,36],[98,92,26],[262,80,30],[288,126,32],[318,64,34],[350,100,40]].map(([x,h,w])=>`<rect x="${x}" y="${470-h}" width="${w}" height="${h}"/>`).join('')}</g>
<g fill="#35f2ff">${[[10,420],[24,438],[50,380],[50,404],[76,436],[106,396],[270,410],[298,364],[298,390],[330,424],[362,390],[374,414]].map(([x,y])=>`<rect x="${x}" y="${y}" width="6" height="8"/>`).join('')}</g>
<rect y="470" width="390" height="374" fill="#170339"/><g stroke="#ff2e93" stroke-opacity=".75" stroke-width="1.5">${rep(10,i=>`<path d="M0 ${f(470+374*Math.pow(i/10,2))}H390"/>`)}${rep(17,i=>`<path d="M${195+(i-8)*16} 470L${195+(i-8)*92} 844"/>`)}</g>
${rep(30,i=>`<circle cx="${(i*83)%390}" cy="${(i*47)%200}" r="1.1" fill="#fff"/>`)}`},
song(){let w=(y,a,c,o,k)=>`<path d="M0 ${y}${rep(6,i=>`q32.5 ${(i%2?1:-1)*a} 65 0`)}V844H0z" fill="${c}" opacity="${o}"/>`;return `${full('#f4f9ff')}${rep(34,i=>{const h=30+150*Math.abs(Math.sin(i*.55)*Math.cos(i*.21));return `<rect x="${3+i*11.4}" y="${f(190-h/2)}" width="6" height="${f(h)}" rx="3" fill="${i%3?'#cfe3ff':'#a9ccff'}"/>`})}
${w(440,40,'#d9eaff',1)}${w(560,46,'#b9d8ff',1)}${w(690,40,'#8fc0ff',1)}`},
may(){seed(5);const cl=(x,y,k,o=1)=>`<g transform="translate(${x} ${y}) scale(${k})" fill="#fff" opacity="${o}"><circle cx="0" cy="0" r="22"/><circle cx="26" cy="-12" r="28"/><circle cx="58" cy="-2" r="24"/><rect x="-22" y="-2" width="104" height="24" rx="12"/></g>`;const fl=(x,y,k,c)=>`<g transform="translate(${x} ${y}) scale(${k})">${rep(5,i=>`<ellipse cx="0" cy="-9" rx="6" ry="9" fill="${c}" transform="rotate(${i*72})"/>`)}<circle r="4" fill="#ffd95e"/></g>`;return `<defs>${lg('g','#ffc9dc','#ffe0ea','#d9ecff')}</defs>${full('url(#g)')}
<g fill="none" stroke-width="13">${['#ff9db8','#ffd08a','#fff1a0','#a9e5c4','#a7cdfb'].map((c,i)=>`<circle cx="195" cy="330" r="${228-i*13}" stroke="${c}" opacity=".75"/>`).join('')}</g>
${cl(-6,330,1.3)}${cl(310,318,1.35)}${cl(296,110,.7,.9)}${cl(24,120,.6,.9)}${fl(30,258,1.1,'#ff7fa6')}${fl(362,120,1,'#ff7fa6')}${fl(352,262,.8,'#fff')}${fl(66,236,.7,'#fff')}
<path d="M0 620q50-40 100 0t100 0 100 0 100 0V844H0z" fill="#fff" opacity=".75"/>${note2(66,282,.9,'#e0487c')}${note(310,284,.9,'#e0487c')}`},
mua(){seed(31);return `<defs>${lg('g','#2b3557','#4d5378','#85708a')}${rg('l','#ffc46b',.75)}</defs>${full('#33252c')}<rect x="18" y="0" width="354" height="404" fill="url(#g)"/>
<g fill="#242b48">${[[18,150,60],[78,210,46],[124,120,58],[190,180,44],[234,100,60],[294,170,78]].map(([x,h,w])=>`<rect x="${x}" y="${404-h}" width="${w}" height="${h}"/>`).join('')}</g>
<g fill="#ffcf7d">${rep(26,()=>`<rect x="${24+Math.floor(R(33))*10}" y="${300+Math.floor(R(8))*13}" width="5" height="7" opacity="${f(R(1,.4))}"/>`)}</g>
<g stroke="#c9d6f5" stroke-linecap="round" opacity=".5">${rep(60,()=>{const x=R(365,25),y=R(375,5),l=R(20,8);return `<path d="M${f(x)} ${f(y)}l-${f(l*.25)} ${f(l)}"/>`})}</g>
<g fill="#5a3b35"><rect x="10" y="0" width="12" height="410"/><rect x="368" y="0" width="12" height="410"/><rect x="191" y="0" width="8" height="404"/><rect x="0" y="398" width="390" height="16"/></g>
<circle cx="345" cy="330" r="130" fill="url(#l)"/><path d="M345 398V352M328 398h34" stroke="#2a1a1c" stroke-width="5"/><path d="M330 312h30l14 42h-58z" fill="#ffd88f"/>
<g><rect x="22" y="386" width="66" height="12" rx="2" fill="#b5533c"/><rect x="28" y="375" width="56" height="11" rx="2" fill="#3f7f7a"/><rect x="24" y="365" width="60" height="10" rx="2" fill="#d9a441"/></g>
<path d="M36 365c-4-22 6-30 16-30l2-9 7 7h7l7-7 1 12c6 10 2 18-1 27z" fill="#1c1418"/>
<g stroke="#473037" stroke-width="2">${rep(9,i=>`<path d="M0 ${456+i*46}H390"/>`)}</g>`},
rung(){seed(77);return `<defs>${lg('g','#f0e9b6','#b9d49a','#5f9a72')}${rg('s','#fffbe0',.95)}</defs>${full('url(#g)')}<circle cx="195" cy="170" r="210" fill="url(#s)"/>
${ridge(300,30,'#8dbb88',5,.8)}${rep(13,i=>pine(i*33,400+R(20),R(150,90),'#5c9470'))}${rep(10,i=>pine(i*44-4,500+R(30),R(230,150),'#33704f'))}<rect y="480" width="390" height="364" fill="#33704f"/>${rep(8,i=>pine(i*56,640+R(30),R(210,140),'#1d5139'))}<rect y="620" width="390" height="224" fill="#1d5139"/>
<path d="M0 0H390V20Q350 62 318 34 290 76 250 34 214 58 190 24 150 66 118 30 84 78 52 36 24 70 0 46z" fill="#1d5139"/>
${rep(22,()=>`<circle cx="${f(R(390))}" cy="${f(R(830,420))}" r="${f(R(3,1.2))}" fill="#fff3a0" opacity="${f(R(.95,.4))}"/>`)}
<g fill="none" stroke="#1d5139" stroke-width="2"><path d="M252 74q6-6 11 0 6-6 11 0M284 92q5-5 9 0 5-5 9 0"/></g>`},
comic(){return `<defs><pattern id="d" width="12" height="12" patternUnits="userSpaceOnUse"><circle cx="3" cy="3" r="2.6" fill="#ff9d00"/><circle cx="9" cy="9" r="2.6" fill="#ff9d00"/></pattern><pattern id="e" width="12" height="12" patternUnits="userSpaceOnUse"><circle cx="3" cy="3" r="2.6" fill="#1277c9"/><circle cx="9" cy="9" r="2.6" fill="#1277c9"/></pattern></defs>${full('#ffd91a')}
<g fill="#fff3a6">${rep(16,i=>{const a=i*Math.PI/8,b=a+.19;return `<path d="M195 190L${f(195+700*Math.cos(a))} ${f(190+700*Math.sin(a))} ${f(195+700*Math.cos(b))} ${f(190+700*Math.sin(b))}z"/>`})}</g><path d="M0 0H390V60L0 150z" fill="url(#d)" opacity=".7"/>
<path d="M0 440L390 380V844H0z" fill="#29a3ff" stroke="#111" stroke-width="5"/><path d="M0 560L390 500V844H0z" fill="url(#e)"/>`},
phongtra(){return `<defs>${lg('g','#3a0610','#6d0f1e','#2a050c')}${rg('p','#ffdf9a',.55)}<linearGradient id="c"><stop offset="0" stop-color="#4a0813"/><stop offset=".5" stop-color="#a11c30"/><stop offset="1" stop-color="#4a0813"/></linearGradient></defs>${full('url(#g)')}
${rep(10,i=>`<rect x="${i*39}" width="39" height="600" fill="url(#c)" opacity=".75"/>`)}
<path d="M150-10H240L400 440H-10z" fill="#ffdf9a" opacity=".16"/><ellipse cx="195" cy="404" rx="210" ry="60" fill="url(#p)"/>
<path d="M0 0H390V30Q357 66 325 32 292 72 260 32 227 72 195 32 162 72 130 32 97 72 65 32 32 66 0 30z" fill="#7e1224"/><path d="M0 32Q32 68 65 34 97 74 130 34 162 74 195 34 227 74 260 34 292 74 325 34 357 68 390 32" fill="none" stroke="#e3b65b" stroke-width="3"/>
<rect y="410" width="390" height="434" fill="#1d0508"/>
<g>${rep(12,i=>`<rect x="${i*32.5}" y="826" width="31" height="60" rx="3" fill="#f5ead6"/>`)}${[0,1,3,4,5,7,8,10].map(i=>`<rect x="${i*32.5+22}" y="822" width="20" height="14" rx="2" fill="#120306"/>`).join('')}</g>`}
};
module.exports={B,note,note2,book,rep,f};
