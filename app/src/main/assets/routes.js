/* Spotify Desktop Mobile — Koshmarjk, KANC v1.0
 * https://github.com/Koshmarjk/spotify-desktop-mobile */
(function () {
  'use strict';
  if (self !== top || location.hostname !== 'open.spotify.com' || window.__sdRoutes) return;

  const labels = {
    collection: 'Медиатека', playlist: 'Плейлист', album: 'Альбом', artist: 'Исполнитель',
    genre: 'Жанр', concerts: 'Концерты', concert: 'Концерт', podcastcharts: 'Чарты подкастов',
    'popular-in': 'Популярное', show: 'Подкаст', episode: 'Выпуск', user: 'Профиль',
    track: 'Трек', section: 'Подборка', browse: 'Обзор', category: 'Категория',
    audiobook: 'Аудиокнига', chapter: 'Глава', charts: 'Чарты', radio: 'Радио',
    station: 'Радио', madefor: 'Для вас', 'new-releases': 'Новинки', queue: 'Очередь'
  };
  const discover = ['search','genre','concerts','concert','podcastcharts','popular-in','browse','category','charts'];
  const routePath = () => location.pathname.replace(/^\/intl-[a-z-]+(?=\/|$)/i, '') || '/';
  const pageKey = () => location.pathname + location.search;
  const heading = () => document.querySelector('main h1');
  const titleOf = el => el ? el.textContent.trim() : '';
  const busy = '[data-testid="skeleton-shortcut"], [data-testid="skeleton-tracklist"], [aria-busy="true"]';
  const marker = '[data-testid="tracklist-row"], [data-testid="card-title"], [data-testid="shortcut-image"], [data-testid="component-shelf"], a[href]';
  let key, kind, pending = false, previous, current, frame = 0, deadline, generation = 0;
  let recheck;
  let nav, player, painted = false, saveTimer, restore, restoreUntil = 0;
  window.__sdRoutes = { path: routePath, refresh, bindNav(fn) { nav = fn; refresh(); },
    bindPlayer(fn) { player = fn; refresh(); },
    closePlayer() {
      const button = [...document.querySelectorAll('button[aria-label]')].find(el =>
        /Скрыть экран|Hide now playing|Close now playing/i.test(el.getAttribute('aria-label')));
      if (button) button.click();
      return !!button;
    },
    tab() { return !kind ? 'home' : discover.includes(kind) ? 'search' : 'library'; },
    title() {
      const h = heading();
      if (h && (!previous || h !== previous.h || titleOf(h) !== previous.title)) return titleOf(h);
      return routePath() === '/collection/tracks' ? 'Любимые треки' : labels[kind] || '';
    }
  };

  function sample() {
    const main = document.querySelector('main');
    const h = heading();
    const item = main && main.querySelector(marker);
    return { main, h, title: titleOf(h), item, first: main && main.firstElementChild,
      href: item && (item.getAttribute('href') || item.getAttribute('src') || item.firstChild?.nodeValue?.slice(0, 100)) };
  }
  function changed(a, b) {
    return !b || a.main !== b.main || a.h !== b.h || a.title !== b.title ||
      a.item !== b.item || a.href !== b.href || a.first !== b.first;
  }
  function release() {
    clearTimeout(deadline);
    clearTimeout(recheck);
    pending = false;
    previous = null;
    document.documentElement?.classList.remove('sd-pending');
  }
  function sync() {
    const root = document.documentElement;
    if (!root) return;
    const next = pageKey();
    const path = routePath();
    const segment = path.split('/')[1];
    const moved = key === undefined || location.pathname !== key.split('?')[0];
    const tracks = segment === 'search' || Object.prototype.hasOwnProperty.call(labels, segment);
    root.classList.toggle('sd-home', !segment);
    root.classList.toggle('sd-search', segment === 'search');
    root.classList.toggle('sd-tracks', tracks);
    if (!moved) {
      key = next;
      root.classList.toggle('sd-pending', pending);
      return;
    }
    const typing = kind === 'search' && segment === 'search';
    if (key !== undefined && restore && restore.u !== next) restore = null;
    const old = current || previous;
    current = null;
    key = next;
    kind = segment;
    generation++;
    painted = false;
    if (typing) scheduleSave();
    release();
    if (!typing && (tracks || !kind) && !root.classList.contains('sd-error') && navigator.onLine !== false) {
      previous = old;
      pending = true;
      root.classList.add('sd-pending');
      // Safety valve for empty, restricted and unfamiliar Spotify layouts.
      deadline = setTimeout(() => { release(); scheduleSave(); }, 2200);
    }
    refresh();
    if (nav) nav();
  }
  function ready(s) {
    if (!s.main || s.main.matches(busy) || s.main.querySelector('[data-testid="skeleton-shortcut"],[data-testid="skeleton-tracklist"]')) return false;
    if (!changed(s, previous)) return false;
    if (previous && s.h && s.h === previous.h && s.title === previous.title && s.item === previous.item) return false;
    if (s.main.querySelector('[role="alert"]')) return true;
    // Spotify mounts links, hidden labels and empty entity headers before the
    // real page. Read rendered text only while waiting, never on normal ticks.
    const text = s.main.innerText.trim();
    if (!text) return false;
    return !s.title || text !== s.title || !!s.main.querySelector('input, img[src], [data-testid="empty-state"]');
  }
  function scroller() {
    const main = document.querySelector('main');
    return main && (main.closest('.os-viewport, [data-overlayscrollbars-viewport]') || main.parentElement?.parentElement);
  }
  function save() {
    if (pending || restore || document.documentElement.classList.contains('sd-error') || location.search || !document.querySelector('main') ||
        (!Object.prototype.hasOwnProperty.call(labels, kind) && kind && kind !== 'search')) return;
    try {
      localStorage.setItem('sdLastLocV1', JSON.stringify({u: location.pathname, y: Math.round(scroller()?.scrollTop || 0), t: Date.now()}));
    } catch (_) {}
  }
  function scheduleSave() { clearTimeout(saveTimer); saveTimer = setTimeout(save, 350); }
  function restorePosition() {
    if (!restore || !document.querySelector('main') || document.documentElement.classList.contains('sd-error')) return;
    if (Date.now() > restoreUntil) { restore = null; return; }
    if (key !== restore.u) {
      if (key !== '/' || !ready(sample())) return;
      const target = restore.u;
      try {
        history.replaceState(history.state, '', target);
        dispatchEvent(new PopStateEvent('popstate', {state:history.state}));
      } catch (_) { restore = null; }
      return;
    }
    if (pending) return;
    const el = scroller();
    if (el && el.scrollHeight - el.clientHeight >= restore.y) {
      if (restore.y > 0) el.scrollTop = restore.y;
      restore = null;
    }
  }
  function refresh() {
    if (!frame) frame = requestAnimationFrame(paint);
  }
  function paint() {
    frame = 0;
    sync();
    const id = generation;
    if (player && document.body) {
      try { player(); } catch (_) { /* A missing player must not stall navigation. */ }
    }
    if (nav) nav();
    if (id !== generation) return;
    const s = sample();
    const settled = pending && ready(s);
    if (pending && settled && painted && !changed(s, current)) {
      release();
      scheduleSave();
    } else if (pending && settled) {
      refresh();
    } else if (pending) {
      // Cached pages can become visible via CSS alone after the last mutation.
      clearTimeout(recheck);
      recheck = setTimeout(refresh, 80);
    }
    painted = settled;
    current = s;
    restorePosition();
  }

  // Wrap once per document, independent of React replacing the navigation DOM.
  for (const method of ['pushState','replaceState']) {
    const original = history[method];
    history[method] = function (...args) {
      const result = original.apply(this, args);
      try { sync(); } catch (_) { refresh(); }
      return result;
    };
  }
  addEventListener('popstate', sync, true);
  addEventListener('pageshow', refresh);
  addEventListener('offline', release);
  addEventListener('pagehide', () => clearTimeout(saveTimer));
  document.addEventListener('visibilitychange', refresh);
  document.addEventListener('scroll', scheduleSave, {capture:true, passive:true});
  for (const event of ['pointerdown','keydown','wheel']) {
    document.addEventListener(event, () => { restore = null; }, {capture:true, passive:true});
  }

  function decorate(el) {
    if (!el || !el.matches('main a, main button')) return;
    const text = el.textContent.trim();
    el.classList.toggle('sd-seeall', /^(Показать все|Show all)$/i.test(text));
  }
  function scan(node) {
    if (node.nodeType !== 1 || (!node.closest('main') && !node.querySelector('main'))) return;
    decorate(node);
    node.querySelectorAll('a,button').forEach(decorate);
  }
  const observer = new MutationObserver(records => {
    if (!document.documentElement) return;
    if (key === undefined) sync();
    let dirty = false;
    for (const record of records) {
      const parent = record.target.nodeType === 1 ? record.target : record.target.parentElement;
      if (parent?.closest('#sd-fig-panel, #sd-lyrics-screen, #sd-palette, #sd-home-header, #sd-page-header, #sd-bottom-nav, #sd-back-float')) continue;
      if (record.type === 'characterData' && !parent?.closest('h1, main a, main button, [data-testid="now-playing-bar"]') && !pending) continue;
      if (record.type !== 'attributes') {
        decorate(parent?.closest('a,button'));
        record.addedNodes.forEach(scan);
      }
      dirty = true;
    }
    if (dirty) refresh();
  });
  observer.observe(document, {subtree:true, childList:true, characterData:true, attributes:true,
    attributeFilter:['aria-hidden','aria-busy','aria-checked','aria-pressed','src','data-npv-root']});
  sync();
  try {
    localStorage.removeItem('sdHomeSnapV1');
    const first = !sessionStorage.getItem('sdVisitedV3');
    sessionStorage.setItem('sdVisitedV3','1');
    const saved = JSON.parse(localStorage.getItem('sdLastLocV1') || 'null');
    if (saved && Date.now() - saved.t < 86400000 && Number.isFinite(saved.y) &&
        (saved.u === pageKey() || (first && pageKey() === '/' &&
         /^\/(?:collection(?:\/tracks)?|search|(?:playlist|album|artist|genre|show|episode)\/[a-zA-Z0-9_-]+)$/.test(saved.u)))) {
      restore = saved;
      restoreUntil = Date.now() + 15000;
      setTimeout(() => { restore = null; }, 15000);
    }
  } catch (_) {}
  if (document.body) scan(document.body);
  refresh();
})();
