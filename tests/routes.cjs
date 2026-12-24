// Run with Node + playwright-core. Simulate delayed React commits without a Spotify account.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright-core');
const read = f => fs.readFileSync(path.join(__dirname, '../app/src/main/', f), 'utf8');
const kotlin = read('java/com/spotify/desktop/mobile/MainActivity.kt');
const script = name => kotlin.split('private val ' + name + ': String = """')[1].split('"""')[0];
const viewport = 'width=800, initial-scale=0.450, maximum-scale=3.0, user-scalable=yes';
const install = '(' + read('assets/bootstrap.js') + ')(' + JSON.stringify(read('assets/custom.css')) +
  ',' + JSON.stringify(viewport) + ');';
const bundle = ['window.SpotifyDesktop={postMessage:()=>{}};', install, read('assets/mobile.js'),
  read('assets/routes.js'), script('desktopDocumentStartScript'), script('playbackMonitorScript')].join('\n');

async function test(browser) {
  const page = await browser.newPage({ viewport: {width:360,height:740}, isMobile:true, hasTouch:true });
  page.setDefaultTimeout(5000);
  const errors = [];
  let loads = 0;
  page.on('pageerror', e => errors.push(e.message));
  await page.route('**/*', r => {
    if (r.request().resourceType() !== 'document') return r.abort();
    loads++;
    return r.fulfill({ contentType:'text/html', body:`<!doctype html><html lang="en"><head>
      <meta name="viewport" content="width=device-width"><script>
      window.early = [!!document.querySelector('#spotify-desktop-custom-css'), document.documentElement.className];
      </script></head><body><input id="query"><main><h1>Home</h1><a>Show all</a></main>
      <div data-testid="now-playing-bar"><div data-testid="now-playing-widget">Song</div>
      <button data-testid="control-button-playpause">Play</button></div></body></html>` });
  });
  await page.addInitScript({content:bundle});
  await page.goto('https://open.spotify.com/');
  const settled = () => page.waitForSelector('html:not(.sd-pending) #sd-bottom-nav');
  await settled();
  assert.deepEqual(await page.evaluate(() => early), [true,'sd-home sd-pending']);
  assert.ok(await page.locator('.sd-mini').count());
  await page.evaluate(() => {
    document.getElementById('spotify-desktop-custom-css').remove();
    document.querySelectorAll('meta[name=viewport]').forEach(m => m.content='width=320');
    document.getElementById('sd-bottom-nav').remove();
  });
  await settled();
  assert.equal(await page.locator('#spotify-desktop-custom-css').count(),1);
  assert.ok(await page.evaluate(v => [...document.querySelectorAll('meta[name=viewport]')].every(m => m.content===v), viewport));
  assert.ok(await page.evaluate(() => Math.abs(innerWidth - 800) <= 1)); // fractional device scale

  const routes = ['/playlist/new','/','/collection/tracks','/','/search','/genre/abc','/search',
    '/artist/id','/album/id','/show/id','/episode/id','/concerts','/podcastcharts','/popular-in/id','/intl-en/genre/test'];
  await page.evaluate(async paths => {
    const frame = () => new Promise(requestAnimationFrame);
    const root = document.documentElement;
    const main = document.querySelector('main');
    const title = () => document.querySelector('#sd-page-header .ttl')?.textContent;
    const check = (ok, msg) => { if (!ok) throw Error(location.pathname+' '+msg); };
    for (const p of paths) {
      const old = main.querySelector('h1').textContent;
      const tab = {'/':'home','/search':'search','/collection/tracks':'library'}[p];
      if (tab) document.querySelector('[data-nav="'+tab+'"]').click();
      else history.pushState({},'',p);
      for (let i=0;i<3;i++) {
        check(root.classList.contains(p==='/'?'sd-home':'sd-tracks'), 'missing route class');
        check(getComputedStyle(main).opacity==='0' && title()!==old,'stale page exposed');
        check(document.querySelectorAll('#sd-bottom-nav').length===1, 'nav lost');
        await frame();
      }
      main.innerHTML='<a href="/stub"></a><div style="display:none">Loading</div>';
      await frame(); await frame(); await frame();
      check(getComputedStyle(main).opacity==='0','empty React shell exposed');
      main.innerHTML='<h1>'+p+'</h1><div data-testid="skeleton-tracklist"></div>';
      await frame(); await frame();
      check(getComputedStyle(main).opacity==='0','skeleton exposed');
      main.lastChild.outerHTML='<div data-testid="tracklist-row">Song</div><button><span>Show all</span></button>';
      for (let i=0;i<4;i++) await frame();
      check(getComputedStyle(main).opacity==='1','page still masked');
      check(main.lastChild.classList.contains('sd-seeall'),'late Show all');
      if (p!=='/' && p!=='/search') check(title()===p,'stale heading');
    }
    history.replaceState({},'',location.pathname+'?si=shared');
    check(!root.classList.contains('sd-pending'),'query-only change masked content');
    history.pushState({},'', '/search');
    document.querySelector('#query').focus();
    history.replaceState({},'', '/search/abc');
    check(!root.classList.contains('sd-pending') && document.activeElement.id==='query','search interrupted');
  }, routes);
  await page.goBack();
  assert.ok(await page.locator('html.sd-tracks:not(.sd-search)').count());
  await page.evaluate(() => {
    const main = document.querySelector('main');
    main.innerHTML='<div style="display:none">Cached content</div>';
    setTimeout(() => { main.firstChild.style.display='block'; },120);
  });
  await page.waitForSelector('html:not(.sd-pending)', {timeout:1000});
  await page.goForward();
  assert.ok(await page.locator('html.sd-search').count());
  await page.evaluate(() => {
    window.autoClicks = 0;
    document.body.insertAdjacentHTML('beforeend', `<aside aria-hidden="false"><div data-npv-root="true">
      <div><button aria-label="Hide Now Playing" onclick="this.closest('aside').remove()"></button><span></span>
      <div><button data-testid="more-button" onclick="autoClicks++"></button></div></div>
      <div><div><div><div></div><div><div></div><div>Title</div></div></div></div></div></div></aside>`);
  });
  await page.waitForSelector('html.sd-npv-open #sd-fig-panel',{state:'attached'});
  assert.equal(await page.evaluate(() => autoClicks),0);
  await page.locator('[data-nav=home]').evaluate(el => el.click());
  await page.waitForSelector('html.sd-home:not(.sd-npv-open)',{state:'attached'});
  await page.evaluate(() => dispatchEvent(new Event('offline')));
  await settled();
  await page.evaluate(() => history.pushState({},'', '/genre/empty'));
  await settled(); // fail open if the destination never mounts
  assert.equal(loads,1);
  await page.reload();
  await settled();
  assert.equal(loads,2);
  assert.deepEqual(errors,[]);
  console.log('PASS: early viewport + CSS, 15 delayed routes, search, history, player, offline, timeout, reload');
}
(async () => {
  const browser = await chromium.launch({channel:process.env.SD_BROWSER || 'chrome'});
  try { await test(browser); } finally { await browser.close(); }
})();
