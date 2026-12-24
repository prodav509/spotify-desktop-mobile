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
  const customKey = 'sdCustomV1';
  const hex = /^#[0-9a-f]{6}$/i;
  let custom = null;
  let selected = themes[0];
  try {
    const saved = localStorage.getItem(key);
    const colors = JSON.parse(localStorage.getItem(customKey) || 'null');
    if (Array.isArray(colors) && colors.length === 3 && colors.every(v => typeof v === 'string' && hex.test(v))) {
      custom = ['custom', 'Своя', ...colors];
    }
    selected = saved === 'custom' && custom ? custom : themes.find(t => t[0] === saved) || selected;
  } catch (_) {}

  const rgb = color => [1, 3, 5].map(i => parseInt(color.slice(i, i + 2), 16));
  const encode = channels => '#' + channels.map(n => n.toString(16).padStart(2, '0')).join('');
  function light(color) {
    const [r, g, b] = rgb(color).map(n => n / 255).map(n =>
      n <= .04045 ? n / 12.92 : Math.pow((n + .055) / 1.055, 2.4));
    return .2126 * r + .7152 * g + .0722 * b > .18;
  }
  function apply(t) {
    const root = document.documentElement;
    if (!root) return;
    root.dataset.sdTheme = t[0];
    root.style.setProperty('--sd-accent', t[2]);
    root.style.setProperty('--sd-ink', light(t[2]) ? '#08090b' : '#fff');
    root.style.setProperty('--sd-highlight', light(t[2]) ? t[2] : encode(rgb(t[2]).map(n => Math.round(n * .45 + 140))));
    root.style.setProperty('--sd-tint', t[3]);
    root.style.setProperty('--sd-header-shade', light(t[3]) ? '#0009' : 'transparent');
    root.style.setProperty('--sd-card-shade', light(t[4]) ? '#0009' : 'transparent');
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
      '<div class="sd-options"></div>' +
      '<button class="sd-custom" type="button" aria-expanded="false">Свои цвета</button>' +
      '<div class="sd-editor" hidden><div class="sd-slots"></div>' +
      '<label class="sd-code">HEX <input maxlength="7" spellcheck="false" autocomplete="off" placeholder="#1ED760"></label>' +
      '<div class="sd-sliders"></div><span class="sd-warning" role="status"></span></div>' +
      '<div class="sd-actions">' +
      '<button type="button">Отмена</button><button type="button">Сохранить</button></div></div>';
    let preview = selected;
    const list = sheet.querySelector('.sd-options');
    const edit = sheet.querySelector('.sd-custom');
    const editor = sheet.querySelector('.sd-editor');
    const code = sheet.querySelector('.sd-code input');
    const warning = sheet.querySelector('.sd-warning');
    const draft = custom ? custom.slice() : ['custom', 'Своя', ...selected.slice(2)];
    let slot = 2;
    const slots = ['Акцент', 'Шапка', 'Карточки'].map((name, i) => {
      const button = document.createElement('button');
      button.textContent = name;
      button.onclick = () => { slot = i + 2; refresh(); };
      editor.querySelector('.sd-slots').appendChild(button);
      return button;
    });
    const sliders = ['Красный', 'Зелёный', 'Синий'].map((name, i) => {
      const label = document.createElement('label');
      label.innerHTML = '<span>' + 'RGB'[i] + '</span><input type="range" min="0" max="255"><output></output>';
      const range = label.querySelector('input');
      range.setAttribute('aria-label', name);
      range.oninput = () => {
        draft[slot] = encode(sliders.map(el => Number(el.value)));
        refresh();
      };
      editor.querySelector('.sd-sliders').appendChild(label);
      return range;
    });
    function refresh(typing = false) {
      warning.textContent = '';
      save.disabled = false;
      if (!typing) code.value = draft[slot].toUpperCase();
      slots.forEach((b, i) => {
        b.style.setProperty('--sample', draft[i + 2]);
        b.setAttribute('aria-pressed', String(slot === i + 2));
      });
      const channels = rgb(draft[slot]);
      sliders.forEach((el, i) => {
        el.value = channels[i];
        el.nextElementSibling.textContent = el.value;
        const stop = v => encode(channels.map((n, j) => i === j ? v : n));
        el.style.background = 'linear-gradient(90deg,' + stop(0) + ',' + stop(255) + ')';
      });
      choose(draft);
    }
    code.oninput = () => {
      const value = '#' + code.value.trim().replace(/^#/, '');
      if (!hex.test(value)) {
        warning.textContent = 'Введите 6 цифр или букв A–F, например #FF8060';
        save.disabled = true;
        return;
      }
      draft[slot] = value;
      refresh(true);
    };
    function mode(editing) {
      editor.hidden = !editing;
      list.hidden = editing;
      edit.setAttribute('aria-expanded', String(editing));
      edit.textContent = editing ? '‹  Готовые палитры' : 'Свои цвета';
      sheet.querySelector('h2').textContent = editing ? 'Свои цвета' : 'Цветовая палитра';
      sheet.scrollTop = 0;
      if (editing) refresh();
      else { save.disabled = false; choose(preset); }
    }
    let preset = selected === custom ? themes[0] : selected;
    edit.onclick = () => mode(editor.hidden);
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
      button.onclick = () => {
        preset = t;
        if (!custom && preview !== draft) draft.splice(2, 3, ...t.slice(2));
        choose(t);
      };
      list.appendChild(button);
    });
    const [cancel, save] = sheet.querySelectorAll('.sd-actions button');
    cancel.onclick = () => sheet.close();
    save.onclick = () => {
      selected = preview;
      if (preview === draft) custom = draft;
      try {
        if (selected === custom) localStorage.setItem(customKey, JSON.stringify(selected.slice(2)));
        localStorage.setItem(key, selected[0]);
      }
      catch (_) {
        sheet.querySelector('h2').textContent = 'Цвет выбран до перезапуска';
        save.textContent = 'Закрыть';
        save.onclick = () => sheet.close();
        cancel.hidden = true;
        list.hidden = editor.hidden = edit.hidden = true;
        return;
      }
      sheet.close();
    };
    sheet.onclick = e => { if (e.target === sheet) sheet.close(); };
    sheet.onclose = () => { apply(selected); sheet.remove(); };
    document.body.appendChild(sheet);
    mode(selected === custom);
    sheet.showModal();
    sheet.querySelector('[aria-pressed="true"]').focus({preventScroll:true});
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
