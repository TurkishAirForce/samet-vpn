// Writes a sing-box config from the PC app's own builder, for testing outside the app.
//   node tools/make-test-config.js discord out.json        → Discord mode, real TUN
//   node tools/make-test-config.js bypass  out.json        → all-sites unblocker, real TUN
//   node tools/make-test-config.js bypass  out.json proxy  → same rules, local HTTP proxy on
//                                                            127.0.0.1:50191 instead of TUN (no admin)
'use strict';
const fs = require('fs');
const { buildBypassConfig } = require('../pc/src/config');
const [mode = 'bypass', out = 'test.json', how = 'tun'] = process.argv.slice(2);
const c = buildBypassConfig({ clashPort: 50190, secret: 'test', all: mode !== 'discord' });
if (how === 'proxy') {
  c.inbounds = [{ type: 'mixed', tag: 'm', listen: '127.0.0.1', listen_port: 50191 }];
  c.route.rules = c.route.rules.filter(r => r.protocol !== 'dns');
}
fs.writeFileSync(out, JSON.stringify(c, null, 1));
console.log('wrote', out);
