# ОТЧЁТ №3 · MS-3b — бейджи corroboration в клиенте (v0.10.35, локальная реализация)

Дата: 27.12.2026. APK не собирался; публикация/пуш не выполнялись. Опубликованный ранее `snapshot_v2` уже содержит corroboration (SHA `a346e6a0…`), APK теперь читает его.

## Источник и парсинг

- **`data/src/main/java/ru/kartaopasnosti/data/model/Corroboration.kt`** (новый): `CorroborationStrength { STRONG, WEAK, NONE }`, `Corroboration(types: List<String>, strength)`, `badgeText()`.
- **`DangerRecord` / `ActiveDanger` / `DangerEvent`** получили необязательное `corroboration: Corroboration? = null` (в конце конструкторов, обратная совместимость).
- **`DangerFeedParser`** теперь принимает и **snapshot_v2 объект** `{"schema_version":2,"events":[...]}` (и по-прежнему legacy JSON-массив). `updated_at/activated_at/place/level/status` — прежние. `corroboration` разбирается необязательно: отсутствие, `null`, не-объект, неверные types/strength → `null` без падения и без влияния на запись.
- **`DangerMonitorReducer`** переносит corroboration из `DangerRecord` в `DangerEvent` (ALERT) и `ActiveDanger`; ALL_CLEAR не получает бейдж.
- **`EventHistoryCodec`** сохраняет corroboration в локальной истории; старый JSON без поля читается с `null`.
- **`AppSettings.DEFAULT_REMOTE_URL`** → `https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot_v2.json`; старый дефолтный `snapshot.json` мигрирует на новый при чтении (`resolveSavedRemoteUrl`), пользовательский URL сохраняется. Соседние `r_signals.json`/`config.json`/`early_sources.json` остаются рабочими.

## Правила бейджа (только боевые строки)

| strength / types | Текст бейджа |
|---|---|
| `strong`, есть `official` | **ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО** |
| `strong`, нет `official` | **ПОДТВЕРЖДЕНО {N} ИСТОЧНИКАМИ**, `N = types.distinct().size` |
| `weak` | **ЧАСТИЧНО ПОДТВЕРЖДЕНО** |
| `none` / нет corroboration | **без бейджа**, как раньше |

- **`EventFeed.EventRow`** показывает бейдж после уровня опасности; `event.corroboration?.badgeText()?.let` → Text. Новых полей/изменений tap/focus/порядка ленты нет.
- **Ранние строки НЕ изменены в части corroboration:** существующий бейдж «подтверждено через N мин» (`signal.notificationBadge`) остаётся; `EarlyNotificationRowWithRoute` не обращается к corroboration (добавлен только маркер трассы из Д-2).
- **Legacy:** массив без corroboration, старый кэш/история без поля — все прежние поля читаются, бейдж не показывается, парсер не падает. `none` также без бейджа.

## Файлы

- Новый `data/src/main/java/ru/kartaopasnosti/data/model/Corroboration.kt`; изменены `DangerModels.kt`, `DangerMonitorReducer.kt`, `EventHistoryStore.kt`, `DangerFeedParser.kt`, `AppSettings.kt`, `SharedPreferencesSettingsRepository.kt`, `ui/.../components/EventFeed.kt`; тесты `data/.../CorroborationParsingTest.kt`, `ui/.../CorroborationBadgeUiTest.kt`, обновлён `AppSettingsTest.kt`.

## Тесты

- `CorroborationParsingTest` — **5 тестов**: snapshot_v2 со всеми четырьмя вариантами strength и точными текстами бейджей; legacy-массив и отсутствие поля; битые corroboration (строка/неизвестный strength/нестроковый type/пустые types/без strength) не ломают парсинг; reducer переносит corroboration в event/active; history-кодек сохраняет поле и читает старый JSON.
- `CorroborationBadgeUiTest` — боевые строки используют `badgeText()`, ранние строки не содержат corroboration и сохраняют существующий бейдж; UI-обвязка выбора трассы/чипа/настроек.
- `AppSettingsTest` — новый дефолт snapshot_v2 + миграция только старого дефолтного URL, кастомный URL сохраняется.
- **Итог: 295 тестов, 0 failures, 0 errors** (73 data + 222 ui), EXIT 0; `assembleRelease`/APK не запускались.

## Итог и ожидание

APK-версия подготовлена (`versionCode 65`, `versionName 0.10.35`), но **сборка не запускалась**. Публикация/пуш не выполнялись. **ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.35** — после отдельной команды владельца.
