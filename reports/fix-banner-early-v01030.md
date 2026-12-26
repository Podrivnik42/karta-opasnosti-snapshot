# FIX-BANNER-EARLY — исправление ранних плашек и TTL уведомлений (v0.10.30)

Дата: 27.12.2026. Маркер задачи: **FIX-BANNER-EARLY (БЛОКЕР)**.

**Статус:** код исправлен, локальные unit-тесты пройдены. **Релизная сборка, установка, публикация и push НЕ запускались.** MS-2b не начинался.

## Что реализовано (п.1–5)

### 1. Компактная ранняя on-screen плашка — как боевой Banner

- Добавлен отдельный `EarlyBannerController` (FIFO, один активный элемент, planned=10000 мс). Боевой `ThreatBannerController` не изменён и не используется ранним слоем.
- Добавлен `EarlyAlertBannerHost` / `EarlyAlertBannerContent`; геометрия, позиция, ширина, высота, отступы, типографика, радиус, бордер и анимации — из того же общего `BannerCard`, что у боевого `AlertBannerHost`. Ранняя плашка живёт в той же постоянной зоне `DangerControlColumn` (ширина блока `screenProfile.chipWidthDp.dp`, а не ширина экрана).
- Стиль — тот же `dangerVisualStyle(DangerType.DRONE, DangerLevel.WARNING)` (золотая предупредительная палитра), но с явной маркировкой `⚡ …` и `РАННИЙ СИГНАЛ · НЕПОДТВЕРЖДЕНО · СЛАБЫЙ/УВЕРЕННЫЙ`; боевой текст/бейдж не меняются.
- В `DangerScreen` нижняя полноширинная ранняя секция больше не является плашкой: `EarlySignalPanel` переведена в режим **системных уведомлений слоя 2 в ленте** (TTL 15 минут, бейдж подтверждения). On-screen плашка рисуется только в `DangerControlColumn` через `earlyBannerSignal`.

### 2. planned=10000 мс, авто-скрытие, очередь как у боевых

- `EarlyBannerController.durationMillis = PipelineConstants.BANNER_PLANNED_MILLIS` (10000 мс); таймер — только `scope.launch { delay(durationMillis) }`, без участия `firstAt/lastAt/displayUntil/activatedAt`.
- При истечении: `banner_hide id=… reason=planned`; затем следующая из FIFO с `banner_change from=… to=… reason=planned`.
- Переполнение очереди: как у боевых, до 5 элементов (текущая + ожидающие), старейшая ожидающая отбрасывается с `banner_queue_dropped reason=overflow`.
- При появлении боевой плашки ранняя скрывается (`banner_hide … reason=battle_priority`), боевая не затрагивается; после скрытия боевой ранняя возобновляется (`banner_show … reason=battle_resumed`) и снова получает полные planned=10000 мс.
- При сбросе источника/выключении раннего слоя — `banner_hide … reason=source_reset|early_disabled` и очистка очереди.

### 3. TTL 15 минут — для системных уведомлений слоя 2 в ленте

- В `EarlySignalModels.kt` добавлены `EARLY_NOTIFICATION_TTL_MS = 15 * 60_000`, `activatedAt` (= абсолютный `firstAt`, уже строго разобранный), `notificationExpiresAt = activatedAt + TTL`, `notificationBadge`.
- `earlyNotificationVisible(signal, now)`:
  - `ACTIVE` — видно только до `notificationExpiresAt`;
  - `CONFIRMED_OFFICIAL` — остаётся с бейджем `подтверждено через N мин` (по `delay_minutes`, округление до минут; fallback «подтверждено официально»);
  - `CLEARED_BY_SOURCE`/`EXPIRED_*` — скрыто.
- `EarlySignalMonitor.advance()` теперь переводит `ACTIVE → EXPIRED_DISPLAY` по `notificationExpiresAt` (от `activated_at`), а не по серверному `display_until`/последнему посту.
- `EarlySignalPanel` показывает уведомления по `earlyNotificationVisible`; у неподтверждённых — `НЕПОДТВЕРЖДЕНО`, у подтверждённых — строка `подтверждено через N мин` и заголовок `ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО`. `EarlySignalCardDialog` также показывает бейдж и срок. Заголовок секции: `⚡ РАННИЕ СИГНАЛЫ · 15 МИН`; юрстрока `EARLY_LEGAL_LINE` не изменена.
- Боевой `EventFeed`/`AlertBanner` не затронуты; боевой бейдж `подтверждено через N мин после раннего сигнала` остался.

### 4. Строгий TZ и запрет времени поста в таймерах плашки

- Таймеры плашки используют только `planned`; `EarlyBannerController.kt` не содержит обращений к `firstAt/lastAt/displayUntil/activatedAt` (проверено unit-тестом, включая сигнал с «древним» и будущим `firstAt` — плашка всё равно исчезает ровно через 10 с).
- `activated_at`/`first_at`/`last_at`/`display_until`/`link_until`/`confirmed_at` разбираются через `OffsetDateTime.parse(...).toInstant()` / `Instant.parse(...)` в абсолютный epoch; смещение `+03:00` поста не зависит от TZ устройства. Тест: пост `08:00+03:00` = `05:00Z`, TTL истекает `05:15Z` при любом часовом поясе.
- Решение о скрытии **плашки** не принимается по разнице `now − activated_at`; только `planned=10000`. TTL уведомления использует абсолютный `notificationExpiresAt` (15 мин от `activated_at`).

### 5. Логирование раннего слоя в FileEventLog

Тег `R-SIGNAL` (тот же `FileEventLog`, что у боевого слоя):

- `получен сигнал id=… region=… type=… status=…` — в `MonitoringEngine.handleEarlyUpdate` для каждого нового сигнала;
- `banner_show id=… planned=10000 reason=…`, `banner_hide id=… reason=planned|battle_priority|source_reset|early_disabled`, `banner_change from=… to=… reason=planned`, `banner_queue_dropped reason=overflow`, `banner_queue_cleared reason=…` — `EarlyBannerController`;
- `beep_sent id=… ms=120 sent=true|false` — `EarlySignalEffects` после `ToneGenerator.startTone` (для weak; прежние `sound_weak`/`sound_confident`/`sound_muted` сохранены);
- `notification_ttl_applied id=… activated_at=… expires_at=… ttlMs=900000`, `notification_ttl_expired id=… reason=ttl_15m`, `notification_ttl_cancelled … reason=source_cancel`, `notification_confirmed id=… badge=подтверждено через N мин` — `EarlyNotificationLog` из `MonitoringEngine` после apply/tick/reconcileOfficial.

## Изменённые/добавленные файлы

Изменены:

- `data/src/main/java/ru/kartaopasnosti/data/model/EarlySignalModels.kt` — activatedAt/notificationExpiresAt/notificationBadge/earlyNotificationVisible/TTL.
- `data/src/main/java/ru/kartaopasnosti/data/early/EarlySignalMonitor.kt` — TTL переведён на `notificationExpiresAt`.
- `ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlySignalEffects.kt` — лог `beep_sent`.
- `ui/src/main/java/ru/kartaopasnosti/ui/components/AlertBanner.kt` — общий `BannerCard`, `EarlyAlertBannerHost`, title/caption.
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt` — ранняя плашка в общей зоне Banner.
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlySignalPanel.kt` — уведомления 15 мин, бейдж подтверждения, карточка.
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt` — передача earlyBannerSignal и всех early-уведомлений.
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt` — `earlyBannerSignal` в state, отдельно от `bannerEvent`.
- `ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt` — EarlyBannerController/EarlyNotificationLog, боевой приоритет, логи, сбросы.
- `app/build.gradle.kts` — подготовлена версия **versionCode 60 / versionName 0.10.30** (APK ещё не собирался).

Добавлены:

- `ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlyBannerController.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/alerts/EarlyNotificationLog.kt`
- `data/src/test/java/ru/kartaopasnosti/data/early/EarlyNotificationTtlTest.kt` — 3 теста TTL/строгого TZ/бейджа.
- `ui/src/test/java/ru/kartaopasnosti/ui/alerts/EarlyBannerControllerTest.kt` — 5 тестов planned 10с, FIFO, battle priority, reset, дедуп.
- `ui/src/test/java/ru/kartaopasnosti/ui/alerts/EarlyNotificationLogTest.kt` — 2 теста логов applied/expired/confirmed.
- `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlyBannerLayoutTest.kt` — 5 тестов геометрии/общего BannerCard/отсутствия времени поста в таймере/раздельности слоёв/логирования.
- `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlyBannerFileLogTest.kt` — 1 тест фактической записи R-SIGNAL в FileEventLog.

## Результаты тестов

- Команда: `gradlew.bat :data:testDebugUnitTest :ui:testDebugUnitTest --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL** (логи `.tooling/fix-banner-early-tests1.log` … `tests4.log`).
- Итог: **data 64 теста, ui 187 тестов, bootstrap 5** (bootstrap `:bootstrap:testDebugUnitTest` — BUILD SUCCESSFUL, up-to-date) → **256 тестов, 0 failures, 0 skipped**.
- Новые тесты покрывают: TTL уведомлений от activated_at (не от lastAt/displayUntil), +03:00 на устройстве в любой TZ, подтверждение/бейдж, planned=10с при древнем и будущем firstAt, FIFO/смену с reason, приоритет боевого Banner, reset/дедуп, геометрию через общий BannerCard и расположение в фиксированной колонке, раздельные счётчики/юрстроку, логирование в RecordingLog и фактический FileEventLog.

## Что осталось до сборки

- **Релизная сборка НЕ запускалась** — нет `assembleRelease`, нет нового APK/SHA/размера/подписи; нужно отдельное явное одобрение владельца.
- После одобрения: `:app:assembleRelease`, проверить `versionCode 60 / versionName 0.10.30`, `apksigner`, `zipalign`, R8/mapping, секретный скан, затем установка APK v0.10.30 на устройство и живая приёмка: ранняя плашка 10с, компактная геометрия, авто-скрытие, FIFO, боевой приоритет, TTL уведомления 15мин, бейдж, записи R-SIGNAL в FileEventLog.
- Публикация (Release/latest.json/02_Релизы) требует отдельного подтверждения владельца; push не выполнялся. MS-2b не начат.

**ОЖИДАНИЕ ОДОБРЕНИЯ: сборка и установка APK v0.10.30 → публикация требует подтверждения владельца**

## Токены

DSH `tokenUsage`, снимок seq 4467 (turn=9, steps=657): uncached input **6 515 305** + cache read **287 628 416** + output **670 154** + cache write 0 = **294 813 875** за сессию №2 (накопленно).
