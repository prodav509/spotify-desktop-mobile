// Run with Node and playwright-core. All requests are intercepted locally.
// SD_BROWSER can name an installed Chromium channel, e.g. msedge or chrome.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright-core');
const read = file => fs.readFileSync(path.join(__dirname, '../app/src/main', file), 'utf8');
const source = read('java/com/spotify/desktop/mobile/MainActivity.kt');
const script = name => source.split('private val ' + name + ': String = """')[1].split('"""')[0];
const shell = [read('assets/mobile.js'), read('assets/routes.js'), script('desktopDocumentStartScript'), script('playbackMonitorScript')].join('\n');
const base = 'https://open.spotify.com';
const player = '<main>Home</main><div data-testid="now-playing-bar">' +
  '<button aria-label="Pause" data-testid="control-button-playpause">Pause</button>' +
  '<span data-testid="playback-position">3:04</span><span data-testid="playback-duration">3:04</span></div>';

async function test(browser) {
  const page = await browser.newPage({ viewport: { width: 800, height: 1450 } });
  page.setDefaultTimeout(6000);
  const errors = [];
  const requests = [];
  let failed = false;
  page.on('pageerror', e => errors.push(String(e)));
  await page.route('**/*', route => {
    if (route.request().resourceType() !== 'document') return route.abort();
    requests.push(new URL(route.request().url()).pathname);
    return route.fulfill({
      contentType: 'text/html',
      status: failed ? 504 : 200,
      body: '<!doctype html><meta charset="utf-8"><style>' + read('assets/custom.css') +
        '</style><body>' + (failed ? '504 Gateway Timeout' : player) + '</body>'
    });
  });
  await page.addInitScript({ content: 'window.SpotifyDesktop={postMessage:()=>{}};' + shell });
  await page.goto(base);
  const open = () => page.locator('.sd-theme-button').click();
  const theme = () => page.locator('html').getAttribute('data-sd-theme');
  await open();
  const choices = page.locator('.sd-options button');
  assert.equal(await choices.count(), 6);
  for (const choice of await choices.all()) {
    await choice.click();
    assert.equal(await choice.getAttribute('aria-pressed'), 'true');
  }
  await choices.nth(2).click();
  if (process.env.SD_PREVIEW) await page.locator('#sd-palette').screenshot({ path: process.env.SD_PREVIEW });
  await page.getByText('Сохранить').click();
  assert.equal(requests.length, 1);
  await page.reload();
  assert.equal(await theme(), 'iris');
  await page.setViewportSize({ width: 800, height: 360 });
  await open();
  await choices.nth(1).click();
  await page.getByText('Отмена').click();
  await page.waitForSelector('#sd-palette', { state: 'detached' });
  assert.equal(await theme(), 'iris');

  await page.setViewportSize({ width: 800, height: 1450 });
  await open();
  const custom = page.locator('.sd-custom');
  const code = page.locator('.sd-code input');
  const save = page.getByText('Сохранить');
  await custom.click();
  await code.fill('#zzzzzz');
  assert.equal(await save.isDisabled(), true);
  await code.fill('FF8761');
  await page.getByText('Шапка', { exact: true }).click();
  await code.fill('#582844');
  await page.getByText('Карточки', { exact: true }).click();
  await code.fill('#3A1D29');
  await page.getByText('Акцент', { exact: true }).click();
  await page.locator('.sd-sliders input').first().press('ArrowLeft');
  assert.equal(await code.inputValue(), '#FE8761');
  if (process.env.SD_CUSTOM) await page.locator('#sd-palette').screenshot({ path: process.env.SD_CUSTOM });
  await save.click();
  await page.reload();
  assert.equal(await theme(), 'custom');
  await open();
  assert.equal(await code.inputValue(), '#FE8761');
  await code.fill('#000000');
  await page.getByText('Отмена').click();
  await page.waitForSelector('#sd-palette', { state: 'detached' });
  assert.equal(await page.evaluate(() => document.documentElement.style.getPropertyValue('--sd-accent')), '#fe8761');
  await open();
  await custom.click();
  await choices.first().click();
  await save.click();
  await page.waitForSelector('#sd-palette', { state: 'detached' });
  await open();
  await custom.click();
  assert.equal(await code.inputValue(), '#FE8761');
  await page.getByText('Отмена').click();
  requests.length = 0;

  await page.evaluate(() => {
    sessionStorage.clear();
    localStorage.setItem('sdLastLocV1', JSON.stringify({ u: '/playlist/abc', t: Date.now(), y: 0 }));
  });
  await page.goto(base + '/');
  await page.waitForURL('**/playlist/abc');
  assert.deepEqual(requests, ['/']);
  await page.goto(base + '/search');
  await page.waitForTimeout(1700); // Former restore timer was 1400 ms.
  assert.equal(new URL(page.url()).pathname, '/search');

  await page.evaluate(() => sessionStorage.clear());
  failed = true;
  requests.length = 0;
  await page.goto(base + '/', { waitUntil: 'commit' });
  await page.waitForURL('**/search');
  await page.waitForSelector('#sd-error-overlay');
  await page.waitForTimeout(16500); // Exceed the previous automatic retry interval.
  assert.deepEqual(requests, ['/', '/search']);
  await Promise.all([
    page.waitForEvent('load'),
    page.getByText('Повторить', { exact: true }).click()
  ]);
  assert.deepEqual(requests, ['/', '/search', '/search']);
  await page.goto(base + '/');
  await page.waitForSelector('#sd-error-overlay');
  assert.equal(requests.length, 4);

  failed = false;
  await page.goto(base + '/search');
  const count = requests.length;
  await page.waitForTimeout(11000); // Frozen clock at track end used to reload after 8 s.
  assert.equal(requests.length, count);
  assert.deepEqual(errors, []);
  console.log('PASS: palette, restore, gateway retries, frozen track clock');
}

(async () => {
  const browser = await chromium.launch({ channel: process.env.SD_BROWSER || 'chrome' });
  try { await test(browser); } finally { await browser.close(); }
})();
