// Builds sing-box (1.14) configs for SametVPN on Windows.
'use strict';

const DISCORD_DOMAINS = [
  'discord.com', 'discord.gg', 'discordapp.com', 'discordapp.net', 'discord.media',
  'discordcdn.com', 'discord.dev', 'discord.new', 'discord.gift', 'discordstatus.com',
  'dis.gd', 'discord.co', 'discord.app', 'discord.store', 'discordactivities.com',
  'discordsays.com', 'discordmerch.com', 'discordpartygames.com',
];
const DISCORD_PROCESSES = ['Discord.exe', 'DiscordPTB.exe', 'DiscordCanary.exe', 'DiscordDevelopment.exe'];
const SELF_PROCESSES = ['SametVPN.exe', 'sing-box.exe'];

function dec(s) { try { return decodeURIComponent(s.replace(/\+/g, '%2B')); } catch { return s; } }

/** Parses vless://, trojan://, wireguard:// links into a small object. */
function parseLink(raw) {
  try {
    let s = raw.trim();
    let name = '';
    const h = s.indexOf('#');
    if (h >= 0) { name = dec(s.slice(h + 1)); s = s.slice(0, h); }
    const m = s.match(/^(vless|trojan|wireguard):\/\/([^@]+)@(\[[^\]]+\]|[^:/?]+):(\d+)\/?(?:\?(.*))?$/i);
    if (!m) return null;
    const q = {};
    (m[5] || '').split('&').filter(Boolean).forEach(kv => {
      const i = kv.indexOf('=');
      if (i > 0) q[dec(kv.slice(0, i))] = dec(kv.slice(i + 1));
    });
    return { proto: m[1].toLowerCase(), id: dec(m[2]), host: m[3].replace(/^\[|\]$/g, ''), port: +m[4], q, name: name || m[3] };
  } catch { return null; }
}

/** Converts a WireGuard .conf text into a wireguard:// link. */
function confToLink(text, name) {
  const v = {};
  text.split(/\r?\n/).forEach(line => {
    const l = line.split('#')[0].trim();
    const i = l.indexOf('=');
    if (i > 0) v[l.slice(0, i).trim().toLowerCase()] = l.slice(i + 1).trim();
  });
  if (!v.privatekey || !v.publickey || !v.endpoint) return null;
  const host = v.endpoint.slice(0, v.endpoint.lastIndexOf(':'));
  const port = v.endpoint.slice(v.endpoint.lastIndexOf(':') + 1) || '51820';
  const e = encodeURIComponent;
  let link = `wireguard://${e(v.privatekey)}@${host}:${port}?publickey=${e(v.publickey)}`;
  if (v.address) link += `&address=${e(v.address.replace(/\s/g, ''))}`;
  if (v.presharedkey) link += `&presharedkey=${e(v.presharedkey)}`;
  link += `&mtu=${v.mtu || 1280}#${e(name || 'WireGuard')}`;
  return link;
}

function wireguardEndpoint(l) {
  const q = l.q;
  const peer = {
    address: l.host,
    port: l.port,
    public_key: (q.publickey || q.publicKey || '').replace(/ /g, '+'),
    allowed_ips: ['0.0.0.0/0', '::/0'],
    persistent_keepalive_interval: 25,
  };
  if (q.presharedkey) peer.pre_shared_key = q.presharedkey;
  const reserved = (q.reserved || '').split(',').map(x => parseInt(x, 10)).filter(x => !isNaN(x));
  if (reserved.length === 3) peer.reserved = reserved;
  return {
    type: 'wireguard',
    tag: 'proxy',
    mtu: parseInt(q.mtu, 10) || 1280,
    address: (q.address || '172.16.0.2/32').split(',').map(s => s.trim()).filter(Boolean),
    private_key: l.id.replace(/ /g, '+'),
    peers: [peer],
  };
}

function proxyOutbound(l) {
  const q = l.q;
  const net = (q.type || 'tcp').toLowerCase();
  const sec = (q.security || (l.proto === 'trojan' ? 'tls' : 'none')).toLowerCase();
  const o = l.proto === 'vless'
    ? { type: 'vless', tag: 'proxy', server: l.host, server_port: l.port, uuid: l.id }
    : { type: 'trojan', tag: 'proxy', server: l.host, server_port: l.port, password: l.id };
  if (l.proto === 'vless' && q.flow) o.flow = q.flow;
  if (sec === 'tls' || sec === 'reality') {
    o.tls = {
      enabled: true,
      server_name: q.sni || q.peer || l.host,
      utls: { enabled: true, fingerprint: q.fp || 'chrome' },
    };
    if (q.alpn) o.tls.alpn = q.alpn.split(',');
    if (sec === 'reality') o.tls.reality = { enabled: true, public_key: q.pbk || '', short_id: q.sid || '' };
  }
  if (net === 'ws') o.transport = { type: 'ws', path: q.path || '/', headers: q.host ? { Host: q.host } : {} };
  if (net === 'grpc') o.transport = { type: 'grpc', service_name: q.serviceName || '' };
  if (net === 'httpupgrade') o.transport = { type: 'httpupgrade', path: q.path || '/', host: q.host || '' };
  return o;
}

const TUN = {
  type: 'tun',
  tag: 'tun-in',
  interface_name: 'SametVPN Tunnel',
  // IPv4 only: many Turkish lines have no IPv6, and advertising it on the adapter makes
  // Windows and browsers try IPv6 first, which then fails ("network unreachable").
  address: ['172.19.0.1/30'],
  mtu: 1500,
  auto_route: true,
  strict_route: true,
  stack: 'system',
};

/**
 * Server-less unblock: names are looked up over encrypted DNS and TLS handshakes are split
 * into several records, which gets past DNS/SNI filters. Traffic stays on the direct route,
 * so speed and game ping are untouched.
 *   all=false → only Discord (Discord mode)
 *   all=true  → every site (fallback when the server tunnel is blocked on this network)
 */
function buildBypassConfig({ clashPort, secret, all }) {
  const rules = [
    { action: 'sniff' },
    { protocol: 'dns', action: 'hijack-dns' },
    { ip_is_private: true, outbound: 'direct' },
    { process_name: SELF_PROCESSES, outbound: 'direct' },
  ];
  // QUIC (HTTP/3 over UDP) carries the site name in a packet that can't be split, so the
  // filter catches it and browsers hang. Refusing QUIC makes them fall back to TCP/TLS,
  // which we can split. Voice/game UDP on other ports is untouched.
  if (all) {
    rules.push({ protocol: 'quic', action: 'reject' });
    rules.push({ protocol: 'tls', action: 'route-options', tls_record_fragment: true });
  } else {
    rules.push({ protocol: 'quic', domain_suffix: DISCORD_DOMAINS, action: 'reject' });
    rules.push({ network: 'udp', port: 443, process_name: DISCORD_PROCESSES, action: 'reject' });
    rules.push({ domain_suffix: DISCORD_DOMAINS, action: 'resolve', server: 'doh', strategy: 'ipv4_only' });
    rules.push({ domain_suffix: DISCORD_DOMAINS, action: 'route-options', tls_record_fragment: true });
    rules.push({ process_name: DISCORD_PROCESSES, action: 'route-options', tls_record_fragment: true });
  }
  return {
    log: { level: 'warn', timestamp: true },
    dns: {
      servers: [
        { type: 'https', tag: 'doh', server: '1.1.1.1' },
        { type: 'local', tag: 'dns-local' },
      ],
      rules: all ? [] : [{ domain_suffix: DISCORD_DOMAINS, server: 'doh' }],
      final: all ? 'doh' : 'dns-local',
      strategy: 'ipv4_only',
    },
    inbounds: [TUN],
    outbounds: [{ type: 'direct', tag: 'direct' }],
    route: {
      auto_detect_interface: true,
      find_process: true,
      default_domain_resolver: all ? 'doh' : 'dns-local',
      rules,
      final: 'direct',
    },
    experimental: { clash_api: { external_controller: `127.0.0.1:${clashPort}`, secret } },
  };
}
const buildDiscordConfig = o => buildBypassConfig({ ...o, all: false });

/**
 * mode: 'discord' (server-less Discord unblock, games stay direct)
 *       'full'    (everything through the chosen server)
 */
function buildConfig({ link, mode, clashPort, secret, mixedPort }) {
  if (mode === 'discord') return buildDiscordConfig({ clashPort, secret });
  const l = parseLink(link);
  if (!l) throw new Error('Sunucu bağlantısı okunamadı');
  const isWg = l.proto === 'wireguard';

  const rules = [
    { action: 'sniff' },
    { protocol: 'dns', action: 'hijack-dns' },
    { ip_is_private: true, outbound: 'direct' },
    { process_name: SELF_PROCESSES, outbound: 'direct' },
    { inbound: ['mixed-in'], outbound: 'proxy' },
  ];

  const cfg = {
    log: { level: 'warn', timestamp: true },
    dns: {
      servers: [
        { type: 'https', tag: 'dns-remote', server: '1.1.1.1', detour: 'proxy' },
        { type: 'local', tag: 'dns-local' },
      ],
      final: 'dns-remote',
      strategy: 'ipv4_only',
    },
    inbounds: [TUN, { type: 'mixed', tag: 'mixed-in', listen: '127.0.0.1', listen_port: mixedPort }],
    outbounds: [{ type: 'direct', tag: 'direct' }],
    route: {
      auto_detect_interface: true,
      find_process: true,
      default_domain_resolver: 'dns-local',
      rules,
      final: 'proxy',
    },
    experimental: {
      clash_api: { external_controller: `127.0.0.1:${clashPort}`, secret },
    },
  };
  if (isWg) cfg.endpoints = [wireguardEndpoint(l)];
  else cfg.outbounds.unshift(proxyOutbound(l));
  return cfg;
}

module.exports = { buildConfig, buildDiscordConfig, buildBypassConfig, parseLink, confToLink, DISCORD_DOMAINS };
