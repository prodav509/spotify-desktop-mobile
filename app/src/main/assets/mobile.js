/* Spotify Desktop Mobile — Koshmarjk, KANC v1.0
 * https://github.com/Koshmarjk/spotify-desktop-mobile */
(function () {
  'use strict';
  if (window !== window.top || location.hostname !== 'open.spotify.com' || window.__sdShell) return;
  window.__sdShell = true;

  const themes = [
    ['green', 'Классика', '#1ed760', '#19382e', '#24352f'],
    ['ocean', 'Океан', '#62ceff', '#173963', '#1b3148'],
    ['iris', 'Ирис', '#c4a1ff', '#443064', '#342943'],
    ['berry', 'Малина', '#ff88af', '#58233d', '#402732'],
    ['amber', 'Янтарь', '#ffba63', '#51331c', '#392d24'],
    ['mono', 'Графит', '#f3f4f6', '#303135', '#26272a']
  ];
  const key = 'sdPaletteV1';
  let selected = themes[0];
  try {
    const saved = localStorage.getItem(key);
    selected = themes.find(t => t[0] === saved) || selected;
  } catch (_) {}

  function apply(t) {
    const root = document.documentElement;
    if (!root) return;
    root.dataset.sdTheme = t[0];
    root.style.setProperty('--sd-accent', t[2]);
    root.style.setProperty('--sd-tint', t[3]);
    root.style.setProperty('--sd-surface', t[4]);
  }
  apply(selected);
  document.addEventListener('DOMContentLoaded', () => apply(selected), {once:true});

  window.__sdPalette = function () {
    if (!document.body || document.getElementById('sd-palette')) return;
    const sheet = document.createElement('dialog');
    sheet.id = 'sd-palette';
    sheet.setAttribute('aria-labelledby', 'sd-palette-title');
    sheet.innerHTML = '<div><h2 id="sd-palette-title">Цветовая палитра</h2>' +
      '<div class="sd-options"></div><div class="sd-actions">' +
      '<button type="button">Отмена</button><button type="button">Сохранить</button></div></div>';
    let preview = selected;
    const list = sheet.querySelector('.sd-options');
    function choose(theme) {
      preview = theme;
      apply(theme);
      Array.from(list.children).forEach((el, i) => el.setAttribute('aria-pressed', String(themes[i] === theme)));
    }
    themes.forEach(t => {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = t[1];
      button.style.setProperty('--sample', t[2]);
      button.style.setProperty('--shade', t[3]);
      button.onclick = () => choose(t);
      list.appendChild(button);
    });
    const [cancel, save] = sheet.querySelectorAll('.sd-actions button');
    cancel.onclick = () => sheet.close();
    save.onclick = () => {
      selected = preview;
      try { localStorage.setItem(key, selected[0]); }
      catch (_) {
        sheet.querySelector('h2').textContent = 'Цвет выбран до перезапуска';
        save.textContent = 'Закрыть';
        save.onclick = () => sheet.close();
        cancel.hidden = true;
        list.hidden = true;
        return;
      }
      sheet.close();
    };
    sheet.onclick = e => { if (e.target === sheet) sheet.close(); };
    sheet.onclose = () => { apply(selected); sheet.remove(); };
    document.body.appendChild(sheet);
    choose(selected);
    sheet.showModal();
    list.querySelector('[aria-pressed="true"]').focus();
  };
  document.addEventListener('click', e => {
    if (e.target.closest && e.target.closest('.sd-theme-button')) window.__sdPalette();
  });

  // One automatic fallback per tab. Never reload a working player on a timer.
  const fallbackKey = 'sdSearchFallbackV2';
  function checkGateway() {
    if (!document.body || document.querySelector('main, [data-testid="now-playing-bar"]')) return;
    const text = document.body.innerText.trim();
    if (text.length > 600 || !/upstream request timeout|50[234] (bad gateway|service unavailable|gateway time-?out)|gateway timeout|^service unavailable/i.test(text)) return;
    document.documentElement.classList.add('sd-error');
    try {
      if (location.pathname === '/' && !sessionStorage.getItem(fallbackKey)) {
        sessionStorage.setItem(fallbackKey, '1');
        location.replace('/search');
        return;
      }
    } catch (_) {}
    const error = document.createElement('div');
    error.id = 'sd-error-overlay';
    error.innerHTML = '<h2>Spotify не отвечает</h2><p>Проверьте соединение и попробуйте ещё раз.</p>' +
      '<button>Повторить</button><button>Открыть поиск</button>';
    const [retry, search] = error.querySelectorAll('button');
    retry.onclick = () => location.reload();
    search.hidden = location.pathname === '/search';
    search.onclick = () => location.replace('/search');
    document.documentElement.appendChild(error);
    const observer = new MutationObserver(() => {
      if (!document.querySelector('main, [data-testid="now-playing-bar"]')) return;
      observer.disconnect();
      error.remove();
      document.documentElement.classList.remove('sd-error');
    });
    observer.observe(document.body, {subtree:true, childList:true});
  }
  if (document.readyState === 'complete') checkGateway();
  else window.addEventListener('load', checkGateway, {once:true});
})();
