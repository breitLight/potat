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
const srcOrFallback = (primary, fallback) => {
  const f = path.join(shots, primary + '.png');
  return fs.existsSync(f) ? pathToFileURL(f).href : src(fallback);
};
const css = `*{box-sizing:border-box;margin:0}body{font-family:Inter,sans-serif;color:#f3eef9;overflow:hidden;
background:radial-gradient(circle at 85% 100%,#ffb98466,transparent 48%),linear-gradient(160deg,#5b4776,#2a2036)}
h1{font:600 84px/1.12 'Inter Display',Inter,sans-serif;letter-spacing:-2.5px;padding:96px 84px 0;height:350px}
h1.two{padding-top:64px}h1 small{display:block;font:500 56px/1.2 Inter,sans-serif;letter-spacing:-1px;margin-top:14px;color:#ffc79c}
.phone{position:absolute;left:190px;top:350px;width:700px;border:14px solid #0d0a12;border-radius:76px;overflow:hidden;box-shadow:0 40px 90px #0008}
.phone img{display:block;width:100%}
.home{height:1493px;background:linear-gradient(170deg,#262d42,#695577 56%,#e49b6c);color:#fff;padding:34px 34px 44px;display:flex;flex-direction:column}
.statusbar{display:flex;justify-content:space-between;align-items:center;font:600 24px/1 Inter,sans-serif;padding:0 18px 34px;opacity:.92}
.statusbar .icons{display:flex;align-items:center;gap:14px}
.glance{font:500 30px/1.2 Inter,sans-serif;padding:0 12px 36px;opacity:.94}
.home > img{margin-bottom:34px;filter:drop-shadow(0 16px 28px #0005)}
.dock-wrap{margin-top:auto;padding-top:24px}
.search-pill{height:68px;border-radius:999px;background:rgba(255,255,255,.22);backdrop-filter:blur(12px);margin:0 8px 36px;display:flex;align-items:center;padding:0 28px;color:rgba(255,255,255,.78);font-size:24px}
.dock{display:flex;justify-content:space-around;align-items:center;padding:0 10px}
.dock-icon{width:96px;height:96px;border-radius:50%;box-shadow:0 10px 22px #0004;overflow:hidden;display:flex;align-items:center;justify-content:center}
.dock-icon svg{width:44px;height:44px;display:block}
.dock-icon.potat svg{width:100%;height:100%}
.looks{position:absolute;left:135px;top:350px;width:810px;display:grid;grid-template-columns:repeat(3,1fr);gap:28px}
.looks img{width:100%;filter:drop-shadow(0 10px 18px #0003)}
.trust{position:absolute;left:84px;right:84px;top:400px;display:flex;flex-direction:column;gap:40px}
.trust-hero{display:flex;align-items:center;gap:32px;margin-bottom:16px}
.trust-badge{width:132px;height:132px;border-radius:36px;overflow:hidden;box-shadow:0 18px 36px #0005;border:1px solid rgba(255,255,255,.16);flex-shrink:0}
.trust-badge svg{width:100%;height:100%;display:block}
.trust-lead{font:500 40px/1.35 Inter,sans-serif;color:#dfd4ec}
.trust-card{display:flex;align-items:flex-start;gap:32px;padding:48px 46px;border-radius:40px;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.13);box-shadow:0 18px 40px #0003}
.trust-ico{width:84px;height:84px;border-radius:24px;background:rgba(255,181,125,.16);border:1px solid rgba(255,181,125,.3);color:#ffc79c;display:flex;align-items:center;justify-content:center;flex-shrink:0}
.trust-card h2{font:600 42px/1.2 Inter,sans-serif;color:#f6f1f8;margin-bottom:14px}
.trust-card p{font:400 31px/1.45 Inter,sans-serif;color:#d6cae6}
.fg-bg{background:radial-gradient(circle at 76% 85%,#ffb57d55,transparent 52%),linear-gradient(145deg,#4f3c68 0%,#231b30 62%,#16101f 100%)}
.fg-copy{position:absolute;left:68px;top:92px;max-width:490px}
.fg-pill{display:inline-block;padding:8px 18px;border-radius:999px;background:rgba(255,181,125,.16);border:1px solid rgba(255,181,125,.32);color:#ffc79c;font:600 18px/1 Inter,sans-serif;margin-bottom:22px}
.fg-title{font:600 112px/1 'Inter Display',Inter,sans-serif;letter-spacing:-4.5px;color:#f6f1f8}
.fg-sub{font:400 31px/1.35 Inter,sans-serif;margin-top:22px;color:#d9cde8}
.fg-phone{position:absolute;right:78px;top:38px;width:335px;border:10px solid #0d0a12;border-radius:46px;overflow:hidden;transform:rotate(-7deg);box-shadow:0 30px 64px #0008,0 0 0 1px rgba(255,255,255,.16)}
.fg-phone img{display:block;width:100%}`;
const phone = n => `<div class=phone><img src="${src(n)}"></div>`;
// Curated 3x5 order: Row 1 Metals, Rows 2-4 Dark spectrum, Row 5 Light & Wallpaper.
const looks = [
  'ALUMINUM', 'CHAMPAGNE', 'SPACE_BLACK',
  'DUSK', 'BERRY', 'EMBER',
  'NOIR', 'GRAPHITE', 'MIDNIGHT',
  'PINE', 'LAGOON', 'PORCELAIN',
  'SAGE', 'LILAC', 'PHONE',
];
const homeScreen = () => `<div class="phone home">
  <div class=statusbar><span>9:30</span><span class=icons><svg width="26" height="20" viewBox="0 0 24 20" fill="currentColor"><path d="M12 18.5a2 2 0 1 0 0-4 2 2 0 0 0 0 4zm-5.3-5.2a7.5 7.5 0 0 1 10.6 0l1.8-1.8a10 10 0 0 0-14.2 0l1.8 1.8zM1.4 8a15 15 0 0 1 21.2 0L24 6.6A17 17 0 0 0 0 6.6L1.4 8z"/></svg><svg width="16" height="24" viewBox="0 0 16 24" fill="currentColor"><rect x="5" y="1" width="6" height="2.5" rx="1"/><rect x="2" y="4" width="12" height="19" rx="2.5"/></svg></span></div>
  <div class=glance>Friday, January 15 · 68°</div>
  <img src="${src('store_widget_270x270')}">
  <img src="${src('store_widget_270x48')}">
  <div class=dock-wrap>
    <div class=search-pill><svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="M20 20l-3.5-3.5"/></svg></div>
    <div class=dock>
      <div class=dock-icon style="background:linear-gradient(150deg,#56b4f5,#2c7be5)"><svg viewBox="0 0 24 24" width="44" height="44" fill="#fff"><path d="M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.24c1.12.37 2.33.57 3.6.57a1 1 0 0 1 1 1V20a1 1 0 0 1-1 1C10.6 21 3 13.4 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1.02l-2.22 2.21z"/></svg></div>
      <div class=dock-icon style="background:linear-gradient(150deg,#48d18a,#1f9d60)"><svg viewBox="0 0 24 24" width="44" height="44" fill="#fff"><path d="M20 2H4a2 2 0 0 0-2 2v18l4-4h14a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2z"/></svg></div>
      <div class="dock-icon potat">${logo}</div>
      <div class=dock-icon style="background:linear-gradient(150deg,#ffd070,#e88d35)"><svg viewBox="0 0 24 24" width="44" height="44" fill="#fff"><circle cx="12" cy="12" r="4"/><path d="M4 7h3l2-2h6l2 2h3a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2zm8 10a5 5 0 1 0 0-10 5 5 0 0 0 0 10z"/></svg></div>
    </div>
  </div>
</div>`;
const privacyCard = () => `<div class=trust>
  <div class=trust-hero>
    <div class=trust-badge>${logo}</div>
    <div class=trust-lead>Built to control your TV directly—nothing collected, nothing shared.</div>
  </div>
  <div class=trust-card>
    <div class=trust-ico><svg width="38" height="38" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="11" width="16" height="10" rx="2.5"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg></div>
    <div><h2>Keys stay on your phone</h2><p>Pairing credentials are encrypted by Android and never included in backups or sent to any server.</p></div>
  </div>
  <div class=trust-card>
    <div class=trust-ico><svg width="38" height="38" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M5.7 5.7l12.6 12.6"/></svg></div>
    <div><h2>Zero ads, analytics, or sign-in</h2><p>No account to create, no telemetry SDKs, and web covers only load if you allow it.</p></div>
  </div>
  <div class=trust-card>
    <div class=trust-ico><svg width="38" height="38" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 9l-4 3 4 3"/><path d="M16 9l4 3-4 3"/><path d="M14 5l-4 14"/></svg></div>
    <div><h2>100% open source</h2><p>Published under the GNU GPL v3 with full source code available for every release.</p></div>
  </div>
</div>`;
const pictures = [
  ['Your phone is<br>the remote<small>Works with Apple TV</small>', () => phone('store_remote')],
  ['Right on your<br>home screen', homeScreen],
  ['See what’s on.<br>Drag to seek.', () => phone('store_playing')],
  ['Open any app<br>on your TV', () => phone('store_apps')],
  ['Pair with the PIN<br>on your TV', () => phone('store_pair_pin')],
  ['Fifteen looks<br>to choose from', () => `<div class=looks>${looks.map(l => `<img src="${src('store_look_' + l)}">`).join('')}</div>`],
  ['No account.<br>No tracking.', privacyCard],
];
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  const tmp = path.join(shots, '.store.html');
  const draw = async (w, h, body, file, bodyClass = '') => {
    await page.setViewportSize({ width: w, height: h });
    fs.writeFileSync(tmp, `<!doctype html><meta charset=utf-8><style>${css} body{width:${w}px;height:${h}px;position:relative}</style><body class="${bodyClass}">${body}</body>`);
    await page.goto(pathToFileURL(tmp).href);
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: file });
  };
  for (const [i, [title, body]] of pictures.entries())
    await draw(1080, 1920, `<h1${title.includes('<small>') ? ' class=two' : ''}>${title}</h1>${body()}`, path.join(out, `phoneScreenshots/${i + 1}.png`));
  const heroRemote = srcOrFallback('store_remote_ALUMINUM', 'store_remote');
  await draw(1024, 500, `<div class=fg-copy><div class=fg-pill>Works with Apple TV</div><div class=fg-title>Potat</div>
    <div class=fg-sub>Your TV remote,<br>right on your home screen.</div></div>
    <div class=fg-phone><img src="${heroRemote}"></div>`, path.join(out, 'featureGraphic.png'), 'fg-bg');
  fs.unlinkSync(tmp);
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
