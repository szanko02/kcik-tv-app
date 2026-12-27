# Changelog

Все заметные изменения форка `szanko02/kcik-tv-app` документируются в этом файле.

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/).

## [Unreleased]

## [2.7.1] - 2026-12-27

### Добавлено
- **Перемотка прямого эфира (Live DVR) с синхронным чатом на телефоне и Android TV (`LiveDvrManager`, `VodManager`, `PlaybackControlManager`, `TvVodPlaybackController`, `tv/PlayerActivity`):**
  - На мобильном при отмотке лайв-стрима (`-10 с`, `+10 с`, ползунок) живой Pusher-чат автоматически отключается, поле ввода скрывается и запускается `VodChatReplayBuffer` с историей чата, синхронизированной с отмотанным временем (с 30-секундной догрузкой сообщений); при возврате в эфир живой чат и поле ввода восстанавливаются.
  - В режиме Android TV добавлена перемотка прямого эфира: кнопка «Перемотка» (`btnRewindQuick`) в быстром меню, прямой запуск по `KEYCODE_MEDIA_REWIND`, фоновый предзапрос DVR-URL (`prefetchLiveDvrUrl`), режим `TvVodPlaybackController.PlaybackMode.LIVE_DVR` с ползунком, `±15 с`, «К времени», скоростью `0.5x–2x`, бейджем отставания `DVR • -MM:SS`, кнопкой «В эфир», автовозвратом у края эфира и синхронным повтором чата (`TvVodChatReplayController`, заголовок `DVR • Повтор чата`).
- **Переход к точному времени в записях и DVR на Android TV (`TvVodPlaybackController`, `layout_tv_vod_controls.xml`):**
  - Добавлена кнопка «К времени» (`btnTvVodJumpToTime`) и D-pad диалог выбора Ч:М:С (Вверх/Вниз `±1` / удержание `±5`, Влево/Вправо смена поля, OK переход) с мгновенной синхронизацией чата.
- **Группировка уведомлений (`NotificationGroupHelper`, `StreamLiveNotificationWorker`, `MentionsManager`):**
  - При накоплении 2 и более активных уведомлений о стримах или упоминаниях автоматически публикуется сворачиваемое summary-уведомление (`setGroupSummary(true)`, `InboxStyle`, `GROUP_ALERT_CHILDREN` без дублирования звука и с акцентным цветом темы).
- **Фирменные тосты с иконкой Kick (`AppToast`, `layout_app_toast.xml`, `AndroidManifest.xml`):**
  - Все 312 вызовов `Toast.makeText` в 46 файлах переведены на `AppToast.makeText`: в foreground отображается тёмная капсула с иконкой Kick под акцент активной темы (устраняет баг Android 12+ SystemUI с зелёным роботом после обновления APK поверх), с безопасным fallback на системный `Toast` в фоне/PiP; в манифест добавлен `android:roundIcon` для `<application>` и всех 7 `<activity-alias>`.

### Исправлено
- **Перемотка ползунка записей (VOD) пультом на Android TV (`TvVodPlaybackController`, `TvVodScrubPolicy`):** перехват `DPAD_LEFT`/`DPAD_RIGHT` на `tvVodSeekBar` до `AbsSeekBar.onKeyDown()` с ускоряющимся шагом (`15 → 30 → 60 → 120 с`), фиксацией по отпусканию / `350 мс`, удержанием позиции на время буферизации (`1800 мс`) и видимой рамкой фокуса.
- **Пустой чат после перемотки VOD (`VodChatReplayBuffer`, `VodManager`, `TvVodChatReplayController`):** догрузка истории перед точкой перемотки увеличена до `30 с` (до 30 последних сообщений быстрой цепочкой по `25 мс` с немедленным сбросом в ленту и 3-секундным окном стабилизации позиции на мобильном).
- **Кнопка «Вернуться в эфир» на записях и офлайн-каналах (`PlaybackStatusManager`, `ChannelUiManager`, `ChannelProfileManager`, `VodManager`):** кнопка скрыта на завершённых VOD, клипах и офлайн-каналах и показывается только в режиме Live DVR или на активной записи текущего прямого эфира (`video.isLive && channel.isLive`).
- **Обрезанный значок уведомлений (`ic_notification.xml`):** масштаб логотипа скорректирован с `1.85` до `1.20`, чтобы логотип не выходил за границы viewport и не обрезался круглой маской Android 12+.
- **Рывок панели информации о канале по `OK` на Android TV (`tv/PlayerActivity`):** отменены незавершённые анимации с `withEndAction(null).cancel()`, уменьшен ход выезда `channelInfoOverlay` и `quickMenuOverlay` с `220 dp` до `36 dp` (`240 мс`), аптайм обновляется до старта анимации.

### Тесты
- Добавлены `TvVodScrubPolicyTest`, `AppToastPolicyTest`, `NotificationGroupHelperTest`; расширены `VodChatReplayBufferTest` и `PlaybackStatusPolicyTest` — всего **81** набор / **636** юнит-тестов.

## [2.7.0] - 2026-12-25

### Добавлено
- **Восстановление зависшего потока и выключение экрана (`PlayerStallPolicy`, `PlayerManager`, `LiveDvrManager`, `VodManager`, `tv/PlayerActivity`):**
  - Автоперезапуск при длительной буферизации (`10 / 20 / 30 / 60 с`) с экспоненциальным backoff и лимитом попыток, сохранением позиции DVR и состояния мини-плеера (включая асинхронные клипы через `autoReloadSessionId`) и поддержкой на Android TV.
  - Опция «Выключать экран при зависании/окончании» (`SCREEN_OFF_STALLED`) на телефоне и ТВ.
- **Жесты плеера, качество по сети и HUD-индикаторы (`PlayerBrightnessVolumeGesturePolicy`, `NetworkQualityPolicy`, `BatteryLevelDrawable`, `PlaybackStatusManager`, `ViewerCountManager`, `MiniPlayerSwipePolicy`):**
  - Жесты яркости (слева) и громкости (справа) в полноэкранном и вертикальном режимах с восстановлением `BRIGHTNESS_OVERRIDE_NONE` и защитой от мультитач-скачков.
  - Раздельное стартовое качество для Wi-Fi и мобильной сети (`defaultQualityWifi` / `defaultQualityCellular`) с единым расчётом по короткой стороне (`effectiveResolution`) для портретных и альбомных потоков.
  - Режим обычной задержки (`NORMAL_LATENCY`), кнопка быстрого обновления потока на оверлее, прозрачные HUD-индикаторы задержки (обновление в реальном времени каждую `1 с`) и батареи в полноэкранном режиме (миниатюрная иконка `BatteryLevelDrawable` с пропорциональным заполнением и `%`), счётчик активных чаттеров рядом со зрителями.
  - Отключение мини-плеера (`NO_MINI_PLAYER`) и свайп для закрытия мини-плеера (`MINI_PLAYER_SWIPE_CLOSE`).
- **Начальный экран, избранные каналы и навигация (`StartupScreenPolicy`, `FavoriteChannelsPolicy`, `FollowingManager`, `MobilePlayerActivity`):**
  - Выбор начального экрана при запуске приложения (Главная, Подписки, Обзор, Категории, Клипы, Лента).
  - Избранные каналы со звёздочкой, закрепляемые вверху «Подписок» (переключение из меню `⋮` канала для отслеживаемых каналов).
  - Прокрутка наверх при повторном нажатии на активную вкладку нижней навигации (`LIVE_TAB_TO_TOP`).
- **Чат: фильтры, подсветка, блэклист и QoL (`ChatBlacklistPolicy`, `ChatNoiseFilterPolicy`, `ChatAdapter`, `ChatUiManager`, `OverlayManager`, `DialogUtils`, `tv/PlayerActivity`, `TvVodChatReplayController`):**
  - Чёрный список слов и пользователей с мгновенной очисткой ленты, фильтрацией цитат и закреплённых сообщений, синхронизацией на Android TV (live, история и повтор чата VOD) и D-pad редактором.
  - Фильтры шума чата (скрытие ботов, уведомлений о подписках, наград за баллы, служебных сообщений), пользовательские слова подсветки (`chatHighlightWords`), чередование фона строк и цветной `/me` на телефоне и ТВ.
  - «Копировать и отправить» (с блокировкой выполнения `/`-команд и сохранением черновика/ответа/поздравления), отключение предупреждения для ссылок (`KickDeepLinkParser`-маршрутизация), авто-PiP при открытии ссылок из чата (`CHAT_LINK_PIP`) и отключение тоста копирования (`NO_COPY_TOAST`).
- **Быстрые фоновые уведомления о стримах (`LiveNotificationAlarmReceiver`, `NotificationWorkScheduler`, `StreamLiveNotificationWorker`, `LiveStreamNotificationPolicy`):**
  - Гибридный энергоэффективный цикл (`AlarmManager.setAndAllowWhileIdle` + `OneTimeWorkRequest(NetworkType.CONNECTED)` + 15-мин `PeriodicWorkRequest`), интервалы `5 / 10 / 15 / 30 / 60 мин`, автоматическое замедление в Battery Saver, экспоненциальный backoff до 120 мин, один запрос к API вместо N, сброс состояния по владельцу аккаунта и fallback `v1 401 -> v2` с подтверждением сессии перед отменой.
- **Переработка настроек в стиле ReTwitch, поиск и бейджи `NEW` (`SettingsPanelManager`, `SettingsSearchPolicy`, `SettingsNewBadgePolicy`, `SettingsNewBadgeViewHelper`):**
  - 4 группы (**Просмотр**, **Общение**, **Приложение**, **Сервис**) → 7 категорий + 3 подстраницы внутри «Плеера» с секциями и разделителями; мгновенный поиск по всем настройкам и значки `NEW` для новых разделов/пунктов.

### Исправлено
- **Клипы Kick `API error: 404` (`ChannelRepository`, `LiveStreamsApiService`, `ClipPlayResponse`, `VodManager`, `ChatAdapter`, `KickDeepLinkParser`):** переход на `web.kick.com/api/v1/clips/{clipId}` с fallback на v2 для превью клипов в чате и воспроизведения.
- **120 Гц в чате (`DisplayRefreshRatePolicy`, `PlayerManager`, `MobilePlayerActivity`, `ChatUiManager`):** убрана принудительная фиксация окна и `SurfaceView` на 60 Гц в обычном режиме, запрашивается максимальная частота экрана для текущего разрешения; убраны лишние `requestLayout()` при прокрутке чата, батчинг выровнен по `Choreographer` vsync.
- **Material You: скругления как в стандартной теме (`ThemeEngine`):** убрано двойное масштабирование плотности (`cs.newDrawable(res)` → `cs.newDrawable()`) для программных `GradientDrawable` и сохранены нативные скругления диалогов; тема меняет только палитру.
- **Бесконечный кружок загрузки из `v2.6.9` (`WebViewManager`, `MobilePlayerActivity`, `KcikApplication`, `PreloadCache`, `CustomAppGlideModule`, `AppStorageOptimizer`):** выделен отдельный `wakeTimeoutHandler`, исправлено зависание `authWebView` на `about:blank`, убран агрессивный сброс кэшей по `TRIM_MEMORY_UI_HIDDEN` и процессные `WebView.clearCache(true)`, возвращены прежние размеры кэшей Glide и RecyclerView.
- **Приватность диагностики, изоляция аккаунтов и гонки плеера/чата/ленты:** личные списки (блэклист, подсветка, избранное) заменены счётчиками в диагностических логах (`DiagnosticSettingsRedactor`); кэши подписок и «Главной» привязаны к владельцу аккаунта; исправлены гонки DVR/клипов/MediaSession-паузы/ленты стримов/переключения каналов в чате.

### Сборка и тесты
- В `gradle.properties` добавлены `org.gradle.daemon=false` и `kotlin.compiler.execution.strategy=in-process` (0 зависших процессов `java.exe` в ОЗУ после сборки).
- Добавлены и расширены модульные тесты: **78** наборов / **619** юнит-тестов (против 45 / 367 в v2.6.12).

## [2.6.12] - 2026-12-17

### Исправлено
- **Android TV QR-вход: адаптивная вёрстка `loginPanel`:** двухколоночная раскладка (`layout_weight="1"`, отступы `36dp`), `ScrollView` для левой карточки с 2FA, `qrCodeContainer` `168dp`, сокращённые `qr_login_instructions` с рекомендацией KCIKTV Mobile, тихая зона QR `margin = 2`. 6 проверочных цифр и кнопка «Повторить» больше не обрезаются ни на 1080p TV (`960×540dp`, 5% overscan, `fontScale=1.15`), ни на узких `800×450dp` экранах.
- **Android TV QR-вход: WebSocket и жизненный цикл:** добавлен `TvQrLoginStateMachine`; QR показывается только после подтверждения Centrifugo `subscribe` ACK (при отключённом WS вызывается `manualReconnect()`, таймаут 10 с -> статус + кнопка «Повторить» с новым UUID). Обработан серверный `unsubscribe` push (`onTvSetupUnsubscribed`), QR мгновенно скрывается, `SetupTvEvent` дедуплицируется. `MenuState.LOGIN` защищён от `showInfoOverlay()` / `StreamerIsLive`, видео и чат восстанавливаются после `onStop -> onResume`, фокус D-pad удерживается внутри `loginPanel`.
- **Android TV вход по почте и паролю (HTTP 429 и тихий таймаут):** `webViewContainer` переводится в `360×640dp` `VISIBLE` (`alpha=0.01`, `blocksDescendants`) при открытом логине и в `GONE` при закрытии (`playerView.visibility` не меняется — инвариант Allwinner H616). Убрано ложное срабатывание `script[src*="fp"]`; добавлена реальная проверка готовности `window.KPSDK`/`window._kpsdk` (`15s`); запрещена отправка неподписанного POST без `x-kpsdk-ct`; исправлен `Sec-Ch-Ua-Mobile`. Авто-фолбек `webview_direct` при 429 / отсутствии `x-kpsdk-ct` (и primary на API < 26 без `SCOPE_ALL`). Исправлено проглатывание `TimeoutCancellationException`, добавлены обработчики ошибок WebView, `tvEmailLoginJob` отменяется при закрытии, cookies берутся снимком из `CookieManager`, сообщения об ошибках понятные и локализованные. Удалён неиспользуемый `LoginJsInterface.onLoginBody`.

### Улучшено
- **Диагностика и приватность:** события `DiagnosticLogger` (`TvQrLogin`, `TvEmailLogin`) и маскирование UUID в путях (`[redacted]`) в `RetrofitClient` и `KcikChatWebSocket` без логирования токенов, паролей, куки, кодов и тел ответов.

### Тесты
- Добавлен `TvQrLoginStateMachineTest` (20 тестов), расширен `TvLoginPolicyTest` (10 тестов); всего 45 наборов / 367 юнит-тестов.

## [2.6.11] - 2026-12-15

### Добавлено
- **Повтор исторического чата VOD в Android TV (`VodChatReplayBuffer` + `TvVodChatPolicy` + `TvVodChatReplayController` + `tv/PlayerActivity.kt` + `activity_player.xml`):**
  - Общая машина состояний `VodChatReplayBuffer` (5-секундные страницы истории, буфер на 15–20 с вперёд, тикер `250 мс`, экспоненциальный backoff с джиттером) перенесена из `mobile.ui.player` в `shared.ui.chat` (также обновлены `VodManager.kt` и `VodChatReplayBufferTest` — 24 теста) для переиспользования в Mobile и Android TV.
  - Реализованы политика `TvVodChatPolicy` (+ 9 юнит-тестов `TvVodChatPolicyTest`) и контроллер `TvVodChatReplayController` (+ 11 юнит-тестов `TvVodChatReplayControllerTest`) с синхронизацией по позиции VOD, перемоткой `±15 с`, скроббингом seekbar (`TvVodPlaybackController.onScrubbingChanged`), повтором с `00:00` после окончания (`Player.State.ENDED`) и начальным восстановлением сохранённой позиции (`pendingVodResumePos`) без ложного сброса.
  - Реализовано каскадное определение времени старта VOD (`resolveVideoStartTimeMs`): параллельный запрос `getChatInfo` и разбор HLS-манифеста `#EXT-X-PROGRAM-DATE-TIME:` (`extractHlsVariantUrl` / `extractHlsProgramDateTimeMs`) через производный `hlsProbeClient` (без `HttpLoggingInterceptor` в debug, `callTimeout = 5 с`, лимит чтения `256 КиБ`) с фолбэком на метаданные (`video.startTime`, `video.video?.createdAt`, `video.createdAt`); парсинг и UTC ISO-форматирование (`formatUtcIsoMillis`) совместимы с API 23+ через `IsoTimeUtils` и `ThreadLocal<SimpleDateFormat>` без `java.time.*`.
  - Внедрена остановка сетевых запросов и таймеров на паузе (`TickMode.DRAIN_ONLY`), при скрытом чате, в режиме PiP и в фоне (`onStop`, `TvVodChatPolicy.shouldRunReplay`), ограничение памяти для TV / low-RAM (`ChatAdapter.setMaxMessageLimit(200)` и окно буфера `TV_VOD_MAX_PAGES = 16` страниц = 80 с), а также статусная шапка чата `tvVodChatHeader` с темами `ThemeEngine` / Material You (`VOD • Повтор чата` / `Повтор чата недоступен`) без отката в live-чат.

### Исправлено
- **Защита воспроизведения VOD и возврат к live-эфиру в Android TV (`tv/PlayerActivity.kt`):**
  - Добавлена проверка `isVodSessionOrLoading()`, защищающая активный или загружаемый VOD от ложного переключения на эфир по Pusher-событию `StreamerIsLive`, от 5-минутного фонового `refreshGlobalList()` и от попадания live-сообщений в чат (`connectToChat()`, `enqueueTvChatMessage()`, `flushPendingTvChatMessages()`).
  - Добавлен хелпер `shouldRestoreLiveAfterChannelProfileClose()`, корректно восстанавливающий live-эфир и живой чат текущего канала при закрытии профиля канала кнопкой «Назад» после выхода из VOD.
- **Тонкая серая `1dp`-полоска по верхнему краю в полноэкранном мобильном плеере (`activity_mobile_player.xml` + `MobilePlayerActivity.kt`):**
  - Устранена полоска разделителя `headerDivider` (`1dp`, `palette.divider` / `#2C2C2E` в стандартной теме), остававшаяся на `y = 0` в полноэкранном режиме (особенно заметная при боковом чате `SIDE_BY_SIDE` на AMOLED-экранах вроде iQOO Z9): `headerDivider` перенесён внутрь `mobileHeader` (`android:orientation="vertical"`) под `mobileHeaderContent`, а системные inset-отступы в `setOnApplyWindowInsetsListener` перенесены с `mobileHeader` на `mobileHeaderContent`.

## [2.6.10] - 2026-12-14

### Добавлено
- **Ежедневный кейс / открытие наград в Android TV (`TvDailyRewardOverlay` + `TvDailyRewardPolicy` + `layout_tv_daily_reward.xml` + `tv/PlayerActivity.kt`):**
  - Добавлен полноэкранный 16:9-оверлей ежедневного кейса с двухколоночной раскладкой, поддержкой тем `ThemeEngine` / Material You и выделенным перехватом фокуса с пульта (`MenuState.DAILY_REWARD` в `onKeyDown` и `updateFocusLinks()`).
  - Поддержаны все состояния цикла наград (`TvDailyRewardPolicy.resolveState`): требование авторизации (`LOGIN_REQUIRED` с переходом ко входу), загрузка и ошибка с повтором (`RETRY`), заблокированный прогресс просмотра (`LOCKED` — счётчик оставшихся часов/минут, `ProgressBar` и бегущая строка коллекционных карточек), готовность к открытию (`READY`) и встроенная таблица шансов редкости (`sortDropTable` от `mythic` до `common`).
  - Реализована горизонтальная прокрутка рулетки (`startInlineRoulette` / `runHorizontalReelSpin`) с предзагрузкой карточек через `Glide` (таймаут `6000 мс`), мгновенным пропуском анимации по `Назад` / `OK` (`Enter` / `Space` / клик) и уважением настройки `animationsEnabled`, а также экран результата с 3D-разворотом карты, бликом, бейджем редкости и показом компенсации времени просмотра при дубликате (`consolation`).
  - Добавлены точки входа в боковом меню (`btnDrawerDailyReward`) и быстром меню (`btnDailyRewardQuick`) в `activity_player.xml` с зелёными индикаторными точками готовности (`dailyRewardDrawerDot` / `dailyRewardQuickDot`), обновляемыми при старте, возврате в приложение (`onResume`) и смене аккаунта (`refreshAvailability()`).
  - Вынесена чистая политика `TvDailyRewardPolicy` с юнит-тестами `TvDailyRewardPolicyTest`.
- **Учёт времени просмотра (Watch-Time Tracking) в Android TV (`TvViewerSessionController` + `TvViewerSessionPolicy` + `KickViewerWebSocket`):**
  - В `tv/PlayerActivity.kt` подключён `TvViewerSessionController`, управляющий `KickViewerWebSocket` (`channel_handshake` и события `tracking.user.watch.livestream`) для учёта времени просмотра на Android TV — в том числе когда боковой чат скрыт (`isChatVisible == false`).
  - Расширена модель `ChannelRepository.ChatInfo` полем `livestreamId`, а в `TvViewerSessionPolicy.resolveNumericChannelId` добавлено разрешение числового `channelId` (включая списки «Отслеживаемое», где строковый `id` элемента может содержать `slug`).
  - Обновлены `ChannelApiService.getViewerToken` и `ChannelRepository.getViewerToken(authToken)`: добавлены заголовки `Accept: application/json`, `Origin: https://kick.com`, `Referer: https://kick.com/`, `Authorization: Bearer ...`, `x-client-token` и `x-request-id` (`<ms>.<rand6>`), разбор форматов `{"data":{"token":"..."}}` и `{"token":"..."}`, дедупликация сессий, обновление токена при переподключении, опциональный WebView-фолбэк при `403`/`429` и защита от гонок по `generation`.
  - Хост `websockets.kick.com` добавлен в `RetrofitClient.PROXY_ELIGIBLE_HOSTS`.
  - Условия активности сессии вынесены в `TvViewerSessionPolicy.resolveSessionAction` (+ юнит-тесты `TvViewerSessionPolicyTest`), с чистым отключением при паузе/остановке, переходе в VOD, офлайне, окне 18+, выходе из аккаунта и `release()` в `onDestroy()`.
- **Настройка пропуска предупреждения 18+ и защита D-Pad на экране подтверждения (`TvMatureGatePolicy` + `AppPreferences` + `SettingsPanelManager` + `tv/PlayerActivity.kt`):**
  - В **Настройки -> Плеер** (в меню настроек ТВ и на мобильном экране настроек) добавлен тумблер «Скрывать предупреждение 18+» (`hideMatureWarning` / ключ `hide_mature_warning` в `AppPreferences` с поддержкой JSON-бэкапа и защитой ключа в `ChatDefaultsResetTest`).
  - В `tv/PlayerActivity.kt`, `activity_player.xml` и `TvMatureGatePolicy` (+ юнит-тесты `TvMatureGatePolicyTest`) исправлен фокус и жизненный цикл `matureWarningOverlay`: мгновенный захват фокуса на `btnMatureAccept` в 1 нажатие (блокировка подлежащего `playerContainer`, `matureFocusGuardRunnable`, отмена перекрывающих анимаций, перехват D-Pad), запрет автоскрытия модального экрана таймером `INFO`, безопасный `CH+`/`CH-` без ложного сброса на одиночных списках и корректное восстановление состояния (`resolveResumePlaybackAction`) после `onStop()`/`onResume()`; в `ChannelItem.fromChannelDetailResponse()` сохранён перенос флага `isMature` (+ `ChannelItemMapperTest`).

### Исправлено
- **Вход по Email/паролю и QR-коду на Android TV (включая Mi TV P1) (`TvLoginPolicy` + `QRScannerActivity` + `AndroidManifest.xml` + `LoginUserAgentHelper` + `tv/PlayerActivity.kt`):**
  - *Email и пароль на ТВ:* устранён конфликт заголовков, из-за которого `RetrofitClient.proxiedOkHttpClient` принудительно перезаписывал `User-Agent` строкой `OPR/94.0.0.0`. Добавлен изолированный `buildTvLoginHttpClient()` (без `OPR/94`-перехватчика, с `MODERN_TLS`, `HTTP_2`/`HTTP_1_1`, `followRedirects(false)`, `CookieJar.NO_COOKIES` и поддержкой прокси при `SCOPE_ALL`), использующий динамический профиль реального WebView устройства (`LoginUserAgentHelper.buildProfile()` -> `tvLoginBrowserProfile`).
  - *Синхронизация KPSDK/Kasada и разбор ошибок:* добавлен предварительный запрос `https://kick.com/kick-token-provider` (`warmupAndLoadLoginWebView`) с сохранением `Set-Cookie` в `CookieManager`, ожидание готовности `isKpsdkReady` / `kpsdkReadyDeferred` (до `6 с`), проверка origin `TvLoginPolicy.isValidWebViewLoginOrigin()`, полный набор браузерных заголовков `POST /mobile/login` (`Sec-Ch-Ua*`, `Origin`, `Sec-Fetch-*`, `Upgrade-Insecure-Requests`, `Accept-Encoding: gzip, deflate`), распаковка GZIP-ответов (`GZIPInputStream`), CORS-заголовки в `WebResourceResponse` и парсер ошибок `TvLoginPolicy.extractLoginErrorMessage()` (`message`, `error`, `errors`).
  - *QR-вход для ТВ:* в `LauncherActivity.kt` и `QRScannerActivity.kt` добавлена единая маршрутизация deep-ссылок `http(s)://kick.com/tv/login` (включая `www.`/`m.`) и `kciktv://tv-login` через `TvLoginPolicy.parseTvLinkUri()` без дублирования фильтров в `AndroidManifest.xml` (`QRScannerActivity` оставлена с `android:exported="false"`, при открытии по deep-ссылке кнопка отмены завершает экран без запуска камеры), открывающая подтверждение входа сразу в приложении в обход страницы `kick.com/tv/login`, возвращающей HTTP 404 в обычном браузере; обновлены EN/RU-инструкции `qr_login_instructions` (+ `scripts/translate_ru.py`).
  - *Очистка сессии и список аккаунтов:* добавлена отписка от канала Pusher (`unsubscribeFromTvSetup`) при перегенерации QR и закрытии экрана входа (`cleanupTvLoginSession`), сохранение нового аккаунта в общий список (`prefs.commitActiveAccountToList()`), а также автопереподключение `tvViewerSessionController` и обновление индикатора ежедневного кейса после входа. Вынесена политика `TvLoginPolicy` (+ юнит-тесты `TvLoginPolicyTest`).
- **Адаптивный битрейт (ABR), стабильность на мобильной точке доступа и сохранение ручного качества на Android TV (`TvPlaybackAbrPolicy` + `tv/PlayerActivity.kt` + `PlayerManager.kt` + `SettingsPanelManager.kt`):**
  - Внедрена политика `TvPlaybackAbrPolicy` (+ юнит-тесты `TvPlaybackAbrPolicyTest`) и системный `ConnectivityManager.NetworkCallback` для распознавания как сотовой сети, так и лимитного Wi-Fi / мобильных точек доступа (`isMeteredMobileOrHotspot`, включая `PlayerManager.kt`).
  - Перенастроена буферизация live-потоков для IVS Player (`resolveLiveBufferConfig`): отключён принудительный `setRebufferToLive(true)` (`CatchUpMode::SkipAhead`, рвущий поток при микропросадках) в пользу `NetworkRecoveryMode.RESUME` и `High-Stability`-режима (`liveLowLatencyEnabled = false`, `initialBufferDurationMs = 3500 мс` вместо `2000 мс`, отключение ускорения catch-up) на мобильных точках доступа либо после `>= 2` повторных буферизаций за `45 с` (`onRebuffering`). Watchdog зависаний переведён на прямое чтение `player.statistics` (`isPlaybackFrozenTick` / `shouldTriggerStallRetry` за `12` тиков).
  - Исправлено ограничение битрейта на мобильной сети (`selectVideoAutoMaxQuality` через `setAutoMaxQuality` с исключением `0x0` аудиодорожек и расчётом по короткой стороне) и сохранено ручное разрешение при смене источника, перезапуске и смене сети (`preferredManualQuality`, защита `waitingForSourceManifest` до готовности нового манифеста, `resolveManualQuality` с откатом в Auto только при отсутствии выбранного разрешения в новом манифесте). Нормализованы значения `mobileQualityLimit` (`canonicalMobileQualityLimit`), дедуплицировано обновление бейджей разрешения/FPS и сокращены лишние перерисовки скрытого оверлея ТВ (`setInfoOverlayMarqueeActive`, `clearPendingTvChatBuffer()`).
- **Ленты стримов/клипов и таймер сна в мобильном плеере (`FeedPlaybackPolicy` + `SleepTimerPolicy` + `StreamFeedManager` + `ClipFeedManager` + `SleepTimerManager` + `MobilePlayerActivity`):**
  - *Ленты (`FeedPlaybackPolicy` + `FeedPlaybackPolicyTest`):* в `StreamFeedManager` введена привязка загрузок к слотам плееров (`loadJobs` + `feedPlayerSessionId`) и проверка `FeedPlaybackPolicy.streamLoadTarget()` (`IGNORE` / `CURRENT` / `PRELOAD`), предотвращающая запуск устаревших сетевых ответов в чужих слотах при быстрых свайпах или обновлении списка (`cancelPendingLoads()`). В `ClipFeedManager` добавлен `ClipFeedResumeTracker` для сохранения позиции клипа при временном скрытии ленты (`pauseAndHideFeed()` -> `resumeFeed()`).
  - *Таймер сна (`SleepTimerPolicy` + `SleepTimerManager` + `SleepTimerPolicyTest`):* разграничены состояния паузы по таймеру (`isPausedBySleepTimer`) и закрытия приложения (`isClosingAppForSleepTimer`); после паузы по таймеру возврат из фона (`onResume`), выход из PiP (`PipStateManager`), догрузка потока (`PlayerManager`), старт VOD (`VodManager`) и события лент (`ClipFeedManager` / `StreamFeedManager`) больше не возобновляют воспроизведение автоматически без явного действия пользователя.

## [2.6.9] - 2026-12-10

### Исправлено
- **Размер видео при автоповороте из портрета в ландшафт (`FullscreenSurfaceSyncPolicy` + `FullscreenToggleManager` + `MobilePlayerActivity`):** Устранён баг, из-за которого `AutoTransition` (`ChangeBounds`) при `fromConfigChange = true` возвращал границы `playerView` на кадре `t = 0` к портретным (`1080×607`) до выполнения асинхронного `PlayerView$2`, из-за чего IVS `SurfaceView` оставался зажатым в центре горизонтального экрана. Вынесена политика `FullscreenSurfaceSyncPolicy` (+ 5 юнит-тестов `FullscreenSurfaceSyncPolicyTest`), `videoContainer` и `playerView` исключены из `ChangeBounds`, нормализованы констрейнты `videoContainer`, добавлен `onLandscapeFullscreenConfigSettled()` и постоянный (отключаемый в PiP) `OnLayoutChangeListener` синхронизации `SurfaceView`.
- **Отображение пользовательских заметок (`whats-new.md`) в окне обновлений и «Что нового»:** `GithubReleaseFallbackParser.parseExpandedAssets()` теперь извлекает `whats-new.md` наравне с `.apk` при переключении на Atom-фолбэк (`HTTP 403` от GitHub REST API); в `UpdateRepository.getFriendlyReleaseNotes()` добавлен детерминированный fallback URL `releases/download/<tag>/whats-new.md` с кэшированием `404`/`410` для старых релизов, проверкой всей цепочки редиректов по доверенным хостам GitHub/CDN, лимитом `256 КБ` и `callTimeout = 20s` для прокси-фейловера; в `WhatsNewParser` исправлен пропуск секции `## [Unreleased]` и добавлен `formatForDialogSpanned()` (+ `WhatsNewParserTest`) с форматированием заголовков и жирного текста для Mobile (`SettingsPanelManager`) и Android TV (`tv/PlayerActivity`), а `WhatsNewSheetManager` догружает удалённый `whats-new.md` для ещё не встроенных версий.
- **Зависание индикатора подключения зрительского WebSocket (`WebViewManager` + `OverlayManager`):** Устранены гонки при ленивом пробуждении `authWebView`: добавлена проверка `hasInFlightBridgeWork()` перед `onPause()`, ожидание колбэка `evaluateJavascript(bridgeScript)`, ограничение `onTrimMemory()` строго на фоновый `TRIM_MEMORY_UI_HIDDEN`, таймауты `12 с` / `10 с` и отмена при смене канала (`cancelPendingViewerSocketStart()`).

### Оптимизировано
- **Размер APK и дисковый кэш (`build.gradle.kts`, `AppStorageOptimizer`, `CustomAppGlideModule`, `FontManager`, `MentionStore`, `SettingsPanelManager`):** Включено `jniLibs.useLegacyPackaging = true` (сжатие `.so` всех 4 универсальных ABI: APK уменьшен с `21.15` до `~12.6 МБ`, `-40.4%`, с нативной распаковкой нужной архитектуры на Android 6–10); добавлен `AppStorageOptimizer` (+ 6 юнит-тестов `AppStorageOptimizerTest`) для автоудаления устаревших `cacheDir/ota/update.apk`/`.part`, ограничения `MentionStore` до 40 каналов, переноса превью шрифтов в `cacheDir/fonts_preview` и безопасной очистки кэша `WebView` (> `25 МБ`) штатным `clearCache(true)` при простое без затрагивания кук и авторизации; в `CustomAppGlideModule` исправлено неприменение лимита `LruBitmapPool` (`1.35x` / `0.9x`) и снижен потолок `glide_cache` (`50 МБ` / `25 МБ`) при сохранении дискового кэширования превью и `.override(...)`.
- **Утечки и расход ОЗУ (`KcikApplication`, `EmoteManager`, `ApngBadgeManager`, `HeroPreviewPlayer`, `StreamFeedManager`, `ClipFeedManager`, `PlayerManager`, `AudioNrTap`, `BlerpBottomSheetFragment`, `WhatsNewSheetManager`, `InternalBrowserSheet`, `LoginActivity`, `ChatUiManager`, `ChatAdapter`, `DialogUtils`, `QRScannerActivity`, `KickViewerWebSocket`, `MobilePlayerActivity`, `tv/PlayerActivity`):** Подключены `KcikApplication.onTrimMemory`/`onLowMemory`, добавлен LRU-лимит `EmoteManager` (`140`/`70`) с паузой невидимых смайлов, общим `Handler` и `MiniChatAdapter.onViewRecycled`, освобождение неактивных IVS-декодеров (`HeroPreviewPlayer.releasePlayerOnly()`, `StreamFeedManager`/`ClipFeedManager` + half-res `getBitmap`), удаление дубликатов `Player.Listener` в `PlayerManager.resetPlayer()`, ленивый старт и исправленный `deepSuspend` в `WebViewManager`, `ReferenceQueue` для нативных хэндлов RNNoise в `AudioNrTap`, переиспользование `RetrofitClient.okHttpClient` в `FontManager`/`DialogUtils`, лимиты `incomingMessageBuffer`/`clipCache` и полная очистка менеджеров в `MobilePlayerActivity.onDestroy()`.

## [2.6.8] - 2026-12-09

### Добавлено
- **Таймер сна (`SleepTimerPolicy` + `SleepTimerManager`):** Добавлен полноценный таймер сна с пресетами `15/30/45/60/90/120` мин, произвольным вводом времени `Ч:ММ` и продлением `+15 мин`. В `AppPreferences` добавлен выбор действия по истечении (`sleep_timer_action_mode` с поддержкой JSON-бэкапа): `pause` (снятие `FLAG_KEEP_SCREEN_ON`, пауза плеера и лент, остановка `PlaybackService`) либо `close_app` (остановка плеера, WebSocket-чата, уведомления и `finishAndRemoveTask()`). Дедлайн рассчитывается через `SystemClock.elapsedRealtime()` с проверкой при `ACTION_SCREEN_ON` (`MobilePlayerBroadcastManager`) после Doze. Добавлена живая плашка `sleepTimerBadge` в `videoTopBar`, вызов из `VideoSettingsDialogManager` и `SettingsPanelManager`, а также юнит-тесты `SleepTimerPolicyTest`.
- **Боковой чат сбоку от видео без перекрытия стрима (Xtra-style):** В `ChatOverlayStyleUtils` (+ `ChatOverlayStyleUtilsTest`) и `FullscreenToggleManager` добавлен режим `LandscapeChatMode` (`SIDE_BY_SIDE` / `OVERLAY`) с разделением экрана, честным сужением `videoContainer`, `clipChildren`/`clipToOutline`, `forceIvsPlayerSurfaceRelayout()` и защитой `activeSideChatAnimator == null`. В `videoTopBar` добавлены быстрые кнопки `sideChatToggleButton` и `sideChatModeButton`, а в `ChatSettingsSheetManager` (с приглушением слайдеров прозрачности/отступа в режиме «Сбоку»), `VideoSettingsDialogManager` и `SettingsPanelManager` — явный 2-вариантный селектор режима.
- **Плавающее окно статистики плеера в стиле ReTwitch (`PlayerStatsOverlayPolicy` + `PlayerStatsSheetManager`):** Модальный `BottomSheetDialog` заменён на компактную полупрозрачную перетаскиваемую карточку `overlay_player_stats.xml` внутри `playerScreenContainer` с кнопкой закрытия `✕` (`btnCloseStats` + `TouchDelegate`), сохранением видимости при автоскрытии HUD, обновлением раз в `1 с` через прямые геттеры IVS `Player`/`Statistics` (разрешение и метка `auto`, FPS, битрейт, задержка эфира и метка `low`, запас буфера, оценка пропускной способности сети `bandwidthEstimate`, пропущенные кадры, состояние и скорость) и статусом `Вкл`/`Выкл` в `VideoSettingsDialogManager`. Обеспечены безопасные границы для `SIDE_BY_SIDE`-чата, `theatreTopBar` и вырезов камеры, автоскрытие и восстановление в PiP и мини-плеере (+ 12 юнит-тестов `PlayerStatsOverlayPolicyTest`).
- **Настройка отключения театрального режима (`theatre_mode_enabled`):** В **Настройки -> Плеер** добавлен переключатель `setting_theatre_mode` (`AppPreferences` + JSON-бэкап, защита ключа в `ChatDefaultsResetTest`). При отключении блокируются кнопка театрального режима, долгий тап по `fullscreenButton` и автовход на вертикальных стримах.

### Исправлено
- **Разметка, кнопка выхода и переходы в театральном режиме:** В `theatreTopBar` сохранена подсвеченная акцентом кнопка `theatreModeButton` для выхода в 1 тап, обеспечено чистое вписывание `Fit` между `theatreTopBar` и `chatContainer` без перекрытия видео чатом и заполнение `Fill` через `ResizeMode.FILL` на `MATCH_PARENT`. Исправлен Z-порядок чата (`110f`/`120f` ниже `VideoSettingsDialogManager`), выход переведён на `FOLLOW_SYSTEM`, а также устранено ложное самопроизвольное завершение театрального режима при переходе из альбомной ориентации.

## [2.6.7] - 2026-12-07

### Добавлено
- **Настройка сворачивания полноэкранного режима свайпом вниз:** Вынесена политика `FullscreenSwipeGesturePolicy` (+ юнит-тесты `FullscreenSwipeGesturePolicyTest`) и добавлена 3-режимная настройка «Свайп вниз в полном экране» (`fullscreen_swipe_down_mode`: `all` / `ignore_top` / `off`) в **Настройки -> Плеер** (с поддержкой JSON-бэкапа `AppPreferences`). Всегда защищена верхняя зона системной шторки/выреза (`>= 48dp`), порог `onScroll` увеличен с `50px` до `56dp`, заблокировано случайное сворачивание при касании `sideChatContainer`, а в режиме `ignore_top` дополнительно игнорируются верхние `35%` экрана (`max(120dp, 35%)`).
- **Меню трёх точек (`⋮`) в профиле канала:** Подключена кнопка `btnMore` в `ChannelProfileManager` со шторкой `bottom_sheet_channel_profile_options.xml` (темизация `ThemeEngine`): «Поделиться каналом», «Скопировать ссылку», «Открыть в браузере» (через `DialogUtils.openInBrowser` в обход самоперехвата App Links), «Открыть на Kick (WebView)» (`InternalBrowserSheet`), переключение уведомлений о стримах для отслеживаемых каналов (`liveNotificationsMutedSlugs`) и «Обновить профиль».

### Исправлено
- **Режим «Картинка в картинке» (PiP) — прозрачное окно и сбои при разворачивании:** Вынесена политика `PipTransitionPolicy` (+ юнит-тесты `PipTransitionPolicyTest`), переработаны `PipManager`, `PipStateManager`, `FullscreenToggleManager`, `MiniPlayerManager` и `MobilePlayerActivity`:
  - Исправлено смещение аппаратного слоя `SurfaceView` Amazon IVS `PlayerView` за пределы окна PiP при входе из полноэкранного режима (`FullscreenToggleManager`, `PipStateManager`): внутренний `SurfaceView` синхронно переводится в `FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)` до первого кадра PiP и удерживается в `MATCH_PARENT` при срабатывании `PlayerView$2` / смене качества, а 2-кадровый `forcePipHardwareUiBufferFlush()` гарантирует `didProduceBuffer=true` и доставку `RenderNode.PositionUpdateListener` в `SurfaceFlinger`.
  - На Android 12+ (`API 31+`) сохраняется `setSeamlessResizeEnabled(true)` для живого `SurfaceView`, устранён двойной вход `setAutoEnterEnabled` + `onUserLeaveHint()` с ложным `rollbackPipEntry()`, отключены лишние мутации `window.attributes` (`layoutInDisplayCutoutMode` и `preferredDisplayModeId` в `PlayerManager`) внутри активного PiP, добавлены расчёт `sourceRectHint` по реальному видимому `SurfaceView` с отклонением уже свёрнутого плавающего окна, стабильный GCD-ключ аспекта в `PipTransitionPolicy` и снятие `setAutoEnterEnabled` при скрытом плеере, `Audio-Only` и фидах.
  - В `FullscreenToggleManager.onPlayerWindowInsetsChanged()` добавлена ветка `isInPipModeCompat` с нулевыми отступами и исправлено сохранение `ResizeMode.FIT` при входе в PiP из fullscreen.
  - Устранён двойной конфликтующий вызов `onExitPipMode()`, разделены закрытие PiP (`CREATED`/`isFinishing` с отложенным `restorePendingUiIfNeeded()` до `onStart()` без сброса `exitedPipMode` в `onConfigurationChanged`) и разворачивание (`STARTED`/`RESUMED`), восстановлен полный портретный интерфейс (`applyPortraitLayout()`, `infoPanel`, `actionBar`, системные панели и инсеты), возврат бокового чата (`wasSideChatVisibleBeforePip`), поворот во время PiP, `enterFullscreen(animate = false)` без конфликта `TransitionManager`, утечка `isExplicitAudioSwitch`, возврат на паузе в мини-плеер и восстановление Theatre Mode без двойного перестроения.

## [2.6.6] - 2026-12-07

### Исправлено
- **Краш `NoClassDefFoundError: java.time.ZonedDateTime` на Android 6–7 (API < 26) при открытии отслеживаемых каналов:** Добавлен общий хелпер `IsoTimeUtils` (на Android 8+ сохраняется штатный путь через `java.time.ZonedDateTime`, на Android 6–7 используется детерминированный ISO-8601 парсер с корректным расчётом часового пояса + юнит-тесты `IsoTimeUtilsTest`). Исправлены все 4 точки вызова `java.time.*` (`MobilePlayerActivity.updateChatroomHint`, `ChatInputStateManager`, `ChatUiManager`, `RewardQueueManager`).
- **HTTP 429 при обычном (нативном) входе на Android 6–7 (API < 26):** На устройствах с `Build.VERSION.SDK_INT < Build.VERSION_CODES.O` нативный вход в `LoginActivity` теперь выполняет `/sanctum/csrf` и `POST /mobile/login` напрямую через сетевой/TLS-стек Chromium WebView (`onDirectNativeLoginResponse`) вместо перехвата и переотправки через системный OkHttp TLS 1.2 (который Kasada отклоняла с HTTP 429). На Android 8+ поведение входа не изменено.

## [2.6.5] - 2026-12-04

### Добавлено
- **Переработка поворота мобильного плеера:** Одиночный булев переключатель поворота в полноэкранный режим заменён на 3-режимную настройку «Поворот плеера» в **Настройки -> Плеер**: `off`, `landscape_flip` (только переворот между двумя альбомными ориентациями), `full_sensor` (полный датчик). Логика вынесена в `PlayerOrientationPolicy`, UI — в `SettingsPanelManager`, хранение значения — в `AppPreferences`.
- **Диагностика входа:** В `DiagnosticLogger` добавлены хлебные крошки этапов входа (без секретов: токены, пароли и cookie не логируются), а `DiagnosticExportManager` теперь добавляет в экспорт пакет и версию установленного WebView.

### Исправлено
- **Возврат из полноэкранного режима в портрет с чатом:** При повороте из fullscreen обратно в портрет плеер теперь всегда восстанавливает обычную портретную раскладку с чатом, убирает боковой чат, возвращает системные панели и инсеты. Реализовано через `FullscreenToggleManager.exitFullscreen(fromConfigChange = true)`, разблокировку ориентации по физическому совпадению в `OrientationEventListener` и наблюдатель `ACCELEROMETER_ROTATION` в `MobilePlayerActivity`. Плеер больше не застревает в fullscreen со скрытой под навигацией Android кнопкой выхода.
- **HTTP 429 при входе на Android 7 (API 24/25) и старых WebView:** Захардкоженный `User-Agent` с `Chrome/132.0.6834.163` и несовпадающие заголовки `Sec-Ch-Ua` заменены на значения, динамически выводимые из реальной версии установленного WebView (`LoginUserAgentHelper`, из UA удаляются `; wv` и `Version/4.0 `). Kasada/KPSDK больше не помечает такие устройства и не возвращает HTTP 429.
- **Резервный «Вход через WebView»:** Кнопка `btnSwitchToWebView` в `LoginActivity` теперь запускает настоящий чистый WebView-режим без перехвата `POST /mobile/login` через OkHttp. Устаревший `capturedLoginBody` сбрасывается при ошибках и смене режима, а завершённая сессия надёжно определяется по мониторингу cookie и истории переходов.

## [2.6.4] - 2026-12-02

### Исправлено
- **Сброс ручного качества `1080p -> 720p` в Android TV:** В `tv/PlayerActivity.kt` при ручном выборе качества в `toggleQualityMenu()` теперь явно вызывается `ivsPlayer.setAutoQualityMode(false)` перед `setQuality(...)` и фиксируется флаг `isManualQualitySelected`. В `checkAndApplyTrafficLimits()` убран принудительный сброс `isAutoQualityMode == false` обратно в `Auto` при подключении по Wi-Fi/Ethernet (авторежим восстанавливается только если ранее применялся лимит мобильной сети `isMobileQualityLimitApplied`).

## [2.6.3] - 2026-12-02

### Добавлено
- **Поддержка открываемых ссылок Kick (App Links / Deep Links):** В `AndroidManifest.xml` добавлены `ACTION_VIEW` фильтры для `kick.com`, `www.kick.com`, `m.kick.com`, `player.kick.com` (`http`/`https`) и `kciktv://`. Реализован чистый парсер `KickDeepLinkParser` (с юнит-тестами `KickDeepLinkParserTest`), поддерживающий каналы (`/{slug}`, `player.kick.com/{slug}`, `/popout/{slug}/chat`, `/{slug}/chatroom`), вкладки профиля (`/{slug}/home|about|videos|clips`), VOD с таймкодами (`?t=90`, `?t=1h2m3s`, `?t=05:30`), клипы (`/clips/{id}`, `?clip={id}`), категории (`/category/{slug}`, `/categories/{parent}/{slug}`), обзор, подписки, поиск и безопасный фолбэк в `InternalBrowserSheet` для служебных страниц. Подключён проброс из `LauncherActivity` в `MobilePlayerActivity` и `tv/PlayerActivity`, а в **Настройки -> Приложение** добавлен быстрый переход в системный экран Android 12+ «Открывать по умолчанию» (`ACTION_APP_OPEN_BY_DEFAULT_SETTINGS`).
- **Свободный зум видео (1x–5x) с панорамированием:** Реализованы `VideoZoomState` (+8 юнит-тестов `VideoZoomStateTest`) и `VideoZoomController`: непрерывное масштабирование щипком до `5.0x` с привязкой к точке касания, перемещение кадра одним/двумя пальцами без конфликтов с `DragToMiniPlayerManager` и свайпами чата, кликабельная плашка масштаба, сброс по двойному тапу и при смене режима/канала, а также переключатель `videoPinchToZoomEnabled` в **Настройки -> Плеер**.
- **Boosty вместо BuyMeACoffee (Mobile и Android TV):** Заменены ссылки `buymeacoffee.com` на `https://boosty.to/rekick` (`Constants.Urls.TRUSTED_DOMAINS`, `strings_common.xml`), добавлена векторная иконка `ic_boosty.xml`, кнопки поддержки в `bottom_sheet_about.xml`, `SettingsPanelManager` и боковом меню Android TV (`btnDrawerBoosty`) с диалогом QR-кода (`QRUtils`) и кнопкой открытия в браузере.
- **Настройка диалога выхода и подсветка фокуса в Android TV:** В `ThemeEngine.styleAlertDialog` добавлен `StateListDrawable` (рамка `2.5dp` + 30% заливка акцентом на `state_focused`) для чёткой подсветки всех кнопок `AlertDialog` с пульта; добавлен тумблер `showMobileUiInTvExitDialog` в **Настройки ТВ -> Общие** (по умолчанию скрывает лишнюю кнопку перехода на мобильный вид из диалога выхода).

### Исправлено
- **Ошибка `ERROR_NO_SOURCE : Source create failed` при перемотке стримов (Live DVR) и открытии прошлых VOD:** В связи с миграцией Kick VOD API (устаревший `/api/v2/channels/{slug}/videos` стал возвращать пустой `"source": ""`, а `/api/v1/video/{id}` — `HTTP 405`) приложение переведено на актуальный `web.kick.com/api/v1/channels/{channelId}/videos` и `.../videos/{videoId}` (`LiveStreamsApiService`, `WebChannelVideosResponse` + `WebChannelVideosMapperTest`, `ChannelRepository`). Исправлены превью и длительность (секунды -> мс), заблокирован `Uri.parse("")` в `LiveDvrManager`/`VodManager`/`tv/PlayerActivity`, устранён возврат к живому стриму при открытии прошлого VOD, защищён `onStreamerIsLive()`, починен переход «Смотреть полный VOD» из клипов и кнопка Refresh во время ТВ-VOD.

## [2.6.2] - 2026-11-30

### Добавлено
- **Просмотр каналов и записей стримов (VOD) в Android TV:** Добавлены пагинация подписок (`PreloadCache.followingStreamsNextCursor`), навигация по офлайн-каналам в списке (`ChannelSidebarAdapter`), новый оверлей профиля канала (`TvChannelProfileOverlay` + `TvVodAdapter` с сеткой прошлых трансляций и прогрессом просмотра), контроллер воспроизведения VOD (`TvVodPlaybackController` с полосой перемотки, шагами `-15s`/`+15s`, скоростью `0.5x..2x`, обработкой медиа-кнопок пульта, авто-продолжением и сохранением позиции), а также точки входа из быстрого меню (`btnQuickMenuChannel`), баннера офлайн-канала (`btnOfflineOpenChannel`), поиска и раздела «Мой канал».
- **Диагностика и резервное копирование настроек:** Добавлены `KcikApplication`, `DiagnosticLogger` (кольцевой буфер в памяти, ротируемые файловые логи, `UncaughtExceptionHandler` с сохранением `last_crash.txt`, детектор зависаний UI >2 с только на переднем плане) и `DiagnosticExportManager` (выгрузка диагностического пакета в `MediaStore.Downloads` и очищенный экспорт/импорт конфигурации JSON без токенов авторизации, cookie и секретов прокси), а также элементы управления в расширенных настройках мобильного режима и в настройках Android TV.
- **Разделение заметок о релизе для пользователей и GitHub:** Добавлен `WHATS_NEW.md` с простым описанием изменений для показа внутри приложения, а `CHANGELOG.md` сохранён для технического журнала релизов на GitHub.

### Исправлено
- **Воспроизведение видео на приставках Allwinner H616 / Android 10 в Android TV:** `playerView` остаётся в `View.VISIBLE` между загрузками потоков, добавлено ожидание готовности поверхности `awaitPlayerSurfaceReady()` перед вызовом `ivsPlayer.load()`, а неотслеживаемый `postDelayed(150)` заменён на управляемый `revealVideoRunnable`.
- **Зависания и вылеты мобильного режима на Android 10 TV и устройствах с малым объёмом ОЗУ:** Добавлено определение `isTvOrLowRamDevice`, в `HeroPreviewPlayer` применён одиночный плеер с ограничением качества до `<=480p` и режимом `thumbnailOnlyMode` на ТВ/low-RAM, в `HeroChatPreview` добавлен батчинг `300` мс с инкрементальными обновлениями и кэшированной палитрой в `MiniChatAdapter`, в `ShimmerDrawable` исправлена утечка аниматоров и добавлено кэширование градиента, отложена инициализация `WebView`, обеспечены альбомная ориентация и удобная прокрутка главной страницы мышкой на ТВ, а в 12 XML-макетах удалён `autoSizeTextType="uniform"` у элементов с `wrap_content`.
- **Окно обновления и переполнение русского текста:** Секция прогресса загрузки (`progressSection`) закреплена в верхней части `dialog_update.xml`, а обрезание и переполнение русских надписей устранены в 28 макетах приложения.

## [2.6.1] - 2026-11-30

### Исправлено
- **Безопасность WebView, входа, Blerp и OTA:** Закрыта утечка кук Blerp по подстроке URL (`BlerpBottomSheetFragment`, `InternalBrowserSheet`, `DialogUtils`), усилен `LoginActivity` (строгий перехват `https://kick.com/mobile/login`, allowlist хостов, `MODERN_TLS`, запрет редиректов при отправке кредов, очистка кук WebView), усилены `InternalBrowserSheet` и `WhatsNewSheetManager` (запрет файлового/контентного доступа и сетевых загрузок в локальном HTML, экранирование `\u2028`/`\u2029`), добавлена проверка HTTPS и доверенных хостов GitHub/редиректов при загрузке APK в OTA (`SettingsPanelManager`).
- **Уведомления о стримах, авторизация и значок приложения:** Исправлена обработка сетевых ошибок и HTTP 401 в `ChannelRepository` и `StreamLiveNotificationWorker` (отмена фонового опроса при 401 и корректный `Result.retry()` при сбоях), добавлены сброс `notifiedLiveSessions` и пересинхронизация воркера при логине/логауте/смене аккаунта, а в `AppIconManager` исправлена обработка состояния `DISABLED_USER` и добавлена защита вызовов `PackageManager`.
- **Режим PiP, мини-плеер и светлая тема ОС:** Авто-PiP больше не срабатывает на паузе или скрытом плеере, добавлен чистый откат `rollbackPipEntry()` при отказе системы, очистка таймеров и чата в `onStop()`, фикс вспышки `infoPanel` при выходе из PiP в Theatre Mode, корректная обработка диплинков уведомлений во время PiP/мини-плеера и читаемый цвет текста в `AlertDialog` при светлой теме ОС.
- **Скругления интерфейса в Material You:** Все радиусы скругления в Material You (диалоги, попап аккаунта, шторки настроек чата и баллов, тултипы, фильтры чата, чипы эквалайзера/подарков/категорий и оверлеи Android TV) приведены в точное соответствие с дефолтной темой.

## [2.6.0] - 2026-11-29

### Добавлено
- **Полная темизация Material You (Mobile и Android TV):** Добавлены переключатель «Тема Material You» и выбор цветовой палитры (цвета обоев Android 12+, 5 пресетов `Blue / Teal / Amber / Rose / Lilac` и произвольный `#RRGGBB` на Android 6+) с мгновенным обратимым применением без перезапуска Activity (`MaterialYouPalette`, `ThemeEngine`, `PalettePickerSheetHelper`) — перекрашиваются все экраны, диалоги, шторки, дефолтные ники чата (`#53FC18` с сохранением кастомных цветов пользователей), полосы уровня профиля, карточка и кнопка согласия с правилами чата, CSS «Что нового» и интерфейс Android TV.
- **Смена значка приложения и монохромная иконка Android 13+:** В **Настройки -> Оформление -> Значок приложения** добавлен выбор значка через `<activity-alias>` (`Под тему приложения`, `Kick Зелёный`, 5 пресетов Material You, `Динамический (обои)` на Android 12+), а во все адаптивные иконки добавлен слой `<monochrome>` для системных тематических значков Android 13+.
- **Режим «Картинка в картинке» (PiP) в мобильном плеере:** Добавлены настройка авто-PiP в **Настройки -> Плеер**, кнопка PiP на верхней панели плеера и пункт в шторке настроек видео с корректным `setAutoEnterEnabled`, `setSourceRectHint` и чистым скрытием/восстановлением интерфейса.
- **Уведомления о стримах подписок и оповещения о новых версиях:** Реализованы фоновые проверки `WorkManager` с поддержкой прокси (`AppUpdateCheckWorker`, `StreamLiveNotificationWorker`, `LiveStreamNotificationPolicy`), дедупликацией эфиров и открытием нужного канала или окна обновления по нажатию; в **Настройки -> Приложение** добавлены тумблеры, выбор интервалов проверки (`6/12/24 ч` для обновлений, `15/30/60 мин` для стримов), мьют отдельных каналов и кнопка ручной проверки.
- **Переключатель вертикальной ленты стримов:** В **Настройки -> Плеер** добавлен тумблер «Вертикальная лента стримов» (по умолчанию выключен — стримы из «Обзора» и категорий сразу открываются в обычный плеер с чатом).

### Исправлено
- **Двойное воспроизведение мини-плеера и вертикальных лент (`StreamFeed` / `ClipFeed`):** При открытии вертикальной ленты мини-плеер закрывается, а при выходе из обычного плеера обратно в активную ленту основной плеер корректно останавливается без одновременного воспроизведения двух потоков.
- **Отзывчивость управления в режиме PiP:** Убраны лишние повторные вызовы `setPictureInPictureParams()` и перезапись `sourceRectHint` во время уже активного PiP (не сбрасывают системное меню кнопок PiP при буферизации/смене качества), а также исправлен повторный вход в PiP при закрытии на Android 8–11.

## [2.5.9] - 2026-11-27

### Добавлено
- **Быстрая панель смайлов — отключение и размер:** В настройках внешнего вида чата добавлены переключатель «Быстрая панель смайлов» и отдельный ползунок «Размер быстрой панели смайлов» (`50%–150%`, шаг `5%`, по умолчанию `100%`) с живым предпросмотром без обрезки иконок.
- **Настройка частоты обновления чата во «Внешнем виде» и мгновенный режим:** Выбор скорости обновления сообщений вынесен в настройки чата (раздел «Функции») и дополнен быстрыми режимами «Мгновенно» (`0` мс) и `50` мс с синхронизацией с разделом экономии батареи.

### Изменено
- **Ускоренное обновление чата при высоком потоке сообщений:** Частота обновления чата по умолчанию снижена с `1500` мс до `100` мс (с однократной авто-миграцией старого дефолта `1500` мс), цикл вывода переведён на событийное планирование с коалесцированием кадра (`16` мс) без холостых таймеров, добавлена `O(1)`-дедупликация и вставка батчей в `ChatAdapter`, убраны дублирующиеся вызовы пересчёта скролла, а буфер активного списка оптимизирован до `500` сообщений (`1000` при прокрутке вверх) для мгновенной работы `DiffUtil`.

## [2.5.8] - 2026-11-25

### Добавлено
- **Боковые отступы чата:** Добавлена отдельная настройка «Боковые отступы чата» (`0dp–24dp`, по умолчанию `24dp`) в параметрах внешнего вида чата, позволяющая уменьшить или полностью убрать широкий отступ по бокам сообщений.

## [2.5.7] - 2026-11-25

### Исправлено
- **Миграция данных после обновления с `<= 2.5.5` («Продолжить просмотр», переключение аккаунта и история поиска):** Добавлена пред-десериализационная очистка битых R8-обфусцированных JSON-записей для `vod_watch_history`, `accounts_json` и `search_history` (`PrefsJsonSanitizer`) с авто-восстановлением сохранённого аккаунта и защитой карточек от падений (`NPE`) при нажатии или удалении.

## [2.5.6] - 2026-11-25

### Исправлено
- **Масштабирование видео при открытом боковом чате:** Кнопка переключения масштаба видео (`Вписать` / `Заполнение` / `Растянуть`) и жест щипка на области видео больше не скрываются и не сбрасывают масштаб к `Вписать` при открытии бокового чата в полноэкранном альбомном режиме (как в обычном, так и в прозрачном режиме чата); верхние кнопки управления плеером сдвигаются от широкого прозрачного чата, чтобы не перекрываться его оверлеем.
- **Безопасность, аутентификация, хранилище и аудио (RNNoise):** Усилена проверка SSL в WebView входа, убрана отладка WebView в release-сборках и логирование токенов/событий чата, добавлена защита cookie (`HttpOnly; SameSite=Lax`) и внешних `Intent`, `FileProvider` ограничен каталогом `cache/ota`, добавлена синхронизация ключей и отказ от незашифрованной записи при сбое Keystore, добавлены `-keep` правила ProGuard и `@SerializedName` для моделей настроек, ограничены имена файлов кэша эмоутов и упоминаний; в нативном модуле RNNoise исправлено выравнивание страниц 16 КБ, синхронизация атомарным `atomic_flag`, изоляция потоков рендерера `WeakHashMap` и фильтр строго 48 кГц.
- **Сеть, SOCKS5-прокси, WebSocket, APNG, OTA и фоновый сервис:** Исправлена аутентификация SOCKS5 через `java.net.Authenticator`, проброс отмены OkHttp-запросов, тестирование прокси с учётными данными, гонки колбэков в `KickViewerWebSocket` и `ApngBadgeManager`, рейтинг релизов SemVer и точный парсер ассетов GitHub Releases, отмена и валидация APK в мобильном OTA, перемотка/воспроизведение VOD и клипов из PiP и уведомления, а также запуск `PlaybackService` без падений от лимита `Binder` (`startForeground(..., mediaPlayback)`).
- **Мобильный плеер, навигация, ленты, клипы и `WebViewManager`:** Убран дублирующий колбэк кнопки «Назад» и восстановлена пошаговая навигация в настройках чата, добавлена синхронизация ландшафтной разметки для стримов/VOD/клипов, исправлены скрытая панель действий в VOD/клипах, утечки `Surface`/кадров и навигация назад в лентах стримов/клипов, гонки пробуждения и квотирование JS-аргументов в `WebViewManager`, восстановление состояния звука в редакторе клипов и полная очистка ресурсов в `onDestroy()`.
- **Android TV / Leanback, навигация с пульта и локализация EN/RU:** Добавлена визуальная фокусировка D-Pad и `android:banner` на активности лаунчера, исправлены скроллинг длинных списков с пульта, двойное срабатывание `OK`/`Enter`, падение при панорамировании и блокировка канала 18+, добавлена защита при переходе с ТВ на мобильный интерфейс без тачскрина, улучшена безопасность и валидация APK в ТВ-OTA и `PiP`, исправлены турецкие/неточные строки EN/RU и проверка порядка аргументов форматирования в `scripts/translate_ru.py`.

## [2.5.5] - 2026-11-25

### Добавлено
- **Восстановленный и исправленный интерфейс Android TV / Leanback:** Возвращена поддержка ТВ-режима (`tv/PlayerActivity`, `LEANBACK_LAUNCHER`, переключение «Переключиться на ТВ-интерфейс» в настройках приложения) с синхронным сохранением режима `ui_mode` (`auto` / `tv` / `mobile`) и полной EN/RU-локализацией.
- **Удобный и надёжный выход из ТВ-режима:** Добавлены видимые кнопки перехода в мобильный интерфейс в быстром меню (`Мобильный`), боковом меню (Drawer), корне настроек ТВ и диалоге подтверждения по системной кнопке «Назад» (`OnBackPressedDispatcher`) с корректной очисткой стека задач и ресурсов плеера.

### Изменено
- **Убран плавающий режим чата с сохранением отступа от края (`0%–30%`):** Удалено перетаскиваемое плавающее окно чата и его настройки высоты/позиции; полноразмерная полупрозрачная колонка чата поверх видео в альбомном режиме сохраняет настройку горизонтального отступа от правого края экрана (`0%–30%`), живой предпросмотр, корректную работу ручки ширины и сброс настроек чата по умолчанию.

### Исправлено
- **Навигация и управление в Android TV:** Исправлена ошибка оси скорости при горизонтальных свайпах (`velocityX` вместо `velocityY`), обеспечены мгновенные клики по элементам меню и списков с первого касания (убрана ловушка фокуса `isFocusableInTouchMode` и перехват тапов), закрытие открытых панелей по нажатию на затемнение (`menuScrim`) и точная проверка попадания в видимые панели (`isInsideMenu`), а также границы фокуса D-Pad.
- **Стабильность, утечки памяти и OTA в Android TV:** Устранено деление на ноль при переключении каналов на пустом списке и выходы за границы списка, исправлен бесконечный цикл пагинации при отфильтрованной первой странице, добавлена ленивая инициализация `loginWebView` и полная очистка WebView/хэндлеров/аниматоров в `onDestroy()`, обновлена проверка OTA-обновлений на SemVer и поддержку установки APK в HyperOS/Android 8+, а также удалены захардкоженные турецкие строки в PiP.

## [2.5.4] - 2026-11-25

### Добавлено
- **Плавающий прозрачный чат поверх видео и отступ от края:** В альбомном режиме прозрачный чат теперь можно открепить в свободно перемещаемое плавающее окно с настраиваемой высотой (`35%–100%`), отступом от края экрана (`0%–30%`), живым предпросмотром геометрии, сбросом позиции двойным нажатием или кнопкой на заголовке и быстрым доступом из настроек чата и плеера.
- **Сброс настроек чата по умолчанию:** Добавлена кнопка «Сбросить чат по умолчанию» с подтверждением в настройках чата и настройках плеера — восстанавливает внешний вид, размеры, прозрачность, плавающий режим, подсветку и анимации чата без затрагивания аккаунта, прокси и параметров видео.

### Исправлено
- **Кнопка шестерёнки и доступ к настройкам чата в полноэкранном режиме:** Исправлено открытие шторки настроек видео/чата из оверлея плеера (включая режим со скрытым боковым чатом и компактное плавающее окно чата — панель настроек чата теперь отображается поверх экрана плеера и не обрезается).
- **Нижняя панель навигации на вкладке «Подписки»:** Исправлено скрытие нижней панели навигации при переходе на вкладку «Подписки» и возврате из плеера или оверлеев.

## [2.5.3] - 2026-11-25

### Добавлено
- **Русская локализация интерфейса (`ru`):** Добавлен полный перевод интерфейса приложения на русский язык (`values-ru/strings.xml`) и скрипт генерации/обновления переводов (`scripts/translate_ru.py`).
- **Прозрачный чат поверх видео и настройка прозрачности (0–100%):** Режим наложения полупрозрачной колонки бокового чата поверх полноэкранного видео в ландшафте с тенью текста для читаемости, сохранением масштабирования видео (`Fit` / `Zoom` / `Fill` и щипка), сдвигом кнопок плеера от чата и живым ползунком непрозрачности фона (`0%–100%`) для ландшафтного оверлея и портретного театрального режима.

### Изменено
- **Только английский и русский языки интерфейса:** Удалены остальные локализации интерфейса (`ar`, `de`, `es`, `fr`, `tr`), добавлена фильтрация ресурсов сборки (`resourceConfigurations += listOf("en", "ru")`) и безопасный откат устаревших сохранённых кодов языка на системный / английский (фильтрация стримов Kick по языкам сохранена без изменений).
- **Только собственный канал обновлений:** Удалён переключатель источника обновлений `Upstream (xacnio)` из настроек — проверка обновлений и «Что нового» всегда используют только `szanko02/kcik-tv-app`, исключая конфликты подписи APK.

## [2.5.2] - 2026-11-25

### Изменено
- **Актуальный OTA-релиз поверх `2.5.1`:** Релиз `2.5.2` выпущен для бесшовной проверки и доставки обновлений по воздуху (OTA) через «Настройки -> Проверить обновления» (включая резервный канал `releases.atom`, работу через прокси и установку в HyperOS/MIUI).

## [2.5.1] - 2026-11-25

### Исправлено
- **Проверка и установка обновлений (OTA) и «Что нового»:** Исправлена ошибка проверки обновлений при блокировке или исчерпании лимита GitHub API (добавлены автоматический повтор через настроенный прокси и резервный источник `releases.atom` без лимита запросов), точное сравнение версий SemVer без ложных откатов, проверка целостности скачанного APK, автоматический возврат к установке после выдачи разрешения в HyperOS/MIUI и автономный рендеринг «Что нового» без внешних CDN.
- **Вырез камеры при просмотре VOD с чатом:** Устранена светлая вертикальная полоса у левого края выреза камеры — затемнение оверлея управления теперь покрывает всю область видео без отступа от выреза.
- **Масштабирование элементов чата:** Исправлено пропорциональное масштабирование всех бейджей (включая кэшированные и анимированные), карточек, иконок и остальных элементов чата во всём диапазоне `50%–200%`.
- **Ползунок ширины бокового чата:** Исправлен рывок и экспоненциальное ускорение ползунка при перетаскивании влево — во время перетаскивания отображается живая линия предпросмотра границы и индикатор ширины, а перестройка разметки применяется при отпускании.

## [2.5.0] - 2026-11-25

### Добавлено
- **Настраиваемая ширина бокового чата:** Плавное изменение ширины чата (`15%–70%`) в горизонтальном режиме перетаскиванием разделителя с индикатором процентов и сбросом к `35%` двойным нажатием.
- **Масштаб и интервал сообщений чата:** Настройка размера текста и смайлов (`50%–200%`), вертикального отступа (`0–16 dp`) и быстрое масштабирование жестом щипка двумя пальцами прямо в чате.
- **Полноэкранный поворот на 180° по датчику:** Опция переключения между левой и правой альбомной ориентацией по сенсору устройства даже при выключенном системном автоповороте.
- **Видео под вырезом камеры и масштабирование:** Отрисовка полноэкранного видео в области выреза фронтальной камеры с безопасными отступами для элементов управления и бокового чата, режимы «Вписать» / «Заполнить» / «Растянуть» и переключение масштаба жестом щипка.
- **Два источника обновлений (OTA):** Выбор источника проверки обновлений и раздела «Что нового» между форком `szanko02` и оригинальным репозиторием `xacnio`, а также подписанные релизные сборки с установкой обновлений прямо внутри приложения.

### Изменено
- **Фокус на мобильных устройствах:** Полностью удалён устаревший интерфейс Android TV / Leanback и сопутствующие ресурсы — приложение оптимизировано исключительно для смартфонов и планшетов.

### Исправлено
- **Чат в записях стримов (VOD):** Переработана буферизация чата в VOD с равномерной подгрузкой вперёд, корректным переходом при перемотке, пропуском пустых участков без зависаний и ограничением потребления памяти.
- **Обновление плеера в VOD и клипах:** Кнопка обновления во время просмотра записи или клипа теперь перезагружает текущее видео с сохранением позиции и скорости воспроизведения вместо перехода на офлайн-канал.
- **Нижний отступ чата в VOD:** Убран лишний пустой зазор `50 dp` под списком сообщений при просмотре записей.
- **Поле ввода при узком боковом чате:** Адаптивная панель отправки сообщений и кнопки входа сохраняют удобство использования даже при минимальной ширине бокового чата (`15%–25%`).
