'use strict';
// Browser preview fallback: a fake backend, so the UI can be looked at without Electron.
if (!window.sv) {
  const s = { status: 'off', since: 0, error: '', exit: null, mode: 'discord', version: '1.7.0', autoConnect: false,
    profiles: [{ id: 'a', name: 'Otomatik · En yakın', link: 'wireguard://x', auto: true, cc: 'TR' }, { id: 'b', name: 'NL-FREE#12', link: 'wireguard://y', cc: 'NL' }], selected: 'a' };
  const ls = {}; const emit = (c, d) => (ls[c] || []).forEach(f => f(d));
  let tm = null;
  window.sv = {
    state: async () => s, on: (c, f) => (ls[c] = ls[c] || []).push(f),
    connect: async () => { s.status = 'connecting'; emit('state', s); setTimeout(() => { s.status = 'on'; s.since = Date.now() - 754000; s.exit = { ip: '104.28.212.41', cc: s.profiles.find(p => p.id === s.selected).cc }; emit('state', s);
      tm = setInterval(() => { emit('traffic', { down: Math.random() * 3.2e6 + 4e5, up: Math.random() * 5e5 + 6e4 }); emit('ping', 30 + Math.random() * 20 | 0); }, 1000); }, 1800); },
    disconnect: async () => { clearInterval(tm); s.status = 'off'; s.exit = null; emit('state', s); },
    setMode: async m => { s.mode = m; emit('state', s); }, select: async id => { s.selected = id; emit('state', s); },
    addAuto: async () => 1, addText: async () => 0, addFiles: async () => 0, remove: async () => {}, setAuto: async () => {},
    checkUpdate: async () => new Promise(r => setTimeout(() => r(null), 900)), installUpdate: async () => {}, uninstall: async () => {}, win: async () => {}, open: async () => {},
  };
}

const $ = id => document.getElementById(id);
const DN = (() => { try { return new Intl.DisplayNames(['tr'], { type: 'region' }); } catch { return null; } })();
const country = cc => (cc && DN ? DN.of(cc) : '') || '';
// Windows has no flag emoji, so flags are bundled SVGs (flag-icons, MIT).
const flag = cc => cc && /^[A-Z]{2}$/i.test(cc) ? `<img src="flags/${cc.toLowerCase()}.svg" alt="${cc}">` : '🌐';
const POPULAR = ['US', 'GB', 'DE', 'NL', 'CA', 'FR', 'JP', 'CH', 'SE', 'IT', 'AU', 'SG', 'ES', 'FI', 'PL', 'RO', 'NO', 'AT', 'BE', 'IE'];
function parts(b) { return b < 1024 ? [String(b | 0), 'B/s'] : b < 1048576 ? [(b / 1024).toFixed(1), 'KB/s'] : [(b / 1048576).toFixed(2), 'MB/s']; }
function bytes(b) { return b < 1048576 ? (b / 1024).toFixed(1) + ' KB' : b < 1073741824 ? (b / 1048576).toFixed(1) + ' MB' : (b / 1073741824).toFixed(2) + ' GB'; }
function toast(t) { const e = $('toast'); e.textContent = t; e.classList.add('show'); clearTimeout(e._t); e._t = setTimeout(() => e.classList.remove('show'), 2600); }

let S = null, timer = null;
const hist = { down: Array(40).fill(0), up: Array(40).fill(0) }, tot = { down: 0, up: 0 }, shown = { down: 0, up: 0, fd: 0, fu: 0 };

function render() {
  const st = S.status, sel = S.profiles.find(p => p.id === S.selected) || S.profiles[0];
  const cols = { off: ['#8B5CF6', '#22D3EE'], connecting: ['#FFB547', '#F472B6'], on: ['#34F5B5', '#22D3EE'], error: ['#FF4D6D', '#F472B6'] }[st];
  document.documentElement.style.setProperty('--a1', cols[0]); document.documentElement.style.setProperty('--a2', cols[1]);
  const cc = S.exit?.cc || sel?.cc || null;
  Globe.set(st, cc);

  const pill = $('pill'); pill.className = 'pill ' + (st === 'error' ? 'off' : st);
  pill.lastChild.textContent = st === 'on' ? 'Korumalı' : st === 'connecting' ? 'Bağlanıyor' : 'Korumasız';
  const title = { on: 'Bağlantı güvende', connecting: 'Bağlanıyor…', error: 'Bağlanamadı', off: 'Bağlı değil' }[st];
  if ($('title').textContent !== title) { const h = $('title'); h.style.animation = 'none'; h.offsetHeight; h.style.animation = ''; h.textContent = title; }
  const sub = $('sub'); sub.className = 'sub' + (st === 'on' ? ' timer' : st === 'error' ? ' err' : '');
  clearInterval(timer);
  if (st === 'on') { const t = () => { const s = Math.max(0, (Date.now() - S.since) / 1000 | 0); sub.textContent = [s / 3600 | 0, (s / 60 | 0) % 60, s % 60].map(x => String(x).padStart(2, '0')).join(':'); }; t(); timer = setInterval(t, 1000); }
  else sub.textContent = st === 'error' ? S.error : st === 'connecting' ? 'Şifreli tünel kuruluyor · bağlantı sınanıyor' : (S.mode === 'discord' ? 'Discord için bağlan, oyunlar etkilenmez' : 'Korunmak için bağlan');

  document.querySelectorAll('.mode').forEach(b => b.classList.toggle('sel', b.dataset.mode === S.mode));
  if (S.mode === 'discord') {
    $('flag').innerHTML = '🎮';
    $('locName').textContent = 'Discord açıcı';
    $('locSub').textContent = 'Sunucu gerekmez · tam hız, ping değişmez';
  } else if (S.fallback && st === 'on') {
    $('flag').innerHTML = '🛡️';
    $('locName').textContent = 'Engel aşıcı';
    $('locSub').textContent = 'Sunucu bu ağda engelli · sunucusuz mod, tam hız';
  } else {
    $('flag').innerHTML = sel?.auto && !S.exit ? '⚡' : flag(cc);
    $('locName').textContent = sel ? (sel.auto ? 'Akıllı konum' : (country(sel.cc) || sel.name)) : 'Akıllı konum';
    $('locSub').textContent = S.exit && st === 'on' ? `${country(S.exit.cc)} · ${S.exit.ip}` : sel?.auto || !sel ? 'En hızlı sunucu · otomatik' : sel.name;
  }

  $('speed').classList.toggle('hidden', st !== 'on');
  const c = $('connect'); c.className = 'connect ' + st; c.parentElement.classList.remove('off', 'on', 'connecting', 'error'); c.parentElement.classList.add(st);
  $('vchip').textContent = 'v' + S.version;
  $('cText').textContent = { on: 'BAĞLANTIYI KES', connecting: 'BAĞLANIYOR', error: 'TEKRAR DENE', off: 'BAĞLAN' }[st];
  $('auto').checked = !!S.autoConnect; $('ver').textContent = 'Sürüm ' + S.version + ' · Windows';
  renderList();
}

function renderList() {
  const L = $('list'); L.innerHTML = ''; let i = 0;
  const row = (fl, title, sub, sel, onClick, onDel, dim) => {
    const r = document.createElement('div'); r.className = 'row' + (sel ? ' sel' : '') + (dim ? ' dim' : ''); r.style.animationDelay = (i++ * 35) + 'ms';
    r.innerHTML = `<span class="flag">${fl}</span><span class="lt"><b></b><small></small></span>`;
    r.querySelector('b').textContent = title; r.querySelector('small').textContent = sub;
    if (sel) r.insertAdjacentHTML('beforeend', '<span class="ok">✓</span>');
    if (onDel) { const d = document.createElement('button'); d.className = 'del'; d.textContent = '🗑'; d.onclick = e => { e.stopPropagation(); onDel(); }; r.appendChild(d); }
    if (dim) r.insertAdjacentHTML('beforeend', '<span class="chev">＋</span>');
    r.onclick = onClick; L.appendChild(r);
  };
  const sec = t => { const s = document.createElement('div'); s.className = 'sec'; s.textContent = t; L.appendChild(s); };
  const auto = S.profiles.find(p => p.auto);
  row('⚡', 'Akıllı konum', 'En hızlı sunucu · otomatik', auto && auto.id === S.selected, async () => {
    if (!auto) { toast('Akıllı konum hazırlanıyor…'); await sv.addAuto(); } else await sv.select(auto.id);
    closeDrawer();
  });
  const mine = S.profiles.filter(p => !p.auto);
  if (mine.length) sec('BAĞLANABİLECEĞİN ÜLKELER');
  mine.forEach(p => row(flag(p.cc), country(p.cc) || p.name, p.name, p.id === S.selected, async () => { await sv.select(p.id); closeDrawer(); },
    () => sv.remove(p.id)));
  sec('TÜM ÜLKELER');
  const have = new Set(mine.map(p => p.cc));
  POPULAR.filter(cc => !have.has(cc)).forEach(cc => row(flag(cc), country(cc), 'Sunucu yok · eklemek için dokun', false, () => toast('Bu ülkenin .conf dosyasını aşağıdan ekle'), null, true));
}

// Speed panel: stars rush out of the middle, faster the more you download; a glowing
// trace of the last 40 seconds runs along the bottom.
const HS = Array.from({ length: 170 }, () => [Math.random() * 2 - 1, Math.random() * 2 - 1, Math.random()]);
let hyperT = performance.now(), warp = 0.1;
function drawHyper(f) {
  const cv = $('hyper'), d = devicePixelRatio || 1, r = cv.getBoundingClientRect();
  if (cv.width !== (r.width * d | 0) || cv.height !== (r.height * d | 0)) { cv.width = r.width * d; cv.height = r.height * d; }
  const x = cv.getContext('2d'), W = cv.width, H = cv.height, cx = W / 2, cy = H / 2, now = performance.now(), dt = Math.min(0.1, (now - hyperT) / 1000); hyperT = now;
  warp += ((0.12 + f * 2.2) - warp) * Math.min(1, dt * 3);
  x.clearRect(0, 0, W, H);
  // centre glow breathing with speed
  const g = x.createRadialGradient(cx, cy, 0, cx, cy, W * 0.45); g.addColorStop(0, `rgba(52,245,181,${0.08 + f * 0.25})`); g.addColorStop(1, 'rgba(52,245,181,0)'); x.fillStyle = g; x.fillRect(0, 0, W, H);
  const sx = W * 0.55, sy = H * 0.7;
  HS.forEach(s => {
    s[2] -= dt * warp;
    if (s[2] <= 0.03) { s[0] = Math.random() * 2 - 1; s[1] = Math.random() * 2 - 1; s[2] = 1; }
    const z = s[2], z2 = Math.min(1, z + dt * warp * 5 + 0.015), X = cx + s[0] / z * sx * 0.25, Y = cy + s[1] / z * sy * 0.25, X2 = cx + s[0] / z2 * sx * 0.25, Y2 = cy + s[1] / z2 * sy * 0.25;
    const k = 1 - z, hue = 160 + (s[0] + 1) * 50;
    x.strokeStyle = `hsla(${hue},95%,${65 + k * 25}%,${Math.min(1, k * 1.4)})`; x.lineWidth = (0.6 + k * 2.4) * d; x.lineCap = 'round';
    x.beginPath(); x.moveTo(X2, Y2); x.lineTo(X, Y); x.stroke();
  });
  // dark hole behind the numbers
  const v = x.createRadialGradient(cx, cy, 0, cx, cy, W * 0.24); v.addColorStop(0, 'rgba(4,5,13,.78)'); v.addColorStop(1, 'rgba(4,5,13,0)'); x.fillStyle = v; x.fillRect(0, 0, W, H);
  // history trace along the bottom
  const max = Math.max(2048, ...hist.down), step = W / (hist.down.length - 1), base = H - 6 * d, amp = H * 0.28;
  const path = () => { x.beginPath(); hist.down.forEach((y, i) => { const px = i * step, py = base - Math.sqrt(y / max) * amp; i ? x.lineTo(px, py) : x.moveTo(px, py); }); };
  path(); x.lineTo(W, H); x.lineTo(0, H); x.closePath(); const fg = x.createLinearGradient(0, base - amp, 0, H); fg.addColorStop(0, 'rgba(52,245,181,.28)'); fg.addColorStop(1, 'rgba(52,245,181,0)'); x.fillStyle = fg; x.fill();
  path(); x.strokeStyle = '#34F5B5'; x.lineWidth = 2 * d; x.shadowColor = '#34F5B5'; x.shadowBlur = 10 * d; x.stroke(); x.shadowBlur = 0;
  const lx = W, ly = base - Math.sqrt(hist.down[hist.down.length - 1] / max) * amp; x.fillStyle = '#fff'; x.beginPath(); x.arc(lx - 3 * d, ly, 3 * d, 0, 6.283); x.fill();
}
const lg = v => v <= 0 ? 0 : Math.min(1, Math.log(1 + v / 1024) / Math.log(1 + 102400));
let target = { down: 0, up: 0 };
function animate() {
  shown.down += (target.down - shown.down) * 0.12; shown.up += (target.up - shown.up) * 0.12;
  shown.fd += (lg(target.down) - shown.fd) * 0.08; shown.fu += (lg(target.up) - shown.fu) * 0.08;
  if (S && S.status === 'on') {
    const [a, b] = parts(shown.down), [c, d] = parts(shown.up);
    $('vDown').textContent = a; $('uDown').textContent = b; $('vUp').textContent = c; $('uUp').textContent = d;
    $('tDown').textContent = bytes(tot.down + tot.up);
    drawHyper(shown.fd);
  }
  requestAnimationFrame(animate);
}

function openDrawer() { $('servers').classList.add('open'); renderList(); }
function closeDrawer() { $('servers').classList.remove('open'); }

(async function init() {
  S = await sv.state(); render(); animate();
  sv.on('state', s => { const was = S.status; S = s; if (s.status === 'on' && was !== 'on') { tot.down = tot.up = 0; hist.down.fill(0); hist.up.fill(0); } render(); });
  sv.on('traffic', t => { target = t; tot.down += t.down; tot.up += t.up; hist.down.push(t.down); hist.down.shift(); hist.up.push(t.up); hist.up.shift(); });
  sv.on('ping', ms => { $('vPing').textContent = ms > 0 ? ms : '–'; });
  sv.on('updateProgress', p => { $('upBar').style.width = $('sBar').style.width = (p * 100) + '%'; $('upState').textContent = 'İndiriliyor… %' + Math.round(p * 100); });
  $('connect').onclick = () => (S.status === 'on' || S.status === 'connecting') ? sv.disconnect() : sv.connect();
  $('globe').onclick = $('connect').onclick;
  document.querySelectorAll('.mode').forEach(b => b.onclick = () => sv.setMode(b.dataset.mode));
  $('loc').onclick = openDrawer; $('back').onclick = closeDrawer;
  $('min').onclick = () => sv.win('min'); $('close').onclick = () => sv.win('close');
  $('addConf').onclick = async () => { const n = await sv.addFiles(); if (n) toast(n + ' konum eklendi'); };
  $('addPaste').onclick = async () => { let t = ''; try { t = await navigator.clipboard.readText(); } catch {} const n = await sv.addText(t); toast(n ? n + ' konum eklendi' : 'Panoda geçerli bağlantı yok'); };
  $('auto').onchange = e => sv.setAuto(e.target.checked);
  $('gear').onclick = () => $('settings').classList.add('open'); $('sback').onclick = () => $('settings').classList.remove('open');
  $('site').onclick = () => sv.open('https://turkishairforce.github.io/samet-vpn/');
  $('uninstall').onclick = () => sv.uninstall();
  const install = u => { $('upState').textContent = 'İndiriliyor…'; $('sBarWrap').classList.remove('hidden'); $('checkUp').classList.add('busy'); $('upText').textContent = 'İndiriliyor…'; sv.installUpdate(u); };
  $('checkUp').onclick = async () => {
    const b = $('checkUp'); b.classList.add('busy'); b.innerHTML = '<span class="spin">⟳</span>'; $('upState').textContent = 'Denetleniyor…';
    const u = await sv.checkUpdate().catch(() => null);
    b.classList.remove('busy');
    if (u) { $('upState').textContent = 'Yeni sürüm hazır: ' + u.version; b.textContent = 'Güncelle'; b.onclick = () => install(u); showUpdate(u); }
    else { $('upState').textContent = 'En güncel sürümdesin ✓'; b.textContent = 'Denetle'; }
  };
  // entrance + click ripples
  ['.status', '.modes', '#loc', '.cwrap'].forEach((q, i) => { const e = document.querySelector(q); e.classList.add('enter'); e.style.animationDelay = (120 + i * 90) + 'ms'; });
  document.addEventListener('pointerdown', e => {
    const t = e.target.closest('.connect, .mode, .loc, .add, .srow, .pillbtn, .row'); if (!t) return;
    const r = t.getBoundingClientRect(), s = Math.max(r.width, r.height) * 2.2, d = document.createElement('span');
    d.className = 'rip'; d.style.cssText = `width:${s}px;height:${s}px;left:${e.clientX - r.left - s / 2}px;top:${e.clientY - r.top - s / 2}px`;
    t.appendChild(d); setTimeout(() => d.remove(), 650);
  });
  function showUpdate(u) { if (!u) return; $('upText').textContent = u.version + ' — güncellemek için tıkla'; $('update').classList.remove('hidden'); $('update').onclick = () => install(u); $('upState').textContent = 'Yeni sürüm hazır: ' + u.version; $('checkUp').textContent = 'Güncelle'; $('checkUp').onclick = () => install(u); }
  sv.on('updateAvailable', showUpdate);
  showUpdate(await sv.checkUpdate());
})();
