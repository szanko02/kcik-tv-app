# Чеклист функций ReTwitch для переноса в KCIKTV (Kick Android)

> **Источник:** [`reyohoho/ReTwitch-src`](https://github.com/reyohoho/ReTwitch-src) (`0.5.50-beta`, коммит `74a2203`, `2026-11-26`: `Toggles.java` — **226** переключателей + не-тумблерные настройки и подсистемы `SettingsHook.java`, `SettingsScreen.java`, `RecordSettings.java`, `DownloadFolder.java`, `ModUpdate.java`, `PalettePicker.java`, `BottomTabs.java`, `LandingSettings.java`, `AboutPage.java`, `QuickSetup.java` и др.).
>
> **Как пользоваться:** отмечайте нужные пункты галочкой `- [ ]` → `- [x]`, чтобы спланировать следующие задачи для реализации в форке `szanko02/kcik-tv-app`.

## Обозначения статусов

- `[Сделано]` (`- [x]`) — уже реализовано в нашем форке (`kcik-tv-app`).
- `[Уже есть в KCIKTV]` (`- [ ]`) — нативный KCIKTV уже имеет эквивалент (указаны отличия от ReTwitch; галочку можно поставить, если нужна доработка под поведение ReTwitch).
- `[Kick OK]` (`- [ ]`) — реализуемо и полезно перенести в Kick без критических ограничений API.
- `[Сложно / адаптация под Kick]` (`- [ ]`) — реализуемо, но требует серьёзной доработки, фоновых сервисов или адаптации под API/плеер Kick.
- `[Только Twitch]` (`- [ ]`) — специфично исключительно для архитектуры, рекламы, монетизации или внутренних SDK/RN-хуков Twitch (вынесено в отдельный раздел внизу, чтобы ничего из ReTwitch не потерялось).

---

## Сводка по статусам

| Статус | Количество |
| --- | :---: |
| `[Сделано]` | 64 |
| `[Уже есть в KCIKTV]` | 29 |
| `[Kick OK]` | 49 |
| `[Сложно / адаптация под Kick]` | 15 |
| `[Только Twitch]` | 23 |
| **Всего каталогизировано пунктов** | **180** |

*(Примечание: все 226 тумблеров из `Toggles.java` (`0.5.50-beta`) и не-тумблерные настройки и подсистемы из `SettingsHook.java`, `SettingsScreen.java`, `RecordSettings.java`, `DownloadFolder.java`, `ModUpdate.java`, `PalettePicker.java`, `BottomTabs.java`, `LandingSettings.java`, `AboutPage.java`, `QuickSetup.java` и др. сгруппированы в 180 логических пунктов, включая ключевые фичи форка `kcik-tv-app` через релиз `v2.6.11`; в скобках приведены точные имена констант из ReTwitch.)*

---

## 1. Плеер и видео

### Уже реализовано в форке
- [x] `[Сделано]` **Поворот плеера (3 режима) и гарантированный возврат в портрет с чатом** — настройка «Поворот плеера» (`off` / `landscape_flip` / `full_sensor`) в `PlayerOrientationPolicy.kt`, `SettingsPanelManager.kt` и `AppPreferences.kt`, плюс восстановление обычной портретной раскладки с чатом и системных панелей при повороте из fullscreen в `FullscreenToggleManager.kt` и `MobilePlayerActivity.kt` (`v2.6.5`; в ReTwitch вне плеера управляется `HomeOrientation`).
- [x] `[Сделано]` **Буферизированный повтор чата VOD на 15 секунд вперёд** — общий `VodChatReplayBuffer.kt` (`shared.ui.chat`) для мобильного плеера и Android TV (`TvVodChatReplayController.kt`, `TvVodChatPolicy.kt`, `v2.6.11`, устраняет лишний поллинг и скачки сообщений в VOD).
- [x] `[Сделано]` **Исправление перезапуска/обновления VOD и миграция на актуальный Kick VOD/DVR API** — `VodManager.refreshCurrentPlayback()`, `PlaybackRefreshPolicy.kt`, а также переход с устаревших v1/v2 эндпоинтов на `web.kick.com/api/v1/channels/{channelId}/videos` (`LiveStreamsApiService.kt`, `WebChannelVideosResponse.kt`, `ChannelRepository.kt`, `LiveDvrManager.kt`, `v2.6.3`).
- [x] `[Сделано]` **Видео под вырезом камеры (display cutout)** (`PlayerSettings.drawUnderCutout`) — растягивание видео в область чёлки/камеры в ландшафте с защитой оверлеев от выреза + режимы масштабирования (`Fit` / `Zoom` / `Fill`), кнопка на оверлее и щипок двумя пальцами (`VideoCutoutScalingPolicy.kt`, `FullscreenToggleManager.kt`, `PlayerGestureManager.kt`, `SettingsPanelManager.kt`).
- [x] `[Сделано]` **Свободный зум видео (`1x–5x`) с панорамированием** — непрерывное масштабирование щипком до `5.0x` с привязкой к точке касания, перемещение кадра без конфликтов со свайпами чата и мини-плеера, кликабельная плашка масштаба, сброс по двойному тапу/смене канала и настройка `videoPinchToZoomEnabled` (`VideoZoomState.kt`, `VideoZoomController.kt`, `PlayerGestureManager.kt`, `SettingsPanelManager.kt`, `v2.6.3`).
- [x] `[Сделано]` **Режим «Картинка в картинке» (PiP): настройка авто-PiP, ручная кнопка в плеере и чистое видео в окне PiP** (`PIP_CLEAN_VIDEO`) — переключатель авто-PiP (`autoPipEnabled`) в настройках плеера, ручная кнопка на оверлее плеера и в меню видео, синхронное скрытие бокового чата/оверлеев, `sourceRectHint`, `setAutoEnterEnabled` и откат при отказе системы (`PipManager.kt`, `PipStateManager.kt`, `FullscreenToggleManager.kt`, `VideoSettingsDialogManager.kt`, `SettingsPanelManager.kt`, `MobilePlayerActivity.kt`, `v2.6.0–v2.6.1`).
- [x] `[Сделано]` **Свайп для входа/выхода из полного экрана + защита верхней зоны и настройка режима** (`PLAYER_SWIPE_FULLSCREEN`) — в портрете свайп вверх включает fullscreen, в ландшафте свайп вниз выходит с постоянной защитой зоны строки состояния/выреза (`≥48dp`), опцией исключения верхней части экрана (`ignore_top`: верхние `35%`/`120dp`) и полным отключением (`off`) в настройках плеера (`FullscreenSwipeGesturePolicy.kt`, `PlayerGestureManager.kt`, `SettingsPanelManager.kt`, `AppPreferences.kt`).
- [x] `[Сделано]` **Таймер сна** (`TimerSettings`, `TimerController`, `TimerHook`) — пресеты `15–120` мин, ввод часов/минут, продление `+15 мин` и отмена, живой обратный отсчёт, опция «Пауза вместо закрытия приложения» (`sleepTimerActionMode`), плашка таймера на оверлее плеера и доступ из параметров видео и настроек плеера (`SleepTimerPolicy.kt`, `SleepTimerManager.kt`, `dialog_sleep_timer.xml`, `VideoSettingsDialogManager.kt`, `SettingsPanelManager.kt`, `MobilePlayerActivity.kt`).

### Уже есть в KCIKTV (с отличиями)
- [x] `[Сделано]` **Качество видео при запуске отдельно для Wi-Fi и мобильной сети** (`defaultQualityWifi`, `defaultQualityCellular`: Авто / Максимум / 1080p..160p) — `NetworkQualityPolicy.kt`, `AppPreferences.kt`, однократное применение при старте воспроизведения в `PlayerManager.kt` с учётом лимита экономии заряда и ручного выбора в `VideoSettingsDialogManager.kt`, а также селекторы для Wi-Fi и мобильной сети в `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Переключатель «Обычная задержка»** (`NORMAL_LATENCY`: стабильнее на слабой сети, отключает low-latency) — `AppPreferences.normalLatencyEnabled`, `PlayerManager.kt` (`setLiveLowLatencyEnabled(!prefs.normalLatencyEnabled)` и `applyNormalLatencySetting()`) и переключатель в `SettingsPanelManager.kt`.
- [ ] `[Уже есть в KCIKTV]` **Фильтры звука (Android 9+): усиление, басы, верхние частоты, разборчивость голоса, лимитер** (`AUDIO_FILTERS`, `AudioCompressor` boost/bass/treble/voice/limit) — в KCIKTV (`CustomEqDialogManager.kt`, `PlayerManager.kt`, `AudioNrTap.kt`) есть 5 полос EQ (`60/230/910/4000/14000 Hz`) + отдельный слайдер `PreAmp`, жёстко зашитый `Limiter` (`-0.1 dB`) и 6 пресетов RNNoise (включая «Voice Focus»), но нет настраиваемого пользователем порога лимитера и упрощённых тематических ползунков (в ReTwitch `0.5.48-beta` все 5 ползунков имеют шаг `1` дБ/% и диалог точного ввода `SettingsScreen.editLevel`).
- [x] `[Сделано]` **Перезагрузка плеера вручную** (`RefreshSettings`: кнопка на плеере и действие в меню) — действие «Обновить» (`refreshCurrentPlayback`) в шторке видео (`VideoSettingsDialogManager.kt`) + опциональная отдельная кнопка `refreshPlayerButton` прямо на верхней панели плеера (`activity_mobile_player.xml`, `OverlayControlManager.kt`, `MobilePlayerActivity.kt`, `SettingsPanelManager.kt`).
- [x] `[Сделано]` **Статистика плеера** (`STATS_BUTTON`: качество, битрейт, fps, задержка, буфер, сеть, дропы кадров) — в мобильном плеере KCIKTV (`PlayerStatsSheetManager.kt`, `PlayerStatsOverlayPolicy.kt`, `overlay_player_stats.xml`) реализована компактная перетаскиваемая полупрозрачная плавающая карточка поверх плеера в стиле ReTwitch с кнопкой закрытия `✕`, живым обновлением метрик раз в 1 с (включая теги авто-качества `auto`, низкой задержки `low` и оценку пропускной способности сети `bandwidthEstimate`), сохранением видимости при автоскрытии HUD и учётом безопасных границ для бокового чата (`SIDE_BY_SIDE`), режима театра, PiP и мини-плеера.
- [ ] `[Уже есть в KCIKTV]` **Перемотка в плеере VOD и уведомлении** (`SeekBack`/`SeekForward`, `NOTIFICATION_SEEK`, `NotificationSeekBack`/`Forward`) — в `PlaybackControlManager.kt` есть перемотка ±10 с (шаг жёстко фиксирован), а в `MediaSessionHelper.kt` и `PlaybackNotificationManager.kt` есть только Play/Pause/Mute/Stop — перемотки из уведомления в KCIKTV пока нет.
- [x] `[Сделано]` **Экран гаснет на паузе и по окончании эфира** (`SCREEN_OFF_STALLED` / `SCREEN_OFF_PAUSED`) — `PlayerManager.kt` и `PlayerStallPolicy.kt` снимают `FLAG_KEEP_SCREEN_ON` при `IDLE`, `ENDED`, `onError`, `onDestroy()` и при зависании буфера в `BUFFERING` дольше 30 с (`screenOffWhenStalledEnabled`).
- [ ] `[Уже есть в KCIKTV]` **Автозапуск и экран «Далее» в конце VOD** (`NO_AUTOPLAY`, `SKIP_UP_NEXT`) — в `VodManager.kt` на Kick нет автозапуска следующего VOD и карточки «Далее» (есть только автопереход в ленте клипов `ClipFeedManager.kt`).
- [ ] `[Уже есть в KCIKTV]` **Звук в режиме «Только звук»** (`AUDIO_ONLY_UNMUTE` — автоснятие беззвучного режима при переходе в Audio-Only) — сам режим Audio-Only уже есть в `VideoSettingsDialogManager.kt` и `PipManager.kt`, можно добавить только авто-анмьют при переключении.
- [ ] `[Уже есть в KCIKTV]` **Всегда свежий поток без кэша манифеста** (`NO_MANIFEST_CACHE`) — KCIKTV каждый раз запрашивает свежий `playback_url` канала при открытии.

### Реализуемо для Kick
- [x] `[Сделано]` **Жесты яркости (слева) и громкости (справа) в полном экране** (`PLAYER_GESTURES`) — `PlayerBrightnessVolumeGesturePolicy.kt`, `PlayerGestureManager.kt`, центральный оверлей-бейдж `gestureFeedbackBadge` (`ic_brightness` / `ic_volume_on` / `ic_volume_off`, автоскрытие ~800 мс) в `activity_mobile_player.xml` и настройка `playerGesturesEnabled` в `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Жесты яркости и громкости в вертикальном полноэкранном режиме** (`PLAYER_GESTURES_VERTICAL`) — поддержка вертикальных свайпов яркости/громкости в портретном fullscreen и режиме театра (`PlayerBrightnessVolumeGesturePolicy.kt`, `PlayerGestureManager.kt`, `playerVerticalGesturesEnabled` в `SettingsPanelManager.kt`).
- [x] `[Сделано]` **Автоперезапуск потока при длительном зависании + выбор таймаута** (`AUTO_RELOAD`, `stall_seconds`) — `PlayerStallPolicy.kt`, `PlayerManager.kt` (экспоненциальный бэкофф, лимит 4 попыток подряд, кулдаун 10 с, сброс после 15 с стабильного `PLAYING`), `AppPreferences.kt` и `SettingsPanelManager.kt` (`10 / 20 / 30 / 60` с).
- [x] `[Сделано]` **Гасить экран при зависании загрузки дольше 30 секунд (и по окончании VOD)** (`SCREEN_OFF_STALLED`) — `PlayerStallPolicy.kt`, `PlayerManager.kt` (`screenOffWhenStalledEnabled`, дефолт вкл.), немедленное снятие `FLAG_KEEP_SCREEN_ON` при `ENDED`/`IDLE` и через 30 с в `BUFFERING`.
- [ ] `[Kick OK]` **Режим Ambilight + кнопка в плеере** (`AMBILIGHT`) — мягкая подсветка чёрных полос вокруг видео его текущими цветами.
- [ ] `[Kick OK]` **Отражение видео по горизонтали (зеркало)** (`MIRROR_BUTTON`) — кнопка зеркалирования картинки.
- [ ] `[Kick OK]` **Кнопка аудиокомпрессора в плеере (Android 9+)** (`COMPRESSOR_BUTTON`, `AudioCompressor`) — выравнивание тихой речи и громких криков/алертов в одно нажатие.
- [x] `[Сделано]` **Индикатор задержки (latency) прямо на оверлее плеера** (`LATENCY_LABEL`) — плашка `latencyLabel` рядом с `batteryLabel` в `activity_mobile_player.xml`, ежесекундное обновление из `player.liveLatency` в `PlaybackStatusManager.kt`, немедленный показ в `OverlayControlManager.kt` и переключатель `latencyLabelEnabled` в `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Процент заряда батареи на оверлее в полном экране** (`BATTERY_LABEL`) — `batteryLabel` в `activity_mobile_player.xml`, системный `BroadcastReceiver` (`ACTION_BATTERY_CHANGED`) в `MobilePlayerBroadcastManager.kt`, показ в fullscreen вне театрального режима (`OverlayControlManager.kt`, `FullscreenToggleManager.kt`, `SettingsPanelManager.kt`).
- [x] `[Сделано]` **Число активных зрителей в чате рядом со счётчиком зрителей** (`SHOW_CHATTERS_COUNT`) — `ActiveChattersStore.count()`, `ViewerCountManager.kt`, `ChannelUiManager.kt`, `ChatUiManager.kt` и настройка `showChattersCountEnabled` в `SettingsPanelManager.kt` (выводится в скобках только для LIVE).
- [ ] `[Kick OK]` **Отображение задержки потока в подсказке поля ввода чата** (`LATENCY_HINT`).
- [ ] `[Kick OK]` **Настройка произвольного шага перемотки в VOD, уведомлении и PiP (в секундах)** (`seek_back_seconds`, `seek_forward_seconds`, `notification_seek_back_seconds`, `notification_seek_forward_seconds`, `pip_seek_back_seconds`, `pip_seek_forward_seconds` — независимый шаг `1–999` с для PiP в `PlayerSettings.java`).
- [x] `[Сделано]` **Отключение мини-плеера («Свернуть» = закрыть плеер)** (`NO_MINI_PLAYER`) — `MiniPlayerSwipePolicy.kt`, `MobilePlayerActivity.kt`, `DragToMiniPlayerManager.kt`, `ChannelProfileManager.kt`, `PipStateManager.kt` и переключатель `noMiniPlayerEnabled` в `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Закрытие мини-плеера смахиванием за край экрана** (`MINI_PLAYER_SWIPE_CLOSE`) — `MiniPlayerSwipePolicy.kt` (35% вылет за край, быстрый флинг `750 dp/s`, плавное затухание альфы), `MiniPlayerManager.kt` (`VelocityTracker` + анимация ухода) и переключатель `miniPlayerSwipeToCloseEnabled` в `SettingsPanelManager.kt`.
- [ ] `[Kick OK]` **Кнопки перемотки назад/вперёд в окне PiP для VOD** (`PIP_SEEK`).
- [ ] `[Kick OK]` **Кнопка «Повторить» в окне PiP по окончании VOD** (`PIP_REPLAY`, `PipReplay`) — заменяет кнопку Play/Pause в `RemoteAction` на перезапуск записи с начала.
- [x] `[Сделано]` **Автоматический вход в PiP перед открытием ссылки из чата** (`CHAT_LINK_PIP`, `PipGuard.beforeBrowserLaunch`) — `AppPreferences.chatLinkPipEnabled`, `MobilePlayerActivity.enterPiPForChatLink()`, перехват всех внешних запусков ссылок в `DialogUtils.kt` и переключатели в `SettingsPanelManager.kt` / `ChatSettingsSheetManager.kt`.
- [ ] `[Kick OK]` **Скрытие индикатора задержки в мини-плеере** (`HIDE_MINI_LATENCY`) — скрывает бейдж задержки в свёрнутом мини-плеере, оставляя его в развёрнутом.
- [ ] `[Kick OK]` **Панель метаданных VOD поверх верхней части чата в портрете** (`VOD_DETAILS_OVER_CHAT`, `VodMetadataPanel`) — плавное появление описания и названия VOD поверх чата без сдвига ленты.
- [ ] `[Kick OK]` **Горизонтально прокручиваемая панель дополнительных кнопок в плеере VOD** (`VodStrip` в `ReloadHook.java`) — сохраняет кнопку поворота экрана видимой при большом числе кнопок.
- [x] `[Сделано]` **Отдельная кнопка «Перезагрузить» прямо на оверлее плеера** (`RefreshSettings.button`) — кнопка `refreshPlayerButton` (`ic_refresh`) в `videoTopBar` (`activity_mobile_player.xml`), управление видимостью в `OverlayControlManager.kt`, перезагрузка через `refreshCurrentPlayback()` в `MobilePlayerActivity.kt` и тумблер `playerRefreshButtonEnabled` в `SettingsPanelManager.kt`.
- [ ] `[Kick OK]` **Точные дата и время в списках VOD вместо относительных («1 нед. назад»)** (`VOD_ABSOLUTE_DATES`).
- [ ] `[Kick OK]` **Фильтр VOD по категории/игре на странице канала** (`VOD_CATEGORY_FILTER`).

### Сложно / требует адаптации под Kick
- [ ] `[Сложно / адаптация под Kick]` **Запись прямых трансляций на устройство** (`LIVE_RECORD`, `LIVE_RECORD_LABEL`, `LIVE_RECORD_ARCHIVE`, `LiveRecord`) — кнопка записи в плеере, индикатор `REC` с таймером на видео, сохранение в `Downloads`, запись с начала эфира из архива канала при наличии VOD.
- [ ] `[Сложно / адаптация под Kick]` **Автозапись выбранных каналов в фоне** (`AutoRecord`: список каналов, индивидуальное качество для каждого канала, опция «Только по Wi-Fi», Foreground-мониторинг).
- [ ] `[Сложно / адаптация под Kick]` **Запись чата вместе со стримом/VOD и встроенный оффлайн-плеер записей** (`LIVE_RECORD_CHAT`, `RecordPlayer`, страница «Записи» в настройках с паузой/докачкой/удалением).
- [ ] `[Сложно / адаптация под Kick]` **Скачивание VOD и клипов (с выбором качества / «Только звук», выбором папок через SAF и фоновым `ClipFileJob`)** (`DOWNLOAD_BUTTON`, `VodDownload`, `RecordSettings.folder*`, `DownloadFolder` через `ACTION_OPEN_DOCUMENT_TREE` отдельно для записей/VOD/клипов, `ClipFileJob` для обновления подписи/URL клипа).
- [ ] `[Сложно / адаптация под Kick]` **Данмаку (чат летит поверх видео в полном экране)** (`DANMAKU`, `DANMAKU_NICKS`, настройки скорости, занимаемой области видео, размера текста и непрозрачности).
- [ ] `[Сложно / адаптация под Kick]` **Главы (Chapters) VOD по категориям с переходом к таймкоду** (`CHAPTERS_BUTTON`, `VodChapters`) — зависит от наличия сегментов категорий в API Kick VOD.
- [ ] `[Сложно / адаптация под Kick]` **Ручная подстройка смещения синхронизации чата VOD (индивидуально для каждого видео)** (`VOD_CHAT_SYNC`) — поверх уже готового `VodChatReplayBuffer`.

---

## 2. Театральный режим и боковой чат

### Уже реализовано в форке
- [x] `[Сделано]` **Перетаскиваемая граница бокового чата + ручка (handle) + двойной тап для сброса + ползунок ширины** (`TheatreSettings.sideChatDivider`, `sideChatWidthPercent`, сброс ширины) — реализовано в `FullscreenToggleManager.kt`, `SideChatWidthUtils.kt` и `ChatSettingsSheetManager.kt`.
- [x] `[Сделано]` **Чат поверх видео в театральном режиме (портрет) и полупрозрачной колонкой в ландшафтном режиме** (`CHAT_OVER_VIDEO`) — в портрете работает Theatre Mode (`FullscreenToggleManager.enterTheatreMode`: отключение в настройках плеера `theatreModeEnabled`, видимая кнопка 1-тап входа/выхода в `theatreTopBar`, чистое неперекрывающее размещение Fit между топ-баром и чатом + полноэкранный Fill через `ResizeMode.FILL` для вертикальных стримов), а в ландшафте чат накладывается полупрозрачной колонкой поверх широкоэкранного видео (`FullscreenToggleManager.kt`, `ChatOverlayStyleUtils.kt`, `ChatAdapter.kt`, `ChatSettingsSheetManager.kt`, `SettingsPanelManager.kt`).
- [x] `[Сделано]` **Регулятор прозрачности фона чата поверх видео (0–100%)** (`TheatreSettings.chatBgOpacity`) — живой ползунок непрозрачности в настройках чата и выбор в настройках плеера для ландшафтного оверлея и портретного Theatre Mode (`FullscreenToggleManager.kt`, `ChatOverlayStyleUtils.kt`, `ChatSettingsSheetManager.kt`).
- [x] `[Сделано]` **Отступ прозрачного чата от края экрана (0–30%)** — горизонтальный отступ полупрозрачной колонки чата от правого края в ландшафте с живым предпросмотром, учётом выреза камеры и поддержкой ручки ширины (`ChatOverlayStyleUtils.kt`, `FullscreenToggleManager.kt`, `ChatSettingsSheetManager.kt`, `SettingsPanelManager.kt`).

### Реализуемо для Kick
- [ ] `[Kick OK]` **Точный ввод ширины бокового чата в пикселях, процента фона по тапу и автоподгонка видео** (`side_chat_width_basis_points`, `TheatreDividerHook.openQuickPanel`, `VideoSizer.retwitchRefitVideo`) — в ReTwitch `0.5.41–0.5.50` добавлены ввод ширины в px в настройках и быстром диалоге границы (с вводом `%` фона по тапу на подпись) и автоматический пересчёт размера видео при вводе с физической клавиатуры / «Копировать и отправить».
- [ ] `[Kick OK]` **Автоматическое расширение бокового чата при открытых опросах/прогнозах** (`WIDE_CHAT_PANELS`).
- [ ] `[Kick OK]` **Кнопки переключения к предыдущему/следующему стриму в плеере (`⏮ ⏭`)** (`STREAM_ARROWS`, `StreamArrowsMode`: листать недавние или отслеживаемые каналы).

---

## 3. Чат: внешний вид и поведение

### Уже реализовано в форке
- [x] `[Сделано]` **Масштаб сообщений чата (50–200%)** (`ChatSettings.fontScale` / `chatMessageScale`) — масштабирует шрифт, эмоуты и бейджи пропорционально (плюс нативный `chatTextSize` 10–30sp в KCIKTV; в ReTwitch слайдер обновлён до шага `5%` в диапазоне `70–175%` и ручного ввода `50–300%`).
- [x] `[Сделано]` **Изменение размера текста чата щипком двумя пальцами** (`CHAT_PINCH_TEXT`) — реализовано в `ChatPinchResizeHelper.kt`.
- [x] `[Сделано]` **Отступы между сообщениями чата (0–16 dp)** (`chatMessageSpacingDp`) — реализовано в `ChatAdapter.kt` и `ChatSettingsSheetManager.kt`.
- [x] `[Сделано]` **Боковые отступы чата (0–24 dp)** (`chatHorizontalPaddingDp`) — реализовано в `v2.5.8` (`ChatSizingMath.kt`, `ChatAdapter.kt`, `ChatUiManager.kt`, `ChatSettingsSheetManager.kt`).
- [x] `[Сделано]` **Отключение и размер быстрой панели смайлов (50–150%, шаг 5%)** (`quickEmoteBarEnabled`, `quickEmoteBarScale`) — реализовано в `v2.5.9` (`QuickEmoteBarManager.kt`, `QuickEmoteAdapter.kt`, `ChatSizingMath.kt`, `ChatSettingsSheetManager.kt`, включая автоскрытие при бане/таймауте на канале).
- [x] `[Сделано]` **Вывод сообщений в реальном времени и ускорение быстрого чата** (`CHAT_REALTIME`) — реализовано в `v2.5.9` (`ChatFlushPolicy.kt`, `ChatUiManager.kt`, `ChatMessageListOps.kt`, `ChatAdapter.kt`, `ChatSettingsSheetManager.kt`: режим «Мгновенно» `0` мс с коалесцированием кадра `16` мс без холостых таймеров, чип `50` мс, новый дефолт `100` мс с миграцией с `1500` мс, `O(1)` пакетная дедупликация/вставка, буфер `500`/`1000` сообщений).
- [x] `[Сделано]` **Сброс настроек чата по умолчанию** — кнопка с подтверждением в настройках чата и плеера восстанавливает внешний вид, размеры, боковые отступы, быструю панель смайлов, частоту вывода, оверлей, отступ от края, подсветку и анимации чата (`ChatSettingsDefaults` в `AppPreferences.kt`, `ChatSettingsSheetManager.kt`, `SettingsPanelManager.kt`).

### Уже есть в KCIKTV (с отличиями)
- [ ] `[Уже есть в KCIKTV]` **Формат времени сообщений** (`TimestampFormat`: выкл, без секунд, с секундами) — в KCIKTV есть `chatShowTimestamps` и `chatShowSeconds`.
- [ ] `[Уже есть в KCIKTV]` **Анимация появления новых сообщений** (`smoothMessages`) — в KCIKTV реализовано 5 активных анимаций в `ChatMessageAnimator.kt` (`fade_in`, `slide_left`, `slide_right`, `slide_bottom`, `scale` + `none`).
- [ ] `[Уже есть в KCIKTV]` **Не сбрасывать автопрокрутку при чтении выше (Live и VOD)** (`stickyScroll`, `VOD_STICKY_SCROLL`) — в `ChatUiManager.kt` автопрокрутка ставится на паузу при скролле вверх.
- [ ] `[Уже есть в KCIKTV]` **Счётчик новых сообщений при прокрутке вверх** (`NEW_MESSAGES_COUNT`) — в `ChatUiManager.kt` ведётся `newMessageCount` и отображается кнопка возврата вниз.
- [ ] `[Уже есть в KCIKTV]` **Показ удалённых сообщений** (`DeletedMode`) — `ChatEventHandler.kt` / `ChatAdapter.markMessageAsDeleted` оставляют удалённые сообщения в чате зачёркнутыми; в отличие от ReTwitch, нет выбора из 5 стилей и настройки фона.
- [ ] `[Уже есть в KCIKTV]` **История сообщений зрителя в его карточке** (`USER_HISTORY`) — `UserActionsSheetManager.kt` показывает сообщения за сессию, а для модераторов загружает полную историю пользователя с пагинацией через API.
- [ ] `[Уже есть в KCIKTV]` **Ответ свайпом по сообщению** (`SWIPE_REPLY`) — реализовано через `ChatAdapter.SwipeToReplyCallback`.
- [ ] `[Уже есть в KCIKTV]` **Переход к сообщению-оригиналу при нажатии на ответ** (`REPLY_THREADS` частично) — `scrollToRepliedMessage()` в `ChatUiManager.kt` и `ChatReplyManager.kt` прокручивают к исходному сообщению (в отличие от ReTwitch, не открывается отдельное дерево всей ветки диалога).
- [ ] `[Уже есть в KCIKTV]` **Модерация из меню сообщения** (`MOD_ACTIONS`: удалить, таймаут, бан, разбан, закреп) — реализовано в `MessageActionsSheetManager.kt`, `UserActionsSheetManager.kt` и `ChatModerationManager.kt`.
- [ ] `[Уже есть в KCIKTV]` **Защита от очистки чата модератором** (`PREVENT_MOD_CLEAR`) — в `ChatEventHandler.handleChatClear()` сохраняются сообщения и появляется кнопка «Восстановить чат» (`restoreClearedMessages()`); в ReTwitch есть режим полного игнорирования `/clear` без скрытия ленты.
- [ ] `[Уже есть в KCIKTV]` **Мод-логи** (`MOD_LOGS`) — в KCIKTV есть `ModLogManager.kt` (отдельная шторка с фильтрами событий), но нет вывода банов/таймаутов/удалений строкой прямо в ленту чата.
- [ ] `[Уже есть в KCIKTV]` **Недавние эмоуты (включая подсказки и разделение по каналам)** (`FREQUENT_EMOTES`) — `EmotePanelManager.kt` и `QuickEmoteBarManager.kt` сохраняют недавние эмоуты (глобально и на канал).
- [ ] `[Уже есть в KCIKTV]` **Запоминание правил чата** (`SKIP_CHAT_RULES` частично) — `ChatRulesManager.kt` запоминает хэш принятых правил и не показывает окно повторно (но нет тумблера полного пропуска при первом входе).
- [ ] `[Уже есть в KCIKTV]` **Превью ссылок (OG-карточка и доверенные домены)** (`LinkPreviewSettings`) — `DialogUtils.kt` загружает OG-превью и предпросмотр каналов Kick в модальном окне при тапе; в ReTwitch превью рисуются инлайн прямо в чате.

### Реализуемо для Kick
- [x] `[Сделано]` **Чередование фона строк чата (через одну темнее)** (`CHAT_ALTERNATING`) — `ChatAdapter.kt` (`alternatingRowBackgroundEnabled`, сохранение чётности при триме/удалении/истории и оверлее), `ChatUiManager.kt`, `ChatSettingsSheetManager.kt` и `ChatSettingsDefaults`.
- [x] `[Сделано]` **Цветные `/me`-сообщения (весь текст цветом ника)** (`COLORED_ME`) — `ChatAdapter.kt` (`coloredMeEnabled`, формат `<ник> <текст>` без `: ` в цвете ника с сохранением смещений эмоутов), `ChatUiManager.kt`, `ChatSettingsSheetManager.kt` и `ChatSettingsDefaults`.
- [ ] `[Kick OK]` **Подсветка первого сообщения зрителя на канале** (`FIRST_MESSAGE`).
- [ ] `[Kick OK]` **Полное отключение отрисовки чата для слабых устройств** (`CHAT_OFF`) — сейчас в KCIKTV чат ставится на паузу только в PiP (`batterySaverPauseChatInPip`).
- [ ] `[Kick OK]` **Расширенные режимы удалённых сообщений и их фон** (`DeletedMode`: скрывать / по тапу / текст / зачёркнутый / серый + `DELETED_BACKGROUND` с выбором цвета и `deleted_bg_percent` `0–100%` через `numericSlider`).
- [ ] `[Kick OK]` **Режим полного игнорирования `/clear` без скрытия ленты** (`PREVENT_MOD_CLEAR` — сразу оставлять сообщения и показывать строку уведомления).
- [ ] `[Kick OK]` **Инлайн мод-логи строкой в общем чате** (`MOD_LOGS` — баны, таймауты и удаления прямо в потоке сообщений).
- [ ] `[Kick OK]` **Окно полной ветки ответов по тапу на «В ответ ...»** (`REPLY_THREADS`).
- [x] `[Сделано]` **Пункт «Копировать и отправить» в меню долгого нажатия на сообщение** (`COPY_SEND`) — `actionCopySend` в `bottom_sheet_message_actions.xml` и `MessageActionsSheetManager.kt` (доступно при авторизации, копирует текст и отправляет через `sendChatMessage(overrideMessage = ...)`).
- [x] `[Сделано]` **Отключение тоста «Сообщение скопировано»** (`NO_COPY_TOAST`) — `AppPreferences.chatNoCopyToastEnabled`, проверки в `MessageActionsSheetManager.kt`, `ChatUiManager.kt` и `DialogUtils.kt`, переключатель в `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Открытие ссылок без окна предупреждения** (`NO_LINK_DISCLAIMER`) — `AppPreferences.chatNoLinkDisclaimerEnabled`, прямой переход через `DialogUtils.openLinkDirectly()` по тапу на ссылку (при сохранении долгого нажатия для шторки опций) и переключатель в `ChatSettingsSheetManager.kt` / `SettingsPanelManager.kt`.
- [ ] `[Kick OK]` **Инлайн-превью медиа-ссылок прямо в ленте чата** (`LinkPreviewSettings`: режимы — только ссылка / скрывать / только превью / превью+ссылка; макс. ширина/высота dp; размытие до тапа `linkPreviewBlur`; увеличение по тапу `linkPreviewZoom`; загрузка через прокси).
- [x] `[Сделано]` **Фильтр: скрывать сообщения ботов** (`HIDE_BOTS` — BotRix, KickBot, Nightbot, StreamElements и др.) — `ChatNoiseFilterPolicy.kt`, живая фильтрация и очистка буфера/ленты в `ChatUiManager.kt`, настройки в `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`, сброс в `ChatSettingsDefaults`.
- [ ] `[Kick OK]` **Фильтр: скрывать объявления / выделенные анонсы** (`HIDE_ANNOUNCEMENTS`).
- [x] `[Сделано]` **Фильтр: скрывать уведомления о подписках, подарках и целях подписок в чате** (`HIDE_SUB_NOTICES`, включая `CreatorGoalNotice` в ReTwitch `0.5.50-beta`) — `ChatNoiseFilterPolicy.kt`, живая фильтрация `CELEBRATION`/`GIFT` и системных событий подписок/подарков в `ChatUiManager.kt`, `ChatEventHandler.kt`, `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Фильтр: скрывать сообщения о наградах за баллы канала** (`HIDE_REDEMPTIONS`) — `ChatNoiseFilterPolicy.kt`, живая фильтрация `MessageType.REWARD` в `ChatUiManager.kt`, `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`.
- [ ] `[Kick OK]` **Фильтр: скрывать сообщения о сериях просмотров** (`HIDE_MILESTONES`).
- [ ] `[Kick OK]` **Скрытие цветной вертикальной полоски слева у уведомлений и наград чата** (`HIDE_NOTICE_STRIPE` — в KCIKTV соответствует `R.id.accentStripe` на карточках наград/событий в `ChatAdapter.kt`).
- [x] `[Сделано]` **Фильтр: скрывать служебные сообщения чата** (`HIDE_SERVICE_MESSAGES` — подключение, смена режима) — `ChatNoiseFilterPolicy.kt`, живая фильтрация `SYSTEM`/`INFO` в `ChatUiManager.kt`, `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`.
- [x] `[Сделано]` **Чёрный список слов и фраз в чате** (`ChatBlacklist.KEY_WORDS` — построчный редактор) — `ChatBlacklistPolicy.kt`, кэшированная фильтрация в `ChatUiManager.kt` (live + история + reconnect), `ChatEventHandler.kt` и `VodManager.kt`, диалог редактирования в `ChatSettingsSheetManager.kt` и сброс в `ChatSettingsDefaults`.
- [x] `[Сделано]` **Чёрный список пользователей (локальный игнор-лист по логину)** (`ChatBlacklist.KEY_USERS`) — `ChatBlacklistPolicy.kt` (точное регистронезависимое сравнение без `@`), кэшированная фильтрация в `ChatUiManager.kt`, `ChatEventHandler.kt` и `VodManager.kt`, диалог редактирования в `ChatSettingsSheetManager.kt` и сброс в `ChatSettingsDefaults`.
- [ ] `[Kick OK]` **Формат отображения ников / логинов** (`NameFormat`: ник и логин / только ник / только логин).
- [ ] `[Kick OK]` **Синхронизация Live-чата с задержкой видеопотока** (`CHAT_SYNC`).
- [ ] `[Kick OK]` **Подсказки эмоутов без двоеточия и картинки эмоутов в поле ввода** (`EmoteSettings.autocompleteNoColon`, `EMOTE_INPUT_IMAGES`).
- [ ] `[Kick OK]` **Кнопка эмоутов только во время набора текста** (`EMOTE_BUTTON_TYPING_ONLY` — расширяет поле ввода в покое).
- [ ] `[Kick OK]` **Избранные эмоуты (по долгому тапу, глобально и отдельно на канал, первыми в подсказках)** (`EMOTE_FAVORITES`, `EMOTE_FAVORITES_PER_CHANNEL`, `FAVORITES_FIRST_AUTOCOMPLETE`).
- [ ] `[Kick OK]` **Доработки панели эмоутов**: режим кнопки стирания — по букве / по слову / стандарт (`pickerBackspace`), отключение липких заголовков разделов (`PICKER_NO_STICKY_HEADERS`), нажатие «Отправить» и поля ввода с первого тапа при открытой панели (`PICKER_OUTSIDE_TAP`), карточка информации об эмоуте по тапу (`emoteCardEnabled`).
- [ ] `[Kick OK]` **Точный числовой ввод масштаба шрифта чата в % (50–300%)** (`SettingsHook.number` / `numericSlider` / `editRange` в дополнение к слайдеру с шагом `5%` `70–175%`).
- [ ] `[Kick OK]` **Строка о рейде / хосте в ленте чата** (`RAID_CARD`) и **выравнивание значков по базовой линии текста** (`BADGES_ON_BASELINE`).
- [ ] `[Kick OK]` **Полный пропуск окна «Правила чата» при первом вводе** (`SKIP_CHAT_RULES`).

### Сложно / требует адаптации под Kick
- [ ] `[Сложно / адаптация под Kick]` **Поддержка сторонних эмоутов 7TV, BetterTTV (BTTV), FrankerFaceZ (FFZ) и Homies + личные эмоуты 7TV + режим «Только эмоуты канала»** (`EmoteSettings` 7tv/bttv/ffz/homies, `NO_GLOBAL_EMOTES`, управление дисковым кэшем эмоутов).
- [ ] `[Сложно / адаптация под Kick]` **Модификаторы эмоутов (`w!`, `h!`, `v!`, `c!`, `z!`, `ffzX`), zero-width наложения и гигантские эмоуты** (`EmoteSettings.modifiers`, `FFZ_GIANT_EMOTES`).
- [ ] `[Сложно / адаптация под Kick]` **Качество картинок (1x–4x), размер в чате (12–64dp с точным вводом `numericSlider`), BTTV в WEBP и прокси для эмоутов** (`EmoteSettings.quality`, `emoteSizeDp`, `bttvWebp`, `EmoteSettings.proxy`).
- [ ] `[Сложно / адаптация под Kick]` **Раскраска ников (7TV Paints с кэшем RTE на 1 ч и circuit breaker при сбоях) и цветные `@упоминания` цветом/краской автора** (`ChatSettings.nickPaints`, `COLORED_MENTIONS`, `SevenTvClient`).
- [ ] `[Сложно / адаптация под Kick]` **Значки сторонних клиентов в чате (FFZ, Chatterino, DankChat, Chatsen, Homies)** (`THIRD_PARTY_BADGES`: `FFZ_BADGES`, `CHATTERINO_BADGES`, `DANKCHAT_BADGES`, `CHATSEN_BADGES`, `HOMIES_BADGES`).
- [ ] `[Сложно / адаптация под Kick]` **Догрузка расширенной истории чата до момента входа** (аналог `ROBOTTY_HISTORY` для Kick).
- [ ] `[Сложно / адаптация под Kick]` **Инлайн-модерация AutoMod прямо в потоке чата** (`AUTOMOD_CHAT` — задержанные сообщения с кнопками «Разрешить» / «Отклонить»).

---

## 4. Уведомления и выделение сообщений

### Уже реализовано в форке
- [x] `[Сделано]` **Фоновые уведомления о начале прямых эфиров отслеживаемых каналов** — периодическая проверка через `WorkManager` (`StreamLiveNotificationWorker.kt`, `LiveStreamNotificationPolicy.kt`, `NotificationWorkScheduler.kt`, `NotificationChannels.kt`), настройка интервала (`15` / `30` / `60` мин), список заглушенных каналов (`liveNotificationsMutedSlugs`), кнопка немедленной проверки и deep-link переход в стрим по нажатию на уведомление (`EXTRA_OPEN_CHANNEL_SLUG` в `MobilePlayerActivity.kt`).

### Уже есть в KCIKTV (с отличиями)
- [ ] `[Уже есть в KCIKTV]` **Подсветка упоминаний, определение ника без `@`, заливка строки фоном или цветом ника** (`mentionHighlight`, `nickDetectionEnabled`, `highlightFillBackground`, `chatUseNameColorForHighlight` в `ChatSettingsSheetManager.kt`) — нет выбора конкретной палитры цветов из 6 вариантов (`MentionColorIndex`).
- [ ] `[Уже есть в KCIKTV]` **Вибрация при упоминании** (`vibrateOnMentions`) — в `MentionsManager.kt` длительность фиксирована 50 мс, в ReTwitch настраивается 30–400 мс (и `1–5000` мс через `numericSlider`).
- [ ] `[Уже есть в KCIKTV]` **Звук при упоминании** (`soundOnMentions`) — в `MentionsManager.kt` встроенный `mention_pop`, в ReTwitch можно выбрать системную мелодию (`SoundPicker`) и громкость 25–100%.
- [ ] `[Уже есть в KCIKTV]` **Системное push-уведомление об упоминаниях и ответах в фоне/PiP** (`notifyOnMentions` в `MentionsManager.kt`).
- [ ] `[Уже есть в KCIKTV]` **Внутричатовые алерты на ответы вам** (`REPLY_ALERTS`) — уже работают через `isReplyToMe` в `ChatUiManager.kt`, `MentionsManager.kt` (бейдж, вибрация, звук, push) и `ChatAdapter.kt` (подсветка строки); отличие от ReTwitch: нет отдельного тумблера независимо от Mentions, а в `ChatAdapter.kt` сравнение ника регистрозависимое (`==`).

### Реализуемо для Kick
- [x] `[Сделано]` **Свои слова-триггеры и `@ники` для подсветки + отдельный цвет для своих слов** (`highlightWords`, `wordsColorIndex`) — `ChatNoiseFilterPolicy.parseHighlightWords` / `matchesHighlightWords`, живая янтарная подсветка в `ChatAdapter.kt`, многострочный редактор в `ChatSettingsSheetManager.kt` и `SettingsPanelManager.kt`, сброс в `ChatSettingsDefaults`.
- [ ] `[Kick OK]` **Выбор палитры цвета упоминаний, длительности вибрации (30–400 мс и точный ввод `1–5000` мс через `numericSlider`), мелодии и громкости (25–100%)** (`mentionColorIndex`, `mentionVibrateMs`, `SoundPicker`, `mentionSoundVolume`).

---

## 5. Навигация, интерфейс и приложение

### Уже реализовано в форке
- [x] `[Сделано]` **Полная русская локализация интерфейса (`en` / `ru`)** — `values-ru/strings.xml`, `SupportedLanguages.kt`, `verify_translations_strict.py`.
- [x] `[Сделано]` **Интерфейс Android TV / Leanback, профили каналов/VOD и стабильность на ТВ-приставках** — переключение режима UI (`auto` / `tv` / `mobile`) в `TvModeRoutingPolicy.kt` и `SettingsPanelManager.kt`, оверлей профиля канала и плеер VOD на ТВ (`TvChannelProfileOverlay.kt`, `TvVodAdapter.kt`, `TvVodPlaybackController.kt`), повтор исторического чата VOD (`VodChatReplayBuffer.kt`, `TvVodChatPolicy.kt`, `TvVodChatReplayController.kt`), фикс декодера Android 10 / Allwinner H616 (`awaitPlayerSurfaceReady()`, `isTvOrLowRamDevice`), подсветка фокуса `AlertDialog`, `showMobileUiInTvExitDialog`, сохранение ручного качества и стабильный ABR-буфер на мобильных точках доступа (`TvPlaybackAbrPolicy.kt`), ежедневный кейс (`TvDailyRewardOverlay.kt`, `TvDailyRewardPolicy.kt`), учёт времени просмотра (`TvViewerSessionController.kt`, `TvViewerSessionPolicy.kt`), пропуск предупреждения 18+ и защита D-Pad (`hideMatureWarning`, `TvMatureGatePolicy.kt`), а также исправления QR- и Email/пароль-входа (`TvLoginPolicy.kt`, `QRScannerActivity.kt`, `tv/PlayerActivity.kt`, `v2.6.2–v2.6.11`).
- [x] `[Сделано]` **Проверка работоспособности прокси в диалоге (`ProxyHealth`) и отказоустойчивый OTA-апдейтер** — `testProxyConnection()` и SOCKS5 `Authenticator` в `SettingsPanelManager.kt` / `RetrofitClient.kt`; прокси-фолбэк, `releases.atom` fallback, SemVer и проверка APK в `UpdateRepository.kt`.
- [x] `[Сделано]` **Темизация Material You и выбор цветовой палитры / акцента** (`SYSTEM_PALETTE`, `PalettePicker`, `settings_palette_seed`) — `MaterialYouPalette.kt`, `ThemeEngine.kt` (`installInflaterFactory`, обратимые снимки `ViewThemeSnapshot`, `resolveChatterColor`, единые радиусы скругления и фокус `AlertDialog`), `PalettePickerSheetHelper.kt`, `SettingsPanelManager.kt`, `MobilePlayerActivity.applyThemeLive()`, `tv/PlayerActivity.kt` (цвета обоев Android 12+, 5 пресетов, произвольный `#RRGGBB`, перекраска дефолтных `#53FC18` ников чата, полос уровня, правил чата, всех шторок/диалогов и Android TV в реальном времени без перезапуска, `v2.6.0–v2.6.3`).
- [x] `[Сделано]` **Автопроверка обновлений, фоновые уведомления с выбором интервала, выбор канала и «Что нового»** (`UPDATE_CHECK`, `UPDATE_NOTIFY`, `Changelog`) — `UpdateRepository.kt` (источник `szanko02/kcik-tv-app`, каналы `stable`/`beta`, `releases.atom` fallback, SemVer и проверка APK), раздельные `WHATS_NEW.md` (`WhatsNewParser.kt`) для пользователей и `CHANGELOG.md` для GitHub, `WhatsNewSheetManager.kt`, фоновый `WorkManager` (`AppUpdateCheckWorker.kt`, `NotificationWorkScheduler.kt`, интервалы: только при запуске / `6` / `12` / `24` ч, тумблер уведомлений `updateNotifyEnabled` в `SettingsPanelManager.kt` и deep-link открытие диалога обновления `EXTRA_OPEN_UPDATE_CHECK` в `MobilePlayerActivity.kt`, `v2.6.0–v2.6.2`).
- [x] `[Сделано]` **Переключатель вертикальной ленты стримов (TikTok-style StreamFeed)** — `streamFeedEnabled` в `AppPreferences.kt` (по умолчанию выключен — нажатие на стрим в «Обзоре» открывает обычный плеер с чатом, а при включении в настройках плеера открывает вертикальную ленту `StreamFeedManager.kt`, без двойного воспроизведения с мини-плеером).
- [x] `[Сделано]` **Смена иконки приложения (`AppIcon`) + монохромный значок Android 13+** — `AppIconManager.kt`, 7 `<activity-alias>` в `AndroidManifest.xml` (режим «Под тему приложения», Kick Green, 5 пресетов Material You, Dynamic под обои Android 12+ и слой `<monochrome>` на всех адаптивных иконках), выбор в **Настройки -> Оформление -> Значок приложения** (`SettingsPanelManager.kt`, `v2.6.0–v2.6.1`).
- [x] `[Сделано]` **Поддержка открываемых ссылок Kick (App Links / Deep Links)** — парсер `KickDeepLinkParser.kt` (с тестами `KickDeepLinkParserTest.kt`), фильтры `ACTION_VIEW` в `AndroidManifest.xml` для `kick.com`, `www.kick.com`, `m.kick.com`, `player.kick.com` и `kciktv://` (каналы, вкладки профиля, VOD с таймкодами, клипы, категории, поиск, подписки), маршрутизация из `LauncherActivity.kt` в `MobilePlayerActivity.kt` и `tv/PlayerActivity.kt`, кнопка перехода в системный экран «Открывать по умолчанию» (`v2.6.3`).
- [x] `[Сделано]` **Резервная копия настроек (экспорт/импорт в файл JSON)** (`SettingsBackup`) — очищенный экспорт настроек в `Downloads` (без токенов, cookie и секретов прокси) и валидированный импорт allowlisted-настроек на Mobile и Android TV (`DiagnosticExportManager.kt`, `AppPreferences.kt`, `SettingsPanelManager.kt`, `tv/PlayerActivity.kt`, `v2.6.2`; полный сброс всех настроек кроме чата отдельно не добавлен).
- [x] `[Сделано]` **Диагностические логи, отчёты о сбоях и детектор зависаний UI** (`UI_STALL_LOG`) — `KcikApplication.kt`, `DiagnosticLogger.kt` (кольцевой буфер 600 строк, ротируемые файловые логи, `UncaughtExceptionHandler` с `last_crash.txt`, детектор зависаний UI >2 с на переднем плане), `DiagnosticExportManager.kt` (выгрузка/шаринг debug-пакета с версией WebView и хлебными крошками входа без секретов) в **Настройки -> Отладка и логи** и на Android TV (`v2.6.2`, `v2.6.5`; `BAN_DIAG_LOG` и проверка статуса `PushRegistration` не добавлялись).
- [x] `[Сделано]` **Совместимость входа и разбора дат с Android 6–7 (`API < 26`)** — общий хелпер `IsoTimeUtils.kt` (обход `java.time.ZonedDateTime` на `API < 26` во всех 4 точках вызова), динамический `User-Agent` / `Sec-Ch-Ua` из установленного WebView (`LoginUserAgentHelper.kt`), чистый WebView-режим входа (`btnSwitchToWebView`) и прямой транспорт нативного входа через Chromium WebView (`onDirectNativeLoginResponse`) на `API < 26` против Kasada HTTP 429 (`LoginActivity.kt`, `v2.6.5–v2.6.6`).
- [x] `[Сделано]` **Поддержка проекта на Boosty (`boosty.to/rekick`)** — замена ссылок BuyMeACoffee на `https://boosty.to/rekick` (`Constants.kt`, `bottom_sheet_about.xml`, `SettingsPanelManager.kt`, боковое меню Android TV с QR-кодом и `ic_boosty.xml`, `v2.6.3`).

### Уже есть в KCIKTV (с отличиями)
- [ ] `[Уже есть в KCIKTV]` **Выбор языка приложения независимо от системы** (`AppPreferences.language`) — реализовано в `SettingsPanelManager.kt` через `SupportedLanguages.kt` (`en` / `ru` / `system` с `v2.5.3`; в ReTwitch `0.5.41–0.5.42` язык интерфейса Twitch `TwitchLanguage` и язык настроек мода `TranslationFiles` разделены).
- [ ] `[Уже есть в KCIKTV]` **Базовый сетевой прокси для API** (`ProxyConfig`: HTTP/SOCKS5, логин/пароль, scope `critical`/`all`, тест соединения и фолбэк OTA) — в KCIKTV нет только проксирования HLS-видеопотоков и WebSocket чата.
- [ ] `[Уже есть в KCIKTV]` **Просмотр без входа в аккаунт** (`WATCH_LOGGED_OUT`) — KCIKTV изначально позволяет смотреть стримы, VOD и читать чат без авторизации.
- [ ] `[Уже есть в KCIKTV]` **История просмотра VOD и недавно просмотренных каналов** (`AppPreferences.vodWatchHistory`, `recentWatchedSlugs`).
- [ ] `[Уже есть в KCIKTV]` **Скрытие нежелательных категорий в ленте** (`blockedCategories`) и **фильтр языков трансляций** (`streamLanguages`).

### Реализуемо для Kick
- [ ] `[Kick OK]` **Управление ориентацией главной и экранов вне плеера** (`HomeOrientation`: всегда портрет / по системному автоповороту / не сбрасывать ландшафт после выхода из стрима).
- [x] `[Сделано]` **Выбор стартовой вкладки при запуске приложения** (`LandingSettings.launchTab` / `launch_tab`) — `StartupScreenPolicy.kt`, `AppPreferences.startupScreen` (с экспортом/импортом конфига), применение при холодном старте в `MobilePlayerActivity.kt` без лишней загрузки/вспышки hero-видео на Главной и без перехвата deep-link/уведомлений (`home`, `following`, `browse`, `browse_categories`, `browse_clips`, а также `feed` при включённой вертикальной ленте) и диалог выбора «Начальный экран» в **Настройки -> Внешний вид** (`SettingsPanelManager.kt`).
- [ ] `[Kick OK]` **Настройка порядка вкладок нижней панели навигации** (`BottomTabs`, `bottom_order` — перетаскивание за маркер `≡`, выбор позиции из меню для accessibility и кнопка сброса).
- [x] `[Сделано]` **Прокрутка ленты к началу при повторном тапе по активной вкладке нижней панели** (`LIVE_TAB_TO_TOP`) — `MobilePlayerActivity.scrollActiveTabToTop()` (для Главной, Обзора, Категории и Подписок) на повторном тапе `btnNavHome`/`btnNavBrowse`/`btnNavFollowing` и `setOnItemReselectedListener`, а также `BrowseManager.scrollToTop()`.
- [x] `[Сделано]` **Избранные каналы** (`FAVORITE_CHANNELS`) — `FavoriteChannelsPolicy.kt`, `AppPreferences.favoriteChannelSlugs`, приоритетный вывод со значком `@drawable/ic_star` в `FollowingManager.kt` (`item_following_channel_card.xml`) и `OfflineChannelAdapter.kt` (`item_offline_channel.xml`), переключение из меню `⋮` профиля канала (`ChannelProfileManager.kt`, `bottom_sheet_channel_profile_options.xml`).
- [ ] `[Kick OK]` **Компактный список каналов в «В эфире»** (`COMPACT_LIVE_TAB`: превью слева, ник и название справа).
- [ ] `[Kick OK]` **Настройка размера превью каналов в «Отслеживаемом»** (`followingPreviewSize`: обычные / средние / крупные).
- [ ] `[Kick OK]` **Алфавитная сортировка отслеживаемых категорий и раздельная сортировка боковой панели (планшеты)** (`SORT_FOLLOWED_CATEGORIES`, `SEPARATE_DRAWER_SORT`).
- [ ] `[Kick OK]` **Сортировка оффлайн-каналов в «Отслеживаемом» (5 режимов)** (`OFFLINE_SORT`, `retwitch_offline_watch_time`: по умолчанию, чаще/реже смотрю на устройстве, А–Я, Я–А).
- [ ] `[Kick OK]` **Тонкая настройка Главной, Отслеживаемого, Просмотра и Категорий (скрытие элементов)**: скрыть категории (`HIDE_FOLLOWING_CATEGORIES`), «Продолжить просмотр» (`HIDE_FOLLOWING_CONTINUE`), замена досмотренных видео (`HIDE_FINISHED_CONTINUE`), оффлайн-каналы (`HIDE_FOLLOWING_OFFLINE`), пустые заглушки историй/эфиров (`HIDE_STORIES_EMPTY`, `HIDE_LIVE_EMPTY`), теги/категории под каналом (`HIDE_STREAM_TAGS`, `HIDE_FOLLOWING_CATEGORY`), сами истории (`HIDE_HOME_STORIES`), вкладки ленты и свайп между ними (`HIDE_FEED_TABS`, `NO_HOME_SWIPE`), нижние вкладки меню (`HIDE_TAB_BROWSE`, `HIDE_TAB_ACTIVITY`, `HIDE_TAB_CREATE`, `HIDE_TAB_PROFILE`), кнопки сортировки/меню/звука/подписки в лентах и категориях (`HIDE_FOLLOWING_LIVE_SORT`, `HIDE_BROWSE_CATEGORY_SORT`, `HIDE_BROWSE_STREAM_SORT`, `HIDE_CATEGORY_HEART`, `HIDE_CATEGORY_SORT`, `HIDE_CATEGORY_MORE`, `HIDE_LIVE_MUTE`, `HIDE_LIVE_MORE`, `HIDE_LIVE_FOLLOW`), время аптайма на карточке (`STREAM_UPTIME`).
- [ ] `[Kick OK]` **Отключение и скрытие истории поисковых запросов в ленте/просмотре** (`DISABLE_BROWSE_HISTORY`, `BrowseSearchHistory` — скрывает недавние запросы и блокирует запись новых без удаления прежних).
- [ ] `[Kick OK]` **Гибкий конструктор скрытия элементов UI плеера, шторки параметров, шапки, профиля и поля ввода чата**: кнопки плеера (`HIDE_PLAYER_CAST`, `HIDE_PLAYER_SHARE`, `HIDE_PLAYER_CLIP`, `HIDE_PLAYER_FULLSCREEN`, `HIDE_PLAYER_ROTATE`, `HIDE_PLAYER_MUTE`, `HIDE_PLAYER_MINIMIZE`, `HIDE_PLAYER_SETTINGS`), кнопки подписки/отслеживания (`HIDE_FOLLOW_SUB`, `HIDE_UNFOLLOW`), предупреждение 18+ (`HIDE_MATURE_WARNING` — для режима Android TV уже добавлено через `hideMatureWarning` в `v2.6.10`), пункты шторки параметров (`HIDE_OPTIONS_QUALITY`, `HIDE_OPTIONS_VIEWING`, `HIDE_OPTIONS_SPEED`, `HIDE_OPTIONS_EXTERNAL`, `HIDE_OPTIONS_BROADCASTER`), шапка чата и карточки VOD (`ChatHeaderSetting`, `HIDE_CHAT_TITLE`, `HIDE_HEADER_BUTTONS`, `HIDE_GIFT_BUTTON`, `HIDE_VOD_CHAT_HEADER`, `HIDE_VOD_ROW_MENU`, `HIDE_VIDEO_CARD_MENU`), мини-плеер (`HIDE_MINI_CLOSE`, `HIDE_MINI_EXPAND`), скрытие поля ввода в портрете/ландшафте/оверлее и полосы ограничений чата (`HIDE_PORTRAIT_CHAT_INPUT`, `HIDE_LANDSCAPE_CHAT_INPUT`, `HIDE_ONE_CHAT_INPUT`, `HIDE_CHAT_RESTRICTIONS`, `HIDE_CHAT_SETTINGS_BUTTON`, `IDLE_INPUT_CURSOR`, `LANDSCAPE_INPUT_VISIBLE`), кнопки и полки профиля (`HIDE_PROFILE_FOLLOW`, `HIDE_PROFILE_EDIT`, `HIDE_PROFILE_SUBSCRIBE`, `HIDE_PROFILE_GIFT`, `HIDE_PROFILE_RECAPS`, `HIDE_PROFILE_FEATURED_CLIPS`, `HIDE_PROFILE_USER_CLIPS`, `HIDE_PROFILE_CATEGORIES`, `HIDE_PROFILE_STREAMERS`).
- [ ] `[Kick OK]` **Скрытие элементов оверлея в ленте клипов (`CLIP_BUTTONS`)** — 8 переключателей (`HIDE_CLIP_AVATAR`, `HIDE_CLIP_REACTIONS`, `HIDE_CLIP_COMMENTS`, `HIDE_CLIP_SHARE`, `HIDE_CLIP_MUTE`, `HIDE_CLIP_ASPECT`, `HIDE_CLIP_MORE`, `HIDE_CLIP_FOLLOW`) для настройки оверлей-кнопок в `ClipFeedManager.kt` (`HIDE_CLIP_ASPECT` актуален только при наличии двойного формата клипа).
- [ ] `[Kick OK]` **Мастер быстрой настройки при первом запуске** (`QuickSetup`: обновлён до 11 шагов с отдельными экранами для плеера, чата, главной и клипов и учётом текущих настроек).
- [x] `[Сделано]` **Поиск, история поиска и точный числовой ввод в настройках** (`SettingsScreen` search) — мгновенный регистронезависимый поиск по всем категориям настроек с ранжированием и поддержкой составных EN/RU запросов (`SettingsSearchPolicy.kt`, строка поиска в `bottom_sheet_settings_categories.xml`, индекс и переход по категориям в `SettingsPanelManager.kt`; история поиска и `numericSlider` — опционально далее).
- [ ] `[Kick OK]` **Фоновая автозагрузка обновлений, выбор зеркала и возобновляемая докачка** (`UPDATE_AUTO_DOWNLOAD`, `ModUpdate`, `github_first`, HTTP `Range`, проверка SHA-256, `UpdateDownloadJob` + копирование версии по долгому тапу в `AboutPage`).
- [ ] `[Kick OK]` **Проксирование видеопотоков (LIVE/VOD HLS) и WebSocket чата** (`StreamProxy`, `CHAT_PROXY` — сам чекер `ProxyHealth` уже реализован).
- [ ] `[Kick OK]` **Блокировка баннеров/рекламы в ленте и UI-переключатель аналитики** (`BLOCK_DISPLAY_ADS` + вывод тумблера в `SettingsPanelManager.kt` для существующего `prefs.analyticsEnabled` в `AnalyticsManager.kt`).

### Сложно / требует адаптации под Kick
- [ ] `[Сложно / адаптация под Kick]` **Обход бана на канале (просмотр стрима и чата в гостевом режиме без аккаунта)** (`BAN_BYPASS`) — требует автоматического отката к guest-подключению плеера и WebSocket при обнаружении бана.

---

## 6. Специфичные для Twitch (`[Только Twitch]`)

> Эти функции завязаны на инфраструктуру, закрытый APK, React Native или протоколы самого Twitch и для Kick не применяются (либо имеют смысл только как справка о полном составе ReTwitch).

- [ ] `[Только Twitch]` **Блокировка вшитой в поток рекламы (VAFT / SSAI)** (`AdSettings.blockSsaiAds`, `VAFT_LOW_LATENCY`, `VAFT_BLOCKING_LABEL`, `VAFT_LOG` включая лог разрешений master-плейлиста и `PlayerStats.qualityOptions`, выбор `PlayerType` для `usher`-запросов).
- [ ] `[Только Twitch]` **Блокировка клиентских видео- и аудиорекламных роликов** (`AdSettings.blockClientAds`).
- [ ] `[Только Twitch]` **Приватный просмотр Twitch (гостевые токены потока/VOD/клипа без телеметрии `Spade`)** (`PRIVATE_VIEWING`, `PrivateClipPlayback` — оставляет чат доступным, но пропускает события просмотра и обновление позиции; саму идею локального режима инкогнито без записи истории просмотров можно при желании адаптировать под Kick отдельно).
- [ ] `[Только Twitch]` **Скрытие предложений Twitch Turbo, скидок на подписки и баннера «Tap Follow!»** (`HIDE_PROMOTIONS`, `HIDE_SOCIAL_GIFT_SUBS`, `HIDE_GIFT_BANNERS`).
- [ ] `[Только Twitch]` **Скрытие окна Twitch про cookie и предпочтения рекламы** (`HIDE_COOKIE_CONSENT`).
- [ ] `[Только Twitch]` **Просмотр записей для подписчиков без подписки (TwitchNoSub)** (`SUB_VODS`).
- [ ] `[Только Twitch]` **Автосбор баллов канала Twitch (нажатие на сундук)** (`ChatSettings.autoClaimPoints`).
- [ ] `[Только Twitch]` **Кулдаун наград за баллы канала (`REWARD_STATUS`), кнопка Bits (`HIDE_BITS_BUTTON`), кнопка и баланс баллов (`HIDE_POINTS_PORTRAIT`, `HIDE_POINTS_LANDSCAPE`, `POINTS_BALANCE_LANDSCAPE`, `POINTS_BALANCE_UNDER_ICON`), платные закрепы Cheers (`HIDE_PINNED_CHEERS`)**.
- [ ] `[Только Twitch]` **Скрытие Twitch-баннеров над чатом**: Hype Train (`HIDE_HYPE_TRAIN`), Shared Chat / Stream Together (`HIDE_SHARED_CHAT`), Drops-баннер (`HIDE_DROPS_BANNER`), Shoutout (`HIDE_SHOUTOUT`), Прогнозы/опросы Twitch (`HIDE_PREDICTIONS`), Рейды (`HIDE_RAID_BANNER`).
- [ ] `[Только Twitch]` **Настройки закреплённых сообщений стримера/модов Twitch и нативных GIF** (`ChatFilters.pinnedMode`, `HIDE_NATIVE_GIFS`).
- [ ] `[Только Twitch]` **Скрытие расширений канала Twitch (`HIDE_EXTENSIONS`) и таблиц лидеров (`HIDE_LEADERBOARDS`)**.
- [ ] `[Только Twitch]` **Значок серии просмотров Twitch в «Отслеживаемом» (`FOLLOWING_STREAK_TAG`)**.
- [ ] `[Только Twitch]` **Выбор типа страницы канала Twitch (Нативная / React Native)** (`LandingSettings.channelPageMode`) и скрытие кнопки управления стримами (`HIDE_PROFILE_STREAM_MANAGER`).
- [ ] `[Только Twitch]` **Патчи и фиксы React Native / вертикального плеера / полок Twitch**: `FEED_TAB_INDICATOR`, `FRESH_RN_PREVIEWS`, `ALL_FOLLOWED_CATEGORIES`, `FOLLOWING_CATEGORY_TAP`, `LAYOUT_PICKER_ICONS`, `HIDE_VERTICAL_BUTTONS`, `HIDE_VERTICAL_PANEL`, `HIDE_LIVE_FOLLOWED_SHELF`, `HIDE_LIVE_CLIPS_SHELF`.
- [ ] `[Только Twitch]` **Резервная догрузка публичного профиля и значков зрителя при пустой карточке Twitch GQL** (`ViewerCardDetails`).
- [ ] `[Только Twitch]` **Сервис истории чата Robotty** (`ROBOTTY_HISTORY` — работает через публичный API Twitch-логов).
- [ ] `[Только Twitch]` **Экосистема RTE (ReYohoho Twitch Extension)**: подписка RTE, друзья RTE (`FRIENDS_HOME`, `RTE_FRIENDS`, `FRIEND_BUTTON`), значок RTE (`rteBadges`), публичные прокси (`ProxyBackend`: `PERFPROD_AS`, `LUMINOUS_EU`/`EU2`/`AS`, `RTE_PROXY4..7`, `TTV_LOL_PRO`, `CUSTOM`; предупреждение `proxyNoDrops`).
- [ ] `[Только Twitch]` **Теневой чат RTE (`JailChat` / `JailLine`), фикс сброса VOD после рекламы (`VodAdResumeFix`) и виджет сбора (`BoostyGoal`)**.
- [ ] `[Только Twitch]` **Редактор экспериментов Twitch (флаги Eppo)** (`ExperimentsPage`).
- [ ] `[Только Twitch]` **Вход в изменённом Twitch-приложении (`FIX_LOGIN`), `GLOBAL_BADGES_NOW`, `VOD_CHAT_EMOTES` (фикс кириллицы в токенизаторе Twitch), `HIDE_CHAT_MODE_POPUP`**.
- [ ] `[Только Twitch]` **Раздельный выбор языка интерфейса Twitch (33 локали) и языка настроек мода (`TwitchLanguage`)** — в KCIKTV открытые нативные `strings.xml`.
- [ ] `[Только Twitch]` **Экспорт/импорт пользовательских файлов перевода поверх закрытого APK** (`TranslationFiles`) — в KCIKTV открытые `strings.xml`.
- [ ] `[Только Twitch]` **Отключение трекеров Twitch SDK (`BLOCK_TRACKERS`: Comscore, Sentry, Crashlytics, Open Measurement), `DiagProbe` граф компонентов и тест краша AppMetrica (`menuTestCrash`)**.
