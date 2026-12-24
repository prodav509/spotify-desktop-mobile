<a href="https://github.com/Koshmarjk/spotify-desktop-mobile"><img src="docs/banner.png" alt="Spotify Desktop Mobile — Koshmarjk" width="100%"></a>

# 🔥 Spotify Desktop Mobile — Spotify, каким он должен был быть на Android

**Неофициальная оболочка-«мод» для open.spotify.com: веб-плеер живёт в Android WebView, но выглядит и работает как настоящее мобильное приложение.**
Без рекламного мусора в интерфейсе, с настоящим Now Playing, очередью и устройствами — и с переходами, которые занимают **40–136 мс вместо секунд**.

![Version](https://img.shields.io/badge/version-2.04%20(vc%20105)-1ed760?style=for-the-badge)
![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-WebView-7f52ff?style=for-the-badge&logo=kotlin&logoColor=white)
![Author](https://img.shields.io/badge/author-Koshmarjk-ff69b4?style=for-the-badge)
![License](https://img.shields.io/badge/license-KANC%20v1.0-111111?style=for-the-badge)

> 💚 **Автор: [Koshmarjk](https://github.com/Koshmarjk)** · [Issues](https://github.com/Koshmarjk/spotify-desktop-mobile/issues) · [Releases](https://github.com/Koshmarjk/spotify-desktop-mobile/releases)

---

## 😳 Что это?

Берём официальный Spotify Web Player (`https://open.spotify.com`), заворачиваем его в свой Android WebView и полностью перекраиваем интерфейс под телефон:

- нижняя навигация **Главная / Поиск / Медиатека** вместо десктопных колонок;
- крупные карточки, скруглённые обложки, зелёные чипы, приветствие и аватар в шапке;
- полноэкранный **«Сейчас играет»** с обложкой, текстом и «Об исполнителе»;
- работающие **Очередь** и панель **«Подключиться к устройству»**;
- и главное — **скорость**: никаких перезагрузок страницы при переключении вкладок.

Это не форк Spotify и не взлом: приложение использует твой обычный аккаунт Spotify и официальный веб-плеер.

---

## 📸 Как выглядит

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.jpg" width="230"><br><b>Главная</b></td>
    <td align="center"><img src="docs/screenshots/now-playing.jpg" width="230"><br><b>Сейчас играет</b></td>
    <td align="center"><img src="docs/screenshots/search.jpg" width="230"><br><b>Поиск</b></td>
    <td align="center"><img src="docs/screenshots/library.jpg" width="230"><br><b>Медиатека</b></td>
  </tr>
</table>

### 🎨 Фон медиа-плашки — из обложки играющего трека

<img src="docs/screenshots/media-art.jpg" width="300" alt="Медиа-плашка Samsung с фоном из обложки">

В шторке уведомлений Samsung медиа-плеер теперь берёт artwork из обложки трека: фон, акцент и большая картинка — от текущей песни (v1.92). Обложка тянется из WebView (`cover-art-image`), кладётся в `MediaMetadata` (ART/ART_URI) и `setLargeIcon`.

---

## ⚡ Почему это быстро

| Что было | Что стало |
|---|---|
| Вкладки — полная перезагрузка страницы (секунды) | **SPA-переход 8–19 мс** через `history.pushState` + `popstate` |
| Главная рисуется 1.8–2.4 с, видно скелетоны | **Snapshot-слой: 40–136 мс** — прошлая Главная поверх загрузки |
| После убийства приложения всё грузится заново | **Snapshot в `localStorage`** (TTL 12 ч): Главная 77–136 мс, Медиатека 94–140 мс, плейлист 130 мс после рестарта |
| «Показать все» обрезает заголовки | Скрываются автоматически (и сразу после снятия снимка) |
| Текст-интервалы жрут CPU и форсят layout | `textContent` вместо `innerText`, early-exit, интервалы 1.2–2 с, пропуск при скрытом экране |
| 60 Гц + энергосбережение — дёргалось | Убраны `filter`, `background-attachment:fixed`, огромные blur-тени, smooth-scroll; B9 под 60 Гц и экономию батареи |

Технически:
- **content-visibility: auto** на полках Главной (A/B: 1300 vs 1608 мс);
- **снимки страниц**: клон скролл-контейнера в fixed-слой, пока React рисует; работает для `/`, `/collection/tracks`, `/album/…`, `/playlist/…`, а также при возврате «Назад» из карточки;
- **ready-детект** по `document.body` (чтобы клон-снимок не считался живым DOM), снятие слоя при смене вкладки;
- **ранний CSS** в `document-start` — без FOUC.

> Полные замеры и история — в [docs/CHANGELOG.md](docs/CHANGELOG.md).

---

## 🧩 Что умеет

- 🎵 Полноэкранный **Now Playing**: обложка, текст, «Об исполнителе», кнопки управления.
- 📋 **Очередь** и 📡 **Подключиться к устройству** — полностью рабочие панели.
- 🧭 Нижняя навигация **Главная / Поиск / Медиатека** (SPA, без перезагрузки).
- 🟢 Чипы как в Figma: выбранный — зелёный `#1ed760`, тёмный текст.
- 🔇 **Рекламный режим**: на время рекламы звук полностью выключается штатной кнопкой mute; после рекламы возвращается (если ты сам не был в mute).
- 🛠 **Авто-восстановление после 504**: Spotify иногда отдаёт `upstream request timeout` на `/` → приложение само уходит на `/search`, оттуда SPA-переходом на Главную. Плюс оверлей «Spotify временно недоступен» с кнопкой **«Повторить»** и авто-ретраем через 15 с.
- 📴 **Офлайн-баннер** «Нет сети» — с проверкой реальным `fetch` (не врёт при VPN).
- 🎧 **Медиа-кнопки/уведомление**, команды `MEDIA_COMMAND`, интеграция с Samsung Routines.
- 🤏 **Тактильность**: `:active`-анимации, `touch-action: manipulation`, transition для вкладок, чипов, карточек.
- 🖥 **Устройства и очередь** в тёмной теме.

---

## 📦 Установка

1. Скачай APK из **[Releases →](https://github.com/Koshmarjk/spotify-desktop-mobile/releases/latest)** (файл `spotify-desktop-mobile-v2.04.apk`).
2. На телефоне разреши установку из неизвестных источников и установи APK.
3. Или через ADB:

```bash
adb install -r spotify-desktop-mobile-v2.04.apk
```

- **Android 8.0+** (minSdk 26), package: `com.spotify.desktop.mobile`
- Размер APK ~5.8 МБ, debug-подпись (ставится вручную).
- Нужен обычный аккаунт Spotify (Free). В некоторых регионах может понадобиться VPN (как и для веб-плеера).
- В `app/build.gradle` версия `2.04` (`versionCode 105`).

---

## 🛠 Как это устроено

| Файл | Что делает |
|---|---|
| `app/src/main/java/.../MainActivity.kt` | WebView, `document-start` скрипты (SPA-навигация, снимки, NPC, реклама, ошибки), разрешения, WebMessage-мост |
| `app/src/main/assets/custom.css` | Вся мобильная вёрстка, Figma-цвета, `:active`, CV-оптимизации |
| `.../BackgroundAudioService.kt` | Foreground-сервис и медиа-сессия |
| `.../MediaButtonReceiver.kt`, `PlaybackLink.kt` | Медиа-кнопки, `MEDIA_COMMAND`, состояние для уведомления |
| `docs/` | Баннер, скриншоты, CHANGELOG |

---

## ⚠️ Дисклеймер

- Проект **не аффилирован со Spotify AB** и не является форком Spotify; «Spotify» — товарный знак Spotify AB.
- Это **неофициальная оболочка** для личного использования. Реклама на Free-аккаунте **не блокируется и не обходится** — она воспроизводится; приложение лишь приглушает звук на время рекламы и приводит интерфейс к мобильному виду.
- Правила Spotify (ToS) остаются в силе. Используй только свой аккаунт.
- Автор не несёт ответственности за блокировку аккаунта, потерю данных или иной ущерб.

---

## 👑 Автор

<table>
<tr>
<td width="130"><img src="assets/author-avatar.jpg" width="120" alt="Koshmarjk avatar"></td>
<td valign="top">
<b>Koshmarjk</b> · GitHub: <a href="https://github.com/Koshmarjk">@Koshmarjk</a><br>
Идея, реализация, дизайн и оптимизация — <b>Koshmarjk</b>.<br>
Все исходники, баннер, аватар и скриншоты помечены авторством. Пожалуйста, сохраняй <code>NOTICE</code> и ссылку на оригинал.
</td>
</tr>
</table>

**Хочешь поддержать автора?** Поставь ⭐ звёздочку, расскажи друзьям, создавай полезные Issues/PR — или просто пользуйся с удовольствием 💚

---

## 📄 Лицензия

Код распространяется под **Koshmarjk Attribution–NonCommercial License v1.0** — см. [LICENSE](LICENSE). Коротко:
- личное некоммерческое использование — пожалуйста;
- копируя/форкая/публикуя сборку — **обязательно** указывай автора **Koshmarjk**, сохраняй аватар, баннер, копирайты и ссылку на оригинальный репозиторий;
- продавать/использовать в коммерции без письменного разрешения автора — нельзя;
- выдавать за своё — нельзя.

[NOTICE](NOTICE) · [AUTHORS](AUTHORS.md) · [CHANGELOG](docs/CHANGELOG.md)

---

<p align="center"><i>Сделано с 💚 для тех, кто любит Spotify, но ненавидит, когда он тормозит.</i></p>
