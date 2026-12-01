// Renders the app icon (docs/logo.svg) to PNGs for the window, tray and installer.
const fs = require('fs');
const path = require('path');
const sharp = require('sharp');

(async () => {
  const svg = fs.readFileSync(path.join(__dirname, '..', 'docs', 'logo.svg'));
  fs.mkdirSync(path.join(__dirname, 'build'), { recursive: true });
  await sharp(svg, { density: 600 }).resize(512, 512).png().toFile(path.join(__dirname, 'build', 'icon.png'));
  await sharp(svg, { density: 300 }).resize(256, 256).png().toFile(path.join(__dirname, 'src', 'ui', 'icon.png'));
  console.log('icons ok');
})();
