// The ground world: a platform, the train pulling in, and the coach with its roof lifted off.
const Station = (() => {
  const api = { on: 0 }, L = 24, mix = (a, b, k) => a + (b - a) * k, cl = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), ez = v => 1 - Math.pow(1 - cl(v), 3);
  let scene, cam, built = 0, train, coaches = [], canopy, roof, seats, seatB, beam, decal, boards = [], nameTex, nameCv, lampM, winM = [], heads = [], sun, hemi, pts = [], sky, envD, envN, glowS, ledM = [], inside;
  let lk = 0, sel = 0, seat = 42, mode = 'platform', arr = 1, k = 0, clock = 0, lift = 0;
  const pos = new THREE.Vector3(), look = new THREE.Vector3(), gp = new THREE.Vector3(), gl = new THREE.Vector3();
  const S = THREE, C = h => new S.Color(h).convertSRGBToLinear();
  const std = (h, r, m, x = {}) => new S.MeshStandardMaterial({ color: C(h), roughness: r, metalness: m, ...x });
  const box = (w, h, d, m, x, y, z, p, sh = 3) => { const o = new S.Mesh(new S.BoxGeometry(w, h, d), m); o.position.set(x, y, z); o.castShadow = !!(sh & 1); o.receiveShadow = !!(sh & 2); p.add(o); return o; };
  const tex = (w, h, f) => { const c = document.createElement('canvas'); c.width = w; c.height = h; f(c.getContext('2d'), w, h); const t = new S.CanvasTexture(c); t.encoding = S.sRGBEncoding; t.anisotropy = 8; return t; };
  const TAMIL = { 'Chennai Egmore': 'சென்னை எழும்பூர்', Tambaram: 'தாம்பரம்', Chengalpattu: 'செங்கல்பட்டு', Villupuram: 'விழுப்புரம்', Trichy: 'திருச்சிராப்பள்ளி', Dindigul: 'திண்டுக்கல்', Madurai: 'மதுரை', Bengaluru: 'பெங்களூரு' };
  api.coaches = ['Engine', 'GS', 'D1', 'D2', 'D3', 'D4', 'D5', 'D6', 'C1', 'C2', 'GS', 'SLR'];

  const side = (lit, name) => tex(2048, 256, (x, w, h) => {
    x.fillStyle = lit ? '#000' : '#8f1d18'; x.fillRect(0, 0, w, h);
    if (!lit) { let g = x.createLinearGradient(0, 0, 0, h); g.addColorStop(0, '#b3281f'); g.addColorStop(.5, '#9a1f19'); g.addColorStop(1, '#6d1512'); x.fillStyle = g; x.fillRect(0, 0, w, h); x.fillStyle = '#c9ccd0'; x.fillRect(0, 62, w, 92); x.fillStyle = '#e8b23a'; x.fillRect(0, 158, w, 7); x.fillStyle = '#54100e'; x.fillRect(0, 232, w, 24); for (let i = 1; i < 16; i++) { x.fillStyle = '#0002'; x.fillRect(i * w / 16, 0, 2, h); } }
    for (const q of [70, w - 170]) { if (!lit) { x.fillStyle = '#7b1814'; x.fillRect(q, 34, 100, 206); x.strokeStyle = '#3a0a08'; x.lineWidth = 5; x.strokeRect(q, 34, 100, 206); } x.fillStyle = lit ? '#ffdba0' : '#2a2f36'; x.fillRect(q + 26, 66, 48, 70); }
    for (let i = 0; i < 18; i++) { const q = 208 + i * 91.5; if (!lit) { x.fillStyle = '#23282f'; x.fillRect(q - 5, 69, 74, 78); } const g = x.createLinearGradient(0, 74, 0, 142); g.addColorStop(0, lit ? '#ffe9bf' : '#39424d'); g.addColorStop(1, lit ? '#d8924a' : '#1b2027'); x.fillStyle = g; x.fillRect(q, 74, 64, 68); if (lit && i % 4 === 1) { x.fillStyle = '#2a1408'; x.beginPath(); x.arc(q + 34, 118, 12, 0, 7); x.arc(q + 34, 148, 22, 0, 7); x.fill(); } x.fillStyle = lit ? '#0008' : '#0006'; x.fillRect(q, 107, 64, 4); }
    if (!lit) { x.fillStyle = '#fff'; x.font = '700 50px "Anek Latin",sans-serif'; x.textAlign = 'center'; x.fillText(name, 550, 212); x.fillText(name, w - 550, 212); }
  });

  const build = () => {
    built = 1; const R = Scene.renderer(); R.toneMapping = S.ACESFilmicToneMapping; R.outputEncoding = S.sRGBEncoding; R.shadowMap.enabled = true; R.shadowMap.type = S.PCFSoftShadowMap;
    scene = new S.Scene(); cam = new S.PerspectiveCamera(52, 1, .1, 900); api.scene = scene; api.cam = cam; scene.fog = new S.Fog(0x0b1220, 60, 330);
    const env = (sk, gd, tubes) => { const s = new S.Scene(), g = new S.PMREMGenerator(R); const sg = new S.SphereGeometry(20, 24, 16), a = C(sk), b = C(gd), vc = [], sp = sg.attributes.position; for (let i = 0; i < sp.count; i++) { const f = cl((sp.getY(i) + 4) / 9), q = b.clone().lerp(a, f); vc.push(q.r, q.g, q.b); } sg.setAttribute('color', new S.Float32BufferAttribute(vc, 3)); s.add(new S.Mesh(sg, new S.MeshBasicMaterial({ side: 1, vertexColors: true }))); for (let i = 0; i < 3; i++) { const m = new S.Mesh(new S.PlaneGeometry(26, .7), new S.MeshBasicMaterial({ color: new S.Color(tubes, tubes * .95, tubes * .82), side: 2 })); m.position.set(0, 7, -5 + i * 5); m.rotation.x = Math.PI / 2; s.add(m); } return g.fromScene(s, .01).texture; };
    envN = env('#16243c', '#0a0b0e', 3.2); envD = env('#bcdcf2', '#8d8778', 2.4);

    const gravel = tex(512, 512, (x, w, h) => { x.fillStyle = '#4c4640'; x.fillRect(0, 0, w, h); for (let i = 0; i < 9000; i++) { const v = 40 + Math.random() * 80 | 0; x.fillStyle = `rgb(${v + 8},${v + 2},${v - 6})`; x.fillRect(Math.random() * w, Math.random() * h, 2 + Math.random() * 5, 2 + Math.random() * 4); } }); gravel.wrapS = gravel.wrapT = S.RepeatWrapping; gravel.repeat.set(120, 6);
    const tile = tex(512, 512, (x, w, h) => { x.fillStyle = '#8d8a85'; x.fillRect(0, 0, w, h); for (let i = 0; i < 4; i++) for (let j = 0; j < 4; j++) { const v = 128 + Math.random() * 22 | 0; x.fillStyle = `rgb(${v},${v - 3},${v - 9})`; x.fillRect(i * 128 + 2, j * 128 + 2, 124, 124); } for (let i = 0; i < 900; i++) { x.fillStyle = `rgba(20,16,12,${Math.random() * .08})`; x.beginPath(); x.arc(Math.random() * w, Math.random() * h, Math.random() * 26, 0, 7); x.fill(); } }); tile.wrapS = tile.wrapT = S.RepeatWrapping; tile.repeat.set(160, 4);
    const world = new S.Group(); scene.add(world);
    box(700, .2, 60, new S.MeshStandardMaterial({ map: gravel, roughness: 1 }), -140, -.35, -10, world, 2);
    const railM = std('#b9bfc6', .22, 1), slp = std('#6a655e', .9, 0);
    for (const z of [0, -5.2]) for (const d of [-.84, .84]) box(700, .16, .08, railM, -140, 0, z + d, world, 0);
    const sl = new S.InstancedMesh(new S.BoxGeometry(.26, .14, 2.7), slp, 900), M = new S.Matrix4(); for (let i = 0; i < 900; i++) { M.makeTranslation(-390 + (i % 450) * 1.1, -.18, i < 450 ? 0 : -5.2); sl.setMatrixAt(i, M); } sl.receiveShadow = true; world.add(sl);
    const pm = new S.MeshStandardMaterial({ map: tile, color: C('#a8a49c'), roughness: .36, metalness: .05, envMapIntensity: .8 });
    for (const [z, w] of [[6.95, 10], [-12.4, 10]]) { box(520, 1.1, w, pm, -140, .3, z, world, 2); }
    const yel = std('#f0b41c', .55, 0), wht = std('#e9e6dd', .6, 0); box(520, .02, .42, yel, -140, .865, 3, world, 2); box(520, .02, .16, wht, -140, .865, 2.08, world, 2); box(520, .02, .42, yel, -140, .865, -8.6, world, 2);

    canopy = new S.Group(); scene.add(canopy); const steel = std('#3b5566', .45, .7), sheet = std('#5d6f7a', .5, .5, { side: 2 });
    lampM = new S.MeshStandardMaterial({ color: 0x222222, emissive: C('#fff0d2'), emissiveIntensity: 5 });
    for (const [z, y] of [[6.6, 5.7], [-12.4, 5.7]]) { const a = box(520, .08, 9.4, sheet, -140, y, z, canopy, 1); a.rotation.x = z > 0 ? -.05 : .05; for (let i = 0; i < 44; i++) { const x = 90 - i * 12; box(.24, 5, .24, steel, x, 3.3, z + (z > 0 ? 2 : 0), canopy, 1); box(.14, .3, 9, steel, x, y - .2, z, canopy, 0); box(5.4, .07, .14, lampM, x - 6, y - .42, z - (z > 0 ? 2 : -2), canopy, 0); } }

    // Coach guidance boards hang where each coach stops.
    api.coaches.forEach((c, i) => { const t = tex(256, 128, (x, w, h) => { x.fillStyle = '#0a0805'; x.fillRect(0, 0, w, h); x.fillStyle = '#ffa51f'; x.font = '700 92px "Anek Latin",sans-serif'; x.textAlign = 'center'; x.fillText(c === 'Engine' ? 'ENG' : c, w / 2, 98); x.fillStyle = '#0a0805'; for (let j = 0; j < h; j += 6) x.fillRect(0, j, w, 1.6); for (let j = 0; j < w; j += 6) x.fillRect(j, 0, 1.6, h); }); const m = new S.MeshStandardMaterial({ color: 0x050505, emissive: 0xffffff, emissiveMap: t, emissiveIntensity: 1.6, roughness: .4 }); ledM.push(m); const b = new S.Group(); b.position.set(-i * L, 4.62, 5.1); b.rotation.y = .62; canopy.add(b); box(1.7, .92, .16, dark, 0, 0, 0, b, 1); const f = new S.Mesh(new S.PlaneGeometry(1.56, .78), m); f.position.z = .085; b.add(f); boards.push(b); });

    // Station name board, black on yellow.
    nameCv = document.createElement('canvas'); nameCv.width = 1024; nameCv.height = 420; nameTex = new S.CanvasTexture(nameCv); nameTex.encoding = S.sRGBEncoding; nameTex.anisotropy = 8;
    const nb = new S.Group(); api.nb = nb; scene.add(nb); const f = new S.Mesh(new S.PlaneGeometry(4.6, 1.9), new S.MeshStandardMaterial({ map: nameTex, roughness: .5, emissive: 0xffffff, emissiveMap: nameTex, emissiveIntensity: .22 })); f.position.set(0, 2.75, .06); nb.add(f); box(4.7, 2, .1, dark, 0, 2.75, 0, nb); for (const x of [-1.9, 1.9]) box(.12, 2, .12, dark, x, 1.8, -.02, nb);

    // The train.
    train = new S.Group(); scene.add(train); const sh = new S.Shape(); sh.moveTo(-1.63, 0); sh.bezierCurveTo(-1.5, .62, -.8, .86, 0, .86); sh.bezierCurveTo(.8, .86, 1.5, .62, 1.63, 0); sh.lineTo(-1.63, 0);
    const rg = new S.ExtrudeGeometry(sh, { depth: 23.3, bevelEnabled: false, curveSegments: 14 }); rg.translate(0, 0, -11.65); rg.rotateY(Math.PI / 2);
    const roofM = std('#8d949b', .42, .6), und = std('#15171a', .7, .5), whl = std('#7d848b', .3, .9), endM = std('#5b1210', .6, .2);
    const wg = new S.CylinderGeometry(.46, .46, .13, 20); wg.rotateX(Math.PI / 2);
    api.coaches.forEach((c, i) => {
      const g = new S.Group(); g.position.x = -i * L; train.add(g);
      if (!i) {
        const lm = std('#a3221b', .3, .25), cr = std('#efe6d0', .35, .1), nose = new S.Shape(); nose.moveTo(-10, 0); nose.lineTo(10.2, 0); nose.lineTo(10.4, 1.25); nose.lineTo(9.5, 2.95); nose.lineTo(-9.5, 2.95); nose.lineTo(-10, 1.2); const ng = new S.ExtrudeGeometry(nose, { depth: 3.1, bevelEnabled: true, bevelSize: .1, bevelThickness: .1, bevelSegments: 3 }); ng.translate(0, 0, -1.55); const b = new S.Mesh(ng, lm); b.position.y = 1.05; b.castShadow = true; g.add(b);
        for (const z of [-1.67, 1.67]) box(19.4, .5, .03, cr, 0, 2.25, z, g, 0); const ws = new S.Mesh(new S.PlaneGeometry(2.7, 1), std('#0b1016', .08, .6)); ws.position.set(10.1, 3.15, 0); ws.rotation.set(0, Math.PI / 2, 0); ws.rotation.order = 'YXZ'; ws.rotation.x = -.48; ws.position.x = 10.13; g.add(ws); box(.06, .5, 3.1, cr, 10.46, 1.75, 0, g, 0);
        const lm2 = new S.MeshBasicMaterial({ color: 0xfff6df }); for (const z of [-.95, .95]) { const h = new S.Mesh(new S.CircleGeometry(.17, 20), lm2); h.position.set(10.55, 1.55, z); h.rotation.y = Math.PI / 2; g.add(h); }
        const gt = tex(128, 128, x => { const q = x.createRadialGradient(64, 64, 0, 64, 64, 64); q.addColorStop(0, '#fff'); q.addColorStop(.12, '#fffc'); q.addColorStop(.4, '#fff3'); q.addColorStop(1, '#fff0'); x.fillStyle = q; x.fillRect(0, 0, 128, 128); }); api.gt = gt;
        for (const [y, z, s] of [[1.55, -.95, 5], [1.55, .95, 5], [4.05, 0, 7.5]]) { const h = new S.Sprite(new S.SpriteMaterial({ map: gt, color: 0xffe9c0, blending: 2, depthWrite: false, transparent: true })); h.position.set(10.7, y, z); h.scale.setScalar(s); g.add(h); heads.push(h); }
        box(4, .5, 2.2, und, 0, 4.2, 0, g); const pn = box(.06, 1.5, .06, und, -3, 5, 0, g); pn.rotation.z = .6; box(.1, .05, 1.8, und, -3.4, 5.6, 0, g);
      } else {
        const m = new S.MeshStandardMaterial({ map: side(0, c), emissive: 0xffffff, emissiveMap: side(1, c), emissiveIntensity: 1, roughness: .3, metalness: .25 }); winM.push(m);
        const mats = [endM, endM, roofM, und, m, m]; for (const z of [-1.6, 1.6]) { const w = box(23.3, 2.85, .09, mats, 0, 2.5, z, g); if (z > 0) g.userData.wall = w; }
        for (const x of [-11.6, 11.6]) box(.1, 2.85, 3.2, endM, x, 2.5, 0, g, 1); box(23.3, .16, 3.2, und, 0, 1.08, 0, g, 1); const r = new S.Mesh(rg, roofM); r.position.y = 3.92; r.castShadow = true; g.add(r); box(1, 2.2, 1.2, und, 12, 2.3, 0, g, 0); g.userData.roof = r;
      }
      for (const x of [-7.6, 7.6]) { box(3.2, .4, 2.3, und, x, .62, 0, g, 0); for (const d of [-1.2, 1.2]) for (const z of [-.84, .84]) { const w = new S.Mesh(wg, whl); w.position.set(x + d, .46, z); g.add(w); } }
      coaches.push(g);
    });

    // Inside your coach.
    inside = new S.Group(); scene.add(inside); box(23, .04, 3.1, std('#7b8794', .5, .1), 0, 1.2, 0, inside, 2);
    seats = new S.InstancedMesh(new S.BoxGeometry(.46, .12, .43), std('#1f5f9e', .55, 0), 108); seatB = new S.InstancedMesh(new S.BoxGeometry(.1, .72, .43), std('#2a73ba', .5, 0), 108); seats.castShadow = seatB.castShadow = seatB.receiveShadow = seats.receiveShadow = true; inside.add(seats, seatB);
    glowS = new S.MeshStandardMaterial({ color: 0x221400, emissive: C('#ffb52e'), emissiveIntensity: 1.8, roughness: .4 }); api.mine = [box(.5, .15, .46, glowS, 0, 0, 0, inside, 0), box(.13, .76, .46, glowS, 0, 0, 0, inside, 0)];
    const rack = std('#c3ccd4', .3, .8); for (const z of [-1.3, 1.3]) for (let i = 0; i < 9; i++) box(.04, .9, .04, rack, -10 + i * 2.5, 2.2, z * .42, inside, 0);
    inside.visible = false;
    const cone = new S.CylinderGeometry(.34, .62, 9, 32, 1, true); cone.translate(0, 4.5, 0); beam = new S.Mesh(cone, new S.ShaderMaterial({ transparent: true, depthWrite: false, side: 2, blending: 2, uniforms: { a: { value: 1 }, T: { value: 0 } }, vertexShader: 'varying float y;varying vec3 n,v;void main(){y=position.y/9.;n=normalMatrix*normal;vec4 q=modelViewMatrix*vec4(position,1.);v=-q.xyz;gl_Position=projectionMatrix*q;}', fragmentShader: 'varying float y;varying vec3 n,v;uniform float a,T;void main(){float f=pow(abs(dot(normalize(n),normalize(v))),1.6);gl_FragColor=vec4(vec3(1.,.74,.30)*f*pow(1.-y,1.5)*a*(.9+.1*sin(T*3.)),1.);}' })); beam.renderOrder = 5; scene.add(beam);
    decal = new S.Mesh(new S.PlaneGeometry(2.6, 2.6), new S.MeshBasicMaterial({ map: tex(256, 256, x => { x.strokeStyle = '#ffbe3d'; x.lineWidth = 14; x.beginPath(); x.arc(128, 128, 108, 0, 7); x.stroke(); x.globalAlpha = .3; x.fillStyle = '#ffbe3d'; x.fill(); x.globalAlpha = 1; x.fillStyle = '#fff3d2'; for (const d of [-32, 32]) { x.beginPath(); x.ellipse(128 + d, 112, 20, 36, 0, 0, 7); x.fill(); x.beginPath(); x.ellipse(128 + d, 172, 15, 17, 0, 0, 7); x.fill(); } }), transparent: true, depthWrite: false, toneMapped: false })); decal.rotation.x = -Math.PI / 2; decal.position.set(0, .885, 4.7); scene.add(decal);

    hemi = new S.HemisphereLight(0x9db8d8, 0x6b5d4c, .4); scene.add(hemi); sun = new S.DirectionalLight(0xffffff, 1); sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024); const q = sun.shadow.camera; q.left = -34; q.right = 34; q.top = 24; q.bottom = -24; q.near = 1; q.far = 90; sun.shadow.bias = -.0012; scene.add(sun, sun.target);
    for (let i = 0; i < 3; i++) { const p = new S.PointLight(0xffe2b4, 1, 34, 1.6); pts.push(p); scene.add(p); }
    sky = new S.Mesh(new S.SphereGeometry(600, 24, 16), new S.ShaderMaterial({ side: 1, depthWrite: false, fog: false, uniforms: { a: { value: new S.Color() }, b: { value: new S.Color() } }, vertexShader: 'varying vec3 p;void main(){p=normalize(position);gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}', fragmentShader: 'varying vec3 p;uniform vec3 a,b;void main(){gl_FragColor=vec4(mix(b,a,pow(smoothstep(0.,.55,p.y),.6)),1.);}' })); scene.add(sky);
  };
  const dark = new S.MeshStandardMaterial({ color: 0x14181d, roughness: .6, metalness: .4 });

  const setSeats = () => {
    const M = new S.Matrix4(), z = c => c < 3 ? -1.24 + c * .46 : .32 + (c - 3) * .46; inside.position.x = -sel * L;
    for (let i = 0; i < 108; i++) { const r = i / 6 | 0, c = i % 6, x = 10.2 - r * 1.2; M.makeTranslation(x, 1.66, z(c)); seats.setMatrixAt(i, M); M.makeTranslation(x - .25, 1.98, z(c)); seatB.setMatrixAt(i, M); if (i === seat - 1) { api.mine[0].position.set(x, 1.665, z(c)); api.mine[1].position.set(x - .25, 1.99, z(c)); api.seatAt = [x - sel * L, 1.7, z(c)]; } }
    seats.instanceMatrix.needsUpdate = seatB.instanceMatrix.needsUpdate = true;
  };
  const board = name => { const x = nameCv.getContext('2d'); x.fillStyle = '#f6c31c'; x.fillRect(0, 0, 1024, 420); x.strokeStyle = '#17120a'; x.lineWidth = 14; x.strokeRect(20, 20, 984, 380); x.fillStyle = '#17120a'; x.textAlign = 'center'; x.font = '700 104px "Noto Sans Tamil","Nirmala UI",Latha,sans-serif'; const t = TAMIL[name] || ''; x.save(); const a = Math.min(1, 900 / (x.measureText(t).width || 1)); x.translate(512, 175); x.scale(a, a); x.fillText(t, 0, 0); x.restore(); x.font = '700 122px "Anek Latin",sans-serif'; const u = name.toUpperCase(), b = Math.min(1, 900 / x.measureText(u).width); x.save(); x.translate(512, t ? 330 : 255); x.scale(b, 1); x.fillText(u, 0, 0); x.restore(); nameTex.needsUpdate = true; };

  // o: {station, coach, seat, mode, arrive}
  api.set = o => {
    if (!built) build(); if (o.station) board(o.station); if (o.coach !== undefined) sel = o.coach; if (o.seat) seat = o.seat; if (o.mode) mode = o.mode; setSeats(); if (o.arrive) { arr = Scene.STILL ? 1 : 0; } if (o.dead !== undefined) api.dead = o.dead; if (o.lit !== undefined) api.lit = o.lit;
  };
  api.enter = () => { goals(); pos.copy(gp); look.copy(gl); if (mode !== 'seat' && !Scene.STILL) { pos.y += 16; pos.z += 10; } lift = mode === 'seat' ? .5 : 0; };
  const goals = () => {
    const x = -sel * L; if (mode === 'seat') { const [a, b, c] = api.seatAt; gp.set(a + 4.2, b + 4.9, c + 3.9); gl.set(a - .5, b + .1, c - .75); }
    else if (mode === 'board') { gp.set(x + 2.2, 2.6, 13.6); gl.set(x - 5.6, 2.6, 4.9); } else { gp.set(x + 13.4, 3.0, 9.6); gl.set(x - .2, 2.55, 2.2); }
  };
  api.frame = (dt, t) => {
    clock = t; const li = Scene.light, day = li.day, dusk = li.dusk, n = 1 - day; goals(); const q = 1 - Math.exp(-dt * 2.6); pos.lerp(gp, q); look.lerp(gl, q);
    const sway = Scene.STILL ? 0 : 1; cam.position.set(pos.x + Math.sin(t * .23) * .22 * sway, pos.y + Math.sin(t * .31) * .06 * sway, pos.z + Math.cos(t * .19) * .12 * sway); cam.aspect = Scene.W / Scene.H; cam.lookAt(look); const cy = api.cy || .33; cam.setViewOffset(Scene.W, Scene.H, (.5 - (Scene.cx || .5)) * Scene.W, (.5 - cy) * Scene.H, Scene.W, Scene.H); cam.updateMatrixWorld();
    arr = Math.min(1, arr + dt / 5.2); const e = 1 - Math.pow(1 - arr, 2.6), run = (1 - e) * -330; train.position.x = run; train.visible = !api.dead;
    lift = mix(lift, mode === 'seat' ? 1 : 0, 1 - Math.exp(-dt * 2.4)); const up = lift * lift * 26; canopy.position.y = up * 1.3; canopy.visible = lift < .97;
    coaches.forEach((g, i) => { const r = g.userData.roof; if (r) { r.position.y = 3.92 + (i === sel ? up : 0); r.visible = !(i === sel && lift > .96); const w = g.userData.wall; w.position.y = 2.5 - (i === sel ? Math.min(lift * 2.6, 2.5) : 0); w.visible = !(i === sel && lift > .9); } }); inside.visible = lift > .02 && run > -.5;
    const lit = mix(.95, .5, day); winM.forEach((m, i) => { m.emissiveIntensity = lit * (i + 1 === sel && arr > .97 ? 1.5 : 1); }); lampM.emissiveIntensity = mix(3.2, .9, day); ledM.forEach((m, i) => { m.emissiveIntensity = i === sel ? 2.6 + .5 * Math.sin(t * 5) : .75; });
    heads.forEach(h => { h.material.opacity = mix(1, .45, day); });
    sky.material.uniforms.a.value.set('#050a18').lerp(new S.Color('#1c2a55'), dusk).lerp(new S.Color('#4f9ad6'), day); sky.material.uniforms.b.value.set('#1a2436').lerp(new S.Color('#e8824a'), dusk).lerp(new S.Color('#d9ecf7'), day); scene.fog.color.copy(sky.material.uniforms.b.value).multiplyScalar(mix(.55, 1, day)); sky.position.copy(cam.position);
    scene.environment = day > .5 ? envD : envN; hemi.intensity = mix(.22, .55, day); sun.intensity = mix(.28, 2.4, day); sun.color.set(day > .5 ? '#fff1d8' : dusk > .4 ? '#ff9b5c' : '#8fb0ff'); const cx = -sel * L; sun.position.set(cx + 14, mix(20, 34, day), 24); sun.target.position.set(cx, 0, 0);
    pts.forEach((p, i) => { p.position.set(cx + 10 - i * 13, 5, 4.6); p.intensity = n * .5 * (1 - lift * .3); });
    lk = mix(lk, api.lit ? 1 : 0, 1 - Math.exp(-dt * 3.2)); api.mine.forEach(m => { m.visible = lk > .02; }); const ba = mode === 'seat' ? lk * 1.2 : arr > .9 ? 1 : .55; beam.material.uniforms.a.value = ba * mix(.34, .5, day); beam.material.uniforms.T.value = t; if (mode === 'seat') { beam.position.set(api.seatAt[0] - .1, 1.6, api.seatAt[2]); beam.scale.set(.8, .8, .8); } else { beam.position.set(cx, .88, 4.7); beam.scale.set(1.9, .5, 1.9); } decal.position.x = cx; decal.visible = mode !== 'seat'; decal.scale.setScalar(1 + .05 * Math.sin(t * 3)); beam.visible = mode !== 'board'; if (mode === 'board') decal.visible = false;
    if (mode === 'board') { api.nb.position.set(cx - 5.4, .2, 5); api.nb.rotation.y = .72; } else { api.nb.position.set(cx - 9, .2, 7.4); api.nb.rotation.y = .62; } api.nb.visible = lift < .5; glowS.emissiveIntensity = lk * (1.7 + .5 * Math.sin(t * 3)); Scene.renderer().toneMappingExposure = mix(1.0, .95, day);
  };
  api.arrived = () => arr > .97;
  return api;
})();
