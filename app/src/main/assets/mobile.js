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

  // v2.16: градиент всего сайта (независимо от палитры).
  const gradKey = 'sdGradientV1';
  const gradPresets = [
    ['Закат', 160, '#ff7e5f', '#feb47b', '#4a1c40'],
    ['Аврора', 150, '#00c6a7', '#1e4d92', '#4b1d6b'],
    ['Неон', 160, '#0e0030', '#5b00a8', '#00c2ff'],
    ['Лес', 165, '#0b3d2e', '#1f6f50', '#0b1f16']
  ];
  let gradient = null;
  try {
    const g = JSON.parse(localStorage.getItem(gradKey) || 'null');
    if (g && g.on && hex.test(g.c1 || '') && hex.test(g.c2 || '') && hex.test(g.c3 || '') && isFinite(g.angle)) {
      gradient = { on: true, angle: Math.max(0, Math.min(360, Math.round(Number(g.angle)))), c1: g.c1, c2: g.c2, c3: g.c3 };
    }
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
  function applyGradient(g) {
    const root = document.documentElement;
    if (!root) return;
    if (g && g.on) {
      root.dataset.sdGradient = '1';
      root.style.setProperty('--sd-site-gradient',
        'linear-gradient(' + g.angle + 'deg, ' + g.c1 + ' 0%, ' + g.c2 + ' 55%, ' + g.c3 + ' 100%)');
    } else {
      root.removeAttribute('data-sd-gradient');
      root.style.removeProperty('--sd-site-gradient');
    }
  }
  apply(selected);
  applyGradient(gradient);
  document.addEventListener('DOMContentLoaded', () => { apply(selected); applyGradient(gradient); }, {once:true});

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
      '<div class="sd-sliders"></div><span class="sd-warning" role="status"></span>' +
      '<div class="sd-grad">' +
        '<button class="sd-grad-toggle" type="button" aria-pressed="false">Градиент фона сайта: выкл</button>' +
        '<div class="sd-grad-body" hidden>' +
          '<div class="sd-grad-presets"></div>' +
          '<label class="sd-grad-angle">Угол <input type="range" min="0" max="360" step="1"><output></output></label>' +
          '<div class="sd-grad-preview" aria-hidden="true"></div>' +
        '</div>' +
      '</div></div>' +
      '<div class="sd-actions">' +
      '<button type="button">Отмена</button><button type="button">Сохранить</button></div></div>';
    let preview = selected;
    const list = sheet.querySelector('.sd-options');
    const edit = sheet.querySelector('.sd-custom');
    const editor = sheet.querySelector('.sd-editor');
    const code = sheet.querySelector('.sd-code input');
    const warning = sheet.querySelector('.sd-warning');
    const gradToggle = sheet.querySelector('.sd-grad-toggle');
    const gradBody = sheet.querySelector('.sd-grad-body');
    const gradPresetsEl = sheet.querySelector('.sd-grad-presets');
    const gradAngle = sheet.querySelector('.sd-grad-angle input');
    const gradOut = sheet.querySelector('.sd-grad-angle output');
    const gradPreview = sheet.querySelector('.sd-grad-preview');
    let grad = gradient ? { ...gradient } : { on: false, angle: 160, c1: selected[3], c2: selected[4], c3: '#0b0b0b' };
    const draft = custom ? custom.slice() : ['custom', 'Своя', ...selected.slice(2)];
    let slot = 0;
    const slotColor = i => i < 3 ? draft[i + 2] : [grad.c1, grad.c2, grad.c3][i - 3];
    const setSlotColor = (i, value) => { if (i < 3) draft[i + 2] = value; else grad['c' + (i - 2)] = value; };
    const slots = ['Акцент', 'Шапка', 'Карточки', 'Фон 1', 'Фон 2', 'Фон 3'].map((name, i) => {
      const button = document.createElement('button');
      button.textContent = name;
      if (i >= 3) button.className = 'sd-grad-slot';
      button.onclick = () => { slot = i; refresh(); };
      editor.querySelector('.sd-slots').appendChild(button);
      return button;
    });
    const sliders = ['Красный', 'Зелёный', 'Синий'].map((name, i) => {
      const label = document.createElement('label');
      label.innerHTML = '<span>' + 'RGB'[i] + '</span><input type="range" min="0" max="255"><output></output>';
      const range = label.querySelector('input');
      range.setAttribute('aria-label', name);
      range.oninput = () => {
        setSlotColor(slot, encode(sliders.map(el => Number(el.value))));
        refresh();
      };
      editor.querySelector('.sd-sliders').appendChild(label);
      return range;
    });
    function syncGradUI() {
      gradToggle.setAttribute('aria-pressed', String(grad.on));
      gradToggle.textContent = 'Градиент фона сайта: ' + (grad.on ? 'вкл' : 'выкл');
      gradBody.hidden = !grad.on;
      gradAngle.value = grad.angle;
      gradOut.textContent = grad.angle + '°';
      gradPreview.style.background = 'linear-gradient(' + grad.angle + 'deg, ' + grad.c1 + ' 0%, ' + grad.c2 + ' 55%, ' + grad.c3 + ' 100%)';
      Array.from(gradPresetsEl.children).forEach((b, i) => b.setAttribute('aria-pressed', String(gradPresets[i][2] === grad.c1 && gradPresets[i][3] === grad.c2 && gradPresets[i][4] === grad.c3)));
    }
    function refresh(typing = false) {
      warning.textContent = '';
      save.disabled = false;
      if (!grad.on && slot >= 3) slot = 0;
      if (!typing) code.value = slotColor(slot).toUpperCase();
      slots.forEach((b, i) => {
        b.style.setProperty('--sample', slotColor(i));
        b.setAttribute('aria-pressed', String(slot === i));
        if (i >= 3) b.hidden = !grad.on;
      });
      const channels = rgb(slotColor(slot));
      sliders.forEach((el, i) => {
        el.value = channels[i];
        el.nextElementSibling.textContent = el.value;
        const stop = v => encode(channels.map((n, j) => i === j ? v : n));
        el.style.background = 'linear-gradient(90deg,' + stop(0) + ',' + stop(255) + ')';
      });
      choose(draft);
      applyGradient(grad);
      syncGradUI();
    }
    code.oninput = () => {
      const value = '#' + code.value.trim().replace(/^#/, '');
      if (!hex.test(value)) {
        warning.textContent = 'Введите 6 цифр или букв A–F, например #FF8060';
        save.disabled = true;
        return;
      }
      setSlotColor(slot, value);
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
    gradPresets.forEach(p => {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = p[0];
      button.className = 'sd-grad-preset';
      button.style.setProperty('--g1', p[2]);
      button.style.setProperty('--g2', p[3]);
      button.style.setProperty('--g3', p[4]);
      button.onclick = () => { grad.angle = p[1]; grad.c1 = p[2]; grad.c2 = p[3]; grad.c3 = p[4]; refresh(); };
      gradPresetsEl.appendChild(button);
    });
    gradToggle.onclick = () => { grad.on = !grad.on; refresh(); };
    gradAngle.oninput = () => { grad.angle = Number(gradAngle.value); refresh(); };
    syncGradUI();
    const [cancel, save] = sheet.querySelectorAll('.sd-actions button');
    cancel.onclick = () => sheet.close();
    save.onclick = () => {
      selected = preview;
      if (preview === draft) custom = draft;
      gradient = grad.on ? { on: true, angle: grad.angle, c1: grad.c1, c2: grad.c2, c3: grad.c3 } : null;
      try {
        if (selected === custom) localStorage.setItem(customKey, JSON.stringify(selected.slice(2)));
        localStorage.setItem(key, selected[0]);
        if (gradient) localStorage.setItem(gradKey, JSON.stringify(gradient)); else localStorage.removeItem(gradKey);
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
    sheet.onclose = () => { apply(selected); applyGradient(gradient); sheet.remove(); };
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
