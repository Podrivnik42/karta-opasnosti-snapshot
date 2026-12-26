# FIX-FEED-EARLY-ANIM — единая анимация/палитра ранних и боевых (v0.10.32)

Дата: 27.12.2026. Маркер: **FIX-FEED-EARLY-ANIM** (косметический объединённый блок). Приоритет над MS-2b; MS-2b не начинался.

**Статус:** изменения внесены, unit-тесты пройдены; **APK v0.10.32 (versionCode 62) собран, проверки apksigner/zipalign/R8/секреты пройдены и установлен на подключённое устройство `a3da2329` (`adb install -r` → Success, INSTALL_EXIT=0)**. Публикация не выполнялась (ЖЁЛТАЯ зона). MS-2b не начинался.

## Что сделано

### 1. Ранние строки ленты — боевые анимация и иконография

- `EarlyNotificationRow` в `EventFeed.kt` теперь использует существующие боевые компоненты:
  - `DangerTypeIcon(type = dangerType, tint = accent, …)` — иконка по типу как у боевого `EventRow`;
  - `EventMotionBand(eventId = earlyMotionEventId(signal.id), type = dangerType, color = accent, …)` — тот же полёт/след/ракета-самолёт, что у боевых уведомлений ленты. Новый анимационный компонент не писался.
- Выбор типа — как у боевых строк, через `earlySignalBattleDangerType(signal)`:
  - `DRONE`/`FPV` → `DangerType.DRONE` (БПЛА);
  - `MISSILE` → `DangerType.MISSILE` (ракета);
  - `AVIATION` → `DangerType.AVIATION` (самолёт);
  - `RECON` → `DangerType.AIR` (сирена/колокол).
- Добавлена такая же временная колонка `HH:mm:ss z`, иконка в круге 32 dp и полоса `EventMotionBand` весом 0.62/высотой 44 dp, как в боевой `EventRow`. Порядок строк, TTL 15 мин, бейдж «подтверждено через N мин» и заголовок `⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН` не менялись.

### 2. Цветовая система по роли

- Добавлен `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyVisuals.kt`:
  - `earlyWarningVisualStyle() = dangerVisualStyle(DangerType.DRONE, DangerLevel.WARNING)` — существующая WARNING-палитра (жёлтый accent `#FFD166`);
  - `earlySignalVisualStyle(signal)`: неподтверждённое `ACTIVE` — всегда WARNING-палитра; `CONFIRMED_OFFICIAL` — боевая `dangerVisualStyle(earlySignalBattleDangerType(signal), DangerLevel.ATTACK)` (danger/красный);
  - `earlySignalAccent(signal)` — единый accent для ленты, карты, анимаций и плашек.
- `EarlyNotificationRow` (текст, иконка, полёт, бейдж) использует `earlySignalAccent`; заголовок ленты и компактный `EarlyCounterChip` — `earlyWarningVisualStyle().accent`; `EarlyAlertBannerContent` также переведён на `earlyWarningVisualStyle()`. Красный/боевой `EventRow` и его `dangerVisualStyle(event.dangerType, event.level)` не менялись.
- Итог: жёлтый = раннее/неподтверждённое, красный = боевое/подтверждённое — в ленте, на карте, в анимациях и плашках.

### 3. Карта: жёлтое мигание ранних регионов

- `DangerMapCanvas` получил `earlyRegionCodes: List<String>` и `earlyHighlightCodes/earlyPaths` (через существующий `activeHighlightRegionCodes`).
- `DangerScreen` передаёт `earlyYellowRegionCodes` = регионы `ACTIVE` ранних уведомлений (уже отфильтрованных по `earlySignalsEnabled` и TTL). Неподтверждённые регионы пульсируют WARNING-жёлтым (заливка/контур/свечение, та же `pulseState`, что у боевых).
- Подтверждённые официально ранние регионы добавляются в `activeRegionCodes` и получают боевой красный слой. Боевые регионы (`state.active`) остаются красными как прежде.
- Порядок отрисовки: жёлтые ранние регионы → ранние полёты → красные боевые регионы/маячки. При совпадении региона боевой красный слой рисуется поверх раннего.

### 4. Полёты на карте для ранних

- В текущем исходнике APK **отдельных боевых полётных анимаций на карте не было** (существовал только `EventMotionBand` для ленты и пульс регионов). Чтобы не писать новый компонент, ранние полёты на карте используют уже существующие `FeedMotion`-функции и геометрию: `feedMotionSpec`, `feedHorizontalProgress`, `feedTrailPoints`, `feedVerticalOffset`, `feedSlopeDegrees` и те же силуэты ракеты/самолёта, что `EventMotionBand`. Новый composable-компонент/отдельная система анимации не добавлялись.
- `DangerMapCanvas` получил `earlyFlightSignals`; `DangerScreen` передаёт `earlyNotifications` (включённый слой, TTL/подтверждение учтены). Цвет следа/силуэта — `earlySignalAccent(signal)` (жёлтый для `ACTIVE`, красный для `CONFIRMED_OFFICIAL`), тип — `earlySignalBattleDangerType(signal)`; полёт детерминирован по `earlyMotionEventId(signal.id)`.
- Ранние полёты рисуются до красного боевого слоя: при совпадении региона бой остаётся поверх. Замечание для ревизии: «эталонного» боевого map-flight компонента в дереве не обнаружено; при его появлении ранние нужно переключить на него без изменения ролей/цветов.

### 5–6. Приоритет, TTL, бейджи, порядок, заголовок

- Боевой приоритет сохранён: `AlertBannerHost`/`EarlyAlertBannerHost` и порядок слоёв не менялись; на карте боевой красный слой рисуется после ранних жёлтых заливок и полётов.
- TTL 15 мин (`notificationExpiresAt = activatedAt + 15 мин`), `earlyNotificationVisible`, бейдж `подтверждено через N мин`, сортировка уведомлений, заголовок `⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН`, счётчики и R-SIGNAL-логи не менялись.

## Файлы

- **Добавлены:** `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyVisuals.kt`, `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlyVisualPaletteTest.kt`.
- **Изменены:** `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`, `EarlyCounterChip.kt`, `AlertBanner.kt`, `DangerScreen.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`, `app/build.gradle.kts`, `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlySignalUiAuditTest.kt`.
- Не менялись: `FeedMotion.kt`, `DangerVisuals.kt` (только переиспользованы), `EarlyBannerController.kt`, `EarlyNotificationLog.kt`, `EarlySignalEffects.kt`, `EarlySignalMonitor.kt`, `EarlySignalModels.kt`.

## Тесты

- Команда: `gradlew.bat :ui:testDebugUnitTest --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL** (`.tooling/fix-feed-early-anim-tests1.log` … `tests3.log`). `:data:testDebugUnitTest` и `:bootstrap:testDebugUnitTest` — up-to-date SUCCESS.
- Итог: **data 67 + ui 190 + bootstrap 5 = 262 теста, 0 failures, 0 skipped** (+3 к v0.10.31 за счёт `EarlyVisualPaletteTest`).
- `EarlySignalUiAuditTest` (layout): ранняя строка `EarlyNotificationRow` содержит `EventMotionBand(` и `DangerTypeIcon(`; боевая `EventRow` — те же; проверяется передача `earlyMotionEventId`, `earlySignalAccent`, `earlySignalBattleDangerType`; карта содержит `earlyRegionCodes`, `earlyFlightSignals`, `feedMotionSpec`/`feedTrailPoints` и рисует ранние слои до `activePaths`; `DangerScreen` передаёт жёлтые коды и полёты.
- `EarlyVisualPaletteTest` (3): `earlyWarningVisualStyle() == dangerVisualStyle(DRONE, WARNING)`; любое неподтверждённое раннее = WARNING (и не ATTACK); подтверждённое = боевая ATTACK/danger-палитра; маппинг иконок DRONE/FPV→DRONE, MISSILE→MISSILE, AVIATION→AVIATION, RECON→AIR; детерминированный motion-id.
- Ранее существующие тесты TTL 15 мин/бейджа/плашки 10с/FIFO/боевого приоритета/переключателя/счётчиков продолжают проходить без ослабления.

## Сборка v0.10.32 — выполнена 27.12.2026

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 8s** (log `.tooling/v01032-build-release.log`; lint-предупреждение о недоступности `~/.android` не повлияло на сборку).
- APK: `app/build/outputs/apk/release/app-release.apk` = `dist/karta-opasnosti_v0.10.32_2026-12-27.apk`.
- **Размер 2 864 987 Б**; **SHA-256 `FA6DEF7F87924DCEDF5166E0478B2C5943DB340FB1CF02116C7D5058A11E2D2A`** (совпадает у build и dist).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 62**, **versionName 0.10.32** (`.tooling/v01032-badging.log`).
- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2=true, CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, exit 0 (`.tooling/v01032-signature.log`).
- `zipalign -c -v 4`: **Verification succesful**, exit 0 (`.tooling/v01032-zipalign.log`).
- R8/mapping: **4298 классов, 4183 переименовано, 115 сохранено**, mapping 32 945 520 Б; early-классов/методов 34; `EarlySignalMonitor`/`EarlyBannerController` присутствуют; `EarlyCounterChip` и `EarlyVisualsKt` в mapping есть, `EarlySignalPanel` отсутствует. Секреты: **APK 0**, tracked source **0** (328 файлов). В DEX подтверждены `⚡ РАННИХ: `, `РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН`, `banner_show`, `notification_ttl_applied` (`.tooling/v01032-audit.log`).
- **Тесты: 262** (data 67 + ui 190 + bootstrap 5), 0 failures, 0 skipped.
- **Установка:** `adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`; `adb -s a3da2329 install -r dist/karta-opasnosti_v0.10.32_2026-12-27.apk` → `Performing Streamed Install` / **`Success`**, **INSTALL_EXIT=0** (`.tooling/v01032-adb-install.log`). APK установлен; живую приёмку ведёт владелец по чек-листу.

## Что осталось

- Живая приёмка владельцем: жёлтые полёты/иконки ранних в ленте, жёлтые мигающие регионы и полёты на карте, красный бой поверх, TTL/бейджи/заголовок без изменений.
- **Публикация v0.10.32 (GitHub Release/latest.json/Pages/02_Релизы) не выполнялась — ЖЁЛТАЯ зона**; MS-2b не начинался.
- В ревизию: если/когда появится эталонный боевой map-flight компонент, перевести на него ранние полёты; сейчас используются существующие `FeedMotion`-функции (отдельный новый компонент не создавался).

**ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.32**

## Токены

DSH `tokenUsage`, снимок seq 5582 (turn=14, steps=822): uncached input **8 813 918** + cache read **389 181 568** + output **792 520** + cache write 0 = **398 788 006** за сессию №2 (накопленно).

Финальный снимок после сборки/установки v0.10.32, seq 5710 (turn=15, steps=841): uncached input **8 847 895** + cache read **392 952 064** + output **803 257** + cache write 0 = **402 603 216** за сессию №2.
