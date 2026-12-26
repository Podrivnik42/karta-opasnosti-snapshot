# FIX-BANNER-EARLY-2 (PANEL-REMOVAL) — v0.10.31

Дата: 27.12.2026. Маркер задачи: **FIX-BANNER-EARLY-2 (PANEL-REMOVAL)**. Приоритет над MS-2b; MS-2b не начинался.

**Статус:** изменения внесены, unit-тесты пройдены; **APK v0.10.31 (versionCode 61) собран, проверки apksigner/zipalign/R8/секреты пройдены и установлен на подключённое устройство `a3da2329` (`adb install -r` → Success, INSTALL_EXIT=0)**. Публикация не выполнялась (ЖЁЛТАЯ зона). MS-2b не начинался.

## Что сделано по п.1–7

### 1. Постоянная панель EarlySignalPanel удалена с карты

- Удалён файл `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlySignalPanel.kt` (вместе с `EarlySignalCardDialog` и панельным списком).
- В `DangerScreen.kt` убраны импорт и вызов `EarlySignalPanel`, состояние `earlyCardSignal`, `EarlySignalCardDialog`, а также передача `earlyMarkers`/`onEarlyMarkerClick` в `DangerMapCanvas`. Ранние точки и карточка на карте больше не рендерятся.
- На карте не осталось постоянной ранней панели ни при `N=0`, `N=1`, `N=18`: исходник проверяется тестом на отсутствие файла/вызовов; UI-список уведомлений теперь живёт только в `EventFeedPanel`.

### 2. Плашка v0.10.30 — без изменений поведения

- `EarlyBannerController` и `EarlyAlertBannerHost` не менялись по поведению: `chipWidthDp`, `planned=PipelineConstants.BANNER_PLANNED_MILLIS=10000 мс`, FIFO до 5, боевой приоритет (`reason=battle_priority`), скрытие `reason=planned`, `banner_show/hide/change`.
- Все тесты v0.10.30 на planned=10с (включая древний и будущий `firstAt`), FIFO, боевой приоритет, reset/дедуп проходят.

### 3. Ранние события — только через плашку, ленту и компактный счётчик (с учётом ДОПОЛНЕНИЯ-1)

- **On-screen плашка:** без изменений (см. п.2).
- **Лента событий:** `EventFeedPanel` получил `earlyNotifications: List<EarlySignal>`. Уведомления встраиваются в `LazyColumn` ленты (заголовок `⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН`, строки `⚡ РАННИЙ · регион · тип`, место, время, `НЕПОДТВЕРЖДЕНО`/`ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО`, бейдж `подтверждено через N мин`). Отбор — `earlyVisibleNotifications`: `ACTIVE` в пределах `activated_at..+15 мин`, `CONFIRMED_OFFICIAL` с бейджем, `CLEARED_BY_SOURCE` скрыт. Это уведомления внутри ленты, не отдельная панель карты и не on-screen баннер.
- **Счётчик (ДОПОЛНЕНИЕ-1):** отдельный чип `EarlyCounterChip` в левом верхнем углу карты, в колонке **между** чипом «Активных угроз: N» (`MapStatusChip`) и чипом зума (`MapControls`). Использует общий `MapChip` (из `MapControls.kt`) вместе с боевым счётчиком: геометрия, высота, радиус, padding и типографика (fontSize/lineHeight/SemiBold/letterSpacing/maxLines) идентичны; отличается только золотой акцент (`dotColor`/border/text). Вид — `⚡ РАННИХ: N`, маркер-точка золотая/жёлтая (⚡ допустим в текущей текстовой системе — уже используется в ранних подписях). Скрыт при `N=0` и при «Только официальные» (`earlyCounterShouldShow(enabled, count)`); обновляется из живого `EarlySignalState` в реальном времени. Ничего не перечисляет, юрстроку не содержит. Кликабельность **отложена в ревизию**: в ленте сейчас нет фильтра/кнопки ранних, поэтому счётчик намеренно не кликабельный (не блокирует задачу).

### 4. Юрстрока

- Константа `EARLY_LEGAL_LINE` перенесена в новый `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyLegalText.kt`; дословный текст не изменён.
- Она остаётся в настройках (`EarlySignalSettingsSection`).
- В ленте разворачивания события (по клику) сейчас нет; по условию задачи юрстрока остаётся **только в настройках**. В `EventFeed`/`EarlyCounterChip` юрстроки нет; из удалённой панели/карточки она ушла вместе с ними.

### 5. Счётчики в настройках — однозначная семантика

- В `EarlySignalSettings.kt` строка заменена на:
  `Получено: ${state.earlySignals.size} · В окне 15 мин: $inWindow; обновлено: HH:mm:ss`.
- `inWindow = earlySignalsIn15MinWindowCount(state.earlySignals, now)` — чистое временное окно `activatedAt <= now < notificationExpiresAt` (`activatedAt + 15 мин`), независимо от статуса; это не «отображается».
- Старая строка `Получено сигналов: …; отображается: …` удалена. Для примера `Получено: 73 · В окне 15 мин: 0` семантика однозначна: всего получено 73, в 15-минутном окне сейчас 0.

### 6. Переключатель «Только официальные»

- При `earlySignalsEnabled=false`: `earlyVisibleNotifications(..., enabled=false)` → пустой список (лента-уведомления не получает ранние), `earlyCounterShouldShow(false, N)=false` (счётчик скрыт), `DangerScreen` передаёт `earlyBannerSignal=null` (плашка скрыта), существующий сброс `EarlyBannerController.reset("early_disabled")` сохраняется. Поведение переключателя тестируется.

### 7. Логирование R-SIGNAL

- Не изменялось: `EarlyBannerController`, `EarlyNotificationLog`, `MonitoringEngine`, `EarlySignalEffects` продолжают писать `R-SIGNAL` (`получен сигнал`, `banner_show/hide/change`, `beep_sent`, `notification_ttl_applied/expired/confirmed`). Новое `panel_hidden` не вводилось — панели больше нет.

## Изменённые/добавленные файлы

- **Удалён:** `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlySignalPanel.kt`.
- **Добавлены:** `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyLegalText.kt`, `data/src/test/java/ru/kartaopasnosti/data/early/EarlyLayerVisibilityTest.kt`.
- **Изменены:** `data/src/main/java/ru/kartaopasnosti/data/model/EarlySignalModels.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/settings/EarlySignalSettings.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt` (общий `MapChip`, стиль боевого счётчика без изменения поведения), `app/build.gradle.kts`, тесты `EarlyBannerLayoutTest.kt`, `EarlySignalUiAuditTest.kt`.
- `EarlyBannerController.kt`, `EarlyNotificationLog.kt`, `EarlySignalEffects.kt`, `EarlySignalMonitor.kt`, `AlertBanner.kt`, `MonitoringEngine.kt` по поведению v0.10.30 не менялись.

## Тесты

- `gradlew.bat :data:testDebugUnitTest :ui:testDebugUnitTest --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL** (логи `.tooling/fix-banner-early2-tests1.log` … `tests4.log`; первый запуск выявил ошибку компиляции smart-cast в `EventFeed`, исправлено локальной переменной; затем тест `FeedPanelStateTest` на старую сигнатуру `LaunchedEffect` — восстановлены две отдельные `LaunchedEffect`, поведение сохранено).
- Итог: **data 67 + ui 187 + bootstrap 5 = 259 тестов, 0 failures, 0 skipped** (`:bootstrap:testDebugUnitTest` — BUILD SUCCESSFUL, up-to-date).
- Покрытие требований: `EarlyLayerVisibilityTest` (3 теста) — N=0/1/18 (ранние только в ленте/счётчике, панель удалена на уровне исходника), выключенный слой, счётчик настроек «всего/окно 15 мин»; существующие `EarlyBannerControllerTest` (5) — planned 10с/FIFO/боевой приоритет; `EarlyNotificationTtlTest` (3) — TTL 15 мин/строгий TZ/бейдж; `EarlySignalUiAuditTest` (2) — удаление панели, отсутствие карточек/точек на карте, лента, счётчик, новая семантика настроек, юрстрока только в настройках; `EarlyBannerLayoutTest` (5) — геометрия/логи/раздельность слоёв.

## Сборка v0.10.31 — выполнена 27.12.2026

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 26s** (log `.tooling/v01031-build-release.log`).
- APK: `app/build/outputs/apk/release/app-release.apk` = `dist/karta-opasnosti_v0.10.31_2026-12-27.apk`.
- **Размер 2 864 987 Б**; **SHA-256 `1E1057622FECE57E075FE0790EC96300801E8FB3EEF326A378597DD1C8BAF039`** (совпадает у build и dist).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 61**, **versionName 0.10.31** (`.tooling/v01031-badging.log`).
- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2=true, CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, exit 0 (`.tooling/v01031-signature.log`).
- `zipalign -c -v 4`: **Verification succesful**, exit 0 (`.tooling/v01031-zipalign.log`).
- R8/mapping: **4299 классов, 4184 переименовано, 115 сохранено**, mapping 32 796 169 Б; early-классов/методов 35; `EarlySignalMonitor` и `EarlyBannerController` присутствуют, `EarlyNotificationLog` methods present, `EarlyCounterChip` присутствует, `EarlySignalPanel` в mapping отсутствует. Секреты: **APK 0**, tracked source **0** (314 файлов). В DEX подтверждены `⚡ РАННИХ: ` и `РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН` (`.tooling/v01031-audit.log`).
- **Тесты: 259** (data 67 + ui 187 + bootstrap 5), 0 failures, 0 skipped.
- **Установка:** `adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`; `adb -s a3da2329 install -r dist/karta-opasnosti_v0.10.31_2026-12-27.apk` → `Performing Streamed Install` / **`Success`**, **INSTALL_EXIT=0** (`.tooling/v01031-adb-install.log`). APK установлен; живую приёмку ведёт владелец по чек-листу.

## Что осталось

- Живая приёмка владельцем: карта без панели, компактный чип `⚡ РАННИХ: N`, on-screen плашка 10с, уведомления в ленте с TTL 15 мин/бейджем, счётчики настроек.
- **Публикация v0.10.31 (GitHub Release/latest.json/Pages/02_Релизы) не выполнялась — ЖЁЛТАЯ зона**; MS-2b не начинался.
- Отложено в ревизию: кликабельность счётчика `РАННИХ` до появления фильтра ранних в ленте; разворачивание карточки ленты с юрстрокой (сейчас юрстрока только в настройках — допустимый вариант по ТЗ).

**ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.31**

## Токены

DSH `tokenUsage`, снимок seq 4929 (turn=12, steps=730): uncached input **6 726 567** + cache read **334 374 400** + output **728 717** + cache write 0 = **341 829 684** за сессию №2 (накопленно).

Финальный снимок после ДОПОЛНЕНИЯ-1, seq 5017 (turn=12, steps=744): uncached input **6 782 892** + cache read **344 115 840** + output **739 286** + cache write 0 = **351 638 018** за сессию №2.

Финальный снимок после сборки/установки v0.10.31, seq 5118 (turn=13, steps=759): uncached input **6 810 976** + cache read **354 780 416** + output **747 124** + cache write 0 = **362 338 516** за сессию №2.
