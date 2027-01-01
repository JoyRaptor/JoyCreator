// Drawing kit for the Joy Portal mixer. Every part has several styles; each draw function takes the style's id first after the canvas.
const clamp=(v,a=0,b=1)=>Math.min(b,Math.max(a,v)),mix=(a,b,t)=>a+(b-a)*t,TAU=Math.PI*2;
const hx=h=>[1,3,5].map(i=>parseInt(h.slice(i,i+2),16));
const col=(h,a=1)=>{const c=hx(h);return`rgba(${c[0]},${c[1]},${c[2]},${clamp(a)})`};
const blend=(a,b,t)=>{const p=hx(a),q=hx(b);return'#'+p.map((v,i)=>Math.round(mix(v,q[i],t)).toString(16).padStart(2,'0')).join('')};

const COLORS={miami:['#ff4f9a','#b14dff','#38c8ff'],sunset:['#ffb14a','#ff4f86','#b23cff'],ocean:['#4ff0d0','#36b8ff','#7a5cff'],joybot:['#f06bff','#b04dff','#6a4cff'],flamingo:['#ffd0a0','#ff7a6b','#ff3f93'],lagoon:['#c4ffd9','#4ff0d0','#22b8d8'],moon:['#ffffff','#cfcbe4','#8f8ab0'],
 // A pad wears its program's own colors, unless he gave it others.
 'app-blender':['#ffa033','#ff6a2b','#3d8bff'],'app-zbrush':['#ffb35c','#e8692a','#a8627a'],'app-photoshop':['#55e0f9','#31a8ff','#5b5cff'],'app-krita':['#ff5fa8','#a06bff','#38c8ff'],'app-youtube':['#ff9a5c','#ff2d3d','#ff2f8f'],'app-vlc':['#ffe08a','#ff9a3d','#ff4f5e'],'app-media center':['#7dffd6','#38c8ff','#3f7dff'],'app-afterfx':['#d9c6ff','#a06bff','#5b5cff']};
let TABS=6;/* the app has one fewer: Agents holds nothing yet */
const DRAWER=[['note','Sound','#ff3f5f'],['laptop','Computers','#ff4fa0'],['folder','Files','#38f0c0'],['clip','Omniclip','#6f63ff'],['pad','Controls','#ffa53f'],['spark','Agents','#cc4dff']];
const LV={}; // levels, filled by the page
let PAL=COLORS.miami;const setPal=(id,vivid=1)=>{PAL=COLORS[id].map(c=>blend('#b9b6cc',c,vivid))};
const gr=(c,x0,y0,x1,y1,p=PAL)=>a=>{const g=c.createLinearGradient(x0,y0,x1+.01,y1);p.forEach((q,i)=>g.addColorStop(i/(p.length-1),col(q,a)));return g};
const W1=a=>`rgba(214,209,255,${clamp(a)})`;

// ---------- paths
// R is the Roundness slider: 0 sharp, .35 as designed, 1 as round as the shape allows
function poly(p,R=LV.round??.35){const P=new Path2D(),n=p.length;p=p.map((q,i)=>{const r=q[2]||0;if(r<=0)return[q[0],q[1],0];const a=p[(i+n-1)%n],b=p[(i+1)%n],u=[a[0]-q[0],a[1]-q[1]],v=[b[0]-q[0],b[1]-q[1]],l=Math.hypot(...u)||1,k=Math.hypot(...v)||1,w=Math.acos(clamp((u[0]*v[0]+u[1]*v[1])/l/k,-1,1)),x=Math.min(l,k)/2*Math.tan(w/2);return[q[0],q[1],Math.min(x,R<=.35?r*R/.35:mix(r,Math.max(r,Math.min(x,34)),(R-.35)/.65))]});const m=(a,b)=>[(a[0]+b[0])/2,(a[1]+b[1])/2],s=m(p[n-1],p[0]);P.moveTo(...s);for(let i=0;i<n;i++){const e=m(p[i],p[(i+1)%n]);P.arcTo(p[i][0],p[i][1],e[0],e[1],p[i][2]||0);P.lineTo(...e)}P.closePath();return P}
const SH={
 slant:(x,y,w,h)=>{const k=Math.min(h*.26,w*.27),r=Math.min(9,h*.2,w*.2);return poly([[x+k,y,r],[x+w,y,r],[x+w-k,y+h,r],[x,y+h,r]])},
 soft:(x,y,w,h)=>{const r=Math.min(14,h*.3);return poly([[x,y,r],[x+w,y,r],[x+w,y+h,r],[x,y+h,r]])},
 pill:(x,y,w,h)=>{const r=Math.min(w,h)/2-.1;return poly([[x,y,r],[x+w,y,r],[x+w,y+h,r],[x,y+h,r]])},
 squircle:(x,y,w,h)=>{const P=new Path2D(),a=w/2,b=h/2,q=Math.min(a,b),R=LV.round??.35,n=R<=.35?mix(18,4,R/.35):mix(4,2,(R-.35)/.65);for(let i=0;i<=72;i++){const t=i/72*TAU,u=Math.cos(t),v=Math.sin(t),X=Math.sign(u)*Math.abs(u)**(2/n)*q+Math.sign(u)*(a-q),Y=Math.sign(v)*Math.abs(v)**(2/n)*q+Math.sign(v)*(b-q);P.lineTo(x+a+X,y+b+Y)}P.closePath();return P},
 cut:(x,y,w,h)=>{const k=Math.min(14,h*.28);return poly([[x+k,y,2],[x+w,y,3],[x+w,y+h-k,2],[x+w-k,y+h,2],[x,y+h,3],[x,y+k,2]])},
 leaf:(x,y,w,h)=>{const r=Math.min(h*.48,w*.48);return poly([[x,y,r],[x+w,y,4],[x+w,y+h,r],[x,y+h,4]])},
 hex:(x,y,w,h)=>{const k=Math.min(h*.3,w*.3);return poly([[x+k,y,4],[x+w-k,y,4],[x+w,y+h/2,4],[x+w-k,y+h,4],[x+k,y+h,4],[x,y+h/2,4]])}};
// a strip that follows M(t,n): t runs 0 to 1 along it, n is how far off its middle
function band(M,len,t0,t1,h0,h1,sl=0){const P=new Path2D(),D=Math.max(.01,len*Math.abs(t1-t0)),R=LV.ends??.35,a=Math.min(R*h0,D/2),b=Math.min(R*h1,D/2),K=Math.max(a,b)>.4?5:0,n=Math.max(2,Math.ceil(D/7)),pt=(t,v)=>M(t-sl*v/len,v),q=[],cap=i=>[1-Math.cos(i/K*Math.PI/2),1-Math.sin(i/K*Math.PI/2)];for(let i=0;i<K;i++){const[x,y]=cap(i);q.push([a*x/D,a*y])}for(let i=0;i<=n;i++)q.push([mix(a,D-b,i/n)/D,0]);for(let i=K-1;i>=0;i--){const[x,y]=cap(i);q.push([1-b*x/D,b*y])}for(const[u,d]of q)P.lineTo(...pt(mix(t0,t1,u),d-mix(h0,h1,u)));for(const[u,d]of q.reverse())P.lineTo(...pt(mix(t0,t1,u),mix(h0,h1,u)-d));P.closePath();return P}
const cen=(M,t0,t1,len)=>{const P=new Path2D(),n=Math.max(2,Math.ceil(len*(t1-t0)/7));for(let i=0;i<=n;i++)P.lineTo(...M(mix(t0,t1,i/n),0));return P};

// ---------- light
function inner(c,P,g,a=1){const G=LV.glow*1.35;c.save();c.lineJoin='round';c.fillStyle=g(.2*a);c.fill(P);c.clip(P);for(const[w,k]of[[34,.1],[20,.15],[10,.24]]){c.lineWidth=w;c.strokeStyle=g(k*a*G);c.stroke(P)}c.restore();c.save();c.lineJoin='round';c.lineWidth=1.5;c.strokeStyle=g((.35+.65*LV.edge)*a);c.stroke(P);c.restore()}
function halo(c,P,g,a=1){const G=LV.glow*1.4;if(G*a<.02)return;c.save();c.lineJoin='round';c.lineCap='round';for(const[w,k]of[[20,.045],[12,.07],[6,.11]]){c.lineWidth=w;c.strokeStyle=g(k*a*G);c.stroke(P)}c.restore()}
const spr={};function glowAt(c,x,y,r,h,a){if(a<=.004||r<=0)return;let s=spr[h];if(!s){s=spr[h]=document.createElement('canvas');s.width=s.height=128;const q=s.getContext('2d'),g=q.createRadialGradient(64,64,0,64,64,64);for(let i=0;i<=10;i++)g.addColorStop(i/10,col(h,Math.pow(Math.cos(i/10*Math.PI/2),2.2)));q.fillStyle=g;q.fillRect(0,0,128,128)}c.save();c.globalAlpha=clamp(a);c.drawImage(s,x-r,y-r,2*r,2*r);c.restore()}

// ---------- pictures and words
const ops={};function icon(c,n,x,y,s,fill='#fff',k='#0b0a12'){if(!ops[n]){ops[n]=[];const d=document.createElement('div');d.innerHTML='<svg>'+IC[n]+'</svg>';for(const e of d.firstChild.children){const A=a=>+e.getAttribute(a)||0,P=e.tagName=='path'?new Path2D(e.getAttribute('d')):new Path2D();if(e.tagName=='rect')P.roundRect(A('x'),A('y'),A('width'),A('height'),A('rx'));if(e.tagName=='circle')P.arc(A('cx'),A('cy'),A('r'),0,TAU);ops[n].push([P,e.getAttribute('class')||'f'])}}
 c.save();c.translate(x-s/2,y-s/2);c.scale(s/24,s/24);c.lineCap=c.lineJoin='round';c.lineWidth=2;for(const[P,m]of ops[n]){c.fillStyle=c.strokeStyle=m[0]=='k'?k:fill;m=='s'||m=='ks'?c.stroke(P):c.fill(P)}c.restore()}
const SMALL={plex:s=>`500 ${s}px Plex`,archivo:s=>`500 ${s}px Archivo`,narrow:s=>`condensed 600 ${s*1.12}px Archivo`,mono:s=>`500 ${s*.92}px PlexMono`,wide:s=>`expanded 500 ${s*.88}px Archivo`};
let small='plex';const bold=f=>f.replace(/\b[56]00\b/,'700');
function T(c,s,x,y,size,fill,al='left',b=0,max=0){c.font=b?bold(SMALL[small](size)):SMALL[small](size);c.fillStyle=fill;c.textAlign=al;c.textBaseline='middle';if(max){let q=s;while(q.length>3&&c.measureText(q).width>max)q=q.slice(0,-2);if(q!=s)s=q.trimEnd()+'…'}c.fillText(s,x,y)}

// ---------- buttons that belong to a corner. q: 0 top left, 1 top right, 2 bottom left, 3 bottom right. (X,Y) is the outer corner, O the ring they sit around
function corner(kind,q,X,Y,O){const sx=q%2?-1:1,sy=q>1?-1:1;if(kind=='hug'){const I=O.in??6;X+=sx*Math.max(0,Math.abs(O.x-X)-O.R+I);Y+=sy*Math.max(0,Math.abs(O.y-Y)-O.R+I)}const m=(u,v,r=0)=>[X+sx*u,Y+sy*v,r],a=Math.abs(O.x-X),b=Math.abs(O.y-Y),gap=Math.hypot(a,b)-O.R,N=9,z=n=>Array(N+1).fill(0).map((_,i)=>n(i/N));let s,f,at;
 if(kind=='hug'){s=clamp(O.R*.38,44,80);const far=(p,k,R)=>k-Math.sqrt(Math.max(0,R*R-p*p));while(s>40&&Math.min(far(s-a,b,O.R),far(s-b,a,O.R))<17)s-=2;f=e=>{const R=O.R+e,S=s-e,v=far(S-a,b,R),u=far(S-b,a,R),A=Math.atan2(v-b,S-a),B=Math.atan2(S-b,u-a);return[m(e,e,18-e),m(S,e,8-e*.8),m(S,v,4),...z(t=>m(a+Math.cos(mix(A,B,t))*R,b+Math.sin(mix(A,B,t))*R)).slice(1,-1),m(u,S,4),m(e,S,8-e*.8)]};let t=0;while(t<99&&Math.hypot(t-a,t-b)>O.R)t++;at=t*.51}
 if(kind=='quarter'){s=Math.min(66,gap-1);f=e=>{const r=s-e,A=Math.asin(e/r);return[m(e,e,7),...z(t=>m(Math.cos(mix(A,Math.PI/2-A,t))*r,Math.sin(mix(A,Math.PI/2-A,t))*r,t==0||t==1?3:0))]};at=s*.42}
 if(kind=='wedge'){s=Math.min(84,gap*1.41-3);f=e=>{const l=s-3.41*e;return[m(e,e,12),m(e+l,e,7),m(e,e+l,7)]};at=s*.3}
 if(kind=='chop'){s=Math.min(56,gap*.92);f=e=>{const S=s-e,d=s*1.5-1.41*e-S;return[m(e,e,12-e),m(S,e,6),m(S,d,4),m(d,S,4),m(e,S,6)]};at=s*.44}
 if(kind=='drop'){s=Math.min(56,gap*.82);f=e=>{const S=s-e,r=(s-2*e)/2-.1;return[m(e,e,4),m(S,e,r),m(S,S,r),m(e,S,r)]};at=s/2}
 if(kind=='bracket'){s=Math.min(62,gap*.98);f=e=>{const i=e*.62,w=12-i,S=s-i;return[m(i,i,11-i),m(S,i,3),m(S,w,3),m(w,w,7),m(w,S,3),m(i,S,3)]};at=30}
 return{s,X,Y,at:m(at,at),P:e=>poly(f(e))}}
// draws one, in any button finish
function cornerBtn(c,kind,fin,q,X,Y,O,o){if(kind=='same'){const w=46;return btn(c,S.shape,fin,q%2?X-w:X,q>1?Y-w:Y,w,w,o)}const k=corner(kind,q,X,Y,O);return btn(c,(x,y,w)=>k.P((k.s-w)/2),fin,q%2?k.X-k.s:k.X,q>1?k.Y-k.s:k.Y,k.s,k.s,{...o,s:kind=='hug'?Math.min(o.s,Math.abs(k.at[0]-k.X)*1.1):o.s,at:k.at,ink:kind=='bracket'?'#fff':0})}

// ---------- buttons
// shapes that lean or are cut on one side can face the other way. shp is the button shape as chosen, mirror included
const ASYM=/^(slant|cut|leaf)$/,TASYM=/^(slant|strip|words)$/,mir=f=>(x,y,w,h)=>{const P=new Path2D();P.addPath(f(x,y,w,h),new DOMMatrix([-1,0,0,1,2*x+w,0]));return P},shp=(k=S.shape)=>S.flip=='on'&&ASYM.test(k)?mir(SH[k]):SH[k],lean=()=>S.shape!='slant'?0:S.flip=='on'?-2:2;
// the dark body under a key, as strong as he set it
const under=(c,P)=>{if(LV.under>.01){c.save();c.globalAlpha*=LV.under;c.fillStyle=S.behind||'#000000';c.fill(P);c.restore()}};
function btn(c,shape,fin,x,y,w,h,o={}){const hot=o.hot||0,on=o.on||0,k=Math.max(hot,on),sh=typeof shape=='function'?shape:shp(shape),P=sh(x,y,w,h),p=o.p||PAL,g=gr(c,x,y,x+w,y+h,p),E=.2+LV.edge;let dark=0;c.lineJoin='round';under(c,P);
 if(fin=='outline'){c.lineWidth=1.3;c.strokeStyle=W1(.36*E);c.stroke(P);if(k){halo(c,P,g,k);c.fillStyle=g(.2*k);c.fill(P);c.lineWidth=1.8;c.strokeStyle=g(k);c.stroke(P)}}
 if(fin=='flat'){c.fillStyle='rgba(255,255,255,.085)';c.fill(P);if(k){c.fillStyle=g(k);c.fill(P);dark=k>.5}}
 if(fin=='glow'){inner(c,P,g,.42+.58*k);if(k)halo(c,P,g,k)}
 if(fin=='edge'){c.fillStyle='rgba(255,255,255,.055)';c.fill(P);c.save();c.beginPath();c.rect(x-4,y+h*.55,w+8,h*.45+4);c.clip();c.lineWidth=2.4;c.strokeStyle=g(.9*Math.min(1,E));c.stroke(P);c.restore();if(k){c.fillStyle=g(.3*k);c.fill(P)}}
 if(fin=='full'){c.fillStyle=g(.86+.14*k);c.fill(P);if(k)halo(c,P,g,k);dark=1}
 if(fin=='bare'&&k){c.fillStyle=g(.24*k);c.fill(P)}
 if(fin=='double'){c.lineWidth=1.1;c.strokeStyle=W1(.3*E);c.stroke(P);const Q=sh(x+4.5,y+4.5,w-9,h-9);c.strokeStyle=k?g(.5+.5*k):W1(.5*E);c.stroke(Q);if(k){c.fillStyle=g(.28*k);c.fill(Q)}}
 const ink=o.ink||(dark?'#0b0714':'#fff'),cx=o.at?o.at[0]:x+w/2,cy=o.at?o.at[1]:y+h/2;if(o.ic)icon(c,o.ic,cx,cy,o.s||24,ink,dark?p[1]:'#0b0a12');if(o.t)T(c,o.t,cx,cy+.5,14.5,ink,'center',1);return P}

// ---------- sliders and partial rings share one set of styles. v null: nobody knows the value, so there is the outline and a mark in the middle
function bar(c,kind,M,len,th,v,on=0){const no=v==null;v=clamp(no?-1:v);const a=M(0,0),b=M(1,0),g=gr(c,a[0],a[1],b[0],b[1]),h=th/2,E=.2+LV.edge,A=.78+.22*on;c.save();c.lineJoin=c.lineCap='round';
 if(kind=='glow'){const t=band(M,len,0,1,h-1,h-1);c.fillStyle='rgba(255,255,255,.035)';c.fill(t);c.lineWidth=1.1;c.strokeStyle=W1(.26*E);c.stroke(t);if(!no){const f=band(M,len,0,Math.max(.05,v),h-1,h-1);if(on)halo(c,f,g,on);inner(c,f,g,A)}}
 if(kind=='flat'){c.fillStyle='rgba(255,255,255,.09)';c.fill(band(M,len,0,1,h,h,.32));c.fillStyle=g(.96);if(!no)c.fill(band(M,len,0,Math.max(.04,v),h,h,.32))}
 if(kind=='line'){c.lineWidth=1.4;c.strokeStyle=W1(.3*E);c.stroke(cen(M,0,1,len));if(!no){const f=cen(M,0,Math.max(.01,v),len);halo(c,f,g,.9);c.lineWidth=3;c.strokeStyle=g(1);c.stroke(f);const k=M(v,0);c.beginPath();c.arc(...k,6.5+2*on,0,TAU);c.fillStyle='#fff';c.fill();c.lineWidth=2.5;c.strokeStyle=PAL[1];c.stroke()}}
 if(kind=='blocks'){const n=Math.max(5,Math.round(len/11));for(let i=0;i<n;i++){const l=!no&&(i+.5)/n<=v;c.fillStyle=l?g(.95):'rgba(255,255,255,.1)';c.fill(band(M,len,i/n,(i+.66)/n,h*.86,h*.86,.3))}}
 if(kind=='ticks'){const n=Math.max(9,Math.round(len/6.2));for(let i=0;i<=n;i++){const t=i/n,q=no?0:Math.exp(-(((t-v)*len/20)**2)),l=!no&&t<=v,s=h*(.36+.6*q);c.beginPath();c.moveTo(...M(t,-s));c.lineTo(...M(t,s));c.lineWidth=l?1.9:1.2;c.strokeStyle=l?g(.98):W1(.34*E+.4*q);c.stroke()}}
 if(kind=='wedge'){c.fillStyle='rgba(255,255,255,.09)';c.fill(band(M,len,0,1,1,h));if(!no){const f=band(M,len,0,Math.max(.03,v),1,mix(1,h,v));c.fillStyle=g(.96);c.fill(f)}}
 if(kind=='dots'){const n=Math.max(5,Math.round(len/(th*.66)));for(let i=0;i<n;i++){const t=(i+.5)/n,r=mix(1.5,h*.72,t),l=!no&&t<=v+.5/n,p=M(t,0);c.beginPath();c.arc(...p,r,0,TAU);if(l){c.fillStyle=g(.96);c.fill()}else{c.lineWidth=1.1;c.strokeStyle=W1(.34*E);c.stroke()}}}
 if(no)middle(c,M,h);c.restore()}
// the mark in the middle of a slider whose value nobody knows
function middle(c,M,h){const q=Math.max(3.5,h*.62);c.lineCap='round';c.lineWidth=2.6;c.strokeStyle='rgba(255,255,255,.92)';c.beginPath();c.moveTo(...M(.5,-q));c.lineTo(...M(.5,q));c.stroke()}

// ---------- the turning ring: ang is where the finger is, lit is how awake it is
function ring(c,kind,cx,cy,r0,r1,ang,lit){const m=(r0+r1)/2,w=r0-r1,E=.2+LV.edge,near=a=>{let d=Math.abs(a-ang)%TAU;d=Math.min(d,TAU-d);return Math.exp(-((d/.62)**2))};
 const cg=a=>{const g=c.createConicGradient(ang-Math.PI,cx,cy),L=.25+.75*lit;for(const[s,p,k]of[[0,2,.05],[.28,2,.14],[.4,1,.62],[.5,0,1],[.6,1,.62],[.72,2,.14],[1,2,.05]])g.addColorStop(s,col(PAL[p],a*k*L));return g},ci=r=>{const P=new Path2D();P.arc(cx,cy,r,0,TAU);return P},an=(a,b)=>{const P=new Path2D();P.arc(cx,cy,a,0,TAU);P.moveTo(cx+b,cy);P.arc(cx,cy,b,0,TAU,true);return P};
 c.save();c.lineJoin='round';
 if(kind=='line'){for(const r of[r0,r1]){c.lineWidth=1.3;c.strokeStyle=W1(.32*E);c.stroke(ci(r));halo(c,ci(r),cg,1);c.lineWidth=2.2;c.strokeStyle=cg(1);c.stroke(ci(r))}}
 if(kind=='flat'){const P=an(r0,r1);c.fillStyle='rgba(255,255,255,.075)';c.fill(P);c.fillStyle=cg(1);c.fill(P)}
 if(kind=='glow'){const P=an(r0,r1);c.fillStyle='rgba(255,255,255,.03)';c.fill(P);c.lineWidth=1.1;c.strokeStyle=W1(.28*E);c.stroke(P);inner(c,P,cg,1)}
 if(kind=='sunset'){c.save();c.clip(an(r0,r1));const g=gr(c,cx,cy-r0,cx,cy+r0);let y=cy-r0,i=0;const pass=f=>{y=cy-r0;i=0;while(y<cy+r0){const u=(y-cy+r0)/(2*r0),H=u<.44?r0*.9:mix(15,4,(u-.44)/.56),G=u<.44?3:mix(3,8,(u-.44)/.56);c.fillStyle=f;c.fillRect(cx-r0,y,2*r0,H);y+=H+G;if(++i>40)break}};pass(g(.36));pass(cg(.95));c.restore()}
 if(kind=='film'){for(const r of[r0,r1]){c.lineWidth=1.2;c.strokeStyle=W1(.3*E);c.stroke(ci(r))}const n=Math.round(TAU*m/12);for(let i=0;i<n;i++){const a=i/n*TAU,k=near(a)*(.3+.7*lit);for(const s of[-1,1]){c.save();c.translate(cx+Math.cos(a)*(m+s*w*.3),cy+Math.sin(a)*(m+s*w*.3));c.rotate(a);const P=new Path2D();P.roundRect(-3.2,-2.7,6.4,5.4,1.6);if(k>.08){c.fillStyle=col(PAL[k>.62?0:1],k);c.fill(P)}c.lineWidth=1;c.strokeStyle=k>.3?col(PAL[0],k):W1(.32*E);c.stroke(P);c.restore()}}}
 if(kind=='ticks'){for(let i=0;i<96;i++){const a=i/96*TAU,k=near(a)*(.3+.7*lit),l=w*((i%8?.2:.36)+.3*k);c.beginPath();c.moveTo(cx+Math.cos(a)*(m-l),cy+Math.sin(a)*(m-l));c.lineTo(cx+Math.cos(a)*(m+l),cy+Math.sin(a)*(m+l));c.lineWidth=1.3+k*1.2;c.strokeStyle=k>.1?col(PAL[k>.62?0:1],.3+k):W1(.38*E);c.stroke()}}
 if(kind=='broken'){c.lineCap='round';for(let i=0;i<4;i++){const a=i*TAU/4+.2,b=a+TAU/4-.4,P=new Path2D();P.arc(cx,cy,m,a,b);c.lineWidth=w*.5;c.strokeStyle='rgba(255,255,255,.085)';c.stroke(P);const mid=(a+b)/2,k=clamp(near(mid)*1.5)*(.35+.65*lit);if(k>.05){c.strokeStyle=gr(c,cx+Math.cos(a)*m,cy+Math.sin(a)*m,cx+Math.cos(b)*m,cy+Math.sin(b)*m)(k);c.stroke(P)}}}
 c.restore()}

// ---------- the touch surface
function pad(c,kind,x,y,w,h,on=0,px=x+w/2,py=y+h/2){const pr=Math.min(14,h*.3),P=poly([[x,y,pr],[x+w,y,pr],[x+w,y+h,pr],[x,y+h,pr]],LV.padr),E=.2+LV.edge,rg=a=>{const g=c.createRadialGradient(px,py,0,px,py,Math.max(w,h)*.75);PAL.forEach((q,i)=>g.addColorStop(i*.34,col(q,a*(1-i*.3))));g.addColorStop(1,col(PAL[2],0));return g},lin=gr(c,x,y,x+w,y+h);c.save();c.lineJoin=c.lineCap='round';
 if(kind=='outline'){c.lineWidth=1.3;c.strokeStyle=W1(.38*E);c.stroke(P);if(on){c.lineWidth=2;c.strokeStyle=rg(on);c.stroke(P)}}
 if(kind=='corners'){const q=Math.min(26,h*.25),r=Math.min(q-.1,13*(LV.padr??.35)/.35);c.lineWidth=2;for(const s of on?[0,1]:[0]){c.strokeStyle=s?lin(on):W1(.6*E);for(const[a,b,i,j]of[[x,y,1,1],[x+w,y,-1,1],[x+w,y+h,-1,-1],[x,y+h,1,-1]]){c.beginPath();c.moveTo(a+i*q,b);c.arcTo(a,b,a,b+j*q,r);c.lineTo(a,b+j*q);c.stroke()}}}
 if(kind=='sheet'){c.fillStyle='rgba(255,255,255,.06)';c.fill(P);if(on){c.fillStyle=rg(.22*on);c.fill(P)}}
 if(kind=='glow'){inner(c,P,lin,.5+.5*on)}
 if(kind=='dots'){c.save();c.clip(P);for(let i=x+13;i<x+w-6;i+=17)for(let j=y+13;j<y+h-6;j+=17){const d=Math.hypot(i-px,j-py),k=on*Math.exp(-((d/70)**2));c.beginPath();c.arc(i,j,1.1+k*1.4,0,TAU);c.fillStyle=k>.05?col(PAL[k>.5?0:1],.3+k):W1(.34*E);c.fill()}c.restore()}
 if(kind=='horizon'){const g=c.createLinearGradient(0,y,0,y+h);g.addColorStop(0,col(PAL[1],.2+.1*on));g.addColorStop(.8,col(PAL[1],0));c.fillStyle=g;c.fillRect(x,y,w,h);const L=new Path2D();L.moveTo(x,y);L.lineTo(x+w,y);halo(c,L,lin,1);c.lineWidth=2;c.strokeStyle=lin(.95);c.stroke(L)}
 if(kind=='open'){c.lineWidth=1.3;c.strokeStyle=W1(.4*E*(1-on));const a=x+w/2,b=y+h/2;c.beginPath();c.moveTo(a-9,b);c.lineTo(a+9,b);c.moveTo(a,b-9);c.lineTo(a,b+9);c.stroke()}
 c.restore()}

// ---------- drawers: sel is where the highlight is right now, and may be between two
/* how much waits for him behind a tab: a small yellow number at its sign (home.js says how much) */
function tabDot(c,i,x,y,n=(window.tabDots||{})[i]){if(!n)return;c.save();c.shadowBlur=0;c.fillStyle='#ffd166';c.beginPath();c.arc(x,y,8,0,7);c.fill();T(c,n>9?'9+':n,x,y+.5,n>9?9:11,'#14111f','center',1);c.restore()}
function tabs(c,kind,x,y,w,h,sel,o={}){const n=o.n||TABS,cw=w/n,s=Math.round(sel),lab=!o.bare,ih=lab?h-19:h,E=.2+LV.edge,near=i=>clamp(1-Math.abs(i-sel)),fl=S.flipT=='on',SL=fl?mir(SH.slant):SH.slant;c.save();c.lineJoin='round';
 const lb=(i,k)=>{if(lab)T(c,DRAWER[i][1],x+cw*(i+.5),y+h-7,11.5,k>.5?'#fff':'rgba(196,192,220,.86)','center',k>.5)};
 if(kind=='slant'){for(let i=0;i<n;i++){const k=near(i),q=DRAWER[i][2],a=x+cw*i+1.5,P=SL(a,y,cw-3,ih);c.fillStyle='rgba(255,255,255,.07)';c.fill(P);c.save();c.beginPath();c.rect(a-3,y+ih*.72,cw+6,ih);c.clip();c.lineWidth=2.2;c.strokeStyle=col(q,.95*(1-k));c.stroke(P);c.restore();if(k){const g=gr(c,a,y,a+cw,y+ih);halo(c,P,g,k*.8);c.fillStyle=g(k);c.fill(P)}icon(c,DRAWER[i][0],a+cw/2-1.5,y+ih/2,ih*.5,k>.5?'#0b0714':q,k>.5?PAL[1]:'#0b0a12');lb(i,k)}}
 if(kind=='line'||kind=='lit'){for(let i=0;i<n;i++){const k=near(i),a=x+cw*(i+.5);if(kind=='lit'&&k)glowAt(c,a,y+ih/2,ih*.9,PAL[1],.55*k*LV.glow*1.3);icon(c,DRAWER[i][0],a,y+ih/2-1,ih*(.48+(kind=='lit'?.14*k:0)),kind=='lit'&&k>.5?gr(c,2,2,22,22)(1):k>.5?'#fff':'rgba(206,202,230,.72)');lb(i,k)}if(kind=='line'){const a=x+cw*sel+cw*.18,L=new Path2D();L.moveTo(a,y+ih-1);L.lineTo(a+cw*.64,y+ih-1);const g=gr(c,a,0,a+cw*.64,0);c.lineCap='round';halo(c,L,g,.9);c.lineWidth=3;c.strokeStyle=g(1);c.stroke(L)}}
 if(kind=='pill'){const P=SH.pill(x,y,w,ih);c.fillStyle='rgba(255,255,255,.055)';c.fill(P);c.lineWidth=1.1;c.strokeStyle=W1(.26*E);c.stroke(P);const a=x+cw*sel+3,Q=SH.pill(a,y+3,cw-6,ih-6);c.fillStyle=gr(c,a,y,a+cw,y+ih)(1);c.fill(Q);for(let i=0;i<n;i++){const k=near(i);icon(c,DRAWER[i][0],x+cw*(i+.5),y+ih/2,ih*.48,k>.5?'#0b0714':'rgba(230,227,248,.85)',k>.5?PAL[1]:'#0b0a12');lb(i,k)}}
 if(kind=='strip'){const P=SL(x,y,w,ih),k=ih*.26,z=fl?-1:1,a=x+cw*sel;c.save();c.clip(P);inner(c,SL(a-k*(fl?.8:.1),y+1,cw+k*.9,ih-2),gr(c,a,y,a+cw,y+ih),1);c.restore();c.lineWidth=1.3;c.strokeStyle=W1(.38*E);c.stroke(P);for(let i=1;i<n;i++){c.beginPath();c.moveTo(x+cw*i+z*k*.5+2,y+5);c.lineTo(x+cw*i-z*k*.5+3,y+ih-5);c.strokeStyle=W1(.2*E);c.stroke()}for(let i=0;i<n;i++){icon(c,DRAWER[i][0],x+cw*(i+.5)+2,y+ih/2,ih*.48,near(i)>.5?'#fff':'rgba(206,202,230,.76)');lb(i,near(i))}}
 if(kind=='folder'){const a=x+cw*sel,b=a+cw,P=new Path2D(),r=11,B=y+ih;P.moveTo(x-20,B);P.lineTo(a-6,B);P.arcTo(a+2,B,a+2,y,8);P.arcTo(a+2,y+1,b,y+1,r);P.arcTo(b-2,y+1,b-2,B,r);P.arcTo(b-2,B,b+20,B,8);P.lineTo(x+w+20,B);const g=gr(c,a-60,0,b+60,0);c.save();const F=new Path2D(P);c.beginPath();c.rect(a-8,y,cw+16,ih);c.clip();c.fillStyle=g(.16);c.fill(F);c.restore();halo(c,P,g,.7);c.lineWidth=1.8;c.strokeStyle=g(.95);c.stroke(P);for(let i=0;i<n;i++){icon(c,DRAWER[i][0],x+cw*(i+.5),y+ih/2+1,ih*.47,near(i)>.5?'#fff':'rgba(206,202,230,.72)');lb(i,near(i))}}
 if(kind=='words'){const wide=Math.min(w*.48,176),cs=(w-wide)/(n-1);let a=x;for(let i=0;i<n;i++){const k=near(i),ww=mix(cs,wide,k),q=DRAWER[i][2];if(k>.02){const P=SL(a+1,y+2,ww-2,h-6);c.fillStyle=gr(c,a,y,a+ww,y+h)(k*.96);c.fill(P)}icon(c,DRAWER[i][0],a+(k>.5?25:ww/2),y+h/2-1,24,k>.5?'#0b0714':q,k>.5?PAL[0]:'#0b0a12');if(k>.75){c.save();c.beginPath();c.rect(a,y,ww-6,h);c.clip();c.globalAlpha=(k-.75)*4;c.font=`expanded 800 ${o.bare?11:14.5}px Archivo`;c.fillStyle='#0b0714';c.textAlign='left';c.textBaseline='middle';c.fillText(DRAWER[i][1],a+42,y+h/2);c.restore()}a+=ww}}
 if(kind!='strip'&&kind!='words')for(let i=0;i<n;i++)tabDot(c,i,x+cw*(i+.5)+14,y+ih/2-9);
 c.restore()}

// ---------- wires. P is a list of points with 45 degree bends
const plen=p=>p.slice(1).reduce((s,q,i)=>s+Math.hypot(q[0]-p[i][0],q[1]-p[i][1]),0);
function along(p,d){for(let i=1;i<p.length;i++){const l=Math.hypot(p[i][0]-p[i-1][0],p[i][1]-p[i-1][1]);if(d<=l||i==p.length-1){const t=l?clamp(d/l):0;return[mix(p[i-1][0],p[i][0],t),mix(p[i-1][1],p[i][1],t)]}d-=l}return p[0]}
function route(a,b){const dx=b[0]-a[0],dy=b[1]-a[1],X=Math.abs(dx),Y=Math.abs(dy),s=Math.sign(dy)||1,q=Math.sign(dx)||1;if(Y>=X){const m=(Y-X)/2;return[a,[a[0],a[1]+s*m],[b[0],a[1]+s*(m+X)],b]}const m=(X-Y)/2;return[a,[a[0]+q*m,a[1]],[a[0]+q*(m+Y),b[1]],b]}
function shift(p,d){const o=[];p=p.filter((q,i)=>!i||Math.hypot(q[0]-p[i-1][0],q[1]-p[i-1][1])>.4);if(p.length<2)return p;const nn=i=>{const a=p[i],b=p[i+1],l=Math.hypot(b[0]-a[0],b[1]-a[1])||1;return[-(b[1]-a[1])/l,(b[0]-a[0])/l]};for(let i=0;i<p.length;i++){const u=nn(Math.max(0,i-1)),v=nn(Math.min(p.length-2,i)),k=1+u[0]*v[0]+u[1]*v[1];o.push([p[i][0]+(u[0]+v[0])/k*d,p[i][1]+(u[1]+v[1])/k*d])}return o}
const line=(p,r=5)=>{const P=new Path2D();P.moveTo(...p[0]);for(let i=1;i<p.length-1;i++)P.arcTo(p[i][0],p[i][1],p[i+1][0],p[i+1][1],r);P.lineTo(...p[p.length-1]);return P};
function wire(c,kind,p,o={}){const a=o.a??1,A=a*(.12+LV.wire),q=o.p||PAL,e=p[p.length-1],g=gr(c,p[0][0],p[0][1],e[0],e[1],q),dot=(z,r=3.2)=>{c.beginPath();c.arc(...z,r,0,TAU);c.fillStyle='#0b0a12';c.fill();c.lineWidth=1.5;c.strokeStyle=col(q[q.length-1],A);c.stroke()};c.save();c.lineCap=c.lineJoin='round';if(o.dash)c.setLineDash([3,6]);
 if(kind=='strands'){const n=o.n||3;for(let i=0;i<n;i++){const P=line(shift(p,(i-(n-1)/2)*(o.gap||4.4)));if(!o.dash)halo(c,P,g,.45*A);c.lineWidth=1.3;c.strokeStyle=g(A);c.stroke(P)}}
 if(kind=='hair'){const P=line(p);if(!o.dash)halo(c,P,g,.7*A);c.lineWidth=1.6;c.strokeStyle=g(A);c.stroke(P);c.setLineDash([]);dot(p[0]);dot(e)}
 if(kind=='curve'){const P=new Path2D(),s=p[0],v=Math.abs(e[1]-s[1])>=Math.abs(e[0]-s[0])*.4||o.v;P.moveTo(...s);v?P.bezierCurveTo(s[0],mix(s[1],e[1],.6),e[0],mix(s[1],e[1],.4),...e):P.bezierCurveTo(mix(s[0],e[0],.6),s[1],mix(s[0],e[0],.4),e[1],...e);if(!o.dash)halo(c,P,g,.8*A);c.lineWidth=2.2;c.strokeStyle=g(A);c.stroke(P)}
 if(kind=='dots'){c.setLineDash([.1,o.dash?11:6.5]);c.lineWidth=3;c.strokeStyle=g(A);c.stroke(line(p,2))}
 if(kind=='ribbon'){const P=line(p,8);c.lineCap='butt';c.lineWidth=o.n>3?13:8;c.strokeStyle=g(A*(o.dash?.4:.8));c.stroke(P)}
 if(kind=='ends'){c.setLineDash([]);dot(p[0]);dot(e)}
 c.restore()}

// ---------- one row of the omniclip
function clip(c,kind,i,n,x,y,w,h,o){const u=i/(n-1||1),E=.2+LV.edge,big=i==0,on=o.on||0,g=gr(c,x,y,x+w,y+h),hot=u<.45;let ink='#fff',sub='rgba(208,204,230,.86)',X=x,Wd=w;c.save();c.lineJoin='round';const pic=(P,a=1)=>{if(!big||!o.img)return;c.save();c.clip(P);c.fillStyle='rgba(8,6,18,.9)';c.fillRect(x,y,w,h);const s=Math.max(w*.5/o.img.width,h/o.img.height),iw=Math.max(w*.5,o.img.width*s),X0=x+w-iw;c.globalAlpha=a;c.drawImage(o.img,X0,y-h*.12,iw,iw*o.img.height/o.img.width);c.globalAlpha=1;const f=c.createLinearGradient(X0,0,X0+iw*.5,0);f.addColorStop(0,'rgba(8,6,18,1)');f.addColorStop(1,'rgba(8,6,18,0)');c.fillStyle=f;c.fillRect(x,y,w,h);c.restore()};
 if(kind=='bands'){const q=[blend('#ff8a5a',PAL[0],.4),PAL[0],blend(PAL[0],PAL[1],.7),blend(PAL[1],'#3a3fd0',.55),blend(PAL[2],'#1d2470',.72)][Math.min(4,Math.round(u*4))],r=blend(q,PAL[1],.55);X=0;Wd=x+w;const f=c.createLinearGradient(0,0,Wd,0);f.addColorStop(0,q);f.addColorStop(.72,r);f.addColorStop(1,col(r,0));c.fillStyle=f;if(big&&o.img){c.save();c.beginPath();c.rect(0,y,Wd,h);c.clip();const s=Math.max(Wd*.4/o.img.width,h/o.img.height);c.drawImage(o.img,Wd*.6,y-h*.12,o.img.width*s,o.img.height*s);const z=c.createLinearGradient(0,0,Wd,0);z.addColorStop(0,q);z.addColorStop(.6,q);z.addColorStop(.8,col(q,.25));z.addColorStop(1,col(r,0));c.fillStyle=z;c.fillRect(0,y,Wd,h);c.restore()}else c.fillRect(0,y,Wd,h);if(hot){ink='#12061a';sub='rgba(18,6,26,.78)'}else sub='rgba(255,255,255,.86)';if(on){c.fillStyle=`rgba(255,255,255,${.16*on})`;c.fillRect(0,y,Wd,h)}}
 if(kind=='flatrow'){const P=SH.slant(x,y,w,h);c.fillStyle=g(.9-.5*u);c.fill(P);X=x+6;Wd=w-14}
 if(kind=='outline'){const P=SH.soft(x,y,w,h);pic(P);c.lineWidth=1.3;c.strokeStyle=W1(.34*E);c.stroke(P);if(big||on){const a=Math.max(on,big?.85:0);halo(c,P,g,a*.7);c.lineWidth=1.8;c.strokeStyle=g(a);c.stroke(P)}}
 if(kind=='glow'){const P=SH.soft(x,y,w,h);pic(P,.75);inner(c,P,g,big?1:.34+.5*on+(1-u)*.2)}
 if(kind=='film'){c.fillStyle='rgba(255,255,255,.035)';c.fillRect(x,y-3,w,h+6);const P=new Path2D();P.roundRect(x+17,y,w-34,h,5);pic(P);c.lineWidth=1.2;c.strokeStyle=big||on?g(.95):W1(.3*E);c.stroke(P);for(let j=y+2;j<y+h-5;j+=11)for(const a of[x+4,x+w-12]){const Q=new Path2D();Q.roundRect(a,j,8,6,2);c.lineWidth=1;c.strokeStyle=W1(.36*E);if(big){c.fillStyle=g(.9);c.fill(Q)}else c.stroke(Q)}X=x+13;Wd=w-26}
 if(kind=='slant'){const P=SH.slant(x,y,w,h);pic(P);if(!big){c.fillStyle='rgba(255,255,255,.065)';c.fill(P)}c.save();c.beginPath();c.rect(x-3,y+h*.7,w+6,h);c.clip();c.lineWidth=2.4;c.strokeStyle=g(1-u*.65);c.stroke(P);c.restore();if(on){c.fillStyle=g(.3*on);c.fill(P)}X=x+6}
 if(kind=='list'){if(big){const P=SH.soft(x,y,w,h);pic(P)}else if(on){c.fillStyle=g(.2*on);c.fillRect(x,y,w,h)}c.lineWidth=1;c.strokeStyle=W1(.22*E);c.beginPath();c.moveTo(x,y+h+2);c.lineTo(x+w,y+h+2);c.stroke()}
 if(o.title){const ix=X+(kind=='bands'?x+14:22);if(big){c.font=`expanded 800 ${Math.min(19,h*.24)}px Archivo`;c.fillStyle=ink;c.textAlign='left';c.textBaseline='middle';c.fillText(o.title,ix-8,y+h-34,(o.img?w*.66:w)-24);T(c,o.sub,ix-8,y+h-14,12.5,sub)}else{icon(c,o.ic,ix,y+h/2,20,o.sw||ink,o.sw?'#fff':hot&&kind=='bands'?PAL[0]:'#0b0a12');const tx=ix+20,mw=X+Wd-tx-10;if(h>38){T(c,o.title,tx,y+h/2-8,14,ink,'left',1,mw);T(c,o.sub,tx,y+h/2+9.5,12,sub,'left',0,mw)}else T(c,o.title,tx,y+h/2,14,ink,'left',1,mw)}}
 c.restore()}

// ---------- the undo trail. list: [{len, pr:[0..1], c, pts}], oldest first; upto = how many still stand
function trail(c,kind,x,y,w,h,list,upto,hot=0){const cy=y+h/2,g=gr(c,x,0,x+w*.86,0,[blend(PAL[2],'#2a2a80',.35),PAL[1],PAL[0]]),E=.2+LV.edge,end=x+w*.88,out=[];let e=end;c.save();c.lineJoin=c.lineCap='round';
 for(let i=list.length-1;i>=0&&e>x-10;i--){const s=list[i],l=kind=='film'?h*1.28:kind=='dots'?19:kind=='chips'?h*.92:clamp(s.len*.42,17,78);out.push([i,e-l,e]);e-=l+(kind=='line'?0:kind=='dots'?0:5)}
 if(kind=='dots'||kind=='line'){c.lineWidth=1.3;c.strokeStyle=W1(.28*E);c.beginPath();c.moveTo(x,cy);c.lineTo(x+w,cy);c.stroke()}else{c.setLineDash([2,5]);c.lineWidth=1;c.strokeStyle=W1(.3);c.beginPath();c.moveTo(end+8,cy);c.lineTo(x+w,cy);c.stroke();c.setLineDash([])}
 for(const[i,a,b]of out){const s=list[i],live=i<upto,last=i==list.length-1,k=last&&live?hot:0,pr=t=>s.pr[Math.min(s.pr.length-1,Math.floor(t*s.pr.length))],av=s.pr.reduce((p,q)=>p+q,0)/s.pr.length;
  if(kind=='pieces'){const P=new Path2D(),H=t=>3+h*.42*pr(t),n=14;for(let j=0;j<=n;j++)P.lineTo(mix(a,b,j/n)+H(j/n)*.3,cy-H(j/n));for(let j=n;j>=0;j--)P.lineTo(mix(a,b,j/n)-H(j/n)*.3,cy+H(j/n));P.closePath();if(live){c.fillStyle=g(.94);c.fill(P);c.lineWidth=2.5;c.strokeStyle=g(.94);c.stroke(P)}else{c.lineWidth=1.1;c.strokeStyle=W1(.36*E);c.stroke(P)}if(k){halo(c,P,g,k);c.fillStyle=`rgba(255,255,255,${.85*k})`;c.fill(P)}}
  if(kind=='dots'){const r=3+av*5.5,m=(a+b)/2;c.beginPath();c.arc(m,cy,r,0,TAU);c.fillStyle=live?g(1):'#0b0a12';c.fill();if(!live){c.lineWidth=1.2;c.strokeStyle=W1(.4*E);c.stroke()}if(k)glowAt(c,m,cy,26,PAL[0],k)}
  if(kind=='film'){const P=new Path2D();P.roundRect(a+1,cy-h*.36,b-a-2,h*.72,4);c.fillStyle='rgba(255,255,255,.05)';c.fill(P);c.lineWidth=last&&live?1.8:1.1;c.strokeStyle=last&&live?g(1):W1(.34*E*(live?1:.6));c.stroke(P);if(s.pts&&s.pts.length>1){const X=s.pts.map(p=>p[0]),Y=s.pts.map(p=>p[1]),x0=Math.min(...X),y0=Math.min(...Y),q=Math.min((b-a-13)/(Math.max(...X)-x0+1),(h*.5)/(Math.max(...Y)-y0+1)),ox=(a+b)/2-(Math.max(...X)-x0)*q/2,oy=cy-(Math.max(...Y)-y0)*q/2;c.save();c.globalAlpha=live?1:.3;c.beginPath();for(const p of s.pts)c.lineTo(ox+(p[0]-x0)*q,oy+(p[1]-y0)*q);c.lineWidth=2.2;c.strokeStyle=s.c;c.stroke();c.restore()}if(k){c.fillStyle=`rgba(255,255,255,${.7*k})`;c.fill(P)}for(let j=a+4;j<b-4;j+=8){c.fillStyle=W1(.3*E);c.fillRect(j,cy-h*.47,4,2.4);c.fillRect(j,cy+h*.41,4,2.4)}}
  if(kind=='bars'){const n=Math.max(2,Math.floor((b-a)/5));for(let j=0;j<n;j++){const q=3+h*.42*pr(j/n),X=a+(j+.5)*(b-a)/n;c.lineWidth=2.6;c.beginPath();c.moveTo(X,cy-q);c.lineTo(X,cy+q);c.strokeStyle=live?(k>.3?'#fff':g(1)):W1(.22*E);c.stroke()}}
  if(kind=='chips'){const P=SH.slant(a,cy-h*.38,b-a+4,h*.76);c.fillStyle=col(s.c,live?1:.16);c.fill(P);if(last&&live){c.lineWidth=2;c.strokeStyle='#fff';c.stroke(P)}if(k){c.fillStyle=`rgba(255,255,255,${.7*k})`;c.fill(P)}}
  if(kind=='line'&&live){c.lineWidth=2+av*7;c.lineCap='butt';c.strokeStyle=k>.3?'#fff':g(1);c.beginPath();c.moveTo(a+1,cy);c.lineTo(b-1,cy);c.stroke()}}
 c.restore();return out}

// ---------- words that tell him something: what stands there fades, then the next comes up, as in the omnibar (PortalOmniNames)
function softly(e,t){if(e.dataset.to===t)return;e.dataset.to=t;
 const comes=()=>{e.textContent=t;if(t&&e.animate&&!still)e.animate([{opacity:0,translate:'0 4px'},{opacity:1,translate:'0 0'}],{duration:340,easing:'ease-out'})},still=typeof matchMedia=='function'&&matchMedia('(prefers-reduced-motion:reduce)').matches;
 if(!e.textContent||!e.animate||still||document.hidden)return comes();
 const a=e.animate([{opacity:getComputedStyle(e).opacity},{opacity:0}],{duration:170,fill:'forwards'});a.onfinish=()=>{a.cancel();if(e.dataset.to===t)comes()}}
// ---------- circuits: a fixed maze of traces that light can run along
let LAT=null,LATC=null,WALLC=null;const wallImg=new Image();
function lattice(W,H){const g=11,nx=Math.ceil(W/g),ny=Math.ceil(H/g),oc=new Uint8Array(nx*ny),L=[],D=[[1,0],[1,1],[0,1],[-1,1],[-1,0],[-1,-1],[0,-1],[1,-1]];let s=11;const R=()=>(s=(s*16807)%2147483647)/2147483647;
 for(let n=0;n<nx*ny*.34;n++){let x=R()*nx|0,y=R()*ny|0;if(oc[y*nx+x])continue;let d=(R()*4|0)*2;const P=[[x,y]];oc[y*nx+x]=1;for(let k=0,m=1+(R()*4|0);k<m;k++){let mv=0;for(let j=0,l=2+(R()*9|0);j<l;j++){const a=x+D[d][0],b=y+D[d][1];if(a<0||b<0||a>=nx||b>=ny||oc[b*nx+a])break;x=a;y=b;oc[y*nx+x]=1;mv++}if(!mv)break;P.push([x,y]);d=(d+(R()<.5?1:7))%8}if(P.length>1)L.push(P.map(([a,b])=>[(a+.5)*g,(b+.5)*g]))}return L}
const cv=(w,h,q)=>{const k=document.createElement('canvas');k.width=Math.max(1,w*q);k.height=Math.max(1,h*q);const c=k.getContext('2d');c.scale(q,q);return[k,c]};
const firm=(k,set)=>{if(window.createImageBitmap)createImageBitmap(k).then(set).catch(()=>{})};
let CQ=1;function caches(W,H,q){CQ=q;LAT=lattice(W,H);let[k,c]=cv(W,H,q);LATC=k;c.lineCap=c.lineJoin='round';c.strokeStyle=c.fillStyle='#fff';c.lineWidth=1.05;for(const p of LAT){c.stroke(line(p,3));c.beginPath();c.arc(...p[p.length-1],1.9,0,TAU);c.fill();c.beginPath();c.arc(...p[0],1.7,0,TAU);c.stroke()}const l=LATC;firm(l,b=>{if(LATC==l)LATC=b});
 [k,c]=cv(W,H,q);WALLC=k;if(wallImg.complete&&wallImg.naturalWidth){const S=430;for(let x=-60;x<W;x+=S)for(let y=-40;y<H;y+=S)c.drawImage(wallImg,x,y,S+.5,S+.5)}const m=WALLC;firm(m,b=>{if(WALLC==m)WALLC=b})}
let tmp=null;function reveal(c,src,x,y,R,a){if(!src||a<=.01)return;const q=CQ,n=Math.ceil(2*R*q);if(!tmp||tmp.width!=n){tmp=document.createElement('canvas');tmp.width=tmp.height=n}const t=tmp.getContext('2d');t.globalCompositeOperation='source-over';t.clearRect(0,0,n,n);const X=Math.round((x-R)*q),Y=Math.round((y-R)*q),l=Math.max(0,X),u=Math.max(0,Y),w=Math.min(src.width,X+n)-l,h=Math.min(src.height,Y+n)-u;if(w<=0||h<=0)return;t.drawImage(src,l,u,w,h,l-X,u-Y,w,h);t.globalCompositeOperation='source-in';const g=t.createRadialGradient(n/2,n/2,0,n/2,n/2,n/2);g.addColorStop(0,'#ffffff');g.addColorStop(.16,col(PAL[0],1));g.addColorStop(.45,col(PAL[1],.72));g.addColorStop(.75,col(PAL[2],.26));g.addColorStop(1,col(PAL[2],0));t.fillStyle=g;t.fillRect(0,0,n,n);c.save();c.globalAlpha=clamp(a);c.drawImage(tmp,x-R,y-R,2*R,2*R);c.restore()}

// ---------- what lights up under the finger. p:{x,y,tr:[[x,y,t]],rg:[[x,y,t]],ties:[{x,y,l}]}, k fades it out
const core=(c,p,a,s=1)=>{glowAt(c,p.x,p.y,46*s,PAL[1],.4*a);glowAt(c,p.x,p.y,24*s,PAL[0],.75*a);glowAt(c,p.x,p.y,9*s,'#ffffff',a)};
// a smooth tapering tail through points P, w(i) wide, painted p(i)
const ribbon=(c,P,w,p)=>{const e=P.map((q,i)=>{const a=P[Math.max(0,i-1)],b=P[Math.min(P.length-1,i+1)],d=Math.hypot(b[0]-a[0],b[1]-a[1])||1,k=w(i)/2/d;return[q[0]-(b[1]-a[1])*k,q[1]+(b[0]-a[0])*k,q[0]+(b[1]-a[1])*k,q[1]-(b[0]-a[0])*k]});for(let i=1;i<P.length;i++){const a=e[i-1],b=e[i];c.beginPath();c.moveTo(a[0],a[1]);c.lineTo(b[0],b[1]);c.lineTo(b[2],b[3]);c.lineTo(a[2],a[3]);c.closePath();c.fillStyle=p(i);c.fill()}};
const TOUCH={
 circuit(c,p,k,now){const R=mix(60,190,LV.reach),A=k*LV.strength*1.2;reveal(c,LATC,p.x,p.y,R,A);let n=0;c.save();c.lineCap='round';for(let i=0;i<LAT.length&&n<14;i++){const L=LAT[i],d=Math.hypot(L[0][0]-p.x,L[0][1]-p.y);if(d>R*.72||plen(L)<30)continue;n++;const l=plen(L),z=((now/1100+i*.377)%1)*(l+30),b=along(L,Math.min(l,z)),e=along(L,Math.max(0,z-14));c.lineWidth=2;c.strokeStyle=`rgba(255,255,255,${clamp(A*(1-d/R))})`;c.beginPath();c.moveTo(...e);c.lineTo(...b);c.stroke()}c.restore();core(c,p,A*.85,.9)},
 connect(c,p,k){const A=k*LV.strength*1.2;(p.ties||[]).slice(0,5).forEach((q,i)=>{const d=Math.hypot(q.x-p.x,q.y-p.y),far=mix(120,420,LV.reach);if(d<20)return;const a=A*(i?.75:1)*clamp((d-20)/16)*(d>far?mix(1,.6,clamp((d-far)/160)):1),P=line(route([p.x,p.y],[q.x,q.y])),g=gr(c,p.x,p.y,q.x,q.y);halo(c,P,g,a);c.save();c.lineWidth=i?1.2:1.9;c.strokeStyle=g(a);c.stroke(P);c.beginPath();c.arc(q.x,q.y,i?4:6.5,0,TAU);c.fillStyle=i?'#0b0a12':`rgba(255,255,255,${clamp(a)})`;c.fill();c.lineWidth=1.8;c.strokeStyle=col(PAL[2],a);c.stroke();c.restore();if(q.l){c.save();c.globalAlpha=clamp(a+.2)*k;T(c,q.l,q.x+(q.x<p.x?-12:12),q.y,13.5,'#fff',q.x<p.x?'right':'left',!i);c.restore()}});core(c,p,A*.9)},
 halo(c,p,k){const R=mix(60,190,LV.reach),A=k*LV.strength*1.2;glowAt(c,p.x,p.y,R*1.15,PAL[2],.3*A);glowAt(c,p.x,p.y,R*.75,PAL[1],.42*A);glowAt(c,p.x,p.y,R*.38,PAL[0],.72*A);glowAt(c,p.x,p.y,12,'#ffffff',A)},
 rings(c,p,k,now){const R=mix(60,190,LV.reach),A=k*LV.strength*1.2;c.save();for(const[x,y,t]of p.rg){const u=(now-t)/1000;if(u<0||u>1)continue;c.beginPath();c.arc(x,y,8+R*(1-(1-u)**2),0,TAU);c.lineWidth=2.4*(1-u)+.4;c.strokeStyle=col(PAL[u<.35?0:u<.7?1:2],A*(1-u));c.stroke()}c.restore();core(c,p,A*.85,.8)},
 comet(c,p,k,now){const A=k*LV.strength*1.2,life=mix(180,760,LV.reach),t=p.tr.filter(q=>now-q[2]<life);c.save();c.lineCap='butt';const U=t.map(q=>1-(now-q[2])/life);ribbon(c,t,i=>17*U[i]+.3,i=>col(PAL[U[i]>.6?0:U[i]>.3?1:2],.34*U[i]*A));ribbon(c,t,i=>3.4*U[i]+.3,i=>`rgba(255,255,255,${clamp(.9*U[i]*A)})`);c.restore();core(c,p,A*.9)},
 dots(c,p,k){const R=mix(50,160,LV.reach),A=k*LV.strength*1.2,g=15,x0=Math.floor((p.x-R)/g)*g,y0=Math.floor((p.y-R)/g)*g;for(let x=x0;x<=p.x+R;x+=g)for(let y=y0;y<=p.y+R;y+=g){const f=1-Math.hypot(x-p.x,y-p.y)/R;if(f<=0)continue;c.beginPath();c.arc(x,y,.7+f*f*4.6,0,TAU);c.fillStyle=col(f>.82?'#ffffff':PAL[f>.55?0:f>.28?1:2],A*Math.min(1,f*1.7));c.fill()}},
 wall(c,p,k){const R=mix(70,210,LV.reach),A=k*LV.strength*1.2;reveal(c,WALLC,p.x,p.y,R,A);core(c,p,A*.7,.9)}};

// ---------- what happens when the finger lifts. u runs 0 to 1 while light travels from a to b
const cube=(c,x,y,s,h,a)=>{const f=(P,q)=>{c.beginPath();P.forEach(z=>c.lineTo(x+z[0]*s,y+z[1]*s));c.closePath();c.fillStyle=q;c.fill()};f([[0,-.6],[1,-.1],[0,.4],[-1,-.1]],col(blend(h,'#ffffff',.45),a));f([[-1,-.1],[0,.4],[0,1],[-1,.5]],col(h,a));f([[1,-.1],[0,.4],[0,1],[1,.5]],col(blend(h,'#1a0f50',.5),a))};
const comet1=(c,P,u,a)=>{const l=plen(P),h=Math.min(1,u*1.18)*l,t=Math.max(0,u*1.18-.34)*l;if(h-t<.5)return;c.save();c.lineCap='butt';for(let i=0;i<14;i++){const p=along(P,mix(t,h,i/14)),q=along(P,mix(t,h,(i+1)/14)),k=(i+1)/14;for(const[w,b,z]of[[10,PAL[1],.16],[5,PAL[0],.4],[2.2,'#ffffff',1]]){c.lineWidth=w;c.strokeStyle=col(b,z*k*k*a);c.beginPath();c.moveTo(...p);c.lineTo(...q);c.stroke()}}c.restore();const e=along(P,h);if(u<.85)glowAt(c,...e,17,PAL[0],.9*a)};
const popR=(c,a,u,s=1)=>{for(const d of[0,.16]){const v=clamp((u-d)/(1-d));if(v<=0||v>=1)continue;c.beginPath();c.arc(a[0],a[1],(14+46*(1-(1-v)**2))*s,0,TAU);c.lineWidth=2.2*(1-v)+.3;c.strokeStyle=col(PAL[d?1:0],1-v);c.stroke()}};
const LETGO={drop(c,a,b,u){popR(c,a,Math.min(1,u*1.6),.62);comet1(c,[a,b],u,1)},
 run(c,a,b,u){popR(c,a,Math.min(1,u*1.6),.5);comet1(c,route(a,b),u,1)},
 pop(c,a,b,u){popR(c,a,u,1.5)},
 cubes(c,a,b,u){for(let i=0;i<8;i++){const t=i*.785+.3,v=clamp(u*1.25-i*.03),r=34*Math.sin(Math.min(1,v*2)*Math.PI/2)*(1-clamp(v*1.4-.4)),e=v*v,x=mix(a[0],b[0],e)+Math.cos(t)*r,y=mix(a[1],b[1],e)+Math.sin(t)*r;if(v>0&&v<1)cube(c,x,y,3.6+i%3,PAL[i%3],1-v*.35)}},
 flash(){},fade(){}};

// ---------- layers behind everything
function backdrop(c,W,H,L,hz=.4){c.fillStyle='#040309';c.fillRect(0,0,W,H);const y=H*hz;
 if(L.horizon){let g=c.createLinearGradient(0,0,0,y);g.addColorStop(0,col('#0a0a30',L.horizon*.7));g.addColorStop(1,col(blend(PAL[1],'#12103e',.55),L.horizon));c.fillStyle=g;c.fillRect(0,0,W,y);g=c.createLinearGradient(0,y,0,H);g.addColorStop(0,col(blend(PAL[1],'#0a0826',.76),L.horizon));g.addColorStop(.6,col('#040309',0));c.fillStyle=g;c.fillRect(0,y,W,H-y)}
 if(L.fog)for(const[a,b,r,q,k]of[[.12,.2,.75,2,.5],[.95,.34,.7,1,.45],[.3,.72,.8,1,.4],[.9,.95,.75,0,.3]])glowAt(c,W*a,H*b,Math.max(W,H*.6)*r,blend(PAL[q],'#101050',.4),k*L.fog);
 if(L.sun){const r=Math.min(W*.33,y*.86),cx=W/2;c.save();c.globalAlpha=L.sun;c.beginPath();c.rect(0,0,W,y);c.clip();c.beginPath();c.arc(cx,y,r,0,TAU);c.clip();const g=c.createLinearGradient(0,y-r,0,y);g.addColorStop(0,'#ffc45e');g.addColorStop(.4,'#ff5f84');g.addColorStop(1,'#a02cf0');c.fillStyle=g;let j=y-r;while(j<y){const u=(j-y+r)/r,b=u<.4?r*.42:mix(11,4,(u-.4)/.6);c.fillRect(cx-r,j,2*r,b);j+=b+(u<.4?2:mix(2,5,(u-.4)/.6))}c.restore()}
 if(L.horizon||L.sun){const a=Math.max(L.horizon,L.sun*.8),g=gr(c,0,0,W,0,[PAL[2],PAL[0],PAL[1]]),P=new Path2D();P.moveTo(0,y);P.lineTo(W,y);c.lineWidth=1.4;c.strokeStyle=g(a*.6);c.stroke(P);c.lineWidth=9;c.strokeStyle=g(a*.14);c.stroke(P)}
 if(L.floor){c.save();c.beginPath();c.rect(0,y,W,H-y);c.clip();c.lineWidth=1;for(let i=1;i<16;i++){const u=(i/15)**2.3,j=y+u*(H-y)*1.1;c.strokeStyle=col(PAL[1],L.floor*(.12+.5*u));c.beginPath();c.moveTo(0,j);c.lineTo(W,j);c.stroke()}for(let i=-14;i<=14;i++){const g=c.createLinearGradient(0,y,0,H);g.addColorStop(0,col(PAL[1],0));g.addColorStop(1,col(PAL[1],L.floor*.6));c.strokeStyle=g;c.beginPath();c.moveTo(W/2+i*13,y);c.lineTo(W/2+i*108,H);c.stroke()}c.restore()}
 const lay=(src,a)=>{if(!src||!a)return;const[k,t]=cv(W,H,CQ);t.drawImage(src,0,0,W,H);t.globalCompositeOperation='source-in';t.fillStyle=gr(t,0,0,W,H,[blend(PAL[2],'#8f8ab0',.35),blend(PAL[1],'#8f8ab0',.35),blend(PAL[0],'#8f8ab0',.35)])(1);t.fillRect(0,0,W,H);c.save();c.globalAlpha=a;c.drawImage(k,0,0,W,H);c.restore()};
 lay(WALLC,L.wall*.55);lay(LATC,L.circuit*.7);
 if(L.stars){let s=5;const R=()=>(s=(s*16807)%2147483647)/2147483647;for(let i=0;i<70;i++){const x=R()*W,j=R()*H,r=.5+R()*1.1;c.beginPath();c.arc(x,j,r,0,TAU);c.fillStyle=col(['#ffffff',PAL[2],PAL[0]][i%3],L.stars*(.25+.6*R()));c.fill()}for(let i=0;i<6;i++)cube(c,R()*W,R()*H,2.6+R()*3,PAL[i%3],L.stars*.6)}}
