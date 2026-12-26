// The live scene: southern India from orbit, with the real shape of the coast and rail lines, and trains drawn as comets.
const Scene = (() => {
  const RAD = 57.3, api = {}, STILL = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const xz = (la, lo) => [(lo - 79) * .98, 11 - la], cur = (x, z, h = 0) => Math.sqrt(Math.max(RAD * RAD - x * x - z * z, 1)) - RAD + h;
  const mix = (a, b, k) => a + (b - a) * k, cl = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), ss = (a, b, v) => { v = cl((v - a) / (b - a)); return v * v * (3 - 2 * v); };
  const buzz = p => { if (navigator.vibrate && navigator.userActivation && navigator.userActivation.hasBeenActive) navigator.vibrate(p); };
  const rnd = (a, b) => a + Math.random() * (b - a);

  // ---------- Map data, baked once into two textures: height, land, town lights, distance from the coast.
  const COAST = [[8.09, 77.55], [8.25, 77.12], [8.48, 76.92], [8.88, 76.57], [9.5, 76.32], [9.96, 76.22], [10.6, 76.02], [11.25, 75.77], [11.87, 75.35], [12.87, 74.82], [13.9, 74.6], [14.8, 74.1], [15.5, 73.75], [17, 73.28], [19, 72.8], [20.4, 72.8], [21.1, 72.65], [22.2, 72.5], [21.6, 72.2], [20.7, 70.95], [20.9, 70.35], [22.2, 68.95], [23, 68.5], [24.8, 67], [25.2, 64.6], [25.1, 58], [42, 58], [42, 100], [16, 100], [16, 94.2], [19, 94], [20.8, 92.3], [22.4, 91.8], [22, 90.5], [21.7, 89.5], [21.7, 88.1], [21.5, 87.1], [20.3, 86.65], [19.8, 85.85], [18.3, 84.1], [17.7, 83.3], [16.8, 82.3], [16.35, 81.7], [15.95, 81.1], [15.8, 80.75], [15.4, 80.15], [14.6, 80.17], [14, 80.13], [13.6, 80.25], [13.08, 80.3], [12.6, 80.2], [12.2, 79.98], [11.93, 79.84], [11.4, 79.82], [10.8, 79.86], [10.28, 79.87], [10.3, 79.4], [9.95, 79.18], [9.7, 79.0], [9.35, 78.98], [9.29, 79.2], [9.17, 79.42], [9.22, 79.15], [9.18, 78.75], [9.05, 78.4], [8.78, 78.2], [8.4, 78.08], [8.2, 77.75]];
  const LANKA = [[9.7, 79.9], [9.82, 80.25], [9.25, 80.82], [8.55, 81.25], [7.7, 81.7], [6.87, 81.84], [6.12, 81.1], [5.92, 80.6], [6.03, 80.2], [6.93, 79.83], [8.03, 79.75], [8.97, 79.85]];
  const RIDGE = [[[8.3, 77.3], [9, 77.25], [9.6, 77.3], [10.1, 77.12], [10.35, 77]], [[10.2, 77.3], [10.22, 77.55]], [[11, 76.55], [11.4, 76.65], [11.9, 76], [12.5, 75.7], [13.5, 75.2], [14.5, 74.7], [16, 74.1], [18, 73.6], [20, 73.7]], [[11.35, 76.75], [11.75, 77.2]], [[11.75, 78.2], [11.85, 78.25]], [[11.25, 78.35], [11.4, 78.4]], [[11.25, 78.6], [11.35, 78.68]], [[11.7, 78.65], [11.95, 78.75]], [[12.4, 78.75], [12.65, 78.9]], [[13.55, 79.3], [13.9, 79.4]], [[14.5, 79], [16, 78.9]], [[10.18, 78.02], [10.25, 78.06]], [[6.8, 80.6], [7.2, 80.8]]];
  const TOWN = [['13.07,80.24', 3.2], ['12.97,77.59', 3.2], ['11.01,76.96', 1.9], ['9.92,78.12', 1.7], ['10.8,78.69', 1.6], ['11.66,78.15', 1.4], ['17.4,78.48', 3], ['9.97,76.28', 1.7], ['8.5,76.95', 1.4], ['11.25,75.78', 1.3], ['12.3,76.65', 1.2], ['12.87,74.85', 1.2], ['11.93,79.82', 1.1], ['6.93,79.87', 2], ['16.51,80.63', 1.6], ['17.7,83.25', 1.7], ['19.07,72.88', 3.6], ['18.52,73.86', 2.4], ['15.3,74.05', 1], ['15.36,75.12', 1.1], ['14.44,79.98', .9], ['21.15,79.08', 1.7], ['23.03,72.58', 2.5], ['22.57,88.36', 3], ['28.6,77.2', 4], ['20.27,85.84', 1.4], ['13.63,79.42', 1], ['17.98,79.6', 1], ['7.29,80.63', .9], ['9.66,80.02', .6]];

  const bake = (N, cx, cz, e) => {
    const px = (la, lo) => { const [x, z] = xz(la, lo); return [((x - cx) / e * .5 + .5) * N, ((z - cz) / e * .5 + .5) * N]; }, u = N / (2 * e);
    const layer = f => { const k = document.createElement('canvas'); k.width = k.height = N; const c = k.getContext('2d', { willReadFrequently: true }); c.fillStyle = '#000'; c.fillRect(0, 0, N, N); f(c); const d = c.getImageData(0, 0, N, N).data, o = new Float32Array(N * N); for (let i = 0; i < o.length; i++) o[i] = d[i * 4] / 255; return o; };
    const blur = (a, r) => { const b = new Float32Array(a.length); for (let pass = 0; pass < 2; pass++) for (const [s, t] of [[1, N], [N, 1]]) { for (let j = 0; j < N; j++) { let sum = 0; for (let i = -r; i <= r; i++) sum += a[j * t + cl(i, 0, N - 1) * s]; for (let i = 0; i < N; i++) { b[j * t + i * s] = sum / (2 * r + 1); sum += a[j * t + Math.min(i + r + 1, N - 1) * s] - a[j * t + Math.max(i - r, 0) * s]; } } a.set(b); } return a; };
    const poly = (c, l) => { c.beginPath(); l.forEach((q, i) => { const [x, y] = px(q[0], q[1]); i ? c.lineTo(x, y) : c.moveTo(x, y); }); };
    const land = layer(c => { c.fillStyle = '#fff'; poly(c, COAST); c.fill(); poly(c, LANKA); c.fill(); });
    const far = blur(Float32Array.from(land), Math.max(2, Math.round(u * .16))), near = blur(land, Math.max(1, Math.round(u * .014)));
    const rg = blur(layer(c => { c.strokeStyle = '#fff'; c.lineCap = 'round'; c.lineJoin = 'round'; RIDGE.forEach((l, i) => { c.lineWidth = u * (i < 3 ? .34 : .2); poly(c, l); c.stroke(); }); }), Math.max(1, Math.round(u * .07)));
    const lit = layer(c => {
      c.globalCompositeOperation = 'lighter';
      const spot = (la, lo, w) => { const [x, y] = px(la, lo), r = u * (.09 + .085 * w), g = c.createRadialGradient(x, y, 0, x, y, r); g.addColorStop(0, `rgba(255,255,255,${cl(.34 + .22 * w)})`); g.addColorStop(.3, `rgba(255,255,255,${cl(.12 + .1 * w)})`); g.addColorStop(1, 'rgba(255,255,255,0)'); c.fillStyle = g; c.fillRect(x - r, y - r, 2 * r, 2 * r); };
      c.lineCap = 'round'; for (const [w, a] of [[.05, .05], [.018, .1]]) { c.lineWidth = Math.max(1, u * w); c.strokeStyle = `rgba(255,255,255,${a})`; NET.forEach(l => { poly(c, l.map(k => [P[k][1], P[k][2]])); c.stroke(); }); }
      TOWN.forEach(([q, w]) => { const [la, lo] = q.split(',').map(Number); spot(la, lo, w); });
      Object.values(P).forEach(q => spot(q[1], q[2], .45));
      let sd = 7; const R = () => (sd = sd * 16807 % 2147483647) / 2147483647;
      for (let i = 0; i < 1500; i++) spot(8 + R() * 20, 73 + R() * 14, R() * R() * .32 - .55);
      for (let i = 0; i < 420; i++) spot(8.2 + R() * 5.2, 76.8 + R() * 3.4, R() * R() * .4 - .5);
    });
    const T = new Float32Array(4096); { let sd = 11; for (let i = 0; i < 4096; i++) T[i] = (sd = sd * 16807 % 2147483647) / 2147483647; }
    const vn = (x, y) => { const i = Math.floor(x), j = Math.floor(y), f = x - i, g = y - j, a = f * f * (3 - 2 * f), b = g * g * (3 - 2 * g), h = (p, q) => T[((p * 57 + q * 131) % 4096 + 4096) % 4096]; return mix(mix(h(i, j), h(i + 1, j), a), mix(h(i, j + 1), h(i + 1, j + 1), a), b); };
    const out = new Uint16Array(N * N * 4), H = THREE.DataUtils.toHalfFloat;
    for (let j = 0, i = 0; j < N; j++) for (let k = 0; k < N; k++, i++) {
      let h = 0; const r = rg[i];
      if (r > .01) { const x = k / u, y = j / u; let a = .5; for (let o = 0, f = 5; o < 5; o++, f *= 2.05, a *= .5) h += a * (1 - Math.abs(2 * vn(x * f + o * 9, y * f) - 1)); h = r * Math.max(0, (.1 + h) * 1.25 - (1 - r) * .75 * vn(x * 4 + 3, y * 4)); }
      out[i * 4] = H(h); out[i * 4 + 1] = H(near[i]); out[i * 4 + 2] = H(lit[i] * Math.min(1, near[i] * 1.3)); out[i * 4 + 3] = H(far[i]);
    }
    const t = new THREE.DataTexture(out, N, N, THREE.RGBAFormat, THREE.HalfFloatType); t.minFilter = t.magFilter = THREE.LinearFilter; t.needsUpdate = true; return t;
  };

  const COMMON = `
#define PI 3.14159265

uniform float T,day,dusk;uniform vec3 sun,eye;
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h1(i),h1(i+vec2(1,0)),f.x),mix(h1(i+vec2(0,1)),h1(i+vec2(1,1)),f.x),f.y);}
float fb(vec2 p){float s=0.,a=.5;for(int i=0;i<4;i++){s+=a*ns(p);p=p*2.03+7.1;a*=.5;}return s;}
vec3 limb(vec3 d){float w=pow(max(dot(normalize(d.xz+1e-4),normalize(sun.xz)),0.),2.5);
 vec3 n=vec3(.07,.17,.30),k=mix(vec3(.20,.30,.50),vec3(1.,.50,.20),w*.95),a=vec3(.66,.83,.95);
 return mix(mix(n,k,dusk),a,day);}`;
  const GV = `uniform sampler2D tA,tB;varying vec3 W;vec4 tex(vec2 p){return mix(texture2D(tB,(p+vec2(0.,10.))/40.+.5),texture2D(tA,p/8.+.5),smoothstep(4.,3.6,max(abs(p.x),abs(p.y))));}
void main(){vec3 p=position;p.y+=tex(p.xz).r*.10;W=p;gl_Position=projectionMatrix*viewMatrix*vec4(p,1.);}`;
  const GF = COMMON + `
uniform sampler2D tA,tB;uniform float alarm,dim;uniform vec3 aCol;varying vec3 W;
vec4 tex(vec2 p){return mix(texture2D(tB,(p+vec2(0.,10.))/40.+.5),texture2D(tA,p/8.+.5),smoothstep(4.,3.6,max(abs(p.x),abs(p.y))));}
vec3 speck(vec2 p,float f,float d){vec2 q=p*f,w=fwidth(q);float lod=smoothstep(.9,.25,max(w.x,w.y));if(lod<=0.)return vec3(0);
 vec2 i=floor(q),c=fract(q)-.5;float r=h1(i),b=h1(i+7.3);vec2 o=(vec2(h1(i+3.1),h1(i+5.7))-.5)*.6;
 float s=.10+.12*b,v=smoothstep(s,0.,length(c-o))*step(r,d)*(.35+b)*(.85+.15*sin(T*2.+r*40.));
 return mix(vec3(1.,.62,.28),vec3(.86,.93,1.),step(.78,b))*v*lod;}
void main(){
 vec2 p=W.xz;vec4 m=tex(p);float n=fb(p*7.),n2=fb(p*34.);
 float ld=smoothstep(.44,.56,m.g+(n2-.5)*.22);float e=.011;
 vec3 N=normalize(vec3(m.r-tex(p+vec2(e,0.)).r,e/.16,m.r-tex(p+vec2(0.,e)).r)+vec3((n2-.5)*.012,0.,(n-.5)*.01));
 vec3 v=W-eye;float t=length(v);v/=t;
 vec3 L=normalize(mix(vec3(-.55,.5,-.35),vec3(sun.x,max(sun.y,.16),sun.z),max(day,dusk)));float lam=max(dot(N,L),0.);
 // daylight
 float delta=exp(-dot((p-vec2(.42,.12))*vec2(1.6,2.4),(p-vec2(.42,.12))*vec2(1.6,2.4))*1.6);
 vec3 dl=mix(vec3(.55,.53,.36),vec3(.40,.46,.27),smoothstep(.3,.7,n));dl=mix(dl,vec3(.70,.61,.45),smoothstep(.55,.8,n2)*.5);
 dl=mix(dl,vec3(.27,.45,.22),clamp(delta*.9+smoothstep(-2.,-2.9,p.x)*.8,0.,1.));dl=mix(dl,vec3(.13,.28,.15),clamp(m.r*2.2,0.,1.));
 dl*=.52+.62*lam;
 vec3 ds=mix(vec3(.02,.17,.33),vec3(.12,.50,.56),smoothstep(.02,.5,m.a+(n-.5)*.06));
 vec3 wn=normalize(vec3((ns(p*46.+T*.25)-.5)*.10,1.,(ns(p*46.-T*.2+9.)-.5)*.10));
 float gl=pow(max(dot(reflect(v,wn),normalize(vec3(sun.x,max(sun.y,.12),sun.z))),0.),70.);
 ds+=vec3(1.,.93,.78)*gl*.7;vec3 dc=mix(ds,dl,ld);
 vec2 cp=p*1.5+vec2(T*.006,0.);float cm=smoothstep(.56,.80,fb(cp)+.12*(fb(p*9.)-.5)),cs=smoothstep(.56,.80,fb(cp+vec2(.07,-.05)));
 dc=mix(dc*(1.-.28*cs),vec3(.97,.98,1.),cm*.72);
 // night
 vec3 nl=vec3(.030,.050,.080)+vec3(.05,.075,.11)*lam*(.35+m.r*1.7)+n2*.012,nsea=vec3(.010,.026,.052)+vec3(.02,.05,.07)*smoothstep(.0,.5,m.a);
 nsea+=limb(v)*gl*2.2*dusk;vec3 nc=mix(nsea,nl,ld);float d=m.b;
 vec3 lt=vec3(1.,.58,.25)*(d*d*1.5+d*.13)*(.55+.9*n2)+vec3(1.,.86,.66)*d*d*d*1.6+(speck(p,13.,d*1.1)*1.1+speck(p,34.,d*.95)+speck(p,88.,d*1.2)+speck(p,230.,d*1.25));
 nc+=lt*ld*dim*(1.-.25*dusk);
 vec3 kc=nc+dc*vec3(.42,.34,.38)*.55;kc+=vec3(.9,.42,.18)*max(dot(N,normalize(vec3(sun.x,.10,sun.z))),0.)*ld*.10;
 vec3 c=mix(mix(nc,kc,dusk),dc,day);
 c=mix(c,c*vec3(.75,.35,.35)+aCol*(.10+.42*exp(-length(p-eye.xz)*.22))*(.55+m.b+.5*n2),alarm);
 float f=1.-exp(-t*t*mix(.0032,.0042,day));c=mix(c,mix(limb(v),aCol*.5,alarm*.7)*mix(.72,1.,day),clamp(f,0.,.97));
 gl_FragColor=vec4(c,1.);}`;
  const SF = COMMON + `
varying vec3 D;uniform float alarm;uniform vec3 aCol;
void main(){vec3 d=normalize(D),o=eye+vec3(0.,${RAD.toFixed(1)},0.);float b=dot(o,d),hm=max(sqrt(max(dot(o,o)-b*b,0.))-${RAD.toFixed(1)},0.);
 vec3 l=mix(limb(d),aCol,alarm*.75);
 vec3 s=mix(mix(vec3(.008,.017,.040),vec3(.035,.065,.15),dusk),vec3(.11,.38,.66),day);s=mix(s,aCol*.05,alarm*.8);
 vec3 c=s+(l-s*day)*exp(-hm*mix(1.5,.62,day))*mix(.85,.95,day);c+=l*exp(-hm*11.)*(1.-day)*.75;
 vec2 q=vec2(atan(d.x,-d.z),d.y)*110.,i=floor(q);float r=h1(i);vec2 k=fract(q)-.5-(vec2(h1(i+1.7),h1(i+4.2))-.5)*.7;
 c+=vec3(.85,.92,1.)*step(.90,r)*smoothstep(.11,.0,length(k))*(1.-day)*smoothstep(.3,2.2,hm)*(.4+.6*sin(T*(1.+r*2.)+r*90.)*.5+.3)*(1.-dusk*.55);
 gl_FragColor=vec4(c,1.);}`;

  // ---------- Paths. Lines between two stations always bend the same way, so routes sit exactly on the network.
  const edges = {}, paths = {};
  const edge = (a, b) => {
    const k = a < b ? a + b : b + a; if (!edges[k]) {
      const [p, q] = a < b ? [a, b] : [b, a], A = xz(P[p][1], P[p][2]), B = xz(P[q][1], P[q][2]), l = Math.hypot(B[0] - A[0], B[1] - A[1]), n = Math.max(3, Math.ceil(l * 26)), o = [];
      let h = 0; for (const c of k) h = (h * 31 + c.charCodeAt(0)) % 997; const w = ((h % 7) - 3) / 3 * .045 * l, w2 = ((h % 5) - 2) / 2 * .02 * l;
      for (let i = 0; i <= n; i++) { const t = i / n, s = Math.sin(t * Math.PI) * w + Math.sin(t * Math.PI * 3) * w2; o.push([mix(A[0], B[0], t) - (B[1] - A[1]) / l * s, mix(A[1], B[1], t) + (B[0] - A[0]) / l * s]); }
      edges[k] = o;
    } return a < b ? edges[k] : [...edges[k]].reverse();
  };
  const path = codes => {
    const k = codes.join(' '); if (paths[k]) return paths[k];
    const pt = [], at = {}; codes.forEach((c, i) => { if (!i) { pt.push(xz(P[c][1], P[c][2])); at[c] = 0; return; } pt.push(...edge(codes[i - 1], c).slice(1)); at[c] = pt.length - 1; });
    const s = [0]; for (let i = 1; i < pt.length; i++) s[i] = s[i - 1] + Math.hypot(pt[i][0] - pt[i - 1][0], pt[i][1] - pt[i - 1][1]);
    const o = { pt, s, len: s[s.length - 1], at: Object.fromEntries(Object.entries(at).map(([c, i]) => [c, s[i]])) };
    o.pos = d => { d = cl(d, 0, o.len); let i = 1; while (i < s.length - 1 && s[i] < d) i++; const f = (d - s[i - 1]) / (s[i] - s[i - 1] || 1); return [mix(pt[i - 1][0], pt[i][0], f), mix(pt[i - 1][1], pt[i][1], f)]; };
    o.v3 = pt.map(q => [q[0], cur(q[0], q[1], .012), q[1]]); return paths[k] = o;
  };
  const ribbon = lines => {
    const p = [], a = [], b = [], s = [], ix = [];
    for (const l of lines) l.v3.forEach((q, i) => { const m = l.v3[Math.max(i - 1, 0)], n = l.v3[Math.min(i + 1, l.v3.length - 1)], k = p.length / 3; for (const d of [-1, 1]) { p.push(...q); a.push(...m); b.push(...n); s.push(d, l.s[i]); } if (i) ix.push(k - 2, k - 1, k, k, k - 1, k + 1); });
    const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute(p, 3)); g.setAttribute('pa', new THREE.Float32BufferAttribute(a, 3)); g.setAttribute('pb', new THREE.Float32BufferAttribute(b, 3)); g.setAttribute('sd', new THREE.Float32BufferAttribute(s, 2)); g.setIndex(ix); return g;
  };
  const LV = `attribute vec3 pa,pb;attribute vec2 sd;uniform vec2 R;uniform float w;varying float v,S;
void main(){mat4 m=projectionMatrix*viewMatrix;vec4 c=m*vec4(position,1.),a=m*vec4(pa,1.),b=m*vec4(pb,1.);vec2 d=(b.xy/max(b.w,.01)-a.xy/max(a.w,.01))*R;float l=length(d);d=l>1e-5?d/l:vec2(1,0);
v=sd.x;S=sd.y;c.xy+=vec2(-d.y,d.x)*sd.x*w/R*c.w;gl_Position=c;if(c.w<.05)gl_Position=vec4(2,2,2,1);}`;
  // mode 0 line, 1 soft glow, 2 comet tail, 3 pulse travelling ahead
  const LF = `uniform vec3 col;uniform float al,head,len,mode,T,brk,rc,rr,solid;varying float v,S;
void main(){float e=1.-abs(v),a=smoothstep(0.,.45,e);if(abs(S-rc)>rr)discard;
 if(mode>.5&&mode<1.5)a=e*e*.55;
 if(mode>1.5&&mode<2.5){float q=(S-(head-len))/len;if(q<0.||q>1.)discard;float sp=.72+.28*sin(S*70.-T*-9.);a=pow(q,2.2)*smoothstep(0.,.12+.88*q,e*(.25+.95*q))*mix(1.,sp,.6);}
 if(mode>2.5){float q=fract((S-head)/1.4-T*.22);if(S<head)discard;a*=smoothstep(.75,1.,q)*.9;}
 if(brk>.01&&mode<1.5)a*=mix(1.,step(.42,fract(S*15.))*.95,brk);
 a*=al;gl_FragColor=vec4(col*a,a*solid);}`;
  const lineMat = (o = {}) => new THREE.ShaderMaterial({ vertexShader: LV, fragmentShader: LF, transparent: true, depthTest: false, depthWrite: false, side: 2, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, uniforms: { R: { value: new THREE.Vector2(1, 1) }, w: { value: 1 }, col: { value: new THREE.Color(1, 1, 1) }, al: { value: 1 }, head: { value: 0 }, len: { value: 1 }, mode: { value: 0 }, T: { value: 0 }, brk: { value: 0 }, rc: { value: 0 }, rr: { value: 99 }, solid: { value: 0 }, ...Object.fromEntries(Object.entries(o).map(([k, v]) => [k, { value: v }])) } });
  const HV = `uniform float sz;void main(){gl_Position=projectionMatrix*viewMatrix*vec4(position,1.);gl_PointSize=sz;}`;
  const HF = `uniform vec3 col;uniform float al,ghost,day,T,big;void main(){vec2 p=(gl_PointCoord-.5)*2.;float d=length(p);
 float core=smoothstep(.115,.06,d),coma=pow(max(1.-d,0.),3.4),fl=smoothstep(.022,.0,abs(p.y))*pow(max(1.-abs(p.x),0.),3.)*big;
 float ring=smoothstep(.03,.0,abs(d-.21))*step(.32,fract(atan(p.y,p.x)*1.274));
 vec3 c=col*coma*.95+vec3(1.)*core+mix(col,vec3(1.),.5)*fl*.75;float a=max(core,coma*.2)*mix(.35,1.,day);
 float rim=smoothstep(.19,.16,d)*day;c=mix(c,mix(col,vec3(1.),core),rim);a=max(a,rim);
 vec3 g=vec3(.86,.9,.96)*ring;c=mix(c,mix(g,vec3(.12,.17,.26)*ring,day),ghost);a=mix(a,ring,ghost);
 gl_FragColor=vec4(c*al,a*al);}`;

  let R, scene, cam, U, lines = {}, tracks = [], fxs = [], labels = [], W = 1, H = 1, dpr = 1, clock = 0, last = 0, shake = 0, alarm = 0, alarmTo = 0, orbit = 0, cv, box;
  const view = { x: 0, z: 0, dist: 14, pitch: 34, head: 8, cy: .4 }, goal = { ...view }; let speed = 1.9;
  const light = { day: 0, dusk: 1, sun: [-1, .05, -.2] }, lightTo = { day: 0, dusk: 1, sun: [-1, .05, -.2] };

  api.path = path; api.view = view; api.goal = goal;
  api.setClock = (m, now) => {
    const f = (m - 380) / 690, el = f >= 0 && f <= 1 ? Math.sin(f * Math.PI) : -Math.min(Math.abs(f < 0 ? f : f - 1) * 3, 1);
    lightTo.day = ss(.1, .42, el); lightTo.dusk = ss(-.34, .0, el) * (1 - lightTo.day); const az = f < .5 ? 1 : -1;
    lightTo.sun = [az * Math.max(.15, 1 - Math.max(el, 0) * .75), Math.max(el, .03), -.42]; if (now) Object.assign(light, { ...lightTo, sun: [...lightTo.sun] });
  };
  api.look = (o, now) => { Object.assign(goal, o); speed = o.speed || 1.9; if (now) Object.assign(view, goal); };
  api.at = (la, lo) => { const [x, z] = xz(la, lo); return { x, z }; };
  // Trains to draw: [{id, codes, s, col, main, ghost, broken, dead}]
  api.setTrains = list => {
    tracks.forEach(t => { if (!list.some(l => l.id === t.id)) t.gone = true; });
    for (const l of list) {
      let t = tracks.find(x => x.id === l.id); const p = path(l.codes);
      if (!t) {
        const g = ribbon([p]), mk = (o, r) => { const m = new THREE.Mesh(g, lineMat(o)); m.renderOrder = r; m.frustumCulled = false; scene.add(m); return m; };
        t = { id: l.id, p, a: 0, glow: mk({ mode: 1 }, 3), core: mk({ mode: 0 }, 4), pulse: mk({ mode: 3 }, 5), tail: mk({ mode: 2 }, 6), rr: 99, s: l.s, size: 1, c: new THREE.Color(l.col), brk: 0, gh: 0 };
        const hg = new THREE.BufferGeometry(); hg.setAttribute('position', new THREE.Float32BufferAttribute([0, 0, 0], 3));
        t.head = new THREE.Points(hg, new THREE.ShaderMaterial({ vertexShader: HV, fragmentShader: HF, transparent: true, depthTest: false, depthWrite: false, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, uniforms: { sz: { value: 60 }, col: { value: t.c }, al: { value: 0 }, ghost: { value: 0 }, day: U.day, T: U.T, big: { value: 1 } } }));
        t.head.renderOrder = 9; t.head.frustumCulled = false; scene.add(t.head); tracks.push(t);
      }
      t.gone = false; t.o = l; t.to = new THREE.Color(l.col);
    }
  };
  api.pos = id => { const t = tracks.find(x => x.id === id); return t && t.p.pos(t.s); };
  api.alarm = (v, c) => { alarmTo = v; if (c) U.aCol.value.set(c); };
  api.labels = list => { labels = list; };
  api.spin = d => { orbit = cl(orbit + d, -38, 38); };

  const ringAt = (x, z, col, big = 1.6, life = 1.7) => {
    const m = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({ transparent: true, depthTest: false, depthWrite: false, blending: 2, uniforms: { k: { value: 0 }, col: { value: new THREE.Color(col) } }, vertexShader: 'varying vec2 u;void main(){u=uv*2.-1.;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}', fragmentShader: 'varying vec2 u;uniform float k;uniform vec3 col;void main(){float d=length(u),r=k*.95,w=.02+.12*k;float a=smoothstep(w,0.,abs(d-r))*(1.-k)+smoothstep(r,0.,d)*.35*pow(1.-k,3.);gl_FragColor=vec4(col*a*1.5,a);}' }));
    m.rotation.x = -Math.PI / 2; m.position.set(x, cur(x, z, .015), z); m.scale.setScalar(big); m.renderOrder = 7; scene.add(m);
    fxs.push({ t: 0, step(f, dt) { f.t += dt; m.material.uniforms.k.value = 1 - Math.pow(1 - cl(f.t / life), 2.4); if (f.t > life) { scene.remove(m); return true; } } });
  };
  const embers = (x, z, col, n = 260) => {
    const p = new Float32Array(n * 3), v = [], g = new THREE.BufferGeometry(); for (let i = 0; i < n; i++) { const a = rnd(0, 6.28), s = rnd(.05, .8) ** 1.4; p.set([x, cur(x, z, .02), z], i * 3); v.push([Math.cos(a) * s, rnd(.15, 1) * .75, Math.sin(a) * s, rnd(.8, 2.3)]); }
    g.setAttribute('position', new THREE.BufferAttribute(p, 3)); g.setAttribute('l', new THREE.Float32BufferAttribute(v.map(q => q[3]), 1));
    const m = new THREE.Points(g, new THREE.ShaderMaterial({ transparent: true, depthTest: false, depthWrite: false, blending: 2, uniforms: { t: { value: 0 }, z: { value: dpr }, col: { value: new THREE.Color(col) } }, vertexShader: 'attribute float l;uniform float t,z;varying float a;void main(){a=clamp(1.-t/l,0.,1.);vec4 q=viewMatrix*vec4(position,1.);gl_Position=projectionMatrix*q;gl_PointSize=z*(1.5+3.5*a)*clamp(2.2/-q.z,.5,3.);}', fragmentShader: 'varying float a;uniform vec3 col;void main(){float d=length(gl_PointCoord-.5)*2.;gl_FragColor=vec4(mix(col,vec3(1.,.9,.7),a*a)*smoothstep(1.,.1,d)*a,1.);}' }));
    m.frustumCulled = false; m.renderOrder = 10; scene.add(m);
    fxs.push({ t: 0, step(f, dt) { f.t += dt; m.material.uniforms.t.value = f.t; for (let i = 0; i < n; i++) { const q = v[i]; q[1] -= .75 * dt; const y0 = cur(p[i * 3], p[i * 3 + 2], .006); p[i * 3] += q[0] * dt; p[i * 3 + 2] += q[2] * dt; p[i * 3 + 1] += q[1] * dt; if (p[i * 3 + 1] < y0) { p[i * 3 + 1] = y0; q[1] *= -.3; q[0] *= .6; q[2] *= .6; } } g.attributes.position.needsUpdate = true; if (f.t > 2.4) { scene.remove(m); return true; } } });
  };
  // Event moments. `hit` is called on the beat when the words should land.
  api.play = (kind, id, hit) => {
    const t = tracks.find(x => x.id === id); fxs = fxs.filter(f => !f.main || (f.end(), false)); if (!t) return hit && hit();
    const base = t.o.col; if (STILL) { return hit && hit(); }
    if (kind === 'cancel') { t.rr = 0; t.size = 1; fxs.push({ main: 1, t: 0, end() { t.rr = 99; t.size = 1; }, step(f, dt) { f.t += dt; if (!f.h) { t.size = 1 + ss(.5, 1.05, f.t) * 2.6 + Math.sin(f.t * 34) * .16 * f.t; if (f.t > 1.1) { f.h = 1; const [x, z] = t.p.pos(t.s); ringAt(x, z, base, 1.5, 1.9); ringAt(x, z, '#ffb089', .7, 1.1); embers(x, z, base); shake = 1; buzz([90, 50, 160]); hit && hit(); } } else { t.size = mix(t.size, .34, 1 - Math.exp(-dt * 6)); t.rr = (f.t - 1.1) * 1.5; if (f.t > 4) { f.end(); t.size = .34; return true; } } } }); }
    else if (kind === 'late') { fxs.push({ main: 1, t: 0, n: 0, end() { t.size = 1; }, step(f, dt) { f.t += dt; t.size = 1 + .35 * Math.abs(Math.sin(f.t * 3)); if (f.t > .55 + f.n * .5 && f.n < 3) { const [x, z] = t.p.pos(t.s); ringAt(x, z, base, .55 + f.n * .3, 1.5); if (!f.n) { buzz(70); hit && hit(); } f.n++; } if (f.t > 3.2) { f.end(); return true; } } }); }
    else if (kind === 'special') {
      const [x, z] = t.p.pos(0), y = cur(x, z, .012), A = [x + 3.4, 5.2, z - 5.5], n = 46, q = { v3: [], s: [] }; for (let i = 0; i <= n; i++) { const k = i / n, e = 1 - Math.pow(1 - k, 1.5); q.v3.push([mix(A[0], x, k), mix(A[1], y, e), mix(A[2], z, k)]); q.s.push(k * 3); }
      const m = new THREE.Mesh(ribbon([q]), lineMat({ mode: 2, len: 1.5, col: new THREE.Color(base), al: 1 })), m2 = new THREE.Mesh(m.geometry, lineMat({ mode: 2, len: .9, col: new THREE.Color('#ffffff'), al: .9 })); for (const o of [m, m2]) { o.frustumCulled = false; o.renderOrder = 8; scene.add(o); }
      t.rr = 0; t.hide = 1; t.run = 0; const done = () => { scene.remove(m, m2); t.rr = 99; t.hide = 0; t.run = undefined; };
      fxs.push({ main: 1, t: 0, end: done, step(f, dt) { f.t += dt; const k = cl(f.t / 1.35); if (k < 1) { const e = k * k * (1.6 - .6 * k); for (const [o, w] of [[m, 15], [m2, 5]]) { o.material.uniforms.head.value = e * 3; o.material.uniforms.w.value = w * dpr; o.material.uniforms.R.value.set(W * dpr, H * dpr); o.material.uniforms.T.value = clock; } return; }
        if (!f.h) { f.h = 1; scene.remove(m, m2); ringAt(x, z, base, 1.4, 1.7); ringAt(x, z, '#ffffff', .6, 1); embers(x, z, base, 200); shake = .8; t.hide = 0; buzz([50, 40, 50]); hit && hit(); }
        const r = ss(0, 2.6, f.t - 1.35); t.run = r * t.o.s; t.rc = 0; t.rr = t.run + (r >= 1 ? 99 : 0); if (r >= 1) { done(); return true; } } });
    }
  };

  // Pillars of light on places, a dome round the wake-up stop, and beams from the phone masts.
  let pillars = [], dome = null, beams = [];
  const quad = new THREE.PlaneGeometry(1, 1);
  api.pillars = list => {
    pillars.forEach(p => { if (!list.some(l => l.c === p.c && l.col === p.col)) p.gone = 1; });
    list.forEach(l => {
      const old = pillars.find(p => p.c === l.c && p.col === l.col); if (old) { old.gone = 0; old.h = l.h || .8; return; }
      const m = new THREE.Mesh(quad, new THREE.ShaderMaterial({ transparent: true, depthTest: false, depthWrite: false, side: 2, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, uniforms: { col: { value: new THREE.Color(l.col) }, k: { value: 0 }, T: U.T, day: U.day }, vertexShader: 'varying vec2 u;void main(){u=uv;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}', fragmentShader: 'varying vec2 u;uniform vec3 col;uniform float k,T,day;void main(){float x=abs(u.x-.5)*2.,a=(smoothstep(.16,.0,x)+pow(max(1.-x,0.),3.)*.5)*pow(1.-u.y,1.6)*k*(.88+.12*sin(T*3.));gl_FragColor=vec4(mix(col,vec3(1.),smoothstep(.1,.0,x)*.6)*a,a*day);}' }));
      m.frustumCulled = false; m.renderOrder = 6; const [x, z] = xz(P[l.c][1], P[l.c][2]); m.position.set(x, 0, z); scene.add(m); pillars.push({ m, c: l.c, col: l.col, h: l.h || .8, k: 0 }); ringAt(x, z, l.col, .35, .9);
    });
  };
  api.dome = (o) => {
    if (!o) { if (dome) dome.gone = 1; return; }
    if (!dome) {
      const m = new THREE.Mesh(new THREE.SphereGeometry(1, 48, 20, 0, 6.2832, 0, 1.5708), new THREE.ShaderMaterial({ transparent: true, depthTest: false, depthWrite: false, side: 2, blending: THREE.CustomBlending, blendSrc: THREE.OneFactor, blendDst: THREE.OneMinusSrcAlphaFactor, uniforms: { col: { value: new THREE.Color(o.col) }, k: { value: 0 }, T: U.T, day: U.day, eye: U.eye }, vertexShader: 'varying vec3 n,w;varying float y;void main(){n=normalize(mat3(modelMatrix)*normal);w=(modelMatrix*vec4(position,1.)).xyz;y=position.y;gl_Position=projectionMatrix*viewMatrix*vec4(w,1.);}', fragmentShader: 'varying vec3 n,w;varying float y;uniform vec3 col,eye;uniform float k,T,day;void main(){float f=pow(1.-abs(dot(normalize(eye-w),normalize(n))),2.2),l=smoothstep(.05,.0,abs(fract(y*5.-T*.25)-.5)-.44)*.0+smoothstep(.06,.0,y)*.9,a=(f*.85+l+.07)*k;gl_FragColor=vec4(col*a,a*day*.8);}' }));
      m.frustumCulled = false; m.renderOrder = 5; scene.add(m); dome = { m, k: 0, r: 0 };
    }
    const [x, z] = xz(P[o.c][1], P[o.c][2]); dome.m.position.set(x, cur(x, z), z); dome.R = o.r; dome.gone = 0; dome.m.material.uniforms.col.value.set(o.col);
  };
  api.beams = (id, n) => {
    beams.forEach(b => { b.gone = 1; }); const t = tracks.find(q => q.id === id); if (!t || !n) return;
    for (let i = 0; i < n; i++) { const [x, z] = t.p.pos(t.s), a = i * 2.4 + .7, d = .1 + .05 * (i % 3), A = [x + Math.cos(a) * d, z + Math.sin(a) * d], q = { v3: [], s: [] }; for (let j = 0; j <= 16; j++) { const k = j / 16, X = mix(A[0], x, k), Z = mix(A[1], z, k); q.v3.push([X, cur(X, Z, .012 + Math.sin(k * PI) * .05 + .035 * (1 - k)), Z]); q.s.push(k); }
      const m = new THREE.Mesh(ribbon([q]), lineMat({ mode: 3, col: new THREE.Color('#ffd27a'), head: 0 })), base = new THREE.Mesh(m.geometry, lineMat({ mode: 0, col: new THREE.Color('#ffd27a') })); for (const o of [m, base]) { o.frustumCulled = false; o.renderOrder = 6; scene.add(o); } beams.push({ m, base, k: 0 }); ringAt(A[0], A[1], '#ffd27a', .05, .8); }
  };
  const PI = Math.PI;
  const extras = dt => {
    const e = q => 1 - Math.exp(-dt * q), yaw = Math.atan2(cam.position.x - view.x, cam.position.z - view.z);
    pillars = pillars.filter(p => { p.k = mix(p.k, p.gone ? 0 : 1, e(5)); if (p.gone && p.k < .02) { scene.remove(p.m); return false; } const h = p.h * p.k * Math.min(1.6, view.dist / 7), g = cur(p.m.position.x, p.m.position.z); p.m.scale.set(.15 * Math.min(1.6, view.dist / 7), h, 1); p.m.position.y = g + h / 2; p.m.rotation.y = yaw; p.m.material.uniforms.k.value = p.k; return true; });
    if (dome) { dome.k = mix(dome.k, dome.gone ? 0 : 1, e(4)); dome.r = mix(dome.r, dome.gone ? 0 : dome.R, e(3)); dome.m.scale.setScalar(Math.max(dome.r, .001) * (1 + .015 * Math.sin(clock * 2.4))); dome.m.material.uniforms.k.value = dome.k; dome.m.visible = dome.k > .01; }
    beams = beams.filter(b => { b.k = mix(b.k, b.gone ? 0 : 1, e(5)); if (b.gone && b.k < .02) { scene.remove(b.m, b.base); return false; } for (const [o, w, a] of [[b.m, 3, 1], [b.base, 1.2, .5]]) { const u = o.material.uniforms; u.R.value.set(W * dpr, H * dpr); u.w.value = w * dpr; u.al.value = b.k * a; u.T.value = clock * 6; u.solid.value = light.day; } return true; });
  };

  // The dive: fly into cloud, change worlds while it is thick, come out the other side.
  let world = null, wipe = null, oScene, oCam, oMat;
  api.world = () => world;
  api.dive = (next, mid) => {
    if (next === world && !wipe) return mid && mid();
    if (STILL) { world = next; next && next.enter && next.enter(); return mid && mid(); }
    wipe = { t: wipe ? Math.min(wipe.t, .5) : 0, next, mid, dir: next ? 1 : -1 };
  };
  api.light = light; api.renderer = () => R; api.STILL = STILL;

  const resize = () => { W = box.clientWidth; H = box.clientHeight; dpr = Math.min(devicePixelRatio || 1, 1.75); R.setPixelRatio(dpr); R.setSize(W, H, false); cam.aspect = W / H; api.W = W; api.H = H; api.dpr = dpr; };
  const V = () => new THREE.Vector3();
  let drawn = 0;
  const frame = (now, force) => {
    if (force !== true) requestAnimationFrame(frame); if ((document.hidden && force !== true) || !api.on) { last = now; return; } drawn++;
    const dt = Math.min((now - last) / 1000 || .016, .05); last = now; clock += STILL ? 0 : dt; U.T.value = clock;
    const k = STILL ? 1 : 1 - Math.exp(-dt * speed), kl = STILL ? 1 : 1 - Math.exp(-dt * 1.6);
    for (const q of ['x', 'z', 'dist', 'pitch', 'cy']) view[q] = mix(view[q], goal[q], k); view.head += ((goal.head - view.head + 540) % 360 - 180) * k;
    for (const q of ['day', 'dusk']) light[q] = mix(light[q], lightTo[q], kl); light.sun = light.sun.map((v, i) => mix(v, lightTo.sun[i], kl)); U.day.value = light.day; U.dusk.value = light.dusk; U.sun.value.set(...light.sun).normalize();
    alarm = mix(alarm, alarmTo, 1 - Math.exp(-dt * 3.2)); U.alarm.value = alarm; shake *= Math.exp(-dt * 4); orbit *= Math.exp(-dt * .5);
    const hd = (view.head + orbit + (STILL ? 0 : Math.sin(clock * .11) * 3.2)) * Math.PI / 180, pt = (view.pitch + (STILL ? 0 : Math.sin(clock * .17) * .5)) * Math.PI / 180, far = Math.hypot(goal.x - view.x, goal.z - view.z), ds = view.dist + far * .55;
    const y = cur(view.x, view.z); cam.position.set(view.x - Math.sin(hd) * Math.cos(pt) * ds, y + Math.sin(pt) * ds, view.z + Math.cos(hd) * Math.cos(pt) * ds);
    cam.up.set(0, 1, 0); cam.lookAt(view.x, y, view.z); cam.rotateZ(shake * Math.sin(clock * 63) * .012); cam.setViewOffset(W, H, (.5 - (api.cx || .5)) * W + shake * Math.sin(clock * 71) * 7, (.5 - view.cy) * H + shake * Math.cos(clock * 57) * 7, W, H); cam.updateMatrixWorld(); U.eye.value.copy(cam.position);
    fxs = fxs.filter(f => !f.step(f, dt));
    const day = light.day, net = lines.net.material.uniforms; net.col.value.setRGB(mix(.52, .99, day), mix(.72, .99, day), mix(.98, 1, day)); net.al.value = mix(.26, .55, day) * (1 - alarm * .5); net.w.value = 1.25 * dpr; net.R.value.set(W * dpr, H * dpr); net.solid.value = day * .7;
    tracks = tracks.filter(t => {
      const o = t.o; t.a = mix(t.a, t.gone ? 0 : 1, 1 - Math.exp(-dt * 4)); if (t.gone && t.a < .02) { scene.remove(t.glow, t.core, t.pulse, t.tail, t.head); return false; }
      t.s = t.run !== undefined ? t.run : Math.abs(t.s - o.s) > .5 ? o.s : mix(t.s, o.s, 1 - Math.exp(-dt * 2)); t.c.lerp(t.to, 1 - Math.exp(-dt * 4)); t.brk = mix(t.brk, o.broken ? 1 : 0, 1 - Math.exp(-dt * 5)); t.gh = mix(t.gh, o.ghost ? 1 : 0, 1 - Math.exp(-dt * 5));
      const main = o.main ? 1 : 0, A = t.a * (alarm > .1 && !o.star ? 1 - alarm : 1);
      const set = (m, w, al, x = {}) => { const u = m.material.uniforms; u.R.value.set(W * dpr, H * dpr); u.w.value = w * dpr; u.al.value = al; u.col.value.copy(x.col || t.c); u.head.value = t.s; u.T.value = clock; u.brk.value = t.brk; u.rc.value = t.rc !== undefined ? t.rc : t.s; u.rr.value = t.rr; u.solid.value = x.solid === undefined ? day : x.solid; u.len.value = x.len || 1; m.visible = al > .01; };
      set(t.glow, 13, A * main * mix(.75, .28, day) * (1 - t.gh * .7), { solid: day * .4 }); set(t.core, mix(2, 3, day), A * main * (1 - t.gh * .45), { solid: mix(.5, 1, day) }); set(t.pulse, 2.2, A * main * (1 - t.brk) * (1 - t.gh), { col: new THREE.Color(1, 1, 1), solid: 0 });
      const on = t.hide || o.noHead ? 0 : 1; set(t.tail, 7.5 * (.7 + .3 * t.size), A * on * (1 - t.gh) * (o.dead ? .0 : 1), { len: o.star ? .62 : .85, solid: day * .9 });
      const [x, z] = t.p.pos(t.s); t.head.geometry.attributes.position.setXYZ(0, x, cur(x, z, .016), z); t.head.geometry.attributes.position.needsUpdate = true;
      const u = t.head.material.uniforms; u.sz.value = (o.main || o.star ? 92 : 62) * t.size * dpr * (1 + .05 * Math.sin(clock * 5 + t.p.len)); u.al.value = A * on; u.ghost.value = t.gh; u.big.value = o.dead ? .2 : 1; return true;
    });
    extras(dt);
    if (wipe) { wipe.t += dt; if (wipe.t > .62 && !wipe.done) { wipe.done = 1; world = wipe.next; world && world.enter && world.enter(); wipe.mid && wipe.mid(); } if (wipe.t > 1.5) wipe = null; }
    let S = scene, C = cam; if (world) { world.frame(dt, clock); S = world.scene; C = world.cam; }
    R.autoClear = true; R.render(S, C);
    if (wipe) { const u = oMat.uniforms; u.k.value = wipe.t < .62 ? ss(0, .6, wipe.t) : 1 - ss(.7, 1.5, wipe.t); u.z.value = wipe.dir * wipe.t; u.asp.value = W / H; R.autoClear = false; R.render(oScene, oCam); }
    // Station names follow the ground.
    const used = [], v = V();
    labels.forEach(l => { if (l.p) v.set(...l.p); else { const [x, z] = xz(P[l.c][1], P[l.c][2]); v.set(x, cur(x, z, .012), z); } const d = v.distanceTo(C.position); v.project(C); const X = (v.x * .5 + .5) * W, Y = (.5 - v.y * .5) * H, w = l.el.offsetWidth || 70, left = X + w + 14 > W, x0 = left ? X - w - 9 : X + 9; const ok = v.z < 1 && (l.p ? !!world && !wipe : !world && d < 16) && X > 6 && X < W - 6 && Y > (l.top || 96) && Y < (l.bottom || H) && !used.some(q => Math.abs(q[1] - Y) < 20 && x0 < q[0] + q[2] + 6 && q[0] < x0 + w + 6); if (ok) used.push([x0, Y, w]); l.el.style.opacity = ok ? 1 : 0; l.el.style.transform = `translate(${x0.toFixed(1)}px,${(Y - 11).toFixed(1)}px)`; });
  };
  // If the browser is not running animation (a background tab), jump to the finished view and draw it once.
  api.settle = () => {
    if (drawn > 12) return; for (const q of ['x', 'z', 'dist', 'pitch', 'cy', 'head']) view[q] = goal[q];
    for (let i = 0; i < 40; i++) frame(last + 50, true); last = performance.now();
  };
  api.init = (canvas, host) => {
    cv = canvas; box = host; try { R = new THREE.WebGLRenderer({ canvas: cv, antialias: true, powerPreference: 'high-performance' }); } catch (e) { return false; } if (!R.capabilities.isWebGL2) return false;
    scene = new THREE.Scene(); cam = new THREE.PerspectiveCamera(34, 1, .02, 90);
    U = { T: { value: 0 }, day: { value: 0 }, dusk: { value: 1 }, sun: { value: new THREE.Vector3(-1, .05, 0) }, eye: { value: new THREE.Vector3() }, tA: { value: bake(1024, 0, 0, 4) }, tB: { value: bake(512, 0, -10, 20) }, alarm: { value: 0 }, aCol: { value: new THREE.Color('#ff3b2f') }, dim: { value: 1 } };
    const n = 230, p = new Float32Array((n + 1) ** 2 * 3), ix = [], w = u => 34 * (.11 * u + .89 * Math.sign(u) * Math.abs(u) ** 4);
    for (let j = 0, i = 0; j <= n; j++) for (let k = 0; k <= n; k++, i++) { const x = w(k / n * 2 - 1), z = w(j / n * 2 - 1); p.set([x, cur(x, z), z], i * 3); if (j < n && k < n) ix.push(i, i + n + 1, i + 1, i + 1, i + n + 1, i + n + 2); }
    const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.BufferAttribute(p, 3)); g.setIndex(ix);
    const ground = new THREE.Mesh(g, new THREE.ShaderMaterial({ uniforms: U, vertexShader: GV, fragmentShader: GF, extensions: { derivatives: true } })); ground.frustumCulled = false; ground.renderOrder = 1; scene.add(ground);
    const sky = new THREE.Mesh(new THREE.SphereGeometry(60, 48, 32), new THREE.ShaderMaterial({ uniforms: U, side: 1, depthWrite: false, depthTest: false, vertexShader: 'varying vec3 D;void main(){D=position;gl_Position=projectionMatrix*vec4(mat3(viewMatrix)*position,1.);}', fragmentShader: SF })); sky.frustumCulled = false; sky.renderOrder = 0; scene.add(sky);
    lines.net = new THREE.Mesh(ribbon(NET.map(path)), lineMat()); lines.net.frustumCulled = false; lines.net.renderOrder = 2; scene.add(lines.net);
    oScene = new THREE.Scene(); oCam = new THREE.Camera(); oMat = new THREE.ShaderMaterial({ transparent: true, depthTest: false, depthWrite: false, uniforms: { ...U, k: { value: 0 }, z: { value: 0 }, asp: { value: .5 } }, vertexShader: 'varying vec2 u;void main(){u=position.xy;gl_Position=vec4(position.xy,0.,1.);}', fragmentShader: COMMON + `varying vec2 u;uniform float k,z,asp;
void main(){vec2 p=u*vec2(asp,1.);float a=0.,s=0.;for(int i=0;i<3;i++){float f=fract(z*.9+float(i)/3.);float w=sin(f*PI);s+=w*fb(p*(4.2-3.6*f)+float(i)*17.3);a+=w;}s/=a;
float m=smoothstep(1.02-k*1.15,1.30-k*1.0,s+k*.42+length(p)*.10);vec3 n=mix(mix(vec3(.07,.10,.17),vec3(.42,.30,.32),dusk),vec3(.93,.96,1.),day);
gl_FragColor=vec4(n*(.62+.75*s),max(m,smoothstep(.80,1.,k)));}` });
    const oq = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), oMat); oq.frustumCulled = false; oScene.add(oq);
    resize(); new ResizeObserver(resize).observe(box); new IntersectionObserver(e => { api.on = e[0].isIntersecting; }).observe(box); api.on = true; requestAnimationFrame(frame); return true;
  };
  return api;
})();
