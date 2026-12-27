// The page is one camera shot. Scrolling moves the camera along these key positions; a few of them also change the world.
(() => {
  const $ = s => document.querySelector(s), say = [...document.querySelectorAll('.say')], secs = [...document.querySelectorAll('main section')], depth = [...document.querySelectorAll('#depth a')];
  const lerp = (a, b, k) => a + (b - a) * k, clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), ease = k => k * k * (3 - 2 * k);
  const wide = () => innerWidth > 800;
  const GOLD = '#ffd27a', OK = '#3fe09a', LATE = '#ffb02e', BAD = '#ff5a4d', NEW = '#6fb8ff', MAIL = 'MAS AJJ KPD JTJ KPN SBC'.split(' ');
  let S, line, mail, ready = false;

  const label = (list, hot, full) => { const L = $('#labels'); L.replaceChildren(); Scene.labels(list.map(c => { const el = document.createElement('span'); el.textContent = full ? P[c][0] : P[c][0].replace('Chennai Egmore', 'Chennai'); if (c === hot) el.className = 'hot'; L.append(el); return { c, el, top: 90 }; })); };
  const comet = (id, codes, f, col, o = {}) => ({ id, codes, s: Scene.path(codes).len * f, col, ...o });
  // Trains drift slowly down their lines for as long as the page is open.
  const flow = (f, n, sp = .004) => (f + performance.now() / 1000 * sp * n) % 1;
  const crowd = main => [comet('a', DOWN, flow(.18, 1), OK, { main }), comet('b', UPWARD, flow(.3, 1.2), OK), comet('c', 'JTJ SA ED TUP CBE PGT TCR ERS'.split(' '), flow(.35, 1), LATE), comet('d', 'MDU VPT CVP TEN NCJ'.split(' '), flow(.2, 1.4), OK), comet('e', 'BZA OGL NLR GDR MS'.split(' '), flow(.45, 1), OK), comet('f', 'TPJ PDKT KKDI MNM RMD RMM'.split(' '), flow(.55, 1.4), OK), comet('g', 'TVC QLN ERS TCR PGT'.split(' '), flow(.25, 1), OK)];
  const along = s => { const a = line.pos(s), b = line.pos(Math.min(s + .3, line.len)), c = line.pos(Math.max(s - .3, 0)); return { x: a[0], z: a[1], head: Math.atan2(b[0] - c[0], -(b[1] - c[1])) * 180 / Math.PI }; };

  // k runs from 0 to 1 while a chapter is on screen. cam gives the camera, clock the time of day, enter happens once.
  const CH = {
    top: { clock: k => 1052 + k * 30, cam: k => ({ ...Scene.at(lerp(11.2, 11.2, k), lerp(79.2, 79.2, k)), dist: lerp(13.5, 11, k), pitch: lerp(17, 30, k), head: lerp(-62, -8, k) }), enter() { label(['MS', 'MDU', 'TPJ', 'SBC', 'SA', 'VM', 'RMM', 'PDY']); }, tick() { Scene.setTrains(crowd(0)); } },
    route: { clock: k => 1085 + k * 60, cam: k => ({ ...Scene.at(lerp(11.5, 10.9, k), lerp(79.2, 78.7, k)), dist: lerp(8.6, 6.2, k), pitch: lerp(35, 27, k), head: lerp(22, 38, k) }), enter() { label(['MS', 'VM', 'TPJ', 'DG', 'MDU', 'CGL', 'SA', 'PDY']); }, tick() { Scene.setTrains([...crowd(1), comet('n', DOWN.slice(1, 8), flow(.4, 1.6), NEW, { main: 1 })]); } },
    cancel: { clock: () => 1240, cam: k => { const p = mail.pos(1.05); return { x: p[0], z: p[1], dist: lerp(2.7, 2.2, k), pitch: lerp(24, 19, k), head: lerp(-62, -40, k), speed: 2.6 }; }, hit: 0,
      enter() { label([]); this.hit = 0; const n = ++this.n; Scene.setTrains([comet('mail', MAIL, 0, OK, { s: 1.05, main: 1, star: 1 })]); setTimeout(() => { if (cur !== 'cancel' || n !== this.n) return; this.hit = 1; Scene.setTrains([comet('mail', MAIL, 0, '#ff6a5b', { s: 1.05, main: 1, star: 1, broken: 1 })]); Scene.play('cancel', 'mail', () => { if (cur === 'cancel') Scene.alarm(1, '#ff2414'); }); }, Scene.STILL ? 0 : 650); }, n: 0, leave() { Scene.alarm(0); } },
    leave: { clock: k => 1120 + k * 70, cam: k => ({ ...Scene.at(lerp(12.96, 13.06, ease(k)), lerp(80.16, 80.24, ease(k))), dist: lerp(3.2, 1.75, ease(k)), pitch: lerp(32, 24, k), head: lerp(-34, 6, k), speed: 2.4 }), enter() { label(['MS'], 'MS', true); Scene.dome({ c: 'MS', r: .06, col: GOLD }); }, tick(k) { const p = ['CGL', 'TBM', 'MS'], n = Scene.path(p).len; Scene.setTrains([comet('way', p, 0, GOLD, { s: lerp(n * .52, n * .985, ease(clamp(k * 1.25))), main: 1, star: 1 }), ...crowd(0).slice(1)]); }, leave() { Scene.dome(null); } },
    train: { clock: () => 1300, cam: k => { const a = along(lerp(.6, line.len * .72, ease(k))); return { x: a.x, z: a.z, dist: 2.05, pitch: 21, head: a.head + 22, speed: 3.2 }; }, enter() { label(['TBM', 'CGL', 'TMV', 'VM', 'VRI', 'ALU', 'TPJ', 'MPA', 'DG', 'MDU']); }, tick(k) { Scene.setTrains([comet('a', DOWN, 0, GOLD, { s: lerp(.6, line.len * .72, ease(k)), main: 1, star: 1 }), ...crowd(0).slice(2)]); } },
    platform: { clock: () => 1290, world: 1, enter() { label([]); Station.set({ station: 'Trichy', coach: 5, seat: 42, mode: 'platform', dead: false, lit: false, arrive: true }); Scene.dive(Station); } },
    seat: { clock: () => 1290, world: 1, enter() { label([]); Station.set({ station: 'Trichy', coach: 5, seat: 42, mode: 'seat', dead: false, lit: true }); Scene.dive(Station); const e = document.createElement('span'); e.className = 'tag'; e.textContent = 'Seat 42'; $('#labels').append(e); Scene.labels([{ el: e, p: [Station.seatAt[0], 2.75, Station.seatAt[2]], top: 90 }]); } },
    wake: { clock: k => 285 + k * 70, cam: k => ({ ...Scene.at(P.MDU[1] + .04, P.MDU[2]), dist: lerp(3.1, 2.3, k), pitch: lerp(24, 16, k), head: lerp(190, 214, k) }), enter() { label(['MDU', 'DG', 'SDN'], 'MDU'); Scene.dome({ c: 'MDU', r: .27, col: GOLD }); setTimeout(() => cur === 'wake' && Scene.alarm(.32, '#ffb347'), 700); }, tick(k) { Scene.setTrains([comet('a', DOWN, lerp(.955, .972, k), GOLD, { main: 1, star: 1 })]); }, leave() { Scene.alarm(0); Scene.dome(null); } },
    get: { clock: k => 400 + k * 90, cam: k => ({ ...Scene.at(10.3, 79), dist: lerp(8, 13, k), pitch: lerp(24, 30, k), head: lerp(-10, -26, k), speed: 1.3 }), enter() { label([]); }, tick() { Scene.setTrains(crowd(0)); } }
  };
  let cur = '', last = 0;
  const enter = id => { const was = CH[cur], v = CH[id]; was && was.leave && was.leave(); if (was && was.world && !v.world) Scene.dive(null); cur = id; v.enter && v.enter(); document.body.classList.toggle('day', id === 'get'); const at = { top: 0, route: 1, cancel: 1, leave: 1, train: 2, platform: 3, seat: 4 }[id]; depth.forEach((a, i) => i === at ? a.setAttribute('aria-current', 'true') : a.removeAttribute('aria-current')); $('#depth').style.opacity = at === undefined ? 0 : 1; };
  const place = () => { const y = innerHeight / 2; let i = secs.findIndex(s => { const r = s.getBoundingClientRect(); return r.top <= y && r.bottom > y; }); if (i < 0) i = scrollY < 10 ? 0 : secs.length - 1; const r = secs[i].getBoundingClientRect(); return [secs[i].id, clamp((y - r.top) / r.height)]; };
  const loop = now => {
    requestAnimationFrame(loop); if (document.hidden || now - last < 15) return; last = now;
    secs.forEach((s, i) => { if (Scene.STILL || s.id === 'get') return; const r = s.getBoundingClientRect(), h = innerHeight, a = i ? clamp((h * .62 - r.top) / (h * .42)) : 1, b = clamp((r.bottom - h * .55) / (h * .4)), o = Math.min(a, b); say[i].style.setProperty('--o', ease(o).toFixed(3)); say[i].style.setProperty('--y', `${((1 - a) * 46 - (1 - b) * 30).toFixed(1)}px`); say[i].style.visibility = o < .01 ? 'hidden' : ''; });
    if (!ready) return; const [id, k] = place(), v = CH[id]; if (id !== cur) enter(id);
    Scene.cx = wide() ? (id === 'get' ? .5 : .69) : id === 'platform' ? .68 : .5; const cy = wide() ? (id === 'platform' ? .5 : .52) : .3; Station.cy = cy; Scene.setClock(v.clock(k));
    if (v.cam) { const c = v.cam(k); Scene.look({ speed: 3, ...c, dist: c.dist * (wide() ? 1 : 1.12), head: c.head + (!wide() && id === 'top' ? 44 : 0), cy }); } v.tick && v.tick(k);
  };

  // Whether the server behind the app is well right now. Nothing is said when that cannot be found out.
  fetch('server.json').then(r => r.json()).then(j => fetch(j.server + '/v1/up')).then(r => r.json()).then(u => { const e = $('#up'); e.dataset.state = u.state; e.textContent = { ok: 'Live service: working now', partly: 'Live service: working, but one source is not answering', down: 'Live service: having trouble. The app still shows what it has saved' }[u.state] || ''; e.hidden = !e.textContent; }).catch(() => {});

  // Only call it a download once there is a file to download.
  fetch('https://api.github.com/repos/vikramma27/railcomet/releases?per_page=1').then(r => r.ok ? r.json() : []).then(([r]) => {
    const a = r && r.assets.find(x => /^railcomet[-.\d]*\.apk$/i.test(x.name)); if (!a) return;
    const b = $('#apk'); b.href = a.browser_download_url; b.textContent = 'Download for Android'; document.querySelectorAll('[data-get]').forEach(x => { x.textContent = 'Download for Android'; });
    $('#state').textContent = `Version ${r.tag_name.replace(/^v/, '')}, ${(a.size / 1048576).toFixed(0)} MB. Open the file on your phone and allow the installation when Android asks.`;
  }).catch(() => {});

  const start = () => {
    if (window.THREE && window.Scene !== null && Scene.init($('#c'), $('#stage'))) {
      line = Scene.path(DOWN); mail = Scene.path(MAIL); Scene.setClock(1056, true); Scene.look({ ...Scene.at(9.2, 80), dist: 27, pitch: 38, head: -26, cy: .5, speed: 1.1 }, true); ready = true;
    } else document.body.classList.add('flat');
    requestAnimationFrame(loop);
  };
  const go = () => { try { start(); } catch (e) { console.error(e); document.body.classList.add('flat'); requestAnimationFrame(loop); } };
  Promise.race([document.fonts.load('700 40px "Anek Latin"'), new Promise(r => setTimeout(r, 1500))]).then(go, go);
})();
