'use strict';
const { app, BrowserWindow, ipcMain, dialog, shell, Tray, Menu, nativeImage, Notification } = require('electron');
const path = require('path');
const fs = require('fs');
const os = require('os');
const http = require('http');
const https = require('https');
const tls = require('tls');
const net = require('net');
const crypto = require('crypto');
const { spawn } = require('child_process');
const { buildConfig, buildBypassConfig, parseLink, confToLink } = require('./config');

const REPO = 'TurkishAirForce/samet-vpn';
const AUTO_NAME = 'Otomatik · En yakın';

if (!app.requestSingleInstanceLock()) { app.quit(); process.exit(0); }

let win = null;
let tray = null;
let core = null;           // sing-box child process
let trafficReq = null;
let state = { status: 'off', since: 0, error: '', exit: null };
let quitting = false;

// ---------- settings ----------
const dataDir = app.getPath('userData');
const settingsFile = path.join(dataDir, 'settings.json');
function load() {
  try { return JSON.parse(fs.readFileSync(settingsFile, 'utf8')); } catch { return {}; }
}
let settings = Object.assign({ mode: 'discord', profiles: [], selected: null, autoConnect: false, trayHint: false }, load());
function save() { fs.mkdirSync(dataDir, { recursive: true }); fs.writeFileSync(settingsFile, JSON.stringify(settings, null, 2)); }
function selected() { return settings.profiles.find(p => p.id === settings.selected) || settings.profiles[0] || null; }

function send(ch, data) { if (win && !win.isDestroyed()) win.webContents.send(ch, data); }
function setStatus(s) { Object.assign(state, s); send('state', publicState()); updateTray(); }
function publicState() {
  return { ...state, mode: settings.mode, profiles: settings.profiles, selected: selected()?.id || null, version: app.getVersion(), autoConnect: settings.autoConnect };
}

// ---------- helpers ----------
function freePort() {
  return new Promise((res, rej) => { const s = net.createServer(); s.listen(0, '127.0.0.1', () => { const p = s.address().port; s.close(() => res(p)); }); s.on('error', rej); });
}
function binPath() {
  const base = app.isPackaged ? path.join(process.resourcesPath, 'bin') : path.join(__dirname, '..', 'bin');
  return path.join(base, 'sing-box.exe');
}
function b64url2std(s) { return Buffer.from(s, 'base64url').toString('base64'); }

// ---------- WARP (automatic location) ----------
function registerWarp() {
  return new Promise((resolve, reject) => {
    const { publicKey, privateKey } = crypto.generateKeyPairSync('x25519');
    const pub = b64url2std(publicKey.export({ format: 'jwk' }).x);
    const priv = b64url2std(privateKey.export({ format: 'jwk' }).d);
    const body = JSON.stringify({
      key: pub, install_id: '', fcm_token: '', tos: new Date().toISOString(), model: 'PC', serial_number: '',
      locale: 'en_US', os_version: '16.0.0', key_type: 'curve25519', tunnel_type: 'wireguard',
    });
    const req = https.request({
      host: 'api.cloudflareclient.com', path: '/v0a5641/reg', method: 'POST', minVersion: 'TLSv1.2', maxVersion: 'TLSv1.2',
      headers: {
        'User-Agent': '1.1.1.1/6.38.9-5641 (Android 16.0.0)', 'CF-Client-Version': 'a-6.38.9-5641',
        'Content-Type': 'application/json; charset=UTF-8', 'Content-Length': Buffer.byteLength(body),
      },
      timeout: 15000,
    }, res => {
      let d = ''; res.on('data', c => d += c);
      res.on('end', () => {
        if (res.statusCode < 200 || res.statusCode > 299) return reject(new Error(`Cloudflare kaydı reddetti (HTTP ${res.statusCode})`));
        try {
          const cfg = JSON.parse(d).config;
          const peer = cfg.peers[0];
          const ip = ((peer.endpoint && peer.endpoint.v4) || '').replace(/:\d+$/, '') || '162.159.192.1';
          const a = cfg.interface.addresses;
          const addr = [a.v4 && `${a.v4}/32`, a.v6 && `${a.v6}/128`].filter(Boolean).join(',');
          const reserved = [...Buffer.from(cfg.client_id || '', 'base64')].slice(0, 3).join(',');
          const e = encodeURIComponent;
          let link = `wireguard://${e(priv)}@${ip}:2408?publickey=${e(peer.public_key)}&address=${e(addr)}&mtu=1280`;
          if (reserved) link += `&reserved=${e(reserved)}`;
          link += `#${e(AUTO_NAME)}`;
          resolve(link);
        } catch (err) { reject(err); }
      });
    });
    req.on('timeout', () => req.destroy(new Error('Zaman aşımı')));
    req.on('error', reject);
    req.end(body);
  });
}
async function ensureAuto() {
  let p = settings.profiles.find(x => x.auto);
  if (!p) {
    const link = await registerWarp();
    p = { id: crypto.randomUUID(), name: AUTO_NAME, link, auto: true };
    settings.profiles.unshift(p);
  }
  settings.selected = p.id; save();
  return p;
}

// ---------- core ----------
async function connect() {
  if (core) return;
  setStatus({ status: 'connecting', error: '', exit: null, fallback: false });
  try {
    const discord = settings.mode === 'discord';
    if (!fs.existsSync(binPath())) throw new Error('sing-box.exe bulunamadı');
    if (discord) {
      await startCore(o => buildBypassConfig({ ...o, all: false }));
      log('discord mode on');
      setStatus({ status: 'on', since: Date.now() });
      return;
    }
    let p = selected();
    if (!p) p = await ensureAuto();
    // Try the server first without touching the system network: some networks let the
    // WireGuard handshake through but drop everything after it.
    const exit = await probeServer(p.link).catch(e => { log('probe error ' + e.message); return null; });
    log('probe ' + (exit ? `${exit.cc} ${exit.ip}` : 'failed'));
    if (state.status !== 'connecting') return;   // cancelled meanwhile
    if (exit) {
      const mixedPort = await freePort();
      await startCore(o => buildConfig({ link: p.link, mode: 'full', mixedPort, ...o }));
      setStatus({ status: 'on', since: Date.now(), exit });
      p.cc = exit.cc; save(); send('state', publicState());
      return;
    }
    // Server is blocked here → server-less unblocker for every site.
    await startCore(o => buildBypassConfig({ ...o, all: true }));
    setStatus({ status: 'on', since: Date.now(), fallback: true, exit: null });
    if (Notification.isSupported()) new Notification({ title: 'SametVPN', body: 'Sunucu bu ağda engelli. Sunucusuz engel aşıcı moda geçildi — siteler açılır, hız düşmez.' }).show();
  } catch (e) {
    log('connect error ' + (e.message || e));
    disconnect(true);
    setStatus({ status: 'error', error: e.message || String(e) });
  }
}
/** Runs the server config on a local proxy port only (no VPN adapter) and asks Cloudflare who we are. */
async function probeServer(link) {
  const mixedPort = await freePort();
  const cfg = buildConfig({ link, mode: 'full', clashPort: 0, secret: '', mixedPort });
  cfg.inbounds = cfg.inbounds.filter(i => i.type !== 'tun');
  cfg.route.rules = cfg.route.rules.filter(r => r.protocol !== 'dns' && !r.process_name);
  delete cfg.experimental;
  const f = path.join(dataDir, 'probe.json');
  fs.writeFileSync(f, JSON.stringify(cfg));
  const pr = spawn(binPath(), ['run', '-c', f, '-D', dataDir], { windowsHide: true });
  try {
    const end = Date.now() + 6000;
    while (!(await portOpen(mixedPort)) && Date.now() < end) await sleep(200);
    for (let i = 0; i < 2; i++) {
      const x = await Promise.race([trace(mixedPort).catch(() => null), sleep(6000).then(() => null)]);
      if (x) return x;
    }
    return null;
  } finally { try { pr.kill(); } catch {} }
}
const sleep = ms => new Promise(r => setTimeout(r, ms));
function portOpen(port) {
  return new Promise(res => { const s = net.connect(port, '127.0.0.1', () => { s.destroy(); res(true); }); s.on('error', () => res(false)); });
}
const logFile = path.join(dataDir, 'sametvpn.log');
function log(msg) {
  try {
    if (fs.existsSync(logFile) && fs.statSync(logFile).size > 512 * 1024) fs.renameSync(logFile, logFile + '.old');
    fs.appendFileSync(logFile, `${new Date().toISOString()} ${msg}\n`);
  } catch {}
}
async function startCore(make) {
  const clashPort = await freePort();
  const secret = crypto.randomBytes(16).toString('hex');
  const runFile = path.join(dataDir, 'run.json');
  fs.writeFileSync(runFile, JSON.stringify(make({ clashPort, secret })));
  let errText = '';
  const proc = spawn(binPath(), ['run', '-c', runFile, '-D', dataDir], { windowsHide: true });
  core = proc;
  proc.stderr.on('data', d => { errText = (errText + d.toString()).slice(-2000); });
  proc.on('exit', code => {
    log('core exit ' + code + ' ' + (errText.match(/(FATAL|ERROR)[^\n]*/g) || []).slice(-3).join(' | '));
    if (core !== proc) return;          // replaced on purpose
    core = null; stopTraffic();
    if (state.status !== 'off') {
      const m = errText.match(/FATAL[^\n]*/);
      setStatus({ status: quitting ? 'off' : 'error', error: m ? m[0].replace(/.*FATAL\[\d+\]\s*/, '').slice(0, 160) : `Çekirdek kapandı (${code})` });
    }
  });
  const ok = await waitFor(() => apiGet(clashPort, secret, '/version'), 10000);
  if (!ok) throw new Error(errText.match(/FATAL[^\n]*/)?.[0] || 'Çekirdek başlamadı (yönetici izni gerekli olabilir)');
  stopTraffic();
  startTraffic(clashPort, secret);
}
function disconnect(silent) {
  stopTraffic();
  if (core) { try { core.kill(); } catch {} core = null; }
  if (!silent) setStatus({ status: 'off', since: 0, exit: null, error: '', fallback: false });
}
function waitFor(fn, ms) {
  const end = Date.now() + ms;
  return new Promise(res => {
    const tick = () => fn().then(() => res(true)).catch(() => { if (!core || Date.now() > end) res(false); else setTimeout(tick, 250); });
    tick();
  });
}
function apiGet(port, secret, p) {
  return new Promise((res, rej) => {
    const r = http.get({ host: '127.0.0.1', port, path: p, headers: { Authorization: `Bearer ${secret}` }, timeout: 1500 }, x => {
      x.resume(); x.statusCode === 200 ? res() : rej(new Error(String(x.statusCode)));
    });
    r.on('error', rej); r.on('timeout', () => r.destroy(new Error('timeout')));
  });
}
function startTraffic(port, secret) {
  startPing();
  trafficReq = http.get({ host: '127.0.0.1', port, path: '/traffic', headers: { Authorization: `Bearer ${secret}` } }, res => {
    let buf = '';
    res.on('data', c => {
      buf += c; let i;
      while ((i = buf.indexOf('\n')) >= 0) {
        const line = buf.slice(0, i); buf = buf.slice(i + 1);
        try { const t = JSON.parse(line); send('traffic', { up: t.up, down: t.down }); } catch {}
      }
    });
  });
  trafficReq.on('error', () => {});
}
// Ping: TCP handshake time to Cloudflare, every 3 s while connected.
let pingTimer = null;
function startPing() {
  clearInterval(pingTimer);
  const once = () => { const t = Date.now(), s = net.connect(443, '1.1.1.1'); s.setTimeout(2500);
    s.on('connect', () => { send('ping', Date.now() - t); s.destroy(); }); s.on('timeout', () => { send('ping', 0); s.destroy(); }); s.on('error', () => send('ping', 0)); };
  once(); pingTimer = setInterval(once, 3000);
}
function stopTraffic() {
  clearInterval(pingTimer); pingTimer = null; if (trafficReq) { try { trafficReq.destroy(); } catch {} trafficReq = null; } }

/** Asks Cloudflare, through the tunnel, which IP and country we exit from. */
function trace(mixedPort) {
  return new Promise((resolve, reject) => {
    const req = http.request({ host: '127.0.0.1', port: mixedPort, method: 'CONNECT', path: 'one.one.one.one:443', timeout: 6000 });
    req.on('connect', (_r, socket) => {
      const t = tls.connect({ socket, servername: 'one.one.one.one' }, () => {
        t.write('GET /cdn-cgi/trace HTTP/1.1\r\nHost: one.one.one.one\r\nUser-Agent: SametVPN\r\nConnection: close\r\n\r\n');
      });
      let d = ''; t.on('data', c => d += c);
      t.on('end', () => {
        const kv = Object.fromEntries(d.split('\n').map(l => l.split('=')).filter(a => a.length === 2).map(([k, v]) => [k.trim(), v.trim()]));
        kv.ip && kv.loc ? resolve({ ip: kv.ip, cc: kv.loc }) : resolve(null);
      });
      t.on('error', reject);
    });
    req.on('timeout', () => req.destroy(new Error('timeout')));
    req.on('error', reject);
    req.end();
  });
}

// ---------- updates ----------
function getJson(url) {
  return new Promise((res, rej) => {
    https.get(url, { headers: { 'User-Agent': 'SametVPN' } }, r => {
      let d = ''; r.on('data', c => d += c); r.on('end', () => { try { res(JSON.parse(d)); } catch (e) { rej(e); } });
    }).on('error', rej);
  });
}
function newer(a, b) {
  const x = a.replace(/^v/, '').split('.').map(Number), y = b.split('.').map(Number);
  for (let i = 0; i < 3; i++) { if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0); }
  return false;
}
async function checkUpdate() {
  const rel = await getJson(`https://api.github.com/repos/${REPO}/releases/latest`);
  const asset = (rel.assets || []).find(a => a.name === 'SametVPN-Setup.exe');
  if (!asset || !newer(rel.tag_name, app.getVersion())) return null;
  return { version: rel.tag_name.replace(/^v/, ''), url: asset.browser_download_url };
}
function download(url, file, onProgress, hops = 0) {
  return new Promise((res, rej) => {
    https.get(url, { headers: { 'User-Agent': 'SametVPN' } }, r => {
      if (r.statusCode >= 300 && r.statusCode < 400 && r.headers.location && hops < 6) { r.resume(); return download(r.headers.location, file, onProgress, hops + 1).then(res, rej); }
      if (r.statusCode !== 200) return rej(new Error(`HTTP ${r.statusCode}`));
      const total = +r.headers['content-length'] || 0; let done = 0;
      const out = fs.createWriteStream(file);
      r.on('data', c => { done += c.length; if (total) onProgress(done / total); });
      r.pipe(out); out.on('finish', () => out.close(res)); out.on('error', rej);
    }).on('error', rej);
  });
}
async function installUpdate(u) {
  const file = path.join(os.tmpdir(), `SametVPN-Setup-${u.version}.exe`);
  await download(u.url, file, p => send('updateProgress', p));
  disconnect(true);
  spawn(file, ['/S', '--force-run'], { detached: true, stdio: 'ignore' }).unref();
  quitting = true; app.quit();
}

// ---------- window / tray ----------
function iconPath() { return path.join(__dirname, 'ui', 'icon.png'); }
function createWindow() {
  win = new BrowserWindow({
    width: 440, height: 820, minWidth: 400, minHeight: 700, frame: false, backgroundColor: '#04050D', show: false,
    icon: iconPath(), title: 'SametVPN',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false },
  });
  win.loadFile(path.join(__dirname, 'ui', 'index.html'));
  win.once('ready-to-show', () => win.show());
  win.on('close', e => {
    if (!quitting) {
      e.preventDefault(); win.hide();
      if (!settings.trayHint && Notification.isSupported()) {
        new Notification({ title: 'SametVPN arka planda', body: 'Simge sağ alttaki tepside. Kapatmak için sağ tık → Çıkış.' }).show();
        settings.trayHint = true; save();
      }
    }
  });
}
function updateTray() {
  if (!tray) return;
  const on = state.status === 'on';
  tray.setToolTip(on ? 'SametVPN · Bağlı' : 'SametVPN · Bağlı değil');
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: 'SametVPN\'i aç', click: () => { win.show(); win.focus(); } },
    { label: on ? 'Bağlantıyı kes' : 'Bağlan', click: () => on ? disconnect() : connect() },
    { type: 'separator' },
    { label: 'Çıkış', click: () => { quitting = true; disconnect(true); app.quit(); } },
  ]));
}

app.whenReady().then(() => {
  createWindow();
  try { tray = new Tray(nativeImage.createFromPath(iconPath()).resize({ width: 16, height: 16 })); tray.on('click', () => { win.show(); win.focus(); }); updateTray(); } catch {}
  if (settings.autoConnect) connect();
  setTimeout(bgUpdateCheck, 60 * 1000);
  setInterval(bgUpdateCheck, 3 * 60 * 60 * 1000);
});

// Checks for a new version in the background and offers it with a Windows notification.
let notifiedVersion = '';
async function bgUpdateCheck() {
  const u = await checkUpdate().catch(() => null);
  if (!u) return;
  send('updateAvailable', u);
  if (u.version === notifiedVersion || !Notification.isSupported()) return;
  notifiedVersion = u.version;
  const n = new Notification({ title: 'SametVPN ' + u.version + ' hazır', body: 'Güncellemek için tıkla. Ayarların ve konumların korunur.' });
  n.on('click', () => { if (win) { win.show(); win.focus(); } installUpdate(u).catch(() => {}); });
  n.show();
}
app.on('second-instance', () => { if (win) { win.show(); win.focus(); } });
app.on('before-quit', () => { quitting = true; disconnect(true); });

// ---------- IPC ----------
ipcMain.handle('state', () => publicState());
ipcMain.handle('connect', () => connect());
ipcMain.handle('disconnect', () => disconnect());
ipcMain.handle('setMode', async (_e, m) => {
  settings.mode = m === 'full' ? 'full' : 'discord'; save();
  if (core) { disconnect(true); await connect(); } else send('state', publicState());
});
ipcMain.handle('select', async (_e, id) => {
  settings.selected = id; save();
  if (core) { disconnect(true); await connect(); } else send('state', publicState());
});
ipcMain.handle('addAuto', async () => { await ensureAuto(); send('state', publicState()); return true; });
ipcMain.handle('addText', (_e, text) => {
  const t = (text || '').trim();
  let links = [];
  if (/\[Interface\]/i.test(t)) { const l = confToLink(t, 'WireGuard'); if (l) links.push(l); }
  else links = t.split(/\s+/).filter(x => parseLink(x));
  links.forEach(l => settings.profiles.push({ id: crypto.randomUUID(), name: parseLink(l).name, link: l }));
  save(); send('state', publicState());
  return links.length;
});
ipcMain.handle('addFiles', async () => {
  const r = await dialog.showOpenDialog(win, { title: 'WireGuard dosyası seç', properties: ['openFile', 'multiSelections'], filters: [{ name: 'WireGuard', extensions: ['conf'] }, { name: 'Tümü', extensions: ['*'] }] });
  let n = 0;
  for (const f of r.filePaths || []) {
    const name = path.basename(f).replace(/\.conf$/i, '');
    const l = confToLink(fs.readFileSync(f, 'utf8'), name);
    if (l) { const cc = (name.match(/^([A-Za-z]{2})(?:[-#_ .]|$)/) || [])[1]; settings.profiles.push({ id: crypto.randomUUID(), name, link: l, cc: cc && cc.toUpperCase() }); n++; }
  }
  save(); send('state', publicState());
  return n;
});
ipcMain.handle('remove', (_e, id) => { settings.profiles = settings.profiles.filter(p => p.id !== id); if (settings.selected === id) settings.selected = null; save(); send('state', publicState()); });
ipcMain.handle('setAuto', (_e, v) => { settings.autoConnect = !!v; save(); app.setLoginItemSettings({ openAtLogin: !!v }); send('state', publicState()); });
ipcMain.handle('checkUpdate', () => checkUpdate().catch(() => null));
ipcMain.handle('installUpdate', (_e, u) => installUpdate(u));
ipcMain.handle('uninstall', async () => {
  const r = await dialog.showMessageBox(win, { type: 'warning', buttons: ['Kaldır', 'Vazgeç'], defaultId: 1, cancelId: 1,
    title: 'SametVPN', message: 'SametVPN bilgisayardan kaldırılsın mı?', detail: 'Bağlantı kesilir ve uygulama silinir. Konumların ve ayarların saklanır; yeniden kurarsan geri gelir.' });
  if (r.response !== 0) return false;
  const un = path.join(path.dirname(process.execPath), 'Uninstall SametVPN.exe');
  if (!fs.existsSync(un)) { dialog.showMessageBox(win, { type: 'info', message: 'Kaldırıcı bulunamadı. Windows Ayarlar → Uygulamalar → SametVPN → Kaldır yolunu kullan.' }); return false; }
  disconnect(true);
  spawn(un, [], { detached: true, stdio: 'ignore' }).unref();
  quitting = true; app.quit();
  return true;
});
ipcMain.handle('win', (_e, a) => { if (a === 'min') win.minimize(); else win.close(); });
ipcMain.handle('open', (_e, url) => { if (/^https:\/\//.test(url)) shell.openExternal(url); });
