// Animated background and the spinning dotted globe (same look as the Android app).
'use strict';
(function () {
  const COLORS = {
    off: ['#8B5CF6', '#22D3EE'], connecting: ['#FFB547', '#F472B6'], on: ['#34F5B5', '#22D3EE'], error: ['#FF4D6D', '#F472B6'],
  };
  const GEO = { TR: [39, 35], DE: [51, 10], NL: [52.3, 5.3], US: [39, -98], GB: [54, -2], FR: [46.5, 2.5], FI: [62, 26], JP: [36, 138], CA: [56, -106],
    SG: [1.35, 103.8], CH: [46.8, 8.2], SE: [62, 15], PL: [52, 19], RO: [46, 25], NO: [61, 9], IT: [42.8, 12.5], ES: [40.4, -3.7], AT: [47.5, 14.5],
    BE: [50.5, 4.5], IE: [53.4, -8], AU: [-25, 134], IN: [21, 78], BR: [-10, -52], MX: [23, -102], KR: [36.5, 127.8], HK: [22.3, 114.2] };

  const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)];
  const mix = (a, b, t) => a.map((v, i) => v + (b[i] - v) * t);
  const rgba = (c, a) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${a})`;
  const vec = cc => { const g = GEO[cc]; if (!g) return null; const la = g[0] * Math.PI / 180, lo = g[1] * Math.PI / 180; return [Math.cos(la) * Math.sin(lo), Math.sin(la), Math.cos(la) * Math.cos(lo)]; };

  const st = { status: 'off', cc: null, c1: hex(COLORS.off[0]), c2: hex(COLORS.off[1]), speed: 0.3, angle: -0.6, arc: 0, intro: 0, burst: 1 };
  window.Globe = {
    set(status, cc) {
      if (status === 'on' && st.status === 'connecting') st.burst = 0;
      st.status = status; st.cc = cc;
    },
  };

  // Fibonacci sphere
  const N = 900, pts = new Float32Array(N * 3), golden = Math.PI * (3 - Math.sqrt(5));
  for (let i = 0; i < N; i++) { const y = 1 - (i / (N - 1)) * 2, r = Math.sqrt(1 - y * y), t = golden * i; pts.set([Math.cos(t) * r, y, Math.sin(t) * r], i * 3); }
  const stars = Array.from({ length: 90 }, () => [Math.random(), Math.random(), Math.random() * 1.4 + 0.4, Math.random() * 6.28, Math.random()]);

  const bg = document.getElementById('bg'), gl = document.getElementById('globe');
  // Mouse: the background follows the cursor (parallax, glow, stars move aside) and clicks send out ripples.
  const M = { x: 0.5, y: 0.4, sx: 0.5, sy: 0.4, in: 0, active: 0 }, ripples = [];
  addEventListener('pointermove', e => { M.x = e.clientX / innerWidth; M.y = e.clientY / innerHeight; M.in = 1; });
  addEventListener('pointerleave', () => { M.in = 0; });
  document.addEventListener('mouseleave', () => { M.in = 0; });
  addEventListener('pointerdown', e => { ripples.push({ x: e.clientX / innerWidth, y: e.clientY / innerHeight, t: 0 }); if (ripples.length > 6) ripples.shift(); });
  const bx = bg.getContext('2d'), gx = gl.getContext('2d');
  function fit(c) { const d = devicePixelRatio || 1, r = c.getBoundingClientRect(); c.width = r.width * d; c.height = r.height * d; return d; }
  let last = performance.now(), time = 0;

  function frame(now) {
    const dt = Math.min(0.25, (now - last) / 1000); last = now; time += dt;
    const target = COLORS[st.status] || COLORS.off;
    st.c1 = mix(st.c1, hex(target[0]), Math.min(1, dt * 3)); st.c2 = mix(st.c2, hex(target[1]), Math.min(1, dt * 3));
    const tSpeed = st.status === 'connecting' ? 1.6 : st.status === 'on' ? 0.16 : 0.3;
    st.speed += (tSpeed - st.speed) * Math.min(1, dt * 1.5); st.angle += st.speed * dt; st.look = (st.look || 0) + ((M.sx - 0.5) * 0.9 - (st.look || 0)) * Math.min(1, dt * 4);
    st.arc += ((st.status === 'on' ? 1 : 0) - st.arc) * Math.min(1, dt * 2.5);
    st.intro = Math.min(1, st.intro + dt / 1.6);
    if (st.burst < 1) st.burst = Math.min(1, st.burst + dt / 1.2);

    // ---- background ----
    const d1 = fit(bg), W = bg.width, H = bg.height;
    M.sx += (M.x - M.sx) * Math.min(1, dt * 6); M.sy += (M.y - M.sy) * Math.min(1, dt * 6);
    M.active += (M.in - M.active) * Math.min(1, dt * 3);
    ripples.forEach(r => r.t += dt); while (ripples.length && ripples[0].t > 1.6) ripples.shift();
    const px = (M.sx - 0.5), py = (M.sy - 0.5), cx0 = M.sx * W, cy0 = M.sy * H;
    bx.fillStyle = '#04050D'; bx.fillRect(0, 0, W, H);
    const blob = (x, y, r, c, a) => { const g = bx.createRadialGradient(x, y, 0, x, y, r); g.addColorStop(0, rgba(c, a)); g.addColorStop(1, rgba(c, 0)); bx.fillStyle = g; bx.fillRect(0, 0, W, H); };
    const T = time / 20 * Math.PI * 2;
    blob(W * (0.25 + 0.25 * Math.sin(T)) - px * W * 0.12, H * (0.18 + 0.08 * Math.cos(2 * T)) - py * H * 0.08, W * 0.95, st.c1, 0.22);
    blob(W * (0.8 + 0.18 * Math.cos(T)) - px * W * 0.2, H * (0.45 + 0.1 * Math.sin(T)) - py * H * 0.12, W * 0.85, st.c2, 0.16);
    blob(cx0, cy0, W * 0.38, st.c2, 0.16 * M.active);
    blob(W * (0.5 + 0.3 * Math.sin(2 * T + 1)), H * 0.95, W * 0.9, hex('#8B5CF6'), 0.14);
    const near = [], reach = 110 * d1;
    stars.forEach(s => {
      const depth = 0.3 + s[4];
      let x = s[0] * W - px * 40 * d1 * depth, y = ((s[1] + time * 0.003 * (0.4 + s[4])) % 1) * H - py * 30 * d1 * depth;
      // stars move aside around the cursor
      let dx = x - cx0, dy = y - cy0, dd = Math.hypot(dx, dy) || 1;
      if (M.active > 0.01 && dd < reach) { const f = (1 - dd / reach) ** 2 * 26 * d1 * M.active; x += dx / dd * f; y += dy / dd * f; near.push([x, y, 1 - dd / reach]); }
      // and get pushed by click ripples
      let glow = 0;
      ripples.forEach(r => { const rx = r.x * W, ry = r.y * H, rr = r.t * 520 * d1, q = Math.hypot(x - rx, y - ry), band = Math.max(0, 1 - Math.abs(q - rr) / (40 * d1)) * (1 - r.t / 1.6);
        if (band > 0) { x += (x - rx) / (q || 1) * band * 14 * d1; y += (y - ry) / (q || 1) * band * 14 * d1; glow = Math.max(glow, band); } });
      const a = 0.15 + 0.55 * (0.5 + 0.5 * Math.sin(time * 2 + s[3]));
      bx.fillStyle = glow > 0 ? rgba(mix([255, 255, 255], st.c1, glow), Math.min(1, a + glow)) : `rgba(255,255,255,${a})`;
      bx.beginPath(); bx.arc(x, y, s[2] * d1 * (1 + glow * 1.4), 0, 6.283); bx.fill();
    });
    // constellation lines from the cursor to nearby stars
    near.forEach(([x, y, k]) => { bx.strokeStyle = rgba(st.c2, 0.45 * k * M.active); bx.lineWidth = d1; bx.beginPath(); bx.moveTo(cx0, cy0); bx.lineTo(x, y); bx.stroke(); });
    // click ripple rings
    ripples.forEach(r => { const k = 1 - r.t / 1.6; bx.strokeStyle = rgba(st.c1, 0.5 * k * k); bx.lineWidth = 2 * d1 * k; bx.beginPath(); bx.arc(r.x * W, r.y * H, r.t * 520 * d1, 0, 6.283); bx.stroke(); });

    // ---- globe ----
    const d = fit(gl), w = gl.width, h = gl.height, c = [w / 2, h / 2], R = Math.min(w, h) * 0.36 * (0.85 + 0.15 * st.intro);
    gx.clearRect(0, 0, w, h); gx.globalAlpha = st.intro;
    let g = gx.createRadialGradient(c[0], c[1], 0, c[0], c[1], R * 1.6); g.addColorStop(0, rgba(st.c1, 0.35)); g.addColorStop(0.5, rgba(st.c2, 0.1)); g.addColorStop(1, rgba(st.c2, 0));
    gx.fillStyle = g; gx.beginPath(); gx.arc(c[0], c[1], R * 1.6, 0, 6.283); gx.fill();
    g = gx.createRadialGradient(c[0] - R * 0.4, c[1] - R * 0.45, 0, c[0], c[1], R * 1.5); g.addColorStop(0, rgba(st.c2, 0.22)); g.addColorStop(0.6, '#0A0F24'); g.addColorStop(1, '#04050D');
    gx.fillStyle = g; gx.beginPath(); gx.arc(c[0], c[1], R, 0, 6.283); gx.fill();

    const tilt = 0.42 + (M.sy - 0.5) * 0.35, ct = Math.cos(tilt), stl = Math.sin(tilt), ang = st.angle + st.look, ca = Math.cos(ang), sa = Math.sin(ang);
    const proj = (x, y, z) => { const x1 = x * ca + z * sa, z1 = -x * sa + z * ca, y2 = y * ct - z1 * stl, z2 = y * stl + z1 * ct; return [c[0] + R * x1, c[1] - R * y2, z2]; };
    const ow = R * 1.42, oh = R * 0.34;
    const orbitA = st.status === 'on' || st.status === 'connecting' ? 1 : 0.3;

    // back orbit
    gx.save(); gx.translate(c[0], c[1]); gx.rotate(-18 * Math.PI / 180);
    gx.strokeStyle = rgba(st.c1, 0.14 * orbitA); gx.lineWidth = 1.5 * d; gx.beginPath(); gx.ellipse(0, 0, ow, oh, 0, Math.PI, 2 * Math.PI); gx.stroke(); gx.restore();

    for (let i = 0; i < N; i++) {
      const p = proj(pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2]); if (p[2] < -0.2) continue;
      const depth = Math.min(1, Math.max(0, (p[2] + 0.2) / 1.2)), reveal = Math.min(1, Math.max(0, st.intro * 1.5 - (i / N) * 0.5));
      gx.fillStyle = rgba(mix(st.c2, st.c1, depth), (0.08 + 0.8 * depth * depth) * reveal);
      gx.beginPath(); gx.arc(p[0], p[1], (0.6 + 1.9 * depth) * d, 0, 6.283); gx.fill();
    }
    // rim
    gx.strokeStyle = rgba(st.c1, 0.5); gx.lineWidth = 1.5 * d; gx.beginPath(); gx.arc(c[0], c[1], R, time * 0.9, time * 0.9 + 1.4); gx.stroke();

    // home pin + arc
    const home = vec('TR'), srv = vec(st.cc), pulse = (time / 2) % 1;
    const hp = proj(...home);
    if (hp[2] > 0) {
      gx.strokeStyle = `rgba(255,255,255,${(1 - pulse) * 0.5})`; gx.lineWidth = 1.5 * d; gx.beginPath(); gx.arc(hp[0], hp[1], (4 + pulse * 14) * d, 0, 6.283); gx.stroke();
      gx.fillStyle = '#fff'; gx.beginPath(); gx.arc(hp[0], hp[1], 3.5 * d, 0, 6.283); gx.fill();
    }
    if (srv && st.arc > 0.01 && st.cc !== 'TR') {
      gx.strokeStyle = rgba(st.c1, 0.9); gx.lineWidth = 2.5 * d; gx.lineCap = 'round'; gx.beginPath();
      let head = null; const travel = (time / 1.7) % 1;
      for (let k = 0; k <= 48; k++) {
        const t = k / 48; let v = home.map((h0, j) => h0 * (1 - t) + srv[j] * t); const len = Math.hypot(...v), lift = 1 + 0.32 * Math.sin(Math.PI * t);
        const p = proj(...v.map(x => x / len * lift));
        if (t <= st.arc) (k ? gx.lineTo(p[0], p[1]) : gx.moveTo(p[0], p[1]));
        if (!head && t >= travel) head = p;
      }
      gx.stroke();
      if (head && st.arc > 0.98) { const hg = gx.createRadialGradient(head[0], head[1], 0, head[0], head[1], 10 * d); hg.addColorStop(0, '#fff'); hg.addColorStop(1, rgba(st.c1, 0)); gx.fillStyle = hg; gx.beginPath(); gx.arc(head[0], head[1], 10 * d, 0, 6.283); gx.fill(); }
      const sp = proj(...srv);
      if (sp[2] > -0.1) for (let k = 0; k < 2; k++) { const t = (pulse + k / 2) % 1; gx.strokeStyle = rgba(st.c1, (1 - t) * 0.8 * st.arc); gx.lineWidth = 2 * d; gx.beginPath(); gx.arc(sp[0], sp[1], (5 + t * 22) * d, 0, 6.283); gx.stroke(); }
    }
    // front orbit + satellites
    gx.save(); gx.translate(c[0], c[1]); gx.rotate(-18 * Math.PI / 180);
    gx.strokeStyle = rgba(st.c1, 0.55 * orbitA); gx.lineWidth = 1.8 * d; gx.beginPath(); gx.ellipse(0, 0, ow, oh, 0, 0, Math.PI); gx.stroke();
    for (let k = 0; k < 3; k++) {
      const a = time * (st.status === 'connecting' ? 3 : 1.2) + k * 2.094, x = ow * Math.cos(a), y = oh * Math.sin(a), al = orbitA * (Math.sin(a) > 0 ? 1 : 0.25);
      const sg = gx.createRadialGradient(x, y, 0, x, y, 9 * d); sg.addColorStop(0, `rgba(255,255,255,${al})`); sg.addColorStop(1, rgba(st.c1, 0));
      gx.fillStyle = sg; gx.beginPath(); gx.arc(x, y, 9 * d, 0, 6.283); gx.fill();
    }
    gx.restore();
    // burst
    if (st.burst < 1) {
      const b = st.burst;
      gx.strokeStyle = rgba(st.c1, (1 - b) * 0.9); gx.lineWidth = (1 - b) * 14 * d; gx.beginPath(); gx.arc(c[0], c[1], R * (1 + b * 0.9), 0, 6.283); gx.stroke();
      for (let k = 0; k < 36; k++) { const a = k * 6.283 / 36 + b, dd = R * (1.05 + b * 0.8); gx.fillStyle = k % 2 ? `rgba(255,255,255,${1 - b})` : rgba(st.c1, 1 - b); gx.beginPath(); gx.arc(c[0] + dd * Math.cos(a), c[1] + dd * Math.sin(a), (1 - b) * 4 * d, 0, 6.283); gx.fill(); }
    }
    gx.globalAlpha = 1;
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
})();
