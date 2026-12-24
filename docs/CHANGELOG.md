# Changelog — история версий

> Полная история разработки: от первой мобильной вёрстки (v1.37) до v2.14.

## 2.14 — сворачивание рекламы кнопкой «⌄» (фикс offsetParent)

- Симптом: во время рекламного экрана (ad break) нажатие на нашу «⌄» не сворачивало рекламу.
- Причина: обработчик #sd-back-float искал нативную кнопку «Скрыть экран «Сейчас играет»» с условием `vb[vi].offsetParent`. На рекламном экране у неё `offsetParent=null`, `getClientRects().length=0`, rect 0×0 (display:flex, visibility:visible) → кнопка отбрасывалась, срабатывал fallback history.back().
- Проверено: прямой `.click()` по этой кнопке сворачивает экран (npv=false, реклама исчезла). Фикс: убрана проверка offsetParent в обработчике.
- Тест на v2.14: npv открывается; клик по #sd-back-float → npv=false.
- versionName 2.14, versionCode 115.
## 2.17 — в режиме градиента убраны «странные квадраты» (подложки Spotify)

- Симптом: при включённом градиенте оставались прямоугольные подложки: на Главной — блок фон-паттерна (h1Aj… 768×256) и ряд чипов (yWcUX… rgb(18,18,18)); на плейлисте — entity-header (N6W…/fiSCu…) и hero (T2XR…) с градиентом+SVG; футер rgb(18,18,18).
- Фикс CSS (только html[data-sd-gradient="1"]): main > div:has(> section[data-testid="home-page"]) > div:first-child + чипы → transparent; main :is(section[playlist-page], section[album-page], section[artist-page]) > [data-testid="entity-header"], его div-дети и прямые div секции; .main-view-container__mh-footer-container → transparent.
- Проверено временным style через CDP и затем в v2.17: aBg rgba(0,0,0,0), bgi none, cBg transparent; скрины Главной и плейлиста — сплошной градиент, обложки/карточки на месте. Now Playing/lyrics не трогали (своя палитра обложки).
- versionName 2.17, versionCode 118.
## 2.16 — градиент всего сайта через «Цветовая палитра → Свои цвета»

- mobile.js: gradient state (localStorage sdGradientV1 {on,angle,c1,c2,c3}); applyGradient() → html[data-sd-gradient="1"] + --sd-site-gradient (linear-gradient). В редакторе: тумблер «Градиент фона сайта», 4 пресета (Закат/Аврора/Неон/Лес), слоты «Фон 1/2/3» (редактируются теми же HEX/RGB контролами, что Акцент/Шапка/Карточки), угол 0–360°, превью. Сохранение/отмена корректно откатывают gradient.
- custom.css: в режиме градиента body рисует --sd-site-gradient, а .Root/.Root>div/.Root>div>div/main прозрачные — фон виден на всех страницах. Now Playing и полноэкранный текст НЕ перекрашиваются — у них остаётся палитра обложки/своя.
- Проверено на v2.16: включение → data-sd-gradient=1, body linear-gradient(160deg,#0e0030,#5b00a8,#00c2ff), Root/main transparent; сохранение → sdGradientV1; reload → градиент сохранился; после теста выключен (savedGradient=null). Тема custom/accent не изменялись.
- versionName 2.16, versionCode 117.
## 2.15 — полноэкранный текст по «Развернуть» + мгновенные стили (FOUC fix)

- Lyrics: по «Текст песни» показывается небольшой блок под контролами (предпросмотр, h≈734, top≈763). Кнопка «Развернуть» внутри блока (перехват document click, сначала даём Spotify раскрыть полный текст) открывает собственный полноэкранный overlay #sd-lyrics-screen: 800×1668, z-index 2147483647, 50 строк 30px, скролл; закрытие ✕ и «⌄» (через window.__sdLfsClose, т.к. markActive в другом IIFE — была ReferenceError при локальной переменной).
- Проверено: клик «Текст песни» → on=true, overlay=false, block h734, «Развернуть» есть; клик «Развернуть» → overlay=true, 50 строк; ✕/«⌄» → overlay=false, npv=true.
- FOUC (задача субагенту fouc-fixer): причина — ключевые правила гейтятся классами sd-home/sd-search/sd-tracks и шапками, которые ставились только в markActive по setInterval 1.2с и не вызывались на SPA-переходах → до ~1.2с десктопный layout. Фикс: markActive() в build() и после setInterval, вызов в sdOnHistChange (1–2мс), visibility-guard после классов; onPageCommitVisible fallback; идемпотентный injectCustomCss; earlyCssScript устойчив (MutationObserver/readystatechange, переустановка style), window.__sdEnsureCustomCss.
- Тесты субагента: node --check OK (157КБ combined), Playwright: первый rAF style=287 правил, sd-home/шапка true (29мс vs 1241мс), SPA 1–2мс vs 811мс, mobile-shell PASS.
- versionName 2.15, versionCode 116.
## docs — свежие скриншоты v2.13 и обновлённый README

- Пересняты все скриншоты на актуальном дизайне (тема «Своя», акцент #D658C1): home, now-playing, search (с полем «Kikuo» и подсказками), library; добавлен palette.jpg («Свои цвета»), обновлён media-art.jpg (только виджет медиа‑плеера).
- Из скриншотов вырезаны статус‑бары (время/батарея/иконки) и личные уведомления (VPN, зарядка, Telegram, погода, имя ПК).
- README: новые фишки — Now Playing в стиле Figma, синхрон ♥, индикация shuffle/repeat, Lyrics, палитры и свои HEX/RGB‑цвета, крупные списки, мини‑плеер; актуализирован 504‑фолбэк (без авто‑ретрая), добавлены разделы «Цветовые палитры и свои цвета», «Сообщество и тесты», mobile.js в таблице файлов.

## 2.13 — play в мини-плеере без белой подложки; подписи плиток вплотную к картинкам

- Play мини-плеера: у кнопки фон --sd-accent, но внутренний span.encore-inverted-light-set был белым кругом 40×40 → выглядело как белый круг в розовой обводке. Фикс: `[data-testid="now-playing-bar"].sd-mini button[data-sd-part="play"] > span` → background transparent, color inherit, box-shadow none; svg color inherit. Проверено: spanBg rgba(0,0,0,0), spanColor rgb(8,9,11), playBg rgb(214,88,193).
- Плитки Главной: image-ссылка a:has(shortcut-image) из-за width:100% + flex-shrink сжималась до 152px с padding-left 110 → текст начинался на x=224 при конце картинки x=152 (зазор 72). Фикс: flex: 0 0 var(--tile); width: var(--tile); padding: 0. Теперь a=96×96, img 96×96, p.x=168 → gap 16px. Скрин подтверждает.
- versionName 2.13, versionCode 114.
## 2.12 — принят PR #5 (custom-colors): свои HEX/RGB-цвета и обновлённый мини-плеер

- Смержен PR #5 «Свои цвета через RGB и HEX, обновлённый мини-плеер» (custom-colors, 0c4c001; merge 0802510).
- mobile.js: «Цветовая палитра → Свои цвета» — 3 слота (Акцент, Шапка, Карточки), HEX-инпут с валидацией, RGB-слайдеры, «Готовые палитры», preview, отмена/сохранение в sdCustomV1 отдельно от sdPaletteV1, автоконтраст (--sd-ink, --sd-highlight, --sd-header-shade/--sd-card-shade).
- Мини-плеер: больше фолбэков поиска элементов (a[href*=/track/], img, aria-label Назад/Далее/Пауза/Play), layoutMini помечает части по-отдельности, .sd-playing на now-playing-bar для индикатора, шкала на всю ширину (CSS).
- Проверено на телефоне: v2.12 установлена, ready complete, main есть; «Свои цвета» открываются, HEX #3366FF → theme=custom, accent=#3366FF; #zzzzzz → предупреждение и Сохранить disabled; Отмена → green, sdCustomV1 null.
- versionName 2.12, versionCode 113.
## 2.11 — принят PR #4 (stable-themes): без авто-перезагрузок, палитры, широкие строки (включает #3)

- Смержен PR #4 «Устранить цикл перезагрузок WebView и добавить выбор цветовой палитры» (stable-themes, 214c0b7; merge 2b2cd5b). В него входит PR #3 (4e957a1) — PR #3 закрыт как включённый.
- Убраны автоматические перезагрузки: bridge stale → только requestPlayerState(); удалён watchdog застрявшего таймера трека; 504-авторетрай заменён ручными кнопками; activity больше не пересоздаётся после логина.
- mobile.js (новый asset, подключается в addDocumentStartJavaScript): 6 палитр (Классика/Океан/Ирис/Малина/Янтарь/Графит), кнопка-круг на главной и в меню ⋯, preview/Отмена/Сохранить в localStorage sdPaletteV1; gateway-детектор — один авто-переход /→/search за сессию (sdSearchFallbackV2), потом overlay с «Повторить» и «Открыть поиск».
- Location-restore: один раз за сессию (sdVisitedV3), только с / и по regex внутренних маршрутов, через history.replaceState+popstate; больше не срабатывает на /search и др. Обновлён markActive (не сохранять при search/ошибке).
- Мини-плеер: layoutMini() помечает song/prev/play/next/seek и wrap (data-sd-part, класс sd-mini); full-width строки треков, меньше отступы, выравнивание.
- Безопасность: WebView debugging только в debuggable-сборке; onPermissionRequest только protected media для open.spotify.com:443; destroy WebView в onDestroy; addDocumentStart только для main frame; onPostMessage фильтр по origin.
- tests/mobile-shell.cjs (Playwright Core; локально проходит у автора).
- Проверено на устройстве: v2.11 установлена; pal=function, theme=green/saved=green, themeBtn есть; nav 0 навигаций за 8с, ready complete, main есть. Палитру открыл/выбрал/отменил — dialog закрывается, тема возвращается.
- versionName 2.11, versionCode 112.
## 2.10 — фикс вечной перезагрузки (ping-pong / <-> /search)

- Симптом: приложение уходило в бесконечную загрузку; CDP Page.frameNavigated показывал `/` → `/search` → `/` → `/search` примерно каждые 1.7с; logcat — лавина onPageStarted.
- Причина: v2.06 location-restore восстанавливал сохранённый путь. В localStorage `sdLastLocV1` попал `/` (записан во время ошибки 504). 504-фолбэк мгновенно уводил `/` → `/search`, а location-restore через 1.4с возвращал `/search` → `/`. Пинг-понг.
- Фикс: в restore условие добавлено `&& sdRl.u !== '/'` — корень больше не восстанавливается. Удаление `sdLastLocV1` через CDP немедленно остановило цикл (проверено).
- Проверено на v2.10: установлено, после запуска target `/search`, за 6с 0 навигаций (раньше 6), readyState=complete, main есть, overlay нет; Now Playing отрисован.
- versionName 2.10, versionCode 111.
## 2.09 — принят PR #2 (prodav509): плитки, шапка плеера, крупные строки и поиск

- Смержен PR #2 «Исправить плитки и шапку плеера, увеличить строки треков и подсказки поиска» (phone-controls-v2, 223618b; merge 17ba9e5).
- Главная: сетка плиток 2 колонки, --tile clamp(72px,12vw,100px)=96px, ссылка flex с иконкой absolute, подпись с ellipsis; убрано перекрытие.
- Списки: html.sd-tracks (теперь /collection*, /playlist/, /album/, /artist/, /search) → .main-view-container zoom 1.7 (landscape 1.12); строки 44px/1fr/auto, play-кнопка 44px (svg 26), шрифты 16/14, padding-top компенсирован.
- Поиск: тёмное поле 28px, крупные подсказки (min-height 96, текст 25px, img 74px), список с max-height и скроллом.
- Now Playing: --np-head, шапка absolute сверху, --sd-npv-w/h из place(), подпись кнопки «Текст песни», aria-pressed, aria-current для nav, back-float скрыт на поиске.
- Установлено на телефон (v2.09/vc110). После рестарта: путь /collection/tracks, npv открывается, панель на месте, mvcZoom 1.7 вне npv, inlineZoom пуст.
- Наблюдение (не исправлялось по просьбе): при scrollTop 2000 с zoom 1.7 список показывает скелетоны; без zoom строки подгружаются (68 строк). Оставлено как в PR.
- versionName 2.09, versionCode 110.
## 2.08 — принят PR #1 (prodav509): phone-responsive UI

- Смержен PR #1 «Adapt Spotify WebView controls, home feed and player to phone layouts» (ветка mobile-responsive-ui, коммит dd337b6; merge a3fc506).
- CSS: переменные --sd-view/--sd-nav/--sd-header; #sd-bottom-nav top = calc(var(--sd-view) - var(--sd-nav)), height 124px при view 1667; активная вкладка зелёная; крупные заголовки (h2 26–40px), чипы 24px/min-height 68, карточки min-width 32vw/264, подписи 24px, поиск 28px, треклист 21px; убрана старая логика zoom .88 для чипов.
- Now Playing: .sd-fig-info zoom 1.85, width 100% max 430; обложка --art-size min(84vw,100%, view-nav-620) → 672px; заголовок-заглушка «Сейчас играет»; landscape grid (не подтверждён на устройстве).
- MainActivity: place() только пишет --sd-view; удалены ручные top/height навигации и __sdPlaceNav, удалён zoom чипов; nav получил role=navigation/aria-label.
- Проверено на телефоне: npv открывается, panel/heart на месте, --sd-view 1667px, navTop 1543 h124, fs18; скрины artist/home/search; сборка и установка успешны. Landscape-тест: после поворота WebView 800×354, npv закрылся — не подтверждён.
- versionName 2.08, versionCode 109.
## 2.07 — Lyrics не перекрывается навигацией; фикс ReferenceError

- Причина перекрытия: lyrics-блок заканчивался на 1651, а фиксированная #sd-bottom-nav (top 1557, h 110) его перекрывала; скролл-контейнер упирался в max (scrollTop 81/82).
- Фикс: `html.sd-npv-open.sd-fig-lyrics-on .sd-fig-lyrics-block { padding-bottom: 220px }` → scrollMax 337, текст полностью виден выше навигации.
- Также найден и исправлен ReferenceError: в sdFigPaint осталась ссылка на удалённую переменную `rAll` (после v2.06) → npvUpdate падал и не навешивал `sd-fig-lyrics-block`/data-sd-npvtitle. Заменено на `rOn`.
- Проверено: block=true, titleAttr=true, скролл 336/337, текст виден целиком (скрин), repeat-классы снова корректны.
- versionName 2.07, versionCode 108.
## 2.06 — реже перезагрузки, возврат на место, правильный repeat

- Watchdog застрявшей позиции: порог 3.5с→8с, cooldown 15с→120с. Bridge-health: STALE 12с→45с, RECOVERY_COOLDOWN 45с→180с.
- Сохранение места: markActive пишет `localStorage.sdLastLocV1 = {u: pathname+search, y: scrollTop, t}`. После reload/перезапуска, если текущий путь ≠ сохранённому (и запись <24ч) — через 1.4с `location.replace('https://open.spotify.com'+u)`; на время восстановления запись места приостановлена. Проверено: force-stop → start вернул `/collection/tracks` (WebView сам восстанавливал /search, теперь переезжаем на сохранённую страницу).
- Скролл: есть попытка восстановления (цикл до 15с) — при открытом npv контейнер скрыт, поэтому в тесте scroll=0 (страница восстановлена, скролл нет).
- Repeat: исправлен маппинг по aria-checked (проверено по цвету/SVG): `mixed` = repeat-one (зелёный + 1), `true` = repeat-all (зелёный), `false` = off. Ранее было наоборот.
- versionName 2.06, versionCode 107.
## 2.05 — repeat/shuffle индикация без задержки

- Симптом: после клика repeat нативная кнопка сразу меняла aria, а наша подсветка обновлялась только на тике npvUpdate (до 1.2с) — выглядело, будто повтор переключился неправильно/не сразу.
- Фикс: после любой команды панели (repeat/shuffle/play) sdFigPaint вызывается дополнительно через 60/250/700 мс.
- Проверено: клик repeat → через 120 мс aria «Не повторять», класс sd-fig-btn (без подсветки); возврат в «Повторять один трек» → sd-on sd-one.
- versionName 2.05, versionCode 106.
## 2.04 — Lyrics появляются снизу, под контролами

- Причина: lyrics-блок в DOM стоит перед панелью, поэтому при показе оказывался между названием и прогрессом.
- Фикс: `.sd-fig-info` → display:flex/flex-direction:column; order: `.sd-fig-title` 1, `.sd-fig-panel` 2, `.sd-fig-lyrics-block` 3.
- Проверено на テレパシ: при lyrics-on blockTop=1048 > panelBottom=999, order=3, info display=flex, blockH=603; скролл к тексту.
- versionName 2.04, versionCode 105.
## 2.03 — центр названия, синхронизация ♥, Lyrics, индикация shuffle/repeat, play в списке, крупнее UI

- Название и исполнитель в Now Playing — по центру (flex column align center, padding 56 по бокам).
- Сердце синхронизировано с «Любимыми треками» при открытии/смене трека: sdFigSyncLike() открывает меню ⋯, читает пункт «Добавить/Удалить … Любимые треки», ставит ♥/♡ и window.__sdLiked. Сердце сразу зелёное ♥ для лайкнутых.
- Lyrics: при включении автоматически нажимается «Развернуть» (полный текст: h 230→603, 1522 символа) и блок прокручивается в вид; кредиты/Об исполнителе скрыты.
- Индикация shuffle: наш класс sd-on (зелёный) по window.__sdShuffleOn. Repeat читается из нативной кнопки (aria-label): «Повторять один трек» → sd-on sd-one (зелёный + «1»), «Повторять» → sd-on, «Не повторять» → без подсветки.
- Возвращена play-кнопка в строки «Любимых треков»: колонка 1 снова видна (grid 40px/1fr/52px), кнопка 34×34 opacity 1, зелёная, aria «Включить трек …». Проверено: клик → заиграл Kill V. Maim.
- Глобально увеличен интерфейс: html font-size 16→18px (тексты Spotify выросли, body fs 18px).
- Исправлена ошибка вставки: sdFigSyncLike был внутри sdFigBuild (ReferenceError обрывал стилизацию) — вынесен наружу.
- versionName 2.03, versionCode 104.
## 2.02 — масштаб под Figma + Lyrics без лишних блоков

- Масштаб карточки под высокий экран: обложка 560→640, `.sd-fig-info` zoom 1.3 (width 615), scH 915→1087, низ карточки 1071 из 1667 — как в Figma заполняет экран.
- Lyrics-режим: помимо `<section>` теперь скрываются любые блоки с заголовками «Об исполнителе» / «Сведения» (JS ищет h1–h4, поднимается к section или ребёнку lyrics-блока, добавляет `.sd-fig-credits`).
- Проверено: при lyrics-on видны только текст и строки; `Об исполнителе … dp=none`, `Сведения … dp=none`.
- versionName 2.02, versionCode 103.
## 2.01 — сердечко стало рабочим (лайк в «Любимые треки»)

- Декоративный `::after «♡»` заменён на настоящую кнопку `.sd-fig-heart` в title-блоке.
- Клик: открывает нативное контекстное меню (⋯ в шапке), находит пункт `Добавить в плейлист «Любимые треки»` / `Удалить из плейлиста «Любимые треки»`, нажимает его.
- Иконка меняется: ♡ → ♥ + `.sd-liked` (зелёный), aria-label «Удалить из любимых треков» ↔ «Добавить в любимые треки».
- Состояние лайка хранится в `window.__sdLiked` (переживает пересоздание title-блока React) и сбрасывается при смене трека.
- Проверено: до клика меню «Добавить в плейлист „Любимые треки“», после клика — ♥, sd-liked, menu «Удалить из плейлиста „Любимые треки“».
- versionName 2.01, versionCode 102.
## 2.00 — финальная сверка Now Playing с Figma

- Таймкоды теперь ПОД прогресс-полосой: `.sd-fig-progress` block, новый `.sd-fig-times` (space-between), barTop 719 → time top 729.
- Заголовок шапки: `Recommended for you` (англ., как в референсе).
- Справа в шапке скрыт ↗ (Развернуть экран), «⋯» обведён скруглённой рамкой 38×26.
- Сердечко: родные кнопки title-блока скрыты, добавлено `::after content '♡'` (контур) справа от названия.
- Подпись внизу: `Lyrics` (с шевроном вниз), вместо «Текст песни».
- Плавающая кнопка-шеврон в npv без фона/рамки (как в референсе).
- Проверено: title ::after «Recommended for you», expand display none, heart ♡, lyricsTxt Lyrics, barTop 719 < curH 729, pos 0:15/1:51.
- versionName 2.00, versionCode 101.
## 1.99 — финальные детали Figma-карточки

- Заголовок шапки в npv заменён на «Рекомендовано для тебя» (JS ставит data-sd-npvtitle, CSS ::after; исходный текст скрыт).
- Нижний ряд Figma: Устройства (кнопка `Подключиться к устройству` / очередь) · «Текст песни» · Поделиться (`Скопировать ссылку на трек`). SVG-иконки: cast, chevron-down, share.
- Кнопка «Текст песни» переключает `html.sd-fig-lyrics-on`: показывает lyrics-блок (`sd-fig-lyrics-block`) и скрывает кредиты (`sd-fig-credits`).
- В npv плавающая кнопка стала шевроном вниз «⌄» (при закрытии — «‹»).
- Проверено: 3 нижние кнопки, `::after content=«Рекомендовано для тебя»`, lyrics-блок display:block (высота 455px) по клику (раньше display none, h=0), credits-класс найден.
- versionName 1.99, versionCode 100.
## 1.98 — Figma-контролы внутри карточки Now Playing

- Внутри `.sd-fig-info` после названия добавлена панель `#sd-fig-panel`: прогресс-линия с таймкодами (`sd-fig-cur/dur/fill`) и ряд кнопок shuffle · prev · большая белая Play (70px) · next · repeat (SVG-иконки).
- Панель строится в npvUpdate (sdFigBuild/sdFigPaint), состояние берётся из `window.__sdLastState`, которое пишется в send() каждый тик.
- Команды: toggle/prev/next/repeat/shuffle жмут нативные кнопки Spotify; слайдер — `pointerdown` по треку считает долю и вызывает React `onChange` у `[data-testid="playback-progressbar"] input` через нативный setter value.
- Нижний бар в npv скрыт `visibility: hidden` (место сохраняет — nav не съезжает, дублей нет).
- Проверено: панель на месте (5 кнопок), `cur 0:17→0:19`, fill 4.66%→5.21% после watchdog-reload; pointerdown на 50% → 3:05 / 6:05; play toggles; shuffle/repeat/prev/next — через нативные кнопки.
- versionName 1.98, versionCode 99.
## 1.97 — Figma-style Now Playing

- По референсу Figma (Spotify Music App): в полноэкранном Now Playing большая скруглённая обложка 560×560 по центру, тень 0 26px 60px, радиус 24px; под ней — только название/исполнитель и кнопка-сердце (статус лайка).
- Скрыты лишние блоки: текст песни, «Об исполнителе», кредиты, «Далее в очереди», видео-канвас; скроллбар скрыт.
- Фон — градиент из цветов текущей обложки: JS берёт URL (img или background-image видео-канваса / мини-плеера), fetch → createImageBitmap → canvas 6×6 → средний цвет → CSS-переменные `--sd-fig-bg1/--sd-fig-bg2`; градиент на wrapper.
- Найдено и исправлено: Spotify рисует подложку #121212 через `aside::before` — сделана прозрачной (`background: transparent !important`), иначе градиент не виден.
- Классы проставляются в npvUpdate: `.sd-fig-cover` (cover block), `.sd-fig-info`, `.sd-fig-title` (оставляем), `.sd-fig-extra` (скрыть).
- Проверено: bg1 rgb(114,117,110), ::before rgba(0,0,0,0); пиксели фона 108,110,104 → 77,80,75 → 42,43,41; внизу — контролы/прогресс/перемотка.
- versionName 1.97, versionCode 98.
## 1.96 — вернули кнопку «Назад» и перемотку

- Возвращён настоящий интерактивный прогрессбар Spotify (клик/перетаскивание) + таймкоды: убрано скрытие `playback-position` / `playback-duration` / `playback-progressbar`, `.player-controls` height auto. Наша декоративная `--sd-progress`-линия (`::before/::after`) удалена.
- Возвращена кнопка предыдущего трека (`control-button-skip-back`).
- Добавлена плавающая кнопка «‹ Назад» (`#sd-back-float`) — видна там, где нет page-header: Главная, Поиск, полноэкранный Now Playing. В npv она закрывает экран «Сейчас играет»; иначе `history.back()`. На Главной приветствие сдвигается (`padding-left:56px`).
- Проверено: клик по прогрессбару на 25% → позиция с 1:41 перескочила к ~0:32 и пошла 0:44 → 0:50 → 0:55; `aria-valuetext="0:44 из 2:10"`, transform 34.7%. Кнопка «‹» из npv → npv=false, path=/search; на Главной — history назад → /search.
- versionName 1.96, versionCode 97.
## 1.95 — фикс застрявшей полоски прогресса

- Симптом: после смены трека (авто-next или кнопка next) в Now Playing/мини-плеере позиция застывает на длительности: `2:17 / 2:17`, `--sd-progress` = 1.000 — полоска стоит на 100%, хотя музыка играет.
- Причина: веб-плеер после смены трека отдаёт в `[data-testid="playback-position"]` текст, равный duration; input range прогрессбара имеет value > max (`aria-valuetext="2:17 из 2:17"`), `--progress-bar-transform: 100%`. Восстанавливается только reload страницы (pause/resume и отключение CSS не помогают).
- Фикс в `send()`: watchdog — если `visibilityState !== 'hidden' && playing && durationMs > 0 && positionMs >= durationMs - 400` дольше 3.5 с → один `location.reload()` (не чаще раза в 15 с через sessionStorage `sdEndReloadAt`).
- Проверено: после Next (залипло 2:31/2:31) watchdog перезагрузил WebView → позиция пошла 0:17 → 0:22 / 2:31, `--sd-progress` 0.106 → 0.146, ширина ::after 91.6px.
- versionName 1.95, versionCode 96.
## 1.94 — мобильный редизайн (топ-5)

- Убран нативный верхний бар «Назад · Обновить · Фон»: WebView теперь начинается сразу под статус-баром.
- Новые мобильные шапки: на Главной — «Добрый вечер» + ⋯ + аватар; на внутренних страницах — ‹ назад + заголовок h1 + ⋯ + аватар. Global-nav скрыт везде, кроме /search (там поле поиска). Шапка уезжает вверх при скролле вниз и возвращается при скролле вверх.
- Меню ⋯ → AlertDialog: «⟳ Обновить страницу», «🔋 Фоновая работа (без оптимизации)» (перенос функций удалённого бара).
- Мини-плеер упрощён: только обложка/название/исполнитель + play/pause + next; прогресс — тонкая зелёная линия по верхнему краю (--sd-progress из send()). Скрыты skip-back, repeat, shuffle, lyrics, queue, volume, «Добавить в плейлист», таймкоды.
- Заголовки секций Главной: clamp(20px, 2.75vw, 24px), weight 800; «Показать все» → зелёная пилюля «Все» (класс sd-seeall, текст через ::after).
- Медиатека /collection/tracks: колонки #, Альбом, Дата добавления скрыты; grid minmax(0,1fr) 52px; остались обложка+название/исполнитель и длительность (html.sd-tracks).
- Исправлено: клик по вкладке нижней навигации при открытом Now Playing теперь сначала жмёт «Скрыть экран „Сейчас играет“» → npv закрывается, path меняется.
- Проверено: v1.94 (vc 95); скриншоты home/library/search, меню-диалог, кнопка ‹, scroll-hide.
- versionName 1.94, versionCode 95.

## 1.93 — надёжность команд медиа-панели и наушников

- `BackgroundAudioService.dispatchCommand(cmd)`: если `PlaybackLink.onCommand == null` (Activity/WebView уничтожены, сервис жив) → `pendingCommand = cmd` + startActivity(MainActivity, NEW_TASK|SINGLE_TOP). Раньше команды MediaSession просто терялись.
- `PlaybackLink.sendCommand`: при отсутствии handler кладёт команду в pendingCommand.
- `MainActivity.onDestroy`: больше НЕ обнуляет pendingCommand (раньше стирался).
- `runPlayerCommand` play/pause: убраны ранние `return` по `PlaybackLink.state.playing`; теперь JS смотрит живой `aria-label` `control-button-playpause` и кликает только если состояние действительно нужно менять.
- После команды — принудительный `__spotifyDesktopSendState()` через 500 и 1300 мс (state обновляется быстрее, в т.ч. в фоне).
- Диагностика: Samsung шлёт media-кнопки «High priority mediakey receiver» → ru.yandex.music; `media_button_receiver` был com.scd.android.full/…; смена secure-настройки на нас не помогла (Yandex приоритетнее) — настройка возвращена. Поэтому для наушников кнопки может забирать Яндекс Музыка.
- Проверено v1.93 на телефоне: тап «Следующий трек» в шторке → `runPlayerCommand: next` → трек сменился на «метель»; MediaSession metadata/position обновились.
- versionName 1.93, versionCode 94.

# Spotify Desktop for Mobile (Android APK)

## Готовый APK

Собранный файл: **`spotify-desktop-debug.apk`** (5.8 МБ, package `com.spotify.desktop.mobile`, Android 8.0+).
Версия 1.91 (versionCode 92).

### Установка на телефон
1. Перекиньте `spotify-desktop-debug.apk` на телефон (USB / облако / мессенджер).
2. Откройте файл на телефоне и разрешите установку из неизвестных источников.
3. Или через ADB: `adb install -r spotify-desktop-debug.apk`.

## 1.91 — снимки карточек переживают перезапуск (localStorage)

- sdCapturePageSnap: через 400 мс localStorage['sdPageSnapV1:' + path] = {html, top,
  x,y,w,h, ts} (TTL 12 ч), храним не более 4 записей (старые удаляются).
- sdShowPageSnap: если в памяти нет — читает/парсит запись, строит node, кладёт в sdPageSnaps.
- Проверено: плейлист первый заход 1765 мс, сохранено 233 253 символа; Page.reload →
  снимок из localStorage на 130 мс, ready 1762, снят 1880 мс.

## 1.88–1.90 — ранний CSS + мгновенное скрытие «Показать все» после снимка

- 1.88: `earlyCssScript()` — custom.css JSON-экранируется и добавляется префиксом к
  document-start скрипту: `<style id=spotify-desktop-custom-css>` появляется сразу,
  а не в onPageFinished (меньше FOUC/reflow). Проверено: style есть, 9669 симв.,
  cssRules 56; снимок 84 мс, ready 3050.
- 1.89: sdHideHomeSnap вызывает window.__sdNpvUpdate (после снятия снимка — контент
  готов), чтобы «Показать все» скрывались сразу. Оказалось: вызов попадал на тик
  npvTick!==0 (скан раз в 4 тика) → hiddenAt 5554 при ready 3239.
- 1.90: `window.__sdNpvUpdate = function(){ npvTick = 3; npvUpdate(); }` — форс скана.
  Проверено: seen 84, ready 2829, snapGone 3147, hiddenAt 3149 (через 2 мс после снятия).

## 1.87 — меньше фонового чтения DOM/парсинга (идеи субагента)

- isErrPage: early-exit `if (document.body.children.length > 8) return false;` до чтения
  body.textContent (200+ КБ); check больше не читает textContent второй раз — сброс
  флагов при readyState complete и body.children.length > 8. (Норма: 28 детей.)
- send: localStorage.setItem('spotifyDesktopLast') только когда title+artist изменились
  (window.__sdLastKey), а не каждую секунду.
- JSON.parse сохранённых снимков (sdHomeSnapV1 + sdLibSnapV1 ~819 КБ) вынесен из
  старта в requestIdleCallback(timeout 2000) (fallback setTimeout 1500):
  sdParseSavedHomeSnap/sdParseSavedLibSnap; в show-функциях вызываются лениво.
- Проверено: после установки снимок Главной из localStorage на 55 мс, ready 2862 мс;
  __spotifyDesktopSendState() отрабатывает.

## 1.86 — фикс ready-условий снимков (клон матчил сам себя) + скрытие слоя при смене пути

- Найдено субагентом: `document.querySelectorAll('main [data-testid="tracklist-row"]')`
  и т.п. считали и живой DOM, и клон внутри #sd-lib-snap/#sd-page-snap (слой в
  documentElement, клон содержит <main>) → «готовность» ложна сразу.
  Подтверждено: на 105 мс snap=true, document rows=39 (клон), document.body rows=0.
- Фикс: ready/capture проверки теперь через document.body.querySelector(All)(...) —
  клон вне body. Плюс sdSnapFor (путь слоя) и в sdOnHistChange:
  `if (sdSnapLayer && sdSnapFor !== np) sdHideHomeSnap();` — слой снимается при уходе.
- Проверено: Медиатека — снимок на 159 мс, body-rows 0 → 19 на 1879 мс, слой снят
  ровно на 1879 мс (раньше ложно «готово» на 105–160 мс).
  Быстрый уход: снимок на 91 мс → клик «Поиск» → слой исчез через 8 мс (было бы до 6 с).
- Идеи субагента на будущее: idle-гидратация localStorage, ранний viewport/CSS
  (FOUC), разгрузить send/check/npvUpdate, :has→классы.

## 1.85 — снимок Медиатеки тоже переживает перезапуск

- localStorage['sdLibSnapV1'] = {html, top, x,y,w,h, ts} (TTL 12 ч), ~227 629 символов.
  Сохранение через 400 мс после capture; чтение при старте в sdSavedLibSnap;
  sdShowLibSnap гидрирует узел из html, как для Главной.
- Проверено: дом → Медиатека → дом (lib:true, saved 227629) → Page.reload →
  закрыл панель → клик «Медиатека»: снимок на 140 мс, ready 141, снят на 541 мс.
- localStorage сейчас: sdHomeSnapV1 681231 + sdLibSnapV1 227629 символов.

## 1.84 — снимок Главной переживает перезапуск (localStorage)

- В sdCaptureHomeSnap после клона (через 400 мс, в setTimeout) сохраняется
  localStorage['sdHomeSnapV1'] = {html: node.outerHTML, top, x,y,w,h, ts}; TTL 12 ч.
  Размер ~673 КБ.
- При старте скрипт читает запись (если свежая) в sdSavedHomeSnap; sdShowHomeSnap
  при отсутствии sdHomeSnap парсит html в div и берёт firstElementChild, затем как обычно.
- Проверено: дом → search (сохранено 673648 симв.) → Page.reload → close панели →
  клик «Главная»: снимок из localStorage на 77 мс (React готов только на 3866 мс),
  снят на 4132 мс. Т.е. после перезапуска первый заход на Главную тоже мгновенный.

## 1.83 — откат CV на playlist/album-страницах (v1.82 не дал выигрыша)

- Пробовал `content-visibility:auto` на section[data-testid="playlist-page"|"album-page"]:
  Медиатека 1694 мс (было 1499–1606) — без выигрыша; плейлист 1378 (до 1655) — спорно;
  A/B на разных страницах: альбом без CV 1122, плейлист с CV 1547 — не сравнить.
- Откатил CSS-блок v1.82. Оставил CV только на полках Главной (там честный A/B 1300 vs 1608).

## 1.81 — snapshot-кэш для карточек /album/… и /playlist/…

- sdPageSnaps: map path → snapshot (до 3, вытеснение старых). Capture при уходе
  (history-хук), show при возврате — слой #sd-page-snap.
- Готовность: main [data-testid="album-page" | "playlist-page"] + tracklist-row > 0.
  Capture только для этих путей (sdIsCardPath) и при наличии строк.
- Проверено: дом → плейлист (первый заход 1655 мс) → дом (pages:["/playlist/0P72…"]) →
  тот же плейлист: слой на 133 мс, ready 134, снят на 1534 мс.
  __sdSnapDbg показывает pages.

## 1.80 — snapshot и для «Медиатеки» (/collection/tracks)

- Замер: Поиск открывается 433 мс, Медиатека — 1456 мс (её и добавил).
- sdLibSnap: capture при уходе с /collection/tracks, show при возврате (history-хук v1.78),
  слой #sd-lib-snap. Готовность: main [data-testid="playlist-page"] + есть
  [data-testid="tracklist-row"] (без условия про placeholder — он остаётся в DOM:
  2 шт. с высотами 0 и 29064, из-за него первый вариант не сохранял снимок).
- Проверено: первый заход 1606 мс → домой (lib:true) → второй заход:
  слой на 163 мс, ready 164, снят на 1239 мс. __sdSnapDbg теперь показывает и lib.

## 1.79 — убраны layout-forcing innerText из периодических функций

- Профиль простоя показал isErrPage/check (innerText каждые 2 с по всему DOM),
  npvUpdate (innerText у бара), seeAll (innerText у кнопок) и детект рекламы
  (barNode.innerText каждую 1 с) — все они форсили layout.
- Заменил на `textContent` (не форсит layout): isErrPage, check, «Играет здесь»,
  seeAll, barText для рекламы. Проверено: детектор ошибок работает (на /search
  после подмены textContent появился оверлей, после восстановления исчез;
  на / — редирект на /search).
- Idle 5 с: ScriptDuration 0.442→0.307–0.32 с; Task 1.05–1.32 (шумит от фоновых
  анимаций/прогресса), RecalcStyle 0.018–0.089.

## 1.78 — snapshot также при уходе в карточку и возврате «Назад»

- Обёрнуты history.pushState/replaceState + слушатель window popstate → sdOnHistChange:
  уход с '/' → sdCaptureHomeSnap(true); возврат на '/' → sdShowHomeSnap(true).
  Функциям добавлен параметр force — после смены URL проверка pathname иначе выходила.
- Spotify-роутер сам оборачивает history после нас (текущий history.pushState — его минифиц.
  функция), но наша обёртка остаётся в цепочке: после клика по карточке __sdSnapDbg.hist
  обновился, has стал true — снимок сохранён.
- Тест: Главная → клик по плейлисту (pushState) → has:true → history.back() →
  снимок показан (2686 мс после back — путь тоже сменился только тогда, страница
  плейлиста ещё рендерилась), снят на 3344 мс.
- __sdSnapDbg теперь возвращает и hist.

## 1.77 — мгновенный возврат на Главную: snapshot-слой поверх скелетонов

- При уходе с Главной по нашим вкладкам (Поиск/Медиатека) сохраняется deep-клон
  скролл-контейнера (main.parentElement.parentElement, overflowY scroll) + scrollTop
  + rect main (клон 18 мс, вставка 2 мс).
- При клике «Главная» до SPA-перехода: fixed-слой #sd-home-snap (z 400, pointer-events:none,
  ровно по rect main) с клоном — пользователь сразу видит прошлую Главную, а не скелетоны.
- Снятие: setInterval 80 мс — pathname '/', есть main [data-testid="home-page"],
  нет [data-testid="skeleton-shortcut"], в textContent есть «Слушаем дальше»; либо 6 c.
- Замеры: snapshot появляется 40–52 мс после клика; React готов 1539–1725 мс;
  слой снимается 1816–1929 мс. (Иногда React успевает к 300 мс — тогда снимок сразу снимается.)
- window.__sdSnapDbg() — отладочный хук {has, layer, x}.
- Осторожно: снимок — только визуал (pointer-events:none); интерактивен реальный слой.

## 1.76 — долгая загрузка Главной: content-visibility + дешёвый markActive

- Замер перехода Поиск→Главная: до 1845–2448 мс (innerText-поллинг), long tasks
  377,1285,97,389… мс; новых сетевых ресурсов 0 → тормозит React-рендер, не сеть.
  Профиль: чанк 254 (skeleton/shimmer) 307 мс self, vendor ~371, наша markActive 63 мс
  + getBoundingClientRect 89 (из-за innerText).
- `custom.css`: `main section[data-testid="component-shelf"] { content-visibility:auto;
  contain-intrinsic-size:auto 300px }` — полки вне экрана не верстаются/рисуются.
  A/B (одинаковый textContent-поллинг): CV ON 1300 мс vs OFF 1608 мс (−19%).
  После установки: 1486–1586 мс. Скролл-контейнер: scrollHeight 3727 → 16526 после
  прокрутки вниз — секции отрисовываются, догрузка работает.
- markActive: textContent вместо innerText (не форсит layout), чипы сканируются один раз
  до успеха (сбрасывается при смене пути), classList.toggle только при изменении.
  В профиле перехода markActive пропал из топа (было 63 мс/3 с).
- Проверено: отключение всех CSS-анимаций не ускоряет (1373 vs 1418 мс);
  116 «running» анимаций — одноразовые fade стрелок карусели, не трогаем.
- ОСТАЁТСЯ: long tasks 882/497 мс — React-рендер карточек Spotify; цель активна.
- Раунд 2 (разбор стоимости перехода): Task 1.575 с = Script 1.091 + RecalcStyle
  0.374 (106 пересчётов) + Layout 0.053. Отключение :has через CSSOM — Recalc 0.374→0.241,
  Script не меняется (1.085), но 129 правил с :has в основном Spotify-шные.
  display:none на все полки → hit 1138 мс (против ~1300–1500) — значит React-создание
  карточек (~1.1 с) главное; скрывать контент нельзя. Скриншот при CV: видимые карточки
  с картинками; счётчик «visible images» обманывает из-за пропущенных CV-секций.

## 1.75 — оптимизация под 60 Гц и энергосбережение (low_power снова включён)

- Энергосбережение возвращено: `settings put global low_power 1` → mSettingBatterySaverEnabled=true.
- CSS: убран `background-attachment: fixed` (градиент не перерисовывается при скролле),
  уменьшен blur тени nav (24px→12px), убран `filter: drop-shadow` у активной иконки,
  отключён `scroll-behavior: smooth` (auto).
- JS: markActive 800→1200 мс, npvUpdate 700→1200 мс; тяжёлый проход querySelectorAll
  «Показать все» теперь раз в 4 тика (≈4.8 с). visibility-guard оставлен.
- Замер под включённым энергосбережением: тап по «Медиатеке» pointerdown→up 21 мс,
  up→click 29 мс; path сразу /collection/tracks; страница отрисовалась.
  (До оптимизации под савером up→click был 101 мс.)
- Напоминание: при 16% заряда савер может включаться снова сам — проверять
  `settings get global low_power`.

## 1.74 — скорость: вкладки без перезагрузки (SPA), разгрузка интервалов

### Заметка: «задержки при кликах» 24.12 вечером — режим энергосбережения

- Замер CDP touch на карточке: pointerdown→pointerup 22 мс, click через 101 мс;
  CPU-профиль 5.9 с: busy ~4–5%, long tasks 0 — JS/наши интервалы не причина.
- Причина на телефоне: `low_power=1`, `mSettingBatterySaverEnabled=true` (батарея 16%),
  экран 60 Гц вместо 120. Выключено: `adb shell settings put global low_power 0`
  (проверено: mSettingBatterySaverEnabled=false) → pointerup→click 4 мс, переход по
  «Главной» сразу. Если заряд снова упадёт, One UI может опять включить экономию энергии
  (Настройки → Уход за устройством → Батарея → Экономия энергии) — тогда задержки вернутся.
- `peak_refresh_rate/min_refresh_rate` 120 не переключили режим Samsung (остался 60 Гц),
  настройки удалены.

- Нижние вкладки «Поиск» и «Медиатека» теперь без полной навигации:
  `history.pushState({}, '', '/search' | '/collection/tracks')` +
  `window.dispatchEvent(new PopStateEvent('popstate'))`; markActive через 60/500 мс.
  Раньше были `location.href` (полная загрузка — секунды).
- Проверено: клик «Медиатека» — 19 мс, «Поиск» — 8 мс; path меняется сразу;
  контент переключился (search: hasSearch true / hasLib false), active-вкладка обновляется,
  main 768×1326, scrollWidth 800. (Раньше SPA ломал layout из-за zoom 1.1 — теперь zoom убран.)
- Разгрузка: npvUpdate 500→700 мс, markActive 700→800 мс, обе функции пропускают работу
  при `document.visibilityState === 'hidden'`.

## 1.73 — шапка/главный экран были шире экрана: убран html zoom 1.1

- Причина: `html { zoom:1.1 }` растягивал layout до 880 CSS при visualViewport 800 →
  шапка и nav (100vw=880) обрезались справа (аватар/«Медиатека»), main 845,
  documentElement.scrollWidth 893 → горизонтальный ползунок.
- Фикс: убран `zoom:1.1`; добавлен `html { overflow-x:hidden !important }`
  (раньше hidden был только у body).
- Проверено v1.73: innerWidth 800, visualViewport 800, clientWidth 800, scrollWidth 800,
  body 800, header [0,0,800×72], nav [0,1495,800×64], main 768, zoom 1,
  аватар 744..780 — всё внутри экрана. Скриншот Главной чистый.

## 1.72 — отзывчивость/тактильность интерфейса

- `touch-action: manipulation` на button/a/[role=button]; `scroll-behavior: smooth`,
  `-webkit-overflow-scrolling: touch`, `overscroll-behavior: contain` для main/скроллеров.
- Нажатия: `#sd-bottom-nav button:active { scale .88; opacity .75 }`, чипы scale .94,
  main a/button opacity .72, кнопки плеера scale .92; transitions .1–.18s.
- `user-select: none` для nav и чипов; активная вкладка — лёгкий drop-shadow на svg.
- Типографика через clamp: main h2 `clamp(17px, 2.3vw, 20px)` (стало 18.4px),
  приветствие `clamp(19px, 2.6vw, 22px)` (20.8px при 800 CSS).
- `@media (prefers-reduced-motion: reduce)` — transition/animation 0.01ms.
- Проверено computed: nav transition color .18s/transform .12s/opacity .12s,
  chip transform .12s, bar transform .1s, touchAction manipulation.

## 1.71 — Figma-визуал: выбранный чип зелёный

- CSS: `button[data-encore-id="chip"][aria-checked="true"] span[class*="legacy-chip__inner"]`
  → background #1ed760, color #04150b, border-radius 999px (у невыбранных — как было).
- Проверено: чип «Все» стал rgb(30,215,96) с тёмным текстом rgb(4,21,11);
  Главная после установки: чипы, секции «Любимые исполнители», «Слушаем дальше?», «Недавние».

## 1.70 — детектор ошибок Spotify + авто-ретрай + ручная кнопка «Повторить»

- Детектор `isErrPage()`: document.readyState complete, innerText <= 400 и совпадает с
  upstream request timeout / 502/503/504 / Gateway Timeout / Service Unavailable.
- При ошибке: html.sd-error (CSS прячет #sd-bottom-nav и #sd-home-header), оверлей
  #sd-error-overlay (чёрный, по центру): «Spotify временно недоступен», строка
  «Сервер Spotify не ответил. Пробую снова через N с…», кнопка «Повторить».
- Авто-ретрай: таймер 15 c с обратным отсчётом (setInterval 500 ms). По истечении:
  путь `/` → location.replace('/search') (и сразу при первом обнаружении 504 на `/`,
  guard sd504r); другой путь → location.reload().
- Ручной ретрай: клик по кнопке → doRetry() сразу.
- После успешной загрузки (innerText > 200) — hideErr(), сброс sd504r и sdRetryN.
- Проверено (подмена body.innerText = 'upstream request timeout'): overlay есть,
  sub «…через 14 с…», кнопка есть, nav display none, header none.
  После разблокировки: оверлей снят (ui-v170-error-overlay-awake.png), клик «Повторить»
  → /search перезагрузился, overlay исчез, avatar:true, трек играет.

## 1.69 — «забаговалось»: 504 Spotify на `/` + ложный офлайн-баннер

- 24.12.2026 днём приложение выглядело сломанным (обрезанная шапка, пустой экран):
  document-навигация на https://open.spotify.com/ отдавала 504 text/plain «upstream request timeout»
  от envoy, при этом fetch('/') = 200 (HTML), /search document = 200.
  Обошёл: при тексте «upstream request timeout» на пути `/` скрипт делает
  location.replace('https://open.spotify.com/search') (sessionStorage sd504r), затем SPA-клик
  «Главная» открывает `/` уже без document-запроса. Проверено: после установки v1.69
  сам ушёл на /search, загрузился, клик «Главная» → path / с контентом.
- navigator.onLine при VPN бывал false при рабочей сети → баннер «Нет сети» показывался ложно.
  Теперь offlineUpdate сначала делает fetch(location.origin + '/favicon.ico?sdping=...'),
  баннер только если запрос реально не прошёл (таймаут 3.5 c); online-событие тоже пробует.
  Проверено: online:true, banner display none, scale 0.48, vh 1588.
- Также включена и спарена беспроводная отладка (adb по Wi‑Fi, 192.168.0.100), USB не нужен.

## 1.66–1.68 — пустота под навигацией в Now Playing (высота nav)

- v1.66: в place() при sd-npv-open nav ставился по низу экрана — bottomGap 7.
- v1.67: формула (vh−70)/z → bottomGap 0, но между баром (1478) и nav (1518) осталась
  полоса 40px с просвечивающим контентом.
- v1.68: в npv-режиме nav растянута: top=(vh−110)/z, height=100px CSS (→110 rect) —
  nav [0,1478,880×110], gap до бара 0, bottomGap 0; под баром сразу навигация.

## 1.63–1.65 — нижняя навигация видна и в Now Playing; откат 100dvh

- v1.63: убрано `html.sd-npv-open #sd-bottom-nav { display:none }` — навигация снова
  display:flex в Now Playing.
- v1.64: `#sd-bottom-nav { z-index:2147483647 !important }` (был 2147483646, оверлей
  z-index max перекрывал nav).
- v1.65: убран `min-height:100dvh` — после reload vh 1588 а dvh-грид оставался 1747,
  из-за чего nav уезжал на 1644 ниже экрана, а бар обрезался. Без dvh: vh 1588,
  bar [9,1379,862×99], nav [0,1485,880×70] (display flex, z max) — видны в Now Playing.
- Увы, «пустота снизу» при scale 0.436/vh 1747 (дрейф) снова возможна — dvh-фикс откатан.
- ЗУМ: остаётся. Причина похожа на Chrome shrink-to-fit: `html{zoom:1.1}` делает
  контент 880 CSS > meta-width 800 → scale 0.48×800/880 = 0.436. Ещё не побеждено.

## 1.60–1.62 — вернули «Очередь» и панель устройств

- Причина: `div:has(> aside:not([data-testid="now-playing-bar"])) { display:none }` скрывал ВСЮ
  правую панель, поэтому Очередь/Connect не показывались.
- v1.60: монитор обобщён — следит за `aside:not([data-testid="now-playing-bar"])` и
  `aria-hidden` её предка; при открытии любой панели ставит html.sd-npv-open, вешает
  `.sd-panel-anc` (overflow visible, z-index 100) на предков; CSS-оверлей теперь
  `html.sd-npv-open body div:has(> aside:not([data-testid="now-playing-bar"]))`.
  Проверено: Очередь открылась (10 предков, aside 800×1588), текст «Очередь · Сейчас играет…».
- v1.61: `html.sd-npv-open aside:not([data-testid="now-playing-bar"]) { width:100%; max-width:none; flex:1 1 100% }`
  — панель Connect была 315 px, стала 800; очередь была 583 → тоже 800.
  Проверено: «Connect · Этот браузер · KOSHMARJK-PC · Web Player (Chrome)»;
  кнопка «Закрыть» переключает на Now Playing.
- v1.62: `window.__sdPlaceNav = place`; npvUpdate при смене open/close вызывает place()
  (+300/+800ms) — после закрытия npv nav встаёт под бар (1644 после бара 1538).
- ОСТАЁТСЯ: скачки scale/высоты при переходах (grid остаётся 1747 после закрытия npv,
  vh 1588) — zoom/дрейф ещё не побеждён; в v1.62 после close main 1503, бар 1538.

## 1.59 — настоящий фикс пустоты снизу: grid на 100dvh (относительные единицы)

- Проблема была не в масштабе: при vh 1747–1773 (scale 0.436) grid оставался высотой 1588,
  бар заканчивался на 1478/1637, а под nav оставалась пустота.
- Фикс в `custom.css`: `div:has(> div > .main-view-container) { min-height: 100dvh !important }`
  — grid растягивается на видимую высоту; row now-playing-bar / main тянутся; nav в `place()`
  привязан к бару.
- Проверено v1.59 после установки (vh 1773, scale 0.43): grid [0,0,880,1747], main 1503,
  bar [9,1538,862×99], nav [7,1644,880×70] — внизу контент, пустоты нет.
- Ширины по-прежнему относительные: main 100%, header/nav 100vw (без px-капов).

## 1.58 — рекламный режим: полное выключение звука рекламы

- Пустота снизу: после моего CDP-теста `Emulation.setPageScaleFactor(0.9)` масштаб остался
  0.43 (вместо начального 0.48) → vh 1773; nav уже был привязан к бару (1485), а внизу
  оставалось 218px пустоты. Сбросил масштаб на 0.48 → vh 1588, nav 1485, бар до 1478 —
  пустота ушла (после reload/установки масштаб возвращается к initial-scale 0.480).
- Рекламный режим (JS-монитор `playbackMonitorScript`): isAd = в now-playing bar есть
  текст «Объявление». При рекламе, если mute-кнопка в состоянии «Выключить звук» —
  кликаем её и ставим `window.__spotifyAdMuted = true`. После рекламы, если мы сами
  мьютили и кнопка теперь «Включить звук» — кликаем обратно. Чужой mute не трогаем.
  В state добавлено поле isAd.
- Проверено симуляцией: вставили в бар прозрачный span «Объявление» → через тик
  монитора `__spotifyAdMuted=true`, aria-label кнопки «Включить звук» (звук выключен);
  после удаления → `__spotifyAdMuted=false`, «Выключить звук» (звук вернулся).
  На реальной рекламной паузе пока не проверялось.

## 1.55–1.57 — баг «дыра под плеером»: nav привязан к бару

- Симптом (скрин ui-bug-now.png): после изменения масштаба vh стал 1772 вместо 1588;
  nav, считавшийся от visualViewport, уехал на 1669, бар кончался на 1478 → провал 191px.
  main при этом был y=-202 (внутренний скролл).
- v1.55: пробовали `maximum-scale=1.0, user-scalable=no` — innerWidth стал 800, всё съехало
  на 40px влево; откачено в v1.56 к `maximum-scale=3.0, user-scalable=yes`.
- v1.57 (фикс): `place()` всегда ставит nav на `(barRect.bottom + 7) / zoom`; формула от
  visualViewport — только fallback если бара нет.
  Проверено: normal vh 1588 navY 1485 (barBottom 1478); Emulation.setPageScaleFactor(0.9)
  → vh 847, navY всё равно 1485 (top 1349.92px) — привязан к бару.

## 1.54 — полная адаптивная ширина (100% / 100vw) + найден корень обрезки

- Причина обрезки слева на широкой ширине: мы скрывали `nav`, но не её обёртку
  `div.nWqHVdNL4CdxyvxYNFI8` (left-sidebar) — она оставалась 79×1344 с чёрным фоном и
  z-index 4 и перекрывала левую полосу контента (в точке (70,y) был этот div, а не h2).
  Фикс: `div:has(> nav) { display:none !important; }` — после него full width чистый.
- Убраны фиксированные px-капы: `main { width:100%; max-width:none; margin:0 }`,
  `#sd-home-header { width:100vw }`, `#sd-bottom-nav { width:100vw }` — адаптивно под
  любую ширину устройства. Шрифты/высоты остались в px.
- Проверено v1.54 (после перезагрузки и закрытия npv): innerWidth 893, main [18,26,845×1344],
  hdr [7,0,880×79], nav [7,1485,880×70], h2 x=62, navwrap display:none.
  Home: 4 колонки карточек, плитки 2 колонки, ничего не обрезано. Search: main [18,70,845×1300],
  2 большие колонки карточек — ок. Поля-пустоты по краям ушли.

## 1.52–1.53 — рабочая ширина 510 + фиксы «пустот» (промежуточный этап)

- v1.51 (viewport 440) провалилась: innerWidth оставался 893 (min-width контента), а
  visualViewport 440 → всё огромное и обрезанное. Откат `DESKTOP_WIDTH` 800 в v1.52.
- v1.52: `html.sd-npv-open #sd-home-header { display:none }` — шапка «Доброй ночи» больше
  не наезжает на полноэкранный Now Playing.
- Подбор ширины CDP-ом с reload: 440/480/500/510 работают (main 528/550/561, без обрезки),
  520 ломается (main [548,26,572×416]) и 845 обрезает контент слева (scrollX=0 — не скролл).
- v1.53: main max-width 380 → **510**, `#sd-home-header` и `#sd-bottom-nav` тоже 510.
  Итог: main [160,26,561×1344], hdr [166,0,561×79], nav [166,1485,561×70], h2 x=204 —
  контент стал заметно шире (было 418), поля уменьшились.
- Now Playing при 510: npv [0,0,800×1588], шапка скрыта, бар 862×99.

## 1.51 — пересборка раскладки под полную ширину (отклонено)

- Причина узости: при viewport 800 CSS и `main{max-width:380}` контент занимал ~половину.
- Решение: `DESKTOP_WIDTH` 800 → **440** (meta viewport `width=440, initial-scale=0.93…`),
  т.е. CSS-viewport как Figma-фрейм 440×956; при `html{zoom:1.1}` innerWidth станет ~484,
  и тот же контент (main 380→max-width:none) займёт почти всю ширину.
  `#sd-home-header` и `#sd-bottom-nav` — `width:100vw`.
- Это меняет CSS-брейкпоинты Spotify (440 < 800): возможны другие классы/медиа-запросы —
  после установки надо проверить и доправить селекторы. Пока НЕ проверялось на устройстве.

## 1.48–1.50 — почему узко по центру: эксперименты с шириной (откат к 380)

- Узость из-за `main { max-width:380px; margin:auto }` (эмуляция Figma-фрейма 440×956),
  header/nav тоже 380. На экране 880 CSS это ~половина ширины.
- Пробовали снять max-width: main 845, hdr/nav 880 → после чистого reload контент
  обрезан слева («ушаем дальше?», «ONSTER»), h2 x=62 — внутренний баг вёрстки Spotify
  на широкой ширине.
- Пробовали 520: после закрытия Now Playing main стал [548,26,572×416], экран перекошен,
  огромные пустоты, nav уехал. Не годится.
- Откатили к 380 (v1.50, versionCode 51): main [231,26,418×1344], hdr/nav 418,
  h2 x=275 «Слушаем дальше?» — как в рабочих v1.44–1.47.

## 1.46–1.47 — центральные элементы Home как в Figma-референсе

- Шорткаты: снова 2 колонки (grid-template-columns: 1fr 1fr), показываем 6 плиток
  (nth-child(n+7) display:none), расположение 2×3 — как «Trending Hits / Stranger Things…»
  в референсе. Замер: grid [275,240,330×176], cols «146px 146px», видимых 6.
- Названия плиток: p → font-size 11px, white-space nowrap, overflow hidden,
  text-overflow ellipsis, max-width 97px. Проверка: Hatsune Miku 70/70, Любимые треки 85/85,
  Gd songs (2) 63/63, Ironmouse 55/55, SQWOZ BAB 66/66 — целиком; «капустные девочки»
  97/101 — с «…». (Раньше при 14px названия переносились/резались.)
- Крупные карточки секций остались 2 колонки (169px), заголовки 20px без обрезки.
- Шапка/приветствие не менялись (пользователь: главное — центральные элементы).

## 1.44–1.45 — доделан Home

- На главной (`html.sd-home`, ставится в markActive при location.pathname === '/') скрыта
  десктопная строка `[data-testid="global-nav-bar"]`; `main { padding-top:84px }`.
- Инжектится fixed-шапка `#sd-home-header` (380×72 CSS → 418×79): слева
  «Доброе утро/Добрый день/Добрый вечер/Доброй ночи» по локальному времени, справа круглый
  аватар с инициалом из `[data-testid="user-widget-link"]` (сейчас «K»). Раньше аватар
  был на x=818 за экраном.
- Строка чипов фильтров (`carousel-scroller` с текстом «Аудиокниги») получает zoom 0.88
  только через JS (остальные карусели не трогаем): scrollWidth=clientWidth=359, все
  «Все / Музыка / Подкасты / Аудиокниги» влезают; карточки снова 169px → 2 колонки.
- Проверено на v1.45 после закрытия npv: open:false, greet «Доброй ночи», hdr [238,0,418×79],
  sc [[359,359,.88],[1853,380,'']], cardW 169, вкладка home активна.

## 1.42–1.43 — полировка после редизайна

- `main h2 { font-size:20px !important }` + JS-скрытие кнопок «Показать все» в main
  (цикл в npv-мониторе): заголовки больше не обрезаются — clientWidth == scrollWidth
  («Слушаем дальше?» 172, «Любимые исполнители» 214, «Недавние» 92).
- JS-скрытие зелёной строки «Играет здесь: <устройство>» (прямой ребёнок
  now-playing-bar) — бар стал 99px вместо 132, без обрезанной зелёной плашки.
- Подсветка активной вкладки нижней навигации (класс .active по location.pathname,
  markActive каждые 700мс): на главной белая «Главная».
- Проверено на v1.43: домашняя после закрытия npv — заголовки полные, seeAll display:none,
  barH 99, navActive home; открытие npv по-прежнему даёт оверлей [0,0,800×1588] с баром поверх.

## 1.41 — управление поверх полноэкранного Now Playing

- Причина, почему бар пропадал: предки npv и бар имели одинаковый z-index 2147483647,
  а правый столбец в DOM позже → он рисовался сверху. Теперь предки npv `z-index:100`,
  обёртка бара и сам `[data-testid="now-playing-bar"]` — `z-index:200; position:relative`.
- Проверено: при `sd-npv-open` бар [9,1346,862×132] виден, `elementFromPoint(420,1412)`
  внутри бара (`inBar:true`) — кнопки play/next/volume доступны прямо в Now Playing.

## 1.40 — полноэкранный Now Playing

- JS-монитор (document-start, интервал 500мс): ищет `[data-npv-root="true"]` и его предка
  `[aria-hidden]`. Если `aria-hidden="false"` (штатный «Экран „Сейчас играет“» открыт) —
  вычисляет `--sd-npv-l/t` (компенсация transform-предка правой колонки; x=871, y=70,
  делим на zoom 1.1) и `--sd-npv-w/h` (visualViewport / zoom) и ставит `html.sd-npv-open`.
  При закрытии (aria-hidden=true) класс снимается — main возвращается.
- CSS `html.sd-npv-open`: обёртка `body div:has(> aside [data-npv-root="true"])` →
  `display:flex; position:fixed; left:var(--sd-npv-l); top:var(--sd-npv-t); width:var(--sd-npv-w); height:var(--sd-npv-h); z-index:max`;
  всем div-предкам npv — `overflow:visible; z-index:max`; скрыты main/main-view-container/
  .BPRPH…/нижняя навигация.
- Узел НЕ переносится в documentElement (перенос ломал React-делегирование — кнопки
  внутри npv переставали работать). Вместо этого только CSS + компенсация координат.
- Проверено: открытие → npv [0,0,800×1588], main скрыт; «Скрыть экран» → cls false,
  main [418×1267] вернулся; повторный клик по бару → снова 800×1588.
- Ограничение: в полноэкранном npv нижний now-playing bar перекрыт (управление — только
  кнопками самого npv / закрыть и пользоваться баром). Поднять бар через z-index не вышло.

## 1.37–1.39 — мобильный редизайн по Figma «Spotify Music App»

- `custom.css`: grid-колонки `0px minmax(0,1fr) 0px`; `nav` и правая `aside`-обёртка скрыты;
  `main { max-width:380px; margin:auto }` → лента ровно в 2 колонки (как в референсе);
  фоновый радиальный градиент `#113d2c → #000`; `grid { padding-bottom:100px }`.
- В `desktopDocumentStartScript` инжектится нижняя таб-панель `#sd-bottom-nav`
  (Главная / Поиск / Медиатека, SVG-иконки), фиксированная по центру 380×64 CSS.
  Позиция по `visualViewport.height / zoom − 94` (т.к. `html{zoom:1.1}`, а 100vh=2341 при
  видимых 1588) + подъём на 30px над системной gesture-полосой.
- Главная: клик по `button[aria-label="Главная"]` (SPA). Поиск: полная навигация
  `/search`; Медиатека: `/collection/tracks` (SPA-переход на /search оставлял внутренний
  layout сдвинутым и обрезанным слева; после полной загрузки всё ровно).
- Проверено: v1.39 → Поиск открыл «Все остальное» (2 колонки цветных карточек), Главная →
  path `/`, «Слушаем дальше?». Вкладки видны и кликабельны.
- Замечено: после перехода на главную Spotify запустил рекламу (0:30, бесплатный аккаунт);
  при reload воспроизведение иногда продолжается само, иногда встаёт на паузу.
- Не сделано (следующий шаг): полноэкранный Now Playing. Штатный «Экран „Сейчас играет“»
  открывается в правом aside `[data-npv-root="true"]` (мы его скрыли). Если перенести
  обёртку в documentElement и fixed-стилями развернуть — получается полноэкранная
  обложка/текст, но это отдельная большая доработка.

## 1.34–1.36 — сценарий работает и когда приложение закрыто (холодный старт)

- Проверка force-stop → broadcast play: ресивер просыпается (новый pid), но Android блокирует
  запуск Activity из фона: `ActivityTaskManager: Background activity launch blocked! … BAL_BLOCK`,
  `START … MainActivity … result code=102`, `MainActivity … EXITING`.
- Лечение: `SYSTEM_ALERT_WINDOW` в манифесте + appop `allow` (выдан через adb; это разрешение
  «Поверх других окон»). После этого: `START … (BAL_ALLOW_SAW_PERMISSION)`, Activity стартует.
- v1.35 показала вторую проблему: pending-команда забиралась на первом state-сообщении, когда
  `title` ещё пуст (страница грузится) → toggle уходил в пустоту. В v1.36 условие:
  pending выполняется только при `state.title.isNotBlank()`.
- Итог force-stop → broadcast play: 02:14:29 `pending media command=play title=デビルじゃないもん`,
  02:14:30 `runPlayerCommand: play` → `Пауза`, 2:23, AAudio uid 10323/11572 `started`.
- Если переустановить приложение и разрешение слетит:
  `adb shell appops set com.spotify.desktop.mobile SYSTEM_ALERT_WINDOW allow`.

## 1.32–1.33 — Samsung «Режимы и рутины»: управление музыкой из сценариев

- В манифест добавлен статический `<receiver .MediaButtonReceiver>` с
  `android.intent.action.MEDIA_BUTTON` и legacy intent-filter `MUSIC_PLAYER` +
  `APP_MUSIC` у MainActivity — после этого «Spotify Desktop» появился в пикере
  PlayMediaSingleAppPickerActivity (рядом с Яндекс Музыкой, Spotify Premium и т.д.).
- `MediaButtonReceiver`: KEYCODE_MEDIA_PLAY → `play`, PAUSE/STOP → `pause`,
  PLAY_PAUSE/HEADSETHOOK → `toggle`, NEXT → `next`, PREVIOUS → `prev`.
- Если Activity/WebView ещё не готовы — команда кладётся в `PlaybackLink.pendingCommand`,
  receiver поднимает MainActivity (singleTask), после первого state-сообщения монитора
  команда исполняется (задержка 900 мс).
- Доп. action для Tasker/MacroDroid/adb:
  `adb shell am broadcast -n com.spotify.desktop.mobile/.MediaButtonReceiver -a com.spotify.desktop.mobile.MEDIA_COMMAND --es command play`
  (команды: play, pause, toggle, next, prev, stop).
- Проверено через adb-broadcast: play → `Пауза` (AAudio uid 10323/5536 started,
  позиция 2:04→2:10), pause → `Слушать` 2:12, play → `Пауза` 2:13.

## 1.31 — «онлайн-ощущение»: кэш оболочки + офлайн-баннер

- `settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK` — оболочка/ассеты (HTML/CSS/JS,
  иконки) берутся из HTTP-кэша WebView, если есть; онлайн — свежие, когда кэша нет.
- В document-start добавлен offline-баннер: при `navigator.onLine=false` сверху появляется
  зелёная плашка «Нет сети — интерфейс из кэша, музыка недоступна · <последний трек>»;
  при возврате сети скрывается. Монитор сохраняет последний трек в
  `localStorage.spotifyDesktopLast` (`{title, artist}`).
- Проверено через CDP `Network.emulateNetworkConditions offline`: баннер
  rect [9,9,862×36], `display:block`, текст с «デビルじゃないもん»; online → display:none.
  В офлайне Spotify показывает свой экран «Нет интернета», боковые панели остаются из кэша.
- Сами треки без сети не играют (DRM-поток) — это только кэш оболочки/интерфейса.

## 1.29–1.30 — расследование «холодного старта»

- Проверено: если ничего не играет (после force-stop: `Слушать`, カイコ 0:02, dev:[]), toggle
  запускает воспроизведение (~2.4 с → `Пауза`, позиция растёт, AAudio started).
  Выбор другого трека с паузы тоже работает: SPA «Любимые треки» → Play у строки →
  «デビルじゃないもん» с 0:00, AAudio started.
- Воспроизведён «застрявший» случай: после «Обновить» во время игры страница показала
  `play:"Пауза"`, `pos:"-:--"`, `dev:[]`; клики/тоггл не помогали; force-stop→запуск лечил.
- v1.29: пробовали manualReload→recreate() — дало 3 page-target с рассинхроном состояния
  (часть видит Web Player (Chrome), часть нет). Откачено в v1.30 обратно на `webView.reload()`.
  Если «холодный старт» повторяется — нужен точный сценарий (что нажималось до этого).

## 1.28 — перебалансировка раскладки

- Слева: сетка `92px` вместо `72px`, `nav { zoom: 1.2 }` → иконки плейлистов 53 → 63 px.
- Справа: колонка `236px` вместо `280px` + override инлайнового `width:280px` у обёртки
  `div:has(> aside:not([data-testid="now-playing-bar"]))`; aside получил `width:100%`.
  Итог: правая панель 308 → 260 px (вписывается: scrollWidth 236).
- Main 458 → **484 px** (контентные «слайдеры» чуть крупнее; `overflow-x:hidden` держит innerWidth 880).
- Нижний бар: `zoom 1.25` (862×99, +4% к 1.26), левый блок трека уменьшен
  (`now-playing-widget-v2` 150px → фактически 206 px), чтобы кнопкам было просторнее.
- Проверено после установки: innerWidth 880, main 484, aside 260, bar 862×99, navImg 63.

## 1.27 — шапка + плейлисты (shortcuts) на главной

- В `custom.css` добавлено:
  `div:has(> div > div > a [data-testid="shortcut-image"]) { grid-template-columns:1fr; margin-top:42px }`
  и `> :nth-child(n+5) { display:none }`.
- Итог: сетка shortcut-плиток уходит ниже чипов-фильтров (chipBottom 139, gridY 155–191 —
  без наложения), одна вертикальная колонка (336 px), видно только 4 плитки из 8
  (Любимые треки, Hatsune Miku, Gd songs (2), デビルじゃないもん); остальные скрыты.
- Проверено: после установки toggle запустил «デビルじゃないもん» (AAudio uid 10323/16506 started).

## 1.26 — увеличен нижний now-playing bar

- В `custom.css`: `[data-testid="now-playing-bar"] { zoom: 1.2 !important; }` (остальные
  правила из 1.25 сохранены). Высота бара 79 → 95 CSS px, кнопка play/pause 35 → 42 px,
  обложка/шрифты тоже крупнее; скругление 18px сохранено.
- Проверено: zoom 1.2 применён (`barZoom=1.2`), после перезапуска toggle запускает Play,
  AAudio uid 10323/15266 `state:started`, «デビルじゃないもん» играет.

## 1.25 — косметика под телефон

- В `custom.css`: скрыты десктопное промо «Установить приложение» (`a[href="/download"]`),
  `whats-new-feed-button`, `friend-activity-button`; скрыты скроллбары и
  `LayoutResizer__resize-bar`; обложки/плитки скруглены (`card-image`, `shortcut-image`,
  `video-card-image` — 12px); now-playing-bar — плавающий скруглённый (18px); фон #050505;
  остаётся `html { zoom: 1.1; }`.
- Проверено: `innerWidth=880`, scrollWidth=880, zoom 1.1, 8 CSS-правил применились,
  аватар на месте; после переустановки toggle снова запускает воспроизведение.

## 1.24 — небольшой zoom + подтверждение фона

- В `custom.css` добавлено `html { zoom: 1.1; }` — чутка крупнее: innerWidth 800→880,
  scrollWidth 880 (overflow нет), main 416→458. После установки v1.24 Play из паузы
  заработал сразу (toggle → 1.6 c → «Пауза», позиция пошла, AAudio uid 10323/11378). 
- **Фон WebView подтверждён на реальном Spotify:** при выключенном экране (`Dozing`) через
  ~45 c и ~105 c аудио uid 10323 `state:started`, медиа-сессия `PLAYING`, треки сами сменились
  「カイコ」→「PPPP」, FGS `isForeground=true`, `PARTIAL_WAKE_LOCK SpotifyDesktop:playback`
  удерживается. (Проверено 01:34–01:36; до этого работало и с экраном, и в фоне.)

## 1.23 — ПОБЕДА: убран X-Requested-With (WebView играет сам)

- **Причина:** Android WebView автоматически добавляет ко всем запросам
  `X-Requested-With: com.spotify.desktop.mobile`. Chrome этого не делает. Spotify Connect
  принимал такие команды (HTTP 200 + ack_id), но не доставлял их нашему плееру → `ack_timeout`:
  локальные pause/next при уже активном WebView работали, а выбор трека/play/transfer — нет.
- **Фикс:** `androidx.webkit` 1.9.0 → **1.18.0**; в `setupWebView()` перед загрузкой:
  `ProfileStore.getInstance().getOrCreateProfile(Profile.DEFAULT_PROFILE_NAME)`
  + `profile.addCustomHeader(CustomHeader("X-Requested-With", "", setOf("*")))`
  + `WebViewCompat.setProfile(webView, Profile.DEFAULT_PROFILE_NAME)` (в 1.18 принимает String-имя).
  Проверено через CDP `Network.requestWillBeSentExtraInfo`: заголовок стал пустым
  (`x-requested-with=`), затем команды заработали.
- **Подтверждено 01:33:** WebView сам играет «テレパシ» 0:19/2:17; AAudio `state:started`
  u/pid 10323/3248; медиа-сессия PLAYING; `Играет здесь` отсутствует (активен сам WebView);
  одна page-target. Т.е. выбор трека/transfer теперь работают без ПК.
- Chrome-фон: после `cmd audio set-ringer-mode NORMAL` и appops Chrome
  (`CONTROL_AUDIO`, `CONTROL_AUDIO_PARTIAL`, `TAKE_AUDIO_FOCUS` = allow) Chrome играл при
  выключенном экране >100 c (`mutedState:none`, PLAYING). Раньше в вибрации Samsung глушил
  Chrome (`mutedState:opControlAudio`).

## Что нового в 1.22 — полный полифилл navigator.mediaSession

- В WebView `navigator.mediaSession` нет; простая заглушка в v1.19 ломала сайт, вероятно из-за
  `new MediaMetadata(...)`. В v1.22 в document-start добавлен полный полифилл: классы
  `MediaMetadata` (title/artist/album/artwork) и `MediaSession` (metadata, playbackState,
  setActionHandler, setPositionState, setMicrophoneActive, add/removeEventListener),
  `navigator.mediaSession` = object. Страница грузится нормально (аватар, плейлисты).
- Проверено при активном ПК: `next` с телефона всё равно не переключает ПК, «Этот браузер»
  в пикере не переводит звук. Главный тест (выбор трека, когда телефон уже активен после
  переключения с ПК) — ещё не сделан (нужно снова переключить с ПК).

## Что нового в 1.21 — шим window.chrome (не помогло)

- В v1.20 у Chrome проверено наличие `window.chrome` (runtime/loadTimes/csi/app) — в WebView его нет.
  Добавили такой же шим в document-start. Страница грузится, `window.chrome` = object, но команды
  по-прежнему не работают: при активном ПК next/клик по треку его не переключают.
- Chrome DevTools сокет `chrome_devtools_remote` найден и доступен по CDP (json/version,
  Target.attachToTarget), но `Runtime.evaluate` в его Spotify-вкладке не отвечает (даже после
  выведения Chrome на передний план) — использовать Chrome как управляемый backend не вышло.

## Что нового в 1.18–1.20 — identity как у Chrome (не помогло)

- Сняли реальные параметры Chrome на телефоне в режиме «Версия для ПК» (локальная
  HTML-страница через `adb reverse`): UA `Mozilla/5.0 (X11; Linux x86_64) … Chrome/159.0.0.0 …`,
  `navigator.platform="Linux armv81"`, `maxTouchPoints=5`, `mediaSession=object`, UA-CH:
  platform Linux, mobile false, x86/64, fullVersion 159.0.8154.112,
  brands [Google Chrome 159, Not/A)Brand 8, Chromium 159].
- В v1.18 identity WebView приведена к этим значениям (вместо Windows Chrome 120 / Win32 / touch 0).
  **Не помогло:** пикер «Этот браузер» с ПК-активным не переключил; при активном ПК
  `next` и клик по треку с телефона не меняли трек на ПК; phone-remote для PC тоже не работает.
- В v1.19 пробовали полифилл `navigator.mediaSession` — страница сломалась
  («Что-то пошло не так. Обнови страницу»), в v1.20 полифилл откачен.
- Осталось: identity Chrome 159/Linux, `mediaSession` в WebView по-прежнему `undefined`.

## Что нового в 1.17 — откат custom.css, починены очередь/правое меню

- **Убран zoom 1.25** (и вместе с ним все активные правила `custom.css`).
- **Возвращена правая панель**: раньше `custom.css` делал
  `aside:not([data-testid="now-playing-bar"]) { display:none }` и `grid-template-columns:72px 1fr 0`
  — из-за этого кнопка «Очередь» и правая панель («Сейчас играет», очередь, «Об исполнителе»)
  не работали: панель была принудительно скрыта. Теперь `aside` снова display:block (280 CSS px),
  main 416 px, `innerWidth=800`, `zoom=1`.
- Проверено: клик по кнопке «Очередь» открывает правую панель «Очередь | Сейчас играет» со
  списком треков. `custom.css` теперь содержит только комментарии-предупреждение.

## Что нового в 1.16 — интерфейс +25%

- В `custom.css` добавлено `html { zoom: 1.25; }` поверх полной ширины (main 696 → 870 CSS,
  innerWidth 800 → 1000). Выглядит крупнее: 3 полные колонки + край 4-й, текст +25%.
- Проверено: `scrollWidth=1000`, now-playing bar 10..990 — вписывается; overflow-элементы —
  это только горизонтальные карусели. Zoom 1.4/1.9 признаны корявыми (подрезка), оставлен 1.25.

## Что нового в 1.14–1.15 — починен вход после смены identity

- **Баг:** при переходе `open.spotify.com → accounts.spotify.com` `shouldOverrideUrlLoading`
  вызывал `applyIdentity(false)` (менял `userAgentString`) прямо посреди навигации — WebView
  отменял запрос (`net::ERR_ABORTED`) и оставался на open.spotify. Из-за этого после очистки
  cookies кнопка «Войти» молча ничего не делала (в логах Sequence: `shouldOverride host=accounts`
  → `applyIdentity(false)` → `onPageStarted host=open.spotify`).
  **Фикс:** при смене identity `shouldOverrideUrlLoading` возвращает `true`, а затем отложенно
  грузит целевой `url` уже с новым UA (`view.post { view.loadUrl(url) }`).
  `onPageStarted` тоже больше не делает `reload()`, а `loadUrl(url)`.
- После очистки cookies OneTrust показывает cookie-баннер, который блокирует клики — нужно
  нажать ACCEPT COOKIES (делали через adb tap). После фикса переход на accounts работает,
  вход по email+паролю (через «Вход с помощью пароля» вместо OTP) прошёл.
- **Итог проверки 23:40:** после перелогина и force-stop/relaunch (одна страница,
  `avatar:true`, `loginBtn:false`) Play всё равно не стартует: `Слушать`/0:24/`dev:[]` 20 с.
  Т.е. проблема Connect (`ack_timeout`) осталась — вход отдельно, воспроизведение отдельно.

## Что нового в 1.13 — точечный `custom.css`

- Добавлен слой точечных CSS-правок: [app/src/main/assets/custom.css](app/src/main/assets/custom.css).
  Он инжектится в `<style id="spotify-desktop-custom-css">` после загрузки `open.spotify.com`
  (`injectCustomCss()` в `onPageFinished`) и переживает React-перерисовки.
- Сейчас в `custom.css`:
  - `aside:not([data-testid="now-playing-bar"]) { display:none }` — убрана бесполезная правая
    панель «Сейчас играет»/биография (280 CSS px);
  - `div:has(> div > .main-view-container) { grid-template-columns: 72px 1fr 0px }` — главная
    колонка забирает освободившееся место (main 416 → 696 px), третий трек оставлен 0px
    под grid-template-areas;
  - `html, body { overflow-x: hidden }` — иначе Chromium расширял layout viewport до 1072
    и всё визуально мельчало. После этого `innerWidth=800`, `scrollWidth=800`.
- Итог: слева иконный рейл 72 px, main 696 px (4 карточки в ряд), правой панели нет;
  глобальный масштаб по-прежнему `width=800, initial-scale=0.480`, без CSS zoom.
- Как менять дальше: просто редактировать `app/src/main/assets/custom.css` (там есть
  примеры `main h2 { font-size: ... }` и т.п.) и пересобирать; инжект применяется после
  каждой загрузки страницы.

## Что нового в 1.12

- **CSS zoom 1.9 убран** (с ним интерфейс был «корявый»), `document.documentElement.style.zoom = ''`.
- Осталось максимальное увеличение через meta viewport, которое допускает Chromium при нашей
  desktop-identity: **width=800, initial-scale=0.480** (кламп ниже 800 не пускает).
  Это ещё ~+20% к размеру 960 — примерно 2 карточки в ряд, крупные элементы.

## Что нового в 1.10

- **Интерфейс увеличен (это и имелось в виду):** дизайн-ширина 1400 → **960 CSS px**
  (`initial-scale=0.400`): на главной снова **3 карточки в ряд**, крупный текст и кликабельные
  плитки — как в 1.7/1.6. Нижняя нативная панель по-прежнему отсутствует, сверху остаётся
  тонкий бар (Назад/Обновить/Фон). Промежуточные 1100/1400 были ошибочными попытками «поменьше».

## Что нового в 1.9

- **Нижняя нативная панель «Сейчас играет» убрана** из разметки — её кнопки зависели от того же
  Connect-а, что и остальные, и пользы не приносили. Остался стандартный web player.
- (историческая запись) основной интерфейс был уменьшен до 1400 CSS px; в 1.10 возвращено 960.

## Что нового в 1.8

- **Основной интерфейс компактнее:** дизайн-ширина 960 → **1100 CSS px** (`initial-scale=0.349`
  при 384 dp): текст +16% против исходного 1280, но заметно мельче «крупного» 960-варианта —
  влезает 4 карточки в ряд, меньше скролла, удобнее попадать по трекам. С 1100 снова видны
  поиск, кнопка Premium и заголовки; сайдбар остаётся иконным рейлом (после очистки site data
  его состояние сохранено как свёрнутое). 960 при желании можно вернуть константой DESKTOP_WIDTH.

## Что нового в 1.7

- **Нативная панель «Сейчас играет»** под WebView: название трека, исполнитель, время
  `позиция / длительность`, полоса прогресса и кнопки ⏮ ▶/⏸ ⏭. Состояние берётся из JS-моста
  (`PlaybackLink`), команды идут тем же путём, что из уведомления. Тёмная тема Spotify.
- **Верхний бар**: «‹ Назад», «⟳ Обновить» (ручной reload), «Фон» (запрос исключения из
  оптимизации батареи), справа — зелёная/серая точка heartbeat JS-моста.
- **Защита от «залипших кнопок»:**
  - watchdog: если страница `open.spotify.com` >12 с не присылает сообщений моста — она
    перезагружается (в логе `JS bridge stale > 12000ms — reload web player`), не чаще раза
    в 45 с; на login-хостах не срабатывает;
  - после успешного входа (хост `accounts.spotify.com` → `open.spotify.com`) Activity один раз
    пересоздаётся (`recreate()`), чтобы убрать дублирующийся page-target/popup, из-за которого
    состояние страницы «залипало»;
  - команды кнопок получили fallback-селекторы по aria-label (`__spotifyDesktopClick`), а не
    только по `data-testid`; seek не трогает Canvas-видео (только media с duration > 30 с);
  - в manifest добавлено `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; после ручного добавления в
    deviceidle whitelist приложение в фоне не убивалось.
- **Исправлен баг монитора:** на странице есть `<video>` (Canvas-анимация обложки, ~4.5 с) —
  раньше время бралось от него (0:01/0:04), а `playing` считался по `!video.paused`
  (пауза Canvas → ложное «не играет»). Теперь `playing` — по aria-label кнопки play/pause,
  время — из `playback-position`/`playback-duration`, Canvas-видео только fallback.

## Что нового в 1.6

- **Полная desktop-identity.** Кроме строки User-Agent теперь подменяются User-Agent Client Hints:
  `WebSettingsCompat.setUserAgentMetadata` → `navigator.userAgentData` и `Sec-CH-UA-*` отдают
  Windows / Chrome, `mobile=false`. Плюс document-start JS-шимы: `navigator.platform = "Win32"`,
  `maxTouchPoints = 0`, `userAgentData`. Всё это только для `open.spotify.com` / `www.spotify.com`.
  На `accounts.spotify.com` и `challenge.spotify.com` остаются нативные Android WebView UA и UA-CH —
  так вход не ломается. Переключение identity — только для main-frame (iframe больше не сбрасывают режим).
- **Размер интерфейса.** Дизайн-ширина уменьшена 1280 → **960 CSS px** (`initial-scale=0.400` при 384 dp
  ширины экрана): текст стал крупнее примерно на треть (14px: 11.8 → 15.8 device px), сетка — 3 карточки,
  «Моя медиатека» сворачивается в иконный рейл (72 CSS px). Вариант 1100 (0.349) даёт +16% и оставляет
  раскрытый сайдбар с подписями.
- **Фон/уведомление.** Document-start скрипт раз в секунду шлёт в native состояние плеера через
  WebMessageListener: название, исполнитель, позиция, длительность, playing. Сервис обновляет
  `MediaSession` и уведомление с кнопками «Предыдущий / Пауза-Плей / Следующий»; название трека
  теперь видно в строке состояния. Пока `playing=true`, держатся `PARTIAL_WAKE_LOCK` и Wi-Fi lock.
  Activity — `singleTask`, нажатие на уведомление не пересоздаёт WebView.
- **Селекторы трека** под текущий web player: `[data-testid="context-item-link"]` (название) и
  `[data-testid="now-playing-widget-v2-byline"]` (исполнители). Плюс старые fallback-селекторы.
- **Прочее:** `onBackPressed` через `OnBackPressedDispatcher`; статус регионов/входа и cookies не менялись.

## Что внутри

- **Desktop identity** см. выше; UA `Chrome/120 Windows`, UA-CH согласован (Chrome 120, Windows 10, x86).
- **Фоновое воспроизведение** — Foreground Service `BackgroundAudioService` (`mediaPlayback`) с
  `MediaSession` и уведомлением; wake locks поднимаются в ответ на `playing=true` от JS-монитора.
- **Масштаб** — `useWideViewPort`, `loadWithOverviewMode`, инжект meta viewport в `onPageFinished`:
  `width=800, initial-scale=0.480, maximum-scale=3.0, user-scalable=yes`; на странице входа не применяется.
- **Разрешения** — INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS.

## Проверка фона (23.12.2026)

Полноценное локальное воспроизведение Spotify в WebView сейчас не запускается (см. ниже), поэтому
фон проверен прокси-тестом: в странице поднят WebAudio-осциллятор (реальный AAudio нашего uid) и
через мост передан `playing=true` (взят `PARTIAL_WAKE_LOCK SpotifyDesktop:playback`).
После Home → `KEYCODE_SLEEP`: на 25-й и 55-й секунде `AudioPlaybackConfiguration` = `state:started`,
wake lock удерживается, `BackgroundAudioService isForeground=true`. После остановки осциллятора
AAudio стал `stopped`, wake lock отпущен (`REL SpotifyDesktop:playback`). Watchdog проверен
отдельно: после отключения `postMessage` страница перезагрузилась через ~12 с и мост ожил.

Важно: 23.12.2026 в 22:32 система уже останавливала наш `BackgroundAudioService` с сообщением
`Stopping service due to app idle` (после ~17 мин простоя). Приложение добавлено в deviceidle
whitelist (`cmd deviceidle whitelist +com.spotify.desktop.mobile`), кнопка «Фон» в верхнем баре
открывает системный запрос на отключение оптимизации батареи. Повторная проверка с whitelist
пройдена (см. выше).

## Воспроизведение: текущий статус (23.12.2026)

В ходе проверки на Samsung SM-A556E (Android 17, System WebView 159.0.8154.107) выяснилось:

- **Аудио-стек WebView исправен.** EME есть: `requestMediaKeySystemAccess('com.widevine.alpha')` →
  SUPPORTED; MSE AAC/Opus поддержаны; `MediaDrmBridge` создаётся. WebAudio-осциллятор даёт активный
  AAudio в `dumpsys audio`. В 21:27 WebView уже реально играл ~25 секунд (AAudio + requestAudioFocus от
  uid приложения). `navigator.mediaSession` в WebView отсутствует — поэтому монитор состояния сделан
  через DOM.
- **Проблема в Spotify Connect, а не в обёртке.** При активном Spotify desktop на ПК телефон получает
  cluster-обновления (`Играет здесь: KOSHMARJK-PC`, трек/позиция меняются — Dealer push жив).
  Но команды, адресованные Web Player-устройству телефона: `resume`, `play`, `transfer` (выбор
  «Этот браузер» в пикере) — получают HTTP 200 + `ack_id`, а через 30 с в `melody` уходит
  `jssdk_connect_command … result:"ack_timeout"`; входящего ack/cluster с новым
  `active_device_id` нет, `active_device_id` остаётся ПК (или пропадает). Это одинаково для v1.5 и v1.6.
- **После закрытия ПК** сервер отдаёт «осиротевшее» состояние: `active_device_id` отсутствует,
  `player_state.is_playing=true` от ПК, timestamp кластера не меняется; UI показывает «Слушать»/0:00,
  клик уходит в self-resume и снова ack_timeout. Это тоже не лечится кликом «Слушать».
- **Доп. сигнал:** `api.spotify.com` с токеном страницы отвечает `429 API rate limit exceeded`
  (Retry-After 28–49 с) — не доказано, что связано.

**Что попробовать дальше:** перелогин / очистка site data для `open.spotify.com` (выйти — войти снова,
VPN включён); проверить тот же аккаунт в обычном Chrome на ПК; дождаться сброса 429 и повторить
`GET /me/player/devices` / `PUT /me/player`; после релогина заново выбрать «Этот браузер» в пикере.
Обходного пути в самой обёртке на момент документа не найдено: сервер не доставляет команды этому
Web Player-устройству (self-команды phone→phone безупречны; PC→phone через транспорт страницы получил
200+ack, но, возможно, сервер считал его невалидным из-за чужого `from`).

**После перелогина (23.12.2026, ~22:30–23:05):** вход по паролю прошёл; в обычном Chrome на телефоне
(тот же аккаунт) после перелогина музыка заиграла. Управление из Chrome работало, но с задержками:
pause/next/play срабатывали через ~1–10 с, затем снова начались `ack_timeout` — клик по кнопке
доходит до обработчика, но состояние не меняется. WebView-плеер локально после 21:27 так и не
заиграл. После входа в WebView было два page-target; force-stop + перезапуск оставил один,
и WebView снова стал показывать активный Chrome. Принудительный перезапуск приложения лечит
залипшее состояние (поэтому в 1.7 добавлено `recreate()` после логина и watchdog).

## Вход в аккаунт
- **Причина, по которой не получается войти (проверено в эмуляторе):** Spotify блокирует IP России и перенаправляет `accounts.spotify.com/login` на `spotify.com/int/why-not-available` («Spotify is currently not available in your country»). Поэтому вход невозможен без VPN.
- Решение: включите **VPN на телефоне** (сервер другой страны), затем в приложении нажмите «Повторить». Приложение показывает понятный экран-подсказку при региональной блокировке.
- Входите **по email/паролю Spotify**, а не через кнопку Google: Google блокирует вход из встроенных WebView («This browser or app may not be secure»).
- Включены cookies и сторонние cookies (`CookieManager`) + открытие OAuth-редиректов в том же WebView.

## Widevine

Ранее считалось, что System WebView не поддерживает Widevine. На этом устройстве (Samsung SM-A556E,
WebView 159) EME/Widevine работает и реальное локальное воспроизведение уже случалось (см. выше);
на других устройствах доступность Widevine в WebView всё ещё не гарантирована.

## Как пересобрать

SDK установлен в `C:\Users\kosta\AppData\Local\Android\Sdk`, Gradle 8.5 — в `C:\Users\kosta\.gradle\gradle-8.5`.

```
cd C:\Users\kosta\AppData\Local\Temp\spotify-desktop-work\build
C:\Users\kosta\.gradle\gradle-8.5\bin\gradle.bat assembleDebug
```
(проект копируется в ASCII-путь, т.к. Gradle на Windows не любит кириллицу в пути;
после правок исходники из проекта синхронизируются в этот staging-каталог).

## Структура
- `app/src/main/AndroidManifest.xml` — манифест и разрешения (+ `launchMode="singleTask"`).
- `app/src/main/java/com/spotify/desktop/mobile/MainActivity.kt` — WebView, desktop identity, UA-CH, viewport, JS-монитор, команды.
- `app/src/main/java/com/spotify/desktop/mobile/BackgroundAudioService.kt` — FGS, MediaSession, уведомление, wake/wifi locks.
- `app/src/main/java/com/spotify/desktop/mobile/PlaybackLink.kt` — снимок состояния плеера и внутрипроцессный мост.
- `app/src/main/res/...` — тема, цвета, иконка.

Исследование воспроизведения и замеры масштаба: `%TEMP%\spotify-desktop-work\reports\`.
