// Draws the Google Play pictures from the device test's captures.
// Usage: node art/store/make.js <folder with the captures from the screenshots branch>
const path = require('path'), fs = require('fs'), { pathToFileURL } = require('url');
const { chromium } = require('playwright');
const shots = path.resolve(process.argv[2] || 'shots');
const root = path.resolve(__dirname, '../..');
const out = path.join(root, 'fastlane/metadata/android/en-US/images');
const logo = fs.readFileSync(path.join(root, 'art/logo/potat.svg'), 'utf8');
const src = n => {
  const f = path.join(shots, n + '.png');
  if (!fs.existsSync(f)) throw new Error('Missing capture: ' + f);
  return pathToFileURL(f).href;
};
const css = `*{box-sizing:border-box;margin:0}body{font-family:Inter,sans-serif;color:#f3eef9;overflow:hidden;
background:radial-gradient(circle at 85% 100%,#ffb98466,transparent 48%),linear-gradient(160deg,#5b4776,#2a2036)}
h1{font:600 84px/1.12 'Inter Display',Inter,sans-serif;letter-spacing:-2.5px;padding:96px 84px 0;height:350px}
h1.two{padding-top:64px}h1 small{display:block;font:500 56px/1.2 Inter,sans-serif;letter-spacing:-1px;margin-top:14px;color:#ffc79c}
.phone{position:absolute;left:190px;top:350px;width:700px;border:14px solid #0d0a12;border-radius:76px;overflow:hidden;box-shadow:0 40px 90px #0008}
.phone img{display:block;width:100%}
.home{height:1493px;background:linear-gradient(170deg,#2d3448,#7a6482 58%,#f0a575);color:#fff;padding:90px 34px}
.home b{font:300 120px/1 Inter;display:block;letter-spacing:-5px}.home p{font-size:29px;margin:12px 6px 50px}
.home img{margin-bottom:44px;filter:drop-shadow(0 12px 22px #0004)}
.looks{position:absolute;left:135px;top:350px;width:810px;display:grid;grid-template-columns:repeat(3,1fr);gap:28px}
.looks img{width:100%;filter:drop-shadow(0 10px 18px #0003)}`;
const phone = n => `<div class=phone><img src="${src(n)}"></div>`;
const looks = ['DUSK', 'ALUMINUM', 'CHAMPAGNE', 'PINE', 'PORCELAIN', 'MIDNIGHT', 'EMBER', 'LILAC', 'GRAPHITE', 'SAGE', 'BERRY', 'LAGOON', 'NOIR', 'PHONE', 'SPACE_BLACK'];
const pictures = [
  ['Your phone is<br>the remote<small>Works with Apple TV</small>', () => phone('store_remote')],
  ['Right on your<br>home screen', () => `<div class="phone home"><b>9:30</b><p>Friday, January 15</p><img src="${src('store_widget_270x270')}"><img src="${src('store_widget_270x48')}"></div>`],
  ['See what’s on.<br>Drag to seek.', () => phone('store_playing')],
  ['Open any app<br>on your TV', () => phone('store_apps')],
  ['Pair with the PIN<br>on your TV', () => phone('store_pair_pin')],
  ['Fifteen looks<br>to choose from', () => `<div class=looks>${looks.map(l => `<img src="${src('store_look_' + l)}">`).join('')}</div>`],
  ['No account.<br>No tracking.', () => phone('store_privacy')],
];
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  const tmp = path.join(shots, '.store.html');
  const draw = async (w, h, body, file) => {
    await page.setViewportSize({ width: w, height: h });
    fs.writeFileSync(tmp, `<!doctype html><meta charset=utf-8><style>${css} body{width:${w}px;height:${h}px;position:relative}</style>${body}`);
    await page.goto(pathToFileURL(tmp).href);
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: file });
  };
  for (const [i, [title, body]] of pictures.entries())
    await draw(1080, 1920, `<h1${title.includes('<small>') ? ' class=two' : ''}>${title}</h1>${body()}`, path.join(out, `phoneScreenshots/${i + 1}.png`));
  const art = logo.replace(/<path[^>]*fill="url\(#g0\)"\/>/, '').replace('width="512" height="512"', 'width="560" height="560"');
  await draw(1024, 500, `<div style="position:absolute;left:78px;top:150px"><div style="font:600 124px/1 'Inter Display',Inter;letter-spacing:-5px">Potat</div>
    <div style="font-size:32px;margin-top:24px;color:#d9cde8">Your TV remote,<br>on your home screen.</div></div>
    <div style="position:absolute;right:10px;top:-30px;filter:drop-shadow(0 22px 26px #0004)">${art}</div>`, path.join(out, 'featureGraphic.png'));
  fs.unlinkSync(tmp);
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
