# ОТЧЁТ №1 · v0.10.36 · Д-6 — буфер ленты событий

Дата: 27.12.2026. Основание: блок из семи задач владельца для v0.10.36. Сборка APK не запускалась.

## Что изменено

- **Лимит истории 200 → 1000 записей.** `DangerMonitorReducer.MAX_EVENTS = 1000`; `EventHistoryCodec.normalize` и reducer используют `.take(MAX_EVENTS)` после сортировки «новые сверху», поэтому старые записи вытесняются автоматически (кольцевой буфер).
- **Выбор 1000, а не 500:** запись `DangerEvent` — лёгкая текстовая мета (id, occurredAt, regionCode/regionName, wire-типы, activatedAt, kind, place, dedupKey, corroboration). Оценочный JSON ~0.3–0.6 КБ на запись, 1000 записей ≈ **0.3–0.6 МБ** в приватном SharedPreferences-файле истории; отдельное хранилище не смешивается с настройками/снапшотом. Это не тяжёлые данные, поэтому 1000 без дополнительных настроек.
- **DangerUpdate.ClearHistory:** новый тип обновления; reducer обрабатывает его как `state.copy(events = emptyList())` — только история, без сброса active, connection, error, lastSuccessAt, nextEventId.
- **MonitoringEngine.clearEventHistory():** отправляет `ClearHistory` через `manualUpdates.tryEmit`; `monitorState.collect` сохраняет пустую историю в `SharedPreferencesEventHistoryStore` (тот же ключ `events_json_v1`, без изменения формата).
- **DangerViewModel.clearEventHistory()** и проводка `DangerRoute → DangerScreen → EventFeedPanel(onClearHistory)`.
- **UI:** в шапке ленты добавлена иконка корзины `Icons.Filled.Delete` (`contentDescription="Очистить ленту"`). Тап открывает `AlertDialog` с заголовком **«Очистить ленту событий?»**, кнопками **«Очистить» / «Отмена»**; `onClearHistory()` вызывается только в confirm. Отмена/onDismiss просто закрывают диалог.
- **Счётчик:** `eventHistoryCounterText(count) = "ЗАПИСЕЙ: $count"`; показывается всегда, включая пустую историю → **«ЗАПИСЕЙ: 0»**. Фактическое `events.size` (0–1000), не максимум.
- **Обратная совместимость:** формат `StoredEvent`/`events_json_v1` и декодер не менялись; старые записи без `activatedAt`/`dedupKey` декодируются как раньше; существующие 200 записей остаются, лимит расширяется только сверху.
- **Независимость:** очистка не трогает `UserPreferences` (выбор трассы/регионов), `AppSettings`, ранние сигналы/их TTL, `monitorState.active` (снапшот), буфер трассы и настройки. Ранние уведомления ленты (earlyNotifications) не являются `events` и не очищаются.

## Тесты

- `DangerMonitorReducerTest`:
  - `historyIsBoundedTo1000NewestAndKeepsAlertAndClearRows` — граница 1000 (1015 итераций), новые/старые id и монотонность, ALERT+ALL_CLEAR сохранены, active не пуст;
  - `clearHistoryOnlyEmptiesEventsAndKeepsActiveSnapshotAndIds` — пустая история, `active`/connection/lastSuccessAt/nextEventId/error не тронуты, следующий снапшот продолжает нумерацию.
- `EventHistoryCodecTest`:
  - `historyIsLimitedTo1000NewestAndClearRowsAreRetained` — encode/decode 1005 → 1000, id 1005…6;
  - `existingHistoryOf200EntriesMigratesWithoutReset` — 200 старых записей (ALERT) декодируются все 200 без потерь;
  - существующий `legacyStoredRecordsWithoutActivatedAtDecodeWithNull` и round-trip/дедупликация/ALL_CLEAR — проходят.
- Новый `EventHistoryUiTest` (3 теста): фактические тексты счётчика 0/200/1000 и всегда показан; корзина → диалог с точными заголовком/кнопками, отмена не вызывает очистку, confirm вызывает; проводка clear только в `DangerUpdate.ClearHistory`/engine/ViewModel/DangerScreen, не в snapshot/preferences.

## Результат прогона

`:data:testDebugUnitTest :ui:testDebugUnitTest` → **313 тестов (75 data + 238 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0.  
Лог: `.tooling/v01036-task1-tests2.log` (первый прогон `.tooling/v01036-task1-tests.log` выявил отсутствующий импорт `mutableStateOf` и неточную проверку id в новом тесте — исправлено).

## Изменённые файлы задачи 1

- `data/src/main/java/ru/kartaopasnosti/data/monitor/DangerMonitorReducer.kt`
- `data/src/main/java/ru/kartaopasnosti/data/model/DangerModels.kt`
- `data/src/main/java/ru/kartaopasnosti/data/history/EventHistoryStore.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringEngine.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerViewModel.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`
- `data/src/test/java/ru/kartaopasnosti/data/monitor/DangerMonitorReducerTest.kt`
- `data/src/test/java/ru/kartaopasnosti/data/history/EventHistoryCodecTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/components/EventHistoryUiTest.kt` (новый)
