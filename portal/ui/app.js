// The mixer: which styles are chosen, the trays that change them, touch, light, and saving.
const $=i=>document.getElementById(i),still=matchMedia('(prefers-reduced-motion:reduce)').matches;
const BACK={night:['Night sky',{horizon:.42,fog:.1,sun:0,wall:0,circuit:0,floor:.16,stars:.4}],black:['Pure black',{horizon:0,fog:0,sun:0,wall:0,circuit:0,floor:0,stars:0}],fog:['Deep fog',{horizon:0,fog:.75,sun:0,wall:0,circuit:.14,floor:0,stars:.45}],wall:['Quiet wall',{horizon:0,fog:.2,sun:0,wall:.14,circuit:0,floor:0,stars:0}],board:['Circuits',{horizon:0,fog:.32,sun:0,wall:0,circuit:.38,floor:0,stars:.15}],sun:['Sunset',{horizon:.75,fog:0,sun:.5,wall:0,circuit:0,floor:.25,stars:.4}],floor:['Floor grid',{horizon:.25,fog:.3,sun:0,wall:0,circuit:0,floor:.85,stars:.3}]};
const LN={strength:'Strength',reach:'Reach',speed:'Speed',edge:'Edges',glow:'Glow',under:'Backing',wire:'Brightness',vivid:'Color strength',horizon:'Night sky',fog:'Fog',sun:'Sunset',wall:'Graffiti wall',wallc:'Wall color',circuit:'Circuits',floor:'Floor grid',stars:'Stars',round:'Roundness',ends:'Roundness',padr:'Roundness'},EG=['edge','glow','under'];
const BARS={glow:'Inner glow',flat:'Flat',line:'Thin line',blocks:'Blocks',ticks:'Ticks',wedge:'Wedge',dots:'Dots'};
const CAT={
 touch:{n:'Touch',o:{circuit:'Circuit',connect:'Connect',halo:'Soft glow',rings:'Ripples',comet:'Comet',dots:'Dot field',wall:'Wall light'},lv:['strength','reach']},
 letgo:{n:'Let go',o:{drop:'Straight drop',run:'Circuit run',pop:'Ripple',cubes:'Little cubes',flash:'Target flash',fade:'Just fade'},lv:['speed'],like:['drop']},
 nest:{n:'Drawer',o:{slide:'Slides open',folder:'Folder',sheet:'From below',rail:'Side rail',fan:'Fan',cards:'Card stack',tiles:'Tiles'},like:['rail','fan']},
 tabs:{n:'Tabs',o:{slant:'Diagonal',line:'Underline',pill:'Pill',lit:'Lit icons',strip:'One strip',folder:'Folder tab',words:'Big word'},lv:EG,like:['slant'],at:1},
 pad:{n:'Pad',o:{outline:'Outline',corners:'Corners',sheet:'Flat',glow:'Inner glow',dots:'Dots',horizon:'Horizon',open:'No edge'},lv:[...EG,'padr'],like:['outline']},
 shape:{n:'Button shape',o:{slant:'Diagonal',soft:'Rounded',pill:'Pill',squircle:'Squircle',cut:'Cut corner',leaf:'Leaf',hex:'Hexagon'},lv:['round'],like:['slant']},
 corner:{n:'Corner buttons',o:{hug:'Hugs the ring',quarter:'Quarter circle',wedge:'Triangle',chop:'Cut corner',drop:'Teardrop',bracket:'Bracket',same:'Like the rest'},lv:['round']},
 finish:{n:'Button finish',o:{outline:'Outline',flat:'Flat',glow:'Inner glow',edge:'Lit edge',full:'Full color',bare:'Bare',double:'Double line'},lv:[...EG,'round'],like:['outline','glow']},
 bars:{n:'Sliders',o:BARS,lv:[...EG,'ends'],like:['glow']},
 ring:{n:'Ring',o:{glow:'Inner glow',line:'Outline',flat:'Flat',sunset:'Sunset',film:'Film',ticks:'Ticks',broken:'Broken'},lv:EG,like:['glow']},
 arcs:{n:'Partial rings',o:BARS,lv:[...EG,'ends'],like:['glow']},
 dials:{n:'Dials',o:{arc:'Arc',knurl:'Knurled',face:'Flat face',film:'Film',glow:'Inner glow',half:'Half gauge',outline:'Outline'},lv:EG},
 sticks:{n:'Joysticks',o:{ring:'Ring',cross:'4 way',petals:'8 way',field:'Dot field',gate:'Octagon',line:'Crosshair'},lv:EG},
 where:{n:'Find your place',o:{map:'Mini map',edges:'Edge light',rulers:'Rulers',strip:'Top strip',word:'Big word',lens:'Round lens'}},
 clips:{n:'Clips',o:{bands:'Hot to cool',outline:'Outline',glow:'Inner glow',film:'Film',slant:'Diagonal',list:'Plain list'},lv:EG},
 trail:{n:'Undo trail',o:{pieces:'Pressure',dots:'Dots',film:'Film',bars:'Sound bars',chips:'Color chips',line:'One line'},like:['pieces']},
 wires:{n:'Wires',o:{strands:'Strands',hair:'Hairline',curve:'Curve',dots:'Dots',ribbon:'Flat ribbon',ends:'Ends only'},lv:['wire']},
 words:{n:'Word play',o:{stretch:'Stretch',fill:'Fill up',lean:'Lean',spread:'Spread',soften:'Soften',grow:'Grow',roll:'Roll'}},
 title:{n:'Titles',o:{black:'Wide black',quiet:'Wide quiet',outline:'Outline',thin:'Wide thin',tall:'Tall',sunset:'Color fill',lean:'Leaning'},like:['black']},
 small:{n:'Small text',o:{plex:'Plex',archivo:'Archivo',narrow:'Narrow',mono:'Typewriter',wide:'Wide'}},
 color:{n:'Colors',o:{miami:'Miami',sunset:'Sunset',ocean:'Ocean',joybot:'Joybot',flamingo:'Flamingo',lagoon:'Lagoon',moon:'Moonlight'},lv:['vivid']},
 back:{n:'Background',o:Object.fromEntries(Object.entries(BACK).map(([k,v])=>[k,v[0]])),lv:['horizon','fog','sun','wall','wallc','circuit','floor','stars']}};
const SCR=[['room','Whole room',['nest','tabs','pad','shape','finish']],['keys','Type and Screen',['pad','shape','finish']],['steer','Trackpad',['pad','tabs','shape','finish','bars','wires']],['xpad','Custom pad',['sticks','dials','bars','shape','finish']],['orbit','Orbit pad',['corner','ring','arcs','finish','words']],['omni','Omniclip',['clips','wires']],['draw','Draw',['words','trail','shape','finish']]];
const catsOf=s=>['touch','letgo',...SCR.find(q=>q[0]==s)[2],'title','small','color','back'];
const DEF={behind:'#000000',touch:'circuit',letgo:'drop',nest:'folder',tabs:'slant',pad:'outline',shape:'slant',corner:'hug',finish:'outline',bars:'glow',ring:'glow',arcs:'glow',dials:'outline',sticks:'ring',where:'map',clips:'bands',trail:'pieces',wires:'strands',words:'stretch',title:'black',small:'plex',color:'miami',back:'night',tabsAt:'top',hand:'right',flip:'off',flipT:'off'};
const DLV={under:0,wallc:1,strength:.8,reach:.55,speed:.6,edge:.65,glow:.6,wire:.8,vivid:1,round:.35,ends:.35,padr:.35,...BACK.night[1]};
const S={...DEF};Object.assign(LV,DLV);let picked=new Set(),scr='room',cat='touch',L=null,W=0,H=0,kept=[],db=null;

// ---------- whose look is it? G is everywhere. X holds what one screen ('orbit') or one part ('orbit/arcL') does differently.
// S and LV are always what the open screen shows; as(part, f) runs f with that one part's own look
const G={s:{...DEF},l:{...DLV}};let X={},sel=null,scope='all';
const ITEM={pad:['pad'],shape:['shape','finish'],corner:['corner','finish'],bars:['bars'],arcs:['arcs'],ring:['ring'],dials:['dials'],sticks:['sticks'],words:['words']},LIVE=['touch','letgo'],ALSO=[...LIVE,'color'];
const pid=q=>q?q.si||q.id:'',keyOf=id=>scr=='xpad'&&/^k\d/.test(id)?`xpad/${V.preset}/${id}`:scr+'/'+id;
// The phone's own typing and live screens ('keys') wear the room's look, and on top of it what they alone have.
const laid=q=>q=='keys'?[X.room,X.keys]:[X[q]],calc=()=>{const o=laid(scr);Object.assign(S,G.s,...o.map(q=>q&&q.s));Object.assign(LV,G.l,...o.map(q=>q&&q.l))};
const as=(id,f)=>{const o=id&&X[keyOf(id)];if(!o)return f();const s={...S},l={...LV},p=PAL;Object.assign(S,o.s);Object.assign(LV,o.l);if(o.s.color||o.l.vivid!=null)setPal(S.color,LV.vivid);try{return f()}finally{Object.assign(S,s);Object.assign(LV,l);PAL=p}};
const can=k=>!!sel&&(ITEM[sel.cat].includes(k)||ALSO.includes(k)&&!(scr=='keys'&&LIVE.includes(k))),scopeNow=()=>scope=='one'&&!can(cat)?'all':scope;
// open the tray on whatever decides this screen: its own choice if it has one, or else the shared one
const EX={nest:['hand'],tabs:['tabsAt','flipT'],shape:['flip']},home=()=>{scope=laid(scr).some(o=>o&&([cat,...(EX[cat]||[])].some(k=>k in o.s)||(CAT[cat].lv||[]).some(k=>k in o.l)))?'screen':'all'};
const get=(t,k)=>{const w=scopeNow(),v=()=>(t=='s'?S:LV)[k];return w=='all'?G[t][k]:w=='one'?as(sel.id,v):v()};
// a wider choice replaces the narrower ones it covers
function set(t,k,v){const w=scopeNow(),own=q=>!X[q].c||ITEM[X[q].c].includes(cat)||ALSO.includes(cat);
 if(w!='one')for(const q in X)if((w=='all'||q.startsWith(scr+'/'))&&own(q))delete X[q][t][k];
 if(w=='all')G[t][k]=v;else{const q=w=='one'?keyOf(sel.id):scr;X[q]=X[q]||{s:{},l:{}};if(w=='one')X[q].c=sel.cat;X[q][t][k]=v}
 for(const q in X)if(!Object.keys(X[q].s).length&&!Object.keys(X[q].l).length)delete X[q];calc()}
// where the custom pad's parts sit, and how big they are
const padsOut=()=>Object.fromEntries(Object.entries(PADS).map(([k,B])=>[k,B.flatMap(b=>[b.x,b.y,b.w,b.h].map(v=>+v.toFixed(3)))])),PAD0=padsOut();
const padsIn=o=>{for(const k in PADS){const a=o&&Array.isArray(o[k])&&o[k].length==PADS[k].length*4&&o[k].every(v=>typeof v=='number'&&isFinite(v))?o[k]:PAD0[k];PADS[k].forEach((b,i)=>{b.w=clamp(a[i*4+2],.08,1);b.h=clamp(a[i*4+3],.08,1);b.x=clamp(a[i*4],0,1-b.w);b.y=clamp(a[i*4+1],0,1-b.h)})}};

// ---------- drawing loop
const hot={},hotT={},flash={},h=i=>Math.max(hot[i]||0,flash[i]||0);
const bg=$('bg'),pc=$('pc'),fx=$('fx'),fc=$('fc'),BC=bg.getContext('2d'),PC=pc.getContext('2d'),FC=fc.getContext('2d');let dB=1,dP=1,raf=0,was=0;
const ptr=new Map(),ghosts=[],pulses=[];
const kick=()=>{if(!raf)raf=requestAnimationFrame(frame)},touch=()=>{dP=1;kick()};
// On the phone nothing is drawn before the first page is chosen: it would only hold that page up.
// Then it shows only once it is drawn, wallpaper and all, so that nothing black comes in between.
let first=0;const early=()=>document.body.classList.contains('early')&&!(first&&(wallImg.complete||first==2));addEventListener('portal-first',()=>{first=first||1;touch();setTimeout(()=>{first=2;kick()},1200)});addEventListener('portal-design',()=>show(cat));
function frame(now){raf=0;if(early())return;/* controlling a real computer: draw every other frame, the moves matter more */if(window.portalLive&&now>was&&now-was<24){kick();return}const dt=Math.min(50,now-was||16);was=now;if(!L)return;let busy=0;
 for(const i in hotT){const v=hot[i]||0,t=hotT[i],n=mix(v,t,1-Math.exp(-dt/(t>v?45:150)));hot[i]=Math.abs(n-t)<.004?t:n;if(hot[i]!=t)busy=1;else if(!t){delete hotT[i];delete hot[i]}dP=1}
 for(const i in flash){flash[i]*=Math.exp(-dt/300);if(flash[i]<.01)delete flash[i];else busy=1;dP=1}
 if(L.tick&&L.tick(dt)){busy=1;dP=1}
 if(dB){dB=0;BC.clearRect(0,0,W,H);backdrop(BC,W,H,LV,scr=='steer'?.34:scr=='draw'?.7:scr=='xpad'?.76:.36)}
 if(dP){dP=0;PC.clearRect(0,0,W,H);L.draw(PC);marked(PC);L.sync&&L.sync()}
 FC.clearRect(0,0,W,H);const go=(p,k)=>{p.ties=ties(p);as(p.as||pid(p.part),()=>TOUCH[S.touch](FC,p,k,still?0:now))};
 for(const p of ptr.values())go(p,Math.min(1,(now-p.t0)/110+.25));for(let i=ghosts.length-1;i>=0;i--){const g=ghosts[i],k=1-(now-g.end)/420;if(k<=0){ghosts.splice(i,1);continue}go(g,k*k)}
 for(let i=pulses.length-1;i>=0;i--){const p=pulses[i],u=(now-p.t0)/p.d;if(u>=1){pulses.splice(i,1);const g=as(p.as,()=>S.letgo);if(g!='fade'&&p.id)flash[p.id]=g=='pop'?.5:1;busy=1;continue}if(u>0)as(p.as,()=>{if(p.via&&/drop|run/.test(S.letgo)){popR(FC,p.a,Math.min(1,u*1.6),.5);comet1(FC,p.via,u*u*(3-2*u),1)}else LETGO[S.letgo](FC,p.a,p.b,S.letgo=='pop'?u:u*u*(1.6-.6*u))})}
 L.over&&L.over(FC);const lit=ptr.size||ghosts.length||pulses.length;fc.style.visibility=lit?'visible':'hidden';document.body.classList.remove('early');if(busy||ptr.size||ghosts.length||pulses.length)kick()}

// what a finger holds: the part it started on, wherever it goes since, plus whatever that part changes
const ties=p=>{const q=p.part||p.demo;return!q?[]:q.tie?q.tie(p):[q.mid&&q.mid[2]<170?{x:q.mid[0],y:q.mid[1]}:{x:p.sx,y:p.sy}]};
// where the pulse lands on letting go: wherever the screen sends it, or else on that same list. Never on anything that did not change
const gets=(q,p)=>L.targets&&L.targets(q,p)||ties(p).map((t,i)=>i?t:{...t,id:q.id});
// just after the name of the computer in the header
const nameAt=()=>{const r=document.createRange(),b=fx.getBoundingClientRect();r.selectNodeContents($('ti'));const a=r.getBoundingClientRect();return{x:(a.right-b.left)*W/b.width+12,y:(a.top+a.height/2-b.top)*H/b.height}};

// ---------- a dashed line around the one part being changed
function marked(c){if(scopeNow()!='one'||document.body.classList.contains('full'))return;for(const q of L.parts.filter(q=>pid(q)==sel.id&&q.out)){const P=as(sel.id,()=>q.out());c.save();c.lineWidth=4;c.strokeStyle='rgba(8,6,16,.7)';c.stroke(P);c.setLineDash([5,5]);c.lineWidth=1.8;c.strokeStyle='#fff';c.stroke(P);c.restore()}}
// a tap on a part picks it. While trying out touch effects the tray stays put
function pick(q){if(document.body.classList.contains('full'))return;const c=q&&q.cat,was=scopeNow();if(!q||q.fix||!ITEM[c]){sel=null;if(scope=='one')home();who();if(was=='one')opts();return touch()}
 sel={id:pid(q),cat:c};if(LIVE.includes(cat)){who();if(scope=='one')opts();return touch()}scope='one';hinted='';show(can(cat)?cat:ITEM[c].find(k=>catsOf(scr).includes(k))||cat);touch()}

// ---------- fingers
const at=e=>{const b=fx.getBoundingClientRect();return[(e.clientX-b.left)*W/b.width,(e.clientY-b.top)*H/b.height]};
function press(id,x,y,part,e){const n=performance.now(),p={x,y,tr:[[x,y,n]],rg:[[x,y,n]],t0:n,sx:x,sy:y,part};ptr.set(id,p);if(part){hotT[part.id]=1;part.down&&part.down(x,y,e);hint(part.cat)}touch()}
function slide(id,x,y,e){const p=ptr.get(id);if(!p)return;const n=performance.now();p.x=x;p.y=y;p.tr.push([x,y,n]);if(p.tr.length>70)p.tr.shift();const r=p.rg[p.rg.length-1];if(Math.hypot(x-r[0],y-r[1])>34||n-r[2]>380){p.rg.push([x,y,n]);if(p.rg.length>8)p.rg.shift()}if(p.part&&p.part.move)p.part.move(x,y,e);touch()}
function lift(id,x,y,e){const p=ptr.get(id);if(!p)return;ptr.delete(id);const n=performance.now(),q=p.part;p.end=n;ghosts.push(p);if(q){if(![...ptr.values()].some(o=>o.part==q))hotT[q.id]=0;q.up&&q.up(x,y,e)}if(id!='demo'&&(n-p.t0<300&&Math.hypot(x-p.tr[0][0],y-p.tr[0][1])<9||q&&scr=='xpad'&&V.edit&&/^k/.test(q.id)))pick(q);const w=q||p.demo;if(w&&!w.quiet)for(const t of gets(w,p))pulses.push({a:[x,y],b:[t.x,t.y],id:t.id,as:p.as||pid(q),via:t.via&&t.via.length>1?t.via:0,t0:n+30,d:!t.via&&Math.hypot(t.x-x,t.y-y)<40?160:mix(1200,240,as(p.as||pid(q),()=>LV.speed))});touch()}
fx.addEventListener('pointerdown',e=>{if(e.button)return;e.preventDefault();stopDemo();const[x,y]=at(e);try{fx.setPointerCapture(e.pointerId)}catch(_){}press(e.pointerId,x,y,scr=='xpad'&&V.edit&&sel&&L.parts.find(q=>q.id==sel.id&&q.hit(x,y))||L.parts.find(q=>q.hit(x,y)),e)});
fx.addEventListener('pointermove',e=>{if(ptr.has(e.pointerId))slide(e.pointerId,...at(e),e)});for(const t of['pointerup','pointercancel'])fx.addEventListener(t,e=>lift(e.pointerId,...at(e),e));
let demo=0;const stopDemo=()=>{if(demo){cancelAnimationFrame(demo);demo=0;ptr.delete('demo')}};
function playDemo(){if(still||!L.play)return;stopDemo();const q=L.play,t0=performance.now(),one=scopeNow()=='one'?sel.id:'',T0=S.touch=='connect'?1500:1250,P=u=>[q.x+q.w*(.5+.42*Math.sin(u*5.2-1)),q.y+q.h*(.5+.4*Math.sin(u*3.4+.4))];press('demo',...P(0),null);Object.assign(ptr.get('demo'),{as:one,demo:L.parts.find(k=>k.hit(...P(0)))});const go=()=>{const u=(performance.now()-t0)/T0;if(u>=1){demo=0;const p=P(1);lift('demo',...p);return}slide('demo',...P(u));demo=requestAnimationFrame(go)};demo=requestAnimationFrame(go)}

// ---------- the 3D robot, only fetched when the orbit pad is opened
let bot=null,botAsk=0;const load=s=>new Promise((y,n)=>{const e=document.createElement('script');e.src=s;e.onload=y;e.onerror=n;document.head.append(e)});
function drawBot(){if(bot)bot.draw(V)}
async function askBot(){if(botAsk)return;botAsk=1;try{await load('art/three-r170.js');await load('bot3d.js');bot=makeBot($('bot'));placeBot();touch()}catch(e){botAsk=2}}
function placeBot(){const b=L&&L.bot,c=$('bot'),i=$('clay');for(const e of[c,i]){if(!b){e.style.display='none';continue}Object.assign(e.style,{left:b.x-b.s/2+'px',top:b.y-b.s/2+'px',width:b.s+'px',height:b.s+'px'})}if(b){c.style.display=bot?'block':'none';i.style.display=bot?'none':'block';bot?bot.fit(b.s):askBot()}}

// ---------- laying out
function relay(){if(!W)return;small=S.small;setPal(S.color,LV.vivid);const st=$('stage');st.className='sm-'+S.small;['--p0','--p1','--p2'].forEach((k,i)=>st.style.setProperty(k,PAL[i]));L=SC[scr](W,H);$('txt').innerHTML=L.html;const a=$('txt').querySelector('.art');$('under').replaceChildren(...(a?[a]:[]));$('ink').style.display=a?'block':'none';if(a){const k=$('ink'),q=Math.min(2,devicePixelRatio||1);if(k.width!=Math.round(W*q)||k.height!=Math.round(L.art*q)){k.width=Math.round(W*q);k.height=Math.round(L.art*q)}k.style.height=L.art+'px';IK=k.getContext('2d');IK.setTransform(q,0,0,q,0,0);inkAll()}placeBot();dB=dP=1;kick()}
function size(){const b=$('stage').getBoundingClientRect(),w=Math.round(b.width),hh=Math.round(b.height);if(!w||hh<120||w==W&&hh==H)return;W=w;H=hh;const d=devicePixelRatio||1;for(const[c,x,q]of[[bg,BC,Math.min(2,d)],[pc,PC,Math.min(2.6,d)],[fc,FC,Math.min(2,d)]]){c.width=Math.round(W*q);c.height=Math.round(H*q);x.setTransform(q,0,0,q,0,0)}caches(W,H,Math.min(2,d));relay()}
const ro=new ResizeObserver(size);

// ---------- small live pictures of every option
const TW=88,TH2=56,thumb={
 touch:(c,i)=>{const n=performance.now(),r=LV.reach,a=LV.strength;LV.reach=.05;LV.strength=.85;const p={x:44,y:28,tr:[...Array(16)].map((_,j)=>[6+j*2.55,42-Math.sin(j/15*3)*15,n-(15-j)*13]),rg:[[44,28,n-160],[44,28,n-420],[44,28,n-700]],ties:[{x:76,y:11},{x:76,y:47}]};TOUCH[i](c,p,1,n);LV.reach=r;LV.strength=a},
 letgo:(c,i)=>{const a=[18,14],b=[70,42];c.beginPath();c.arc(...b,4,0,TAU);c.lineWidth=1.5;c.strokeStyle=W1(.5);c.stroke();if(i=='flash'){glowAt(c,...b,26,PAL[0],1);glowAt(c,...b,9,'#ffffff',1)}else if(i=='fade'){glowAt(c,...a,18,PAL[0],.4)}else LETGO[i](c,i=='pop'?[44,28]:a,b,i=='pop'?.36:.66)},
 nest:(c,i)=>{const o=(x,y,w,hh,on)=>{const P=new Path2D();P.roundRect(x,y,w,hh,3);if(on){c.fillStyle=gr(c,x,y,x+w,y+hh)(.75);c.fill(P)}else{c.lineWidth=1.3;c.strokeStyle=W1(.45);c.stroke(P)}},d=(x,y,on)=>{c.beginPath();c.arc(x,y,2.6,0,TAU);c.fillStyle=on?PAL[0]:W1(.55);c.fill()};
  if(i=='slide'){for(let j=0;j<5;j++)d(18+j*13,6,j==1);o(12,12,64,20,1);o(12,37,64,15)}if(i=='folder'){for(let j=0;j<5;j++)if(j!=1)d(18+j*13,8);const P=new Path2D();P.moveTo(24,14);P.arcTo(24,2,31,2,4);P.arcTo(38,2,38,14,4);P.lineTo(38,14);P.arcTo(76,14,76,32,4);P.arcTo(76,32,12,32,4);P.arcTo(12,32,12,14,4);P.arcTo(12,14,24,14,4);P.closePath();c.fillStyle=gr(c,12,2,76,32)(.75);c.fill(P);o(12,37,64,15)}
  if(i=='sheet'){o(12,4,64,15);o(12,23,64,20,1);for(let j=0;j<5;j++)d(18+j*13,50,j==1)}if(i=='rail'){for(let j=0;j<5;j++)d(12,6+j*6.5,j==1);o(20,4,56,29,1);o(8,38,68,14)}if(i=='fan'){o(12,4,50,20,1);for(let j=0;j<5;j++){const a=Math.PI*(1+.5*j/4);d(74+Math.cos(a)*27,48+Math.sin(a)*27,j==1)}d(74,48,1);c.beginPath();c.arc(74,48,6,0,TAU);c.fillStyle=PAL[1];c.fill()}
  if(i=='cards')for(let j=0;j<5;j++){const y=[3,11,33,41,49][j];c.fillStyle='#0b0a12';c.fillRect(12,y,64,24);o(12,y,64,j==1?20:12,j==1)}if(i=='tiles')for(let j=0;j<6;j++)o(12+(j%3)*22,6+Math.floor(j/3)*23,19,19,j==1)},
 tabs:(c,i)=>tabs(c,i,4,i=='words'?12:14,80,i=='words'?30:27,1,{bare:1,n:i=='words'?3:3}),
 pad:(c,i)=>pad(c,i,9,7,70,42,.9,58,34),shape:(c,i)=>btn(c,i,S.finish=='bare'?'outline':S.finish,i=='squircle'?22:14,9,i=='squircle'?44:60,38,{ic:'move',s:18,on:.6}),finish:(c,i)=>{btn(c,S.shape,i,5,12,38,32,{ic:'cube',s:16});btn(c,S.shape,i,46,12,38,32,{ic:'cube',s:16,on:1})},
 corner:(c,i)=>{c.save();c.translate(20,4);c.scale(.62,.62);const O={x:186,y:186,R:197};c.beginPath();c.rect(-6,-6,96,92);c.clip();c.beginPath();c.arc(O.x,O.y,O.R-9,0,TAU);c.lineWidth=2.4;c.strokeStyle=W1(.4);c.stroke();cornerBtn(c,i,S.finish=='bare'?'outline':S.finish,0,0,0,O,{ic:'tap',s:22,on:.6});c.restore()},
 bars:(c,i)=>bar(c,i,(t,n)=>[8+t*72,28+n],72,20,.64),arcs:(c,i)=>{const r=62,A=1.02,M=(t,n)=>{const g=-Math.PI/2-A/2+A*t;return[44+Math.cos(g)*(r-n),78+Math.sin(g)*(r-n)]};bar(c,i,M,A*r,17,.62)},
 ring:(c,i)=>ring(c,i,44,28,26,15,-.8,1),dials:(c,i)=>dial(c,i,44,i=='half'?30:28,24,.62,-.6,.6,'62'),sticks:(c,i)=>stick(c,i,44,28,24,.62,-.5,1),
 where:(c,i)=>{const P=fitPic(c,PIC.dusk,8,6,72,44,5),G=gr(c,8,6,80,50),R=(x,y,w,hh)=>{const Q=new Path2D();Q.roundRect(x,y,w,hh,3);return Q};c.lineWidth=2;if(i=='map'){c.fillStyle='#0b0a12';c.fill(R(52,32,25,15));c.strokeStyle=G(1);c.stroke(R(60,35,12,8))}if(i=='edges'){c.save();c.clip(P);const f=c.createLinearGradient(80,0,52,0);f.addColorStop(0,col(PAL[0],1));f.addColorStop(1,col(PAL[0],0));c.fillStyle=f;c.fillRect(8,6,72,44);const e=c.createLinearGradient(0,50,0,34);e.addColorStop(0,col(PAL[2],.9));e.addColorStop(1,col(PAL[2],0));c.fillStyle=e;c.fillRect(8,6,72,44);c.restore()}if(i=='rulers'){c.lineCap='round';c.lineWidth=3;c.strokeStyle='#fff';c.beginPath();c.moveTo(26,46);c.lineTo(52,46);c.moveTo(76,14);c.lineTo(76,28);c.stroke()}if(i=='strip'){c.fillStyle='rgba(6,4,14,.85)';c.fillRect(8,6,72,18);c.strokeStyle=G(1);c.stroke(R(36,9,14,10))}if(i=='word'){c.font='expanded 900 12px Archivo';c.fillStyle='#fff';c.textAlign='left';c.textBaseline='alphabetic';c.fillText('Top left',12,46)}if(i=='lens'){c.beginPath();c.arc(46,26,15,0,TAU);c.fillStyle='rgba(255,255,255,.25)';c.fill();c.strokeStyle=G(1);c.stroke()}},
 clips:(c,i)=>[0,1,2].forEach(j=>clip(c,i=='list'&&0||i,[0,2,4][j],5,9,[4,24,40][j],i=='bands'?64:70,[17,13,12][j],{img:j?0:PIC.paint.naturalWidth?PIC.paint:0})),
 trail:(c,i)=>trail(c,i,2,12,94,32,V.strokes.length?V.strokes.slice(-5):[],9,0),
 wires:(c,i)=>wire(c,i,[[14,48],[14,38],[38,18],[74,18],[74,8]].map((p,j)=>j==2?[34,18]:p),{n:3}),
 color:(c,i)=>{const P=SH.slant(8,9,72,38);c.fillStyle=gr(c,8,9,80,47,COLORS[i])(1);c.fill(P)},
 back:(c,i)=>{const q=CQ;backdrop(c,TW,TH2,BACK[i][1],.45)}};
const TXT={title:i=>`<i class="ti ${i}">Joy</i>`,small:i=>`<i class="sm-${i} su">Beside you</i>`,words:i=>`<div class="wd ${i}"><b>Size</b><i></i><span></span></div>`};
function drawThumb(cv0,k,i){const q=Math.min(2.5,devicePixelRatio||1);cv0.width=TW*q;cv0.height=TH2*q;const c=cv0.getContext('2d');c.scale(q,q);const pr={t:0};try{thumb[k](c,i)}catch(e){console.error(k,i,e)}}

// ---------- the trays
function chips(){$('cats').innerHTML=catsOf(scr).map(k=>`<button type="button" data-c="${k}" aria-pressed="${k==cat}">${CAT[k].n}${picked.has(k)?'<svg viewBox="0 0 12 12" aria-label="picked"><path d="m2 6.500 2.800 2.800L10 3.200"/></svg>':''}</button>`).join('')}
// what a choice will change
function who(){const w=scopeNow(),ok=can(cat);$('who').innerHTML=[['one','Just this one'],['screen','This screen'],['all','Everywhere']].map(([k,n])=>`<button type="button" data-w="${k}" aria-pressed="${w==k}"${k=='one'&&!ok?' aria-disabled="true"':''}>${n}</button>`).join('')}
function opts(){const C=CAT[cat],at=get('s',cat);who();$('opts').innerHTML=Object.entries(C.o).map(([i,n])=>`<button type="button" data-o="${i}" aria-pressed="${at==i}">${TXT[cat]?`<span class="tx">${TXT[cat](i)}</span>`:'<canvas></canvas>'}<span>${n}</span>${(C.like||[]).includes(i)?'<em title="You already said you liked this"></em>':''}</button>`).join('');thumbs();
 const two=(t,q,o,m)=>`<div class="two"><span>${t}</span>${o.map(([a,n])=>`<button type="button" data-at="${a}" data-q="${q}" aria-pressed="${get('s',q)==a}">${n}</button>`).join('')}${m||''}</div>`,mirror=q=>{const on=get('s',q)=='on';return`<button type="button" class="mi" data-at="${on?'off':'on'}" data-q="${q}" aria-pressed="${on}">Mirror</button>`};
 $('lvs').innerHTML=(cat=='nest'&&/rail|fan/.test(at)?two('Made for','hand',[['left','Left hand'],['right','Right hand']]):cat=='shape'&&ASYM.test(at)?`<div class="two solo">${mirror('flip')}</div>`:C.at?two('Sits at the','tabsAt',[['top','Top'],['bottom','Bottom']],TASYM.test(at)&&mirror('flipT')):'')+(C.lv||[]).map(k=>`<label for="lv-${k}"><span>${LN[k]}</span><input type="range" id="lv-${k}" data-l="${k}" min="0" max="100" value="${Math.round(get('l',k)*100)}" style="--v:${get('l',k)*100}%">${k=='under'?`<input type="color" id="behind" aria-label="Its color" value="${get('s','behind')}">`:''}</label>`).join('');$('lvs').classList.toggle('many',(C.lv||[]).length>3);$('lvs').classList.toggle('tri',(C.lv||[]).length==3)}
function thumbs(){if(scopeNow()=='one')as(sel.id,thumbs1);else thumbs1()}
function thumbs1(){if(early())return;for(const b of $('opts').children){const i=b.dataset.o,c=b.querySelector('canvas');if(c)drawThumb(c,cat,i);const w=b.querySelector('.wd');if(w)putWord(w,i,i=='roll'?.5:.72,i=='roll'?'64.300':'64')}const o=$('opts');['--p0','--p1','--p2'].forEach((k,i)=>o.style.setProperty(k,PAL[i]))}
function show(k,scroll=1){cat=k;chips();opts();if(scroll){const b=$('cats').querySelector(`[data-c="${k}"]`);b&&b.scrollIntoView({inline:'center',block:'nearest'});const s=$('opts').querySelector('[aria-pressed=true]');s&&s.scrollIntoView({inline:'center',block:'nearest'})}}
let hinted='';function hint(k){if(!k||k==cat||k==hinted||!catsOf(scr).includes(k))return;hinted=k;for(const b of $('cats').children)b.classList.toggle('hint',b.dataset.c==k);const b=$('cats').querySelector(`[data-c="${k}"]`);b&&b.scrollIntoView({inline:'center',block:'nearest',behavior:'smooth'})}
function screens(){$('scr').innerHTML=SCR.map(([k,n])=>`<button type="button" data-s="${k}" aria-pressed="${k==scr}">${n}</button>`).join('')}
let held=0; // 1 once he picks This screen or Everywhere himself
function goScreen(k){scr=k;sel=null;held=0;scope='all';calc();stopDemo();ptr.clear();screens();const b=$('scr').querySelector('[aria-pressed=true]');b&&b.scrollIntoView({inline:'center',block:'nearest'});hinted='';if(!catsOf(k).includes(cat))cat=catsOf(k)[2];home();relay();show(cat);save()}
let toastT=0;const say=(t,ms=2600)=>{const e=$('say');e.textContent=t;e.classList.add('on');clearTimeout(toastT);toastT=setTimeout(()=>e.classList.remove('on'),ms)};

const past=[];const mark=()=>{past.push(JSON.stringify([G.s,G.l,[...picked],X,padsOut(),sizeOut()]));if(past.length>80)past.shift()};
// takes a saved or pasted look, and lets in only what this page knows
const has=Object.hasOwn,okS=(k,v)=>k=='behind'?/^#[0-9a-f]{6}$/i.test(v):k=='tabsAt'?/^(top|bottom)$/.test(v):k=='hand'?/^(left|right)$/.test(v):/^flipT?$/.test(k)?/^(on|off)$/.test(v):has(CAT,k)&&(has(CAT[k].o,v)||k=='back'&&v=='mine'),num=v=>typeof v=='number'&&isFinite(v);
// 0.6 of black was our own default once and nobody's choice: it becomes clear. One he sets to 60 himself is kept as 0.6001.
const put=(s,l,p,x,pd,dz)=>{if(l&&l.under===.6&&/^(#000000)?$/.test(s.behind||''))l={...l,under:0};G.s={...DEF};G.l={...DLV};X={};sel=null;scope='all';for(const k in s)if(okS(k,s[k]))G.s[k]=s[k];for(const k in DLV)if(l&&num(l[k]))G.l[k]=clamp(l[k]);
 if(typeof x=='string')try{x=JSON.parse(x)}catch(e){x=0}for(const q of Object.keys(x||{}).slice(0,300)){const v=x[q],o={s:{},l:{}};if(!v||!has(SC,q.split('/')[0])||!/^[\w/-]{2,40}$/.test(q))continue;for(const k in v.s)if(okS(k,v.s[k]))o.s[k]=v.s[k];for(const k in DLV)if(v.l&&num(v.l[k]))o.l[k]=clamp(v.l[k]);if(q.includes('/')){if(!has(ITEM,v.c))continue;o.c=v.c}if(Object.keys(o.s).length||Object.keys(o.l).length)X[q]=o}
 padsIn(pd);sizeIn(dz);if(Array.isArray(p))picked=new Set(p.filter(k=>has(CAT,k)));calc()};
const redo=()=>{relay();chips();opts()};
// the look the owner chose as the starting look, 26 December 2026 (default-look.json)
const HOUSE={"s":{"touch":"circuit","letgo":"fade","nest":"folder","tabs":"folder","pad":"horizon","shape":"squircle","corner":"hug","finish":"double","bars":"glow","ring":"ticks","arcs":"dots","dials":"outline","sticks":"ring","where":"map","clips":"list","trail":"pieces","wires":"strands","words":"roll","title":"black","small":"wide","color":"miami","back":"mine","tabsAt":"top","hand":"right","flip":"off","flipT":"off"},"l":{"strength":0.3,"reach":0.37,"speed":0,"edge":0.68,"glow":0.59,"wire":0.8,"vivid":1,"round":0.35,"ends":0.92,"padr":0.35,"horizon":0,"fog":0,"sun":0,"wall":0.22,"circuit":0,"floor":0,"stars":0},"x":{"orbit/arcL":{"s":{"arcs":"glow"},"l":{"glow":0.61},"c":"arcs"},"orbit/ring":{"s":{"ring":"ticks"},"l":{},"c":"ring"},"steer":{"s":{"pad":"outline","bars":"glow","wires":"strands"},"l":{"wire":0.6}},"room":{"s":{"pad":"outline","title":"black","nest":"slide","shape":"pill","finish":"double","tabs":"folder"},"l":{"padr":1}},"xpad/Krita/k9":{"s":{"shape":"slant"},"l":{},"c":"shape"},"xpad/Video/k0":{"s":{"dials":"film"},"l":{},"c":"dials"},"xpad/Game/k7":{"s":{"sticks":"cross"},"l":{},"c":"sticks"},"xpad/Game/k0":{"s":{"bars":"blocks"},"l":{},"c":"bars"},"xpad/Game/k1":{"s":{"bars":"blocks"},"l":{},"c":"bars"},"xpad/Game/k8":{"s":{"shape":"cut"},"l":{},"c":"shape"},"omni":{"s":{"wires":"strands","title":"black","small":"wide","back":"mine"},"l":{"edge":0.52,"wire":0.13,"horizon":0,"fog":0}},"draw":{"s":{"shape":"slant"},"l":{}},"draw/w-soft":{"s":{"words":"roll"},"l":{},"c":"words"},"draw/w-size":{"s":{"words":"roll"},"l":{},"c":"words"}},"pads":{"Krita":[0.02,0.02,0.42,0.46,0.5,0.03,0.13,0.66,0.67,0.03,0.13,0.66,0.84,0.02,0.16,0.14,0.84,0.19,0.16,0.14,0.84,0.36,0.16,0.14,0.84,0.53,0.16,0.14,0.02,0.53,0.2,0.14,0.24,0.53,0.2,0.14,0.02,0.75,0.96,0.24],"Video":[0.24,0,0.52,0.58,0,0.04,0.2,0.2,0.8,0.04,0.2,0.2,0,0.32,0.2,0.2,0.8,0.32,0.2,0.2,0.02,0.63,0.96,0.11,0,0.79,0.31,0.2,0.345,0.79,0.31,0.2,0.69,0.79,0.31,0.2],"Game":[0,0.02,0.42,0.12,0.58,0.02,0.42,0.12,0,0.22,0.42,0.5,0.7,0.2,0.16,0.2,0.55,0.36,0.16,0.2,0.84,0.36,0.16,0.2,0.7,0.52,0.16,0.2,0.35,0.625,0.3,0.375,0.8,0.78,0.2,0.2]}},house=()=>put(HOUSE.s,HOUSE.l,[],HOUSE.x,HOUSE.pads);
function choose(k,i){mark();set('s',k,i);picked.add(k);if(k=='back')for(const q in BACK[i][1])set('l',q,BACK[i][1][q]);relay();chips();for(const b of $('opts').children)b.setAttribute('aria-pressed',b.dataset.o==i);if(k=='back')opts();if(k=='color')thumbs();if(k=='shape'||k=='tabs')opts();if(k=='nest'){opts();V.open=i=='tiles'?0:1;V.fan=i=='fan'?1:0;/* show the fan once, then fold it away */if(V.fan)setTimeout(()=>{if(S.nest=='fan'&&!ptr.size){V.fan=0;touch('')}},1300)}if(k=='touch'||k=='letgo')playDemo();save()}
$('scr').onclick=e=>{const b=e.target.closest('[data-s]');b&&goScreen(b.dataset.s)};$('cats').onclick=e=>{const b=e.target.closest('[data-c]');if(b){hinted='';const k=b.dataset.c;const keep=held&&scope=='screen'||scope=='one'&&sel&&ITEM[sel.cat].includes(k);cat=k;if(!keep)home();show(k);touch()}};
$('who').onclick=e=>{const b=e.target.closest('[data-w]');if(!b)return;const k=b.dataset.w;if(k=='one'&&!can(cat))return say(ALSO.includes(cat)&&!(scr=='keys'&&LIVE.includes(cat))||Object.values(ITEM).some(a=>a.includes(cat))?'Tap a part on the screen first':'This belongs to the whole screen');scope=k;held=1;opts();touch()};
$('opts').onclick=e=>{const b=e.target.closest('[data-o]');b&&choose(cat,b.dataset.o)};
$('lvs').onclick=e=>{const b=e.target.closest('[data-at]');if(b){mark();set('s',b.dataset.q,b.dataset.at);picked.add(cat);redo();save()}};
let dragging=0;$('lvs').addEventListener('input',e=>{if(e.target.id=='behind'){if(!dragging){mark();dragging=1}set('s','behind',e.target.value);dB=dP=1;kick();save();return}const k=e.target.dataset.l;if(!k)return;if(!dragging){mark();dragging=1}set('l',k,k=='under'&&e.target.value==60?.6001:e.target.value/100);e.target.style.setProperty('--v',e.target.value+'%');if(BACK.night[1][k]!=null){set('s','back','mine');picked.add('back');for(const b of $('opts').children)b.setAttribute('aria-pressed','false')}else picked.add(cat);if(k=='vivid')relay();dB=dP=1;kick();save()});
$('lvs').addEventListener('change',e=>{dragging=0;chips();const k=e.target.dataset.l;if(/^(edge|glow|vivid|wire|round|ends|padr)$/.test(k))thumbs();if(k=='strength'||k=='reach'||k=='speed')playDemo()});
$('back1').onclick=()=>{const p=past.pop();if(!p)return say('Nothing to undo yet');const[s,l,q,x,d,z]=JSON.parse(p),a=sel,b=scope;put(s,l,q,x,d,z);sel=a;scope=b;redo();save()};
$('mix').onclick=()=>{const ks=catsOf(scr).filter(k=>!picked.has(k));if(!ks.length)return say('You’ve picked everything on this screen');mark();for(const k of ks){const o=Object.keys(CAT[k].o);G.s[k]=o[Math.random()*o.length|0];if(k=='back')Object.assign(G.l,BACK[G.s.back][1])}calc();redo();save();say('Your own picks stayed put')};
$('hide').onclick=()=>{const o=document.body.classList.toggle('full');$('hide').setAttribute('aria-pressed',o);$('hide').textContent=o?'Options':'Full screen'};

// ---------- keeping mixes. They go in the page's own store, so they are still there next time
const pack=()=>({s:{...G.s},l:{...G.l},x:JSON.stringify(X),pads:padsOut(),sizes:sizeOut(),p:[...picked],scr,at:Date.now()}),unpack=m=>{put(m.s,m.l,m.p||[],m.x,m.pads,m.sizes);if(has(SC,m.scr))scr=m.scr;/* an earlier version swapped the corners out when a button shape was picked */if(G.s.corner=='same'&&!picked.has('corner'))G.s.corner=DEF.corner;calc()};let saveT=0,busyDb=0,again=0;
// the phone's own pages light up under a finger as the trackpad does
// everything he set, as the room's own page has it, for the native screens too (PortalLook.java): there is one look in the whole room.
// What he changed on 'Type and Screen' alone comes on top, and `parts` has what only the touchpad, the keys or Enter do differently.
const lookOut=()=>{const wear=(...L)=>{const s=Object.assign({},G.s,...L.map(q=>q&&q.s)),l=Object.assign({},G.l,...L.map(q=>q&&q.l));return{touch:s.touch,letgo:s.letgo,shape:s.shape,flip:s.flip,finish:s.finish,small:s.small,pad:s.pad,title:s.title,behind:s.behind,colors:COLORS[s.color].map(c=>blend('#b9b6cc',c,l.vivid)),...Object.fromEntries(['strength','reach','speed','edge','glow','under','round','padr','horizon','fog','sun','wall','wallc','circuit','floor','stars'].map(k=>[k,+l[k].toFixed(3)]))}},base=laid('keys'),own=['pad','row','enter'].filter(k=>X['keys/'+k]);return{...wear(...base),...(own.length?{parts:Object.fromEntries(own.map(k=>[k,wear(...base,X['keys/'+k])]))}:{})}};
// he slid the wall in Joybot's card on a computer's screen ({wall, wallc}): taken over as if it had been slid here, undo included
function levels(d){const ks=['wall','wallc'].filter(k=>d&&num(d[k]));if(!ks.length)return;mark();for(const k of ks){const v=clamp(d[k]);G.l[k]=v;for(const q of laid('keys'))if(q&&q.l&&q.l[k]!=null)q.l[k]=v}if(G.s.back!='mine')G.s.back='mine';lit='';calc();redo();save()}
let lit='';const tellTouch=()=>{if(!window.__portalNative||!window.portal)return;const look=lookOut(),now=JSON.stringify(look);if(now==lit)return;lit=now;portal.cmd('app_look',{look}).catch(()=>{lit=''})};
function save(){tellTouch();try{localStorage.setItem('portalmix',JSON.stringify(pack()))}catch(e){}clearTimeout(saveT);saveT=setTimeout(push,900)}
async function push(){if(!db)return;if(busyDb){again=1;return}busyDb=1;try{await db.doc('mix/current').set(pack())}catch(e){}busyDb=0;if(again){again=0;push()}}
const local=()=>{try{localStorage.setItem('portalkept',JSON.stringify(kept))}catch(e){}},keepDb=async(m,gone)=>{if(db)try{const d=db.doc('kept/'+m.id);await(gone?d.delete():d.set(m))}catch(e){if(!gone)say('Saved on this phone only')}};
function keptList(){$('klist').replaceChildren(...kept.map(m=>{const d=document.createElement('div'),B=(t,f)=>{const b=document.createElement('button');b.type='button';b.textContent=t;b.onclick=f;d.append(b);return b};
  B(m.name,()=>{mark();unpack(m);$('kept').close();goScreen(scr);redo();save()});
  B(m.def?'Default':'Make default',()=>{const old=kept.find(q=>q.def);for(const q of kept)q.def=q==m&&old!=m;keptList();local();for(const q of new Set([old,m]))if(q)keepDb(q);say(m.def?m.name+' is now the default look':'No default look now')}).setAttribute('aria-pressed',!!m.def);
  B('Remove',()=>{kept=kept.filter(q=>q!=m);keptList();local();keepDb(m,1)});return d}));$('none').hidden=!!kept.length;$('kbtn').textContent=kept.length?`Mixes (${kept.length})`:'Mixes'}
$('keep').onclick=async()=>{const n=kept.reduce((a,m)=>Math.max(a,m.n||0),0)+1,m={...pack(),id:'m'+Date.now().toString(36),n,name:'Mix '+n};kept.push(m);keptList();say('Kept as Mix '+n);local();keepDb(m)};
const box2=on=>{$('ct').hidden=$('load').hidden=!on;if(on){$('ct').value='';$('ct').focus()}};$('kbtn').onclick=()=>{keptList();box2(0);$('kept').showModal()};$('kx').onclick=()=>$('kept').close();$('fresh').onclick=()=>{const d=kept.find(q=>q.def);mark();if(d){const s=scr;unpack(d);scr=s;calc()}else house();home();$('kept').close();redo();save();say('Back to your default look')};
// a look travels as plain text: every style, every part set on its own, and the custom pads
$('copy').onclick=async()=>{const{s:a,l,x,pads,sizes,p}=pack(),t=JSON.stringify({joyportal:1,s:a,l,x:JSON.parse(x),pads,sizes,p});try{await navigator.clipboard.writeText(t);say('Copied. Paste it anywhere to share it');$('kept').close()}catch(e){$('ct').hidden=false;$('load').hidden=true;$('ct').value=t;$('ct').select()}};
$('paste').onclick=()=>box2(1);$('load').onclick=()=>{const t=$('ct').value;let o=0;try{o=JSON.parse(t.slice(t.indexOf('{'),t.lastIndexOf('}')+1))}catch(e){}if(!o||o.joyportal!==1||!o.s){$('ct').focus();$('bad').hidden=false;return}$('bad').hidden=true;mark();put(o.s,o.l,o.p,o.x,o.pads,o.sizes);home();$('kept').close();redo();save();say('Look loaded. Undo brings yours back')};

// ---------- start
let moved=0;addEventListener('pointerdown',()=>{moved=1},{once:true});
function start(d){let m=d&&d.s?d:null;if(!m)try{m=JSON.parse(localStorage.getItem('portalmix'))}catch(e){}if(m&&m.s)unpack(m);else house();tellTouch();cat=catsOf(scr)[2];home();try{kept=JSON.parse(localStorage.getItem('portalkept'))||[]}catch(e){}
 if(!catsOf(scr).includes(cat))cat='touch';screens();setPal(S.color,LV.vivid);seedStrokes(380);ro.observe($('stage'));size();show(cat);keptList();
 Promise.all(['expanded 800 14px Archivo','500 13px Plex','700 13px Plex','condensed 600 13px Archivo','500 13px PlexMono'].map(f=>document.fonts.load(f).catch(()=>0))).then(()=>{relay();thumbs()});
 wallImg.onload=()=>{if(W){caches(W,H,Math.min(2,devicePixelRatio||1));dB=1;kick();if(cat=='touch'||cat=='back')thumbs()}};wallImg.onerror=()=>{first=first&&2;kick()};wallImg.src='art/wall.webp';for(const k in PIC)PIC[k].onload=()=>{dP=1;kick();if(cat=='clips'||cat=='where')thumbs()};
 if(!m)setTimeout(()=>{if(window.__portalNative)return;say('Tap any part, then pick its look below. Or change this screen, or everywhere.',6000);playDemo()},700);cloud()}
async function cloud(){try{db=window.claude&&claude.use?await claude.use('db'):null;if(!db)return;const c=await db.doc('mix/current').get(),m=c.exists?c.data():null;let mine=null;try{mine=JSON.parse(localStorage.getItem('portalmix'))}catch(e){}if(m&&m.s&&!moved&&(!mine||m.at>mine.at)){unpack(m);goScreen(scr);redo()}const k=await db.collection('kept').get(),seen=new Set(kept.map(q=>q.id));for(const q of k.docs){const v=q.data();if(v&&v.s&&!seen.has(q.id))kept.push({...v,id:q.id})}kept.sort((a,b)=>(a.n||0)-(b.n||0));keptList();if(moved)push()}catch(e){}}
const hotr=window.claude&&claude.hot;hotr&&hotr.snapshot&&hotr.snapshot(pack);hotr&&hotr.ready?hotr.ready(start):start(hotr&&hotr.data);

/* A device's own name can be long: make the title narrower until it clears Joybot, then cut it with dots. */
(()=>{const t=document.getElementById('stage')||document.body,fit=()=>{const h=$('ti');if(!h||!h.offsetParent)return;const room=h.offsetParent.clientWidth-h.offsetLeft-78;h.style.fontStretch='';h.style.maxWidth='';h.style.overflow='';h.style.textOverflow='';h.style.fontSize='';for(const w of['112%','100%','88%','75%']){if(h.scrollWidth<=room)return;h.style.fontStretch=w}if(h.scrollWidth>room){h.style.maxWidth=room+'px';h.style.overflow='hidden';h.style.textOverflow='ellipsis'}};
new MutationObserver(m=>{if(m.some(x=>x.target.id=='ti'||x.target.parentNode?.id=='ti'||[...x.addedNodes].some(n=>n.id=='ti'||n.querySelector?.('#ti'))))fit()}).observe(t,{childList:true,subtree:true,characterData:true});addEventListener('resize',fit);document.fonts?.ready.then(fit);fit()})();
