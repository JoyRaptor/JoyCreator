// The 3D Joybot from the orbit pad demo. makeBot(canvas) gives back draw(view) and fit(w,h).
function makeBot(cv){const T=THREE,scene=new T.Scene(),cam=new T.PerspectiveCamera(30,1,.1,100);
 const ren=new T.WebGLRenderer({canvas:cv,antialias:true,alpha:true});
 const gR=new T.Group(),gP=new T.Group(),gY=new T.Group();scene.add(gR);gR.add(gP);gP.add(gY);
 const key=new T.DirectionalLight(0xfff1e2,3.4),rim=new T.DirectionalLight(0xe060ff,2.4),cool=new T.DirectionalLight(0x4397fd,1.8);
 rim.position.set(-5,2,-5);cool.position.set(5,-1,-4);scene.add(key,rim,cool,new T.HemisphereLight(0xdfe6ff,0x54406a,1.5));
 const mats=[],mat=(c,r,o={})=>{const m=new T.MeshStandardMaterial({color:c,roughness:r,...o});mats.push(m);return m};
 const shell=mat(0xffffff,.42,{vertexColors:true}),cream=mat(0xe8c79a,.55),rose=mat(0xe0566f,.45),gold=mat(0xc08a3e,.3,{metalness:.55}),dark=mat(0x2a1016,.4),
  glass=mat(0xffc04a,.25,{emissive:0xff9d1c,emissiveIntensity:.85}),neon=mat(0xff5ad9,.4,{emissive:0xff1fb4,emissiveIntensity:1.3});
 const Y0=.35,rad=y=>y>Y0?1.08*Math.sqrt(Math.max(0,1-((y-Y0)/1.2)**2)):1.08*Math.max(0,1-((Y0-y)/2.05)**2)**.78;
 const bot=new T.Group();gY.add(bot);
 const pts=[];for(let i=0;i<=72;i++){const y=-1.7+3.25*(1-Math.cos(Math.PI*i/72))/2;pts.push(new T.Vector2(Math.max(.0001,rad(y)),y))}
 const egg=new T.LatheGeometry(pts,120),ps=egg.attributes.position,col=[],grey=new T.Color(0xa9b3bd),blue=new T.Color(0x3556c9);
 for(let i=0;i<ps.count;i++){const a=Math.atan2(ps.getX(i),ps.getZ(i)),c=Math.abs(a)<1.02?grey:blue;col.push(c.r,c.g,c.b)}
 egg.setAttribute('color',new T.Float32BufferAttribute(col,3));bot.add(new T.Mesh(egg,shell));
 const spot=(y,a,out=0)=>{const g=new T.Group(),s=(rad(y+.01)-rad(y-.01))/.02,n=new T.Vector3(Math.sin(a),-s,Math.cos(a)).normalize(),r=rad(y);
  g.position.set(r*Math.sin(a),y,r*Math.cos(a)).addScaledVector(n,out);g.quaternion.setFromUnitVectors(new T.Vector3(0,0,1),n);bot.add(g);return g};
 const M=(to,geo,m,sx=1,sy=1,sz=1)=>{const o=new T.Mesh(geo,m);o.scale.set(sx,sy,sz);to.add(o);return o},ball=new T.SphereGeometry(1,36,24),tor=(r,t)=>new T.TorusGeometry(r,t,18,56);
 for(const s of[-1,1]){
  const e=spot(.5,s*.44,.05);M(e,ball,glass,.29,.29,.1);M(e,tor(.31,.065),gold);
  const h=spot(.38,s*1.5708,.03);M(h,ball,cream,.25,.33,.1);M(h,tor(.28,.085),rose,1,1.28,1.2)}
 const mo=spot(.04,0,.012);M(mo,new T.CircleGeometry(.17,32,Math.PI,Math.PI),dark);
 const be=spot(-.62,0,.0);M(be,ball,cream,.3,.4,.07);M(be,tor(.32,.05),rose,1,1.28,1);
 const seam=M(bot,tor(rad(-.2)+.004,.018),gold);seam.rotation.x=Math.PI/2;seam.position.y=-.2;
 const arms=[-1,1].map(s=>{const a=new T.Group();a.position.set(s*(rad(-.42)-.02),-.42,.05);bot.add(a);M(a,ball,gold,.11,.11,.11);
  M(a,new T.TubeGeometry(new T.QuadraticBezierCurve3(new T.Vector3(0,0,0),new T.Vector3(s*.5,-.12,.05),new T.Vector3(s*.48,-.78,.12)),24,.055,12),neon);
  const h=new T.Group();h.position.set(s*.48,-.95,.13);a.add(h);M(h,ball,cream,.16,.2,.13);for(let i=0;i<3;i++){const f=M(h,ball,cream,.055,.14,.06);f.position.set((i-1)*.09,-.2,.02)}const th=M(h,ball,cream,.055,.12,.06);th.position.set(-s*.16,-.04,.05);th.rotation.z=-s*.7;return a});
 const hov=[[.52,.05,-2.0],[.3,.042,-2.32]].map(([r,t,y])=>{const o=M(bot,tor(r,t),neon);o.rotation.x=Math.PI/2;o.position.y=y;return o});
 const tip=M(bot,new T.ConeGeometry(.08,.2,20),gold);tip.rotation.x=Math.PI;tip.position.y=-2.62;

 key.position.set(3,5,6);
 return{draw(v){gP.rotation.x=v.pitch;gR.rotation.z=v.roll||0;gY.rotation.y=v.yaw;cam.position.z=11;gY.position.y=.62;arms[1].rotation.z=.25;for(const m of mats)m.wireframe=!!v.wire;ren.render(scene,cam)},
  fit(s){ren.setPixelRatio(Math.min(2,devicePixelRatio||1));ren.setSize(s,s,false);cam.aspect=1;cam.updateProjectionMatrix()}}}
