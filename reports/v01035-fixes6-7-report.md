# v0.10.35 — правки приёмки 6–7, пересборка и установка

> **SUPERSEDED после правки 8.** APK из этого отчёта (SHA `FBA2A30A…71142`, 3 297 910 Б) удалён из `dist/` и заменён новым APK с тем же именем; актуальный артефакт — SHA `AF54B278…C69ADA`, 3 297 910 Б, см. `reports/v01035-fix8-report.md`.

Дата: 27.12.2026. Версия остаётся **v0.10.35 / versionCode 65**. Публикация не выполнялась.

## Правка 6 · Поиск трасс: убрать из карточки тапа, добавить в настройки, кнопка на главном

### 6.1. Диалог тапа по бейджу — без поиска

- `RoutePickerDialog.kt` возвращён к составу: заголовок **«ТРАССА: <номер> <название>»**, **информация о пересечениях с другими трассами**, полный перечень трасс с выбором, кнопка «ЗАКРЫТЬ».
- Поле «Поиск по номеру или названию», счётчик и фильтрация из диалога **удалены**; тест проверяет отсутствие `OutlinedTextField`, `filterRoadRoutes`, «Найдено:».
- Для информации о пересечениях в `RoadRoute`/ассет добавлено поле `intersects`: геометрические пересечения упрощённых полилиний (Shapely, пары `unary_union(LineString)`); всего 252 связи, у М-4 — 13, у Р-158 — 7. В диалоге строка **«Пересечения с другими трассами: …»** (или «нет»). Ассет: 179 285 Б, SHA-256 `25657AB331073326A3D227424E0F0DC1D03C82D7088EA4E507AD271F8AD14FB6`; генератор `.tooling/build_federal_roads.py` обновлён.

### 6.2. Настройки · «ВЫБРАННАЯ ТРАССА»

- Старый dropdown `RouteSelector` заменён на встроенный раздел: **первая строка — поле поиска** `OutlinedTextField` «Поиск по номеру или названию».
- Под полем: счётчик **«Найдено: N»**, строка текущего выбора (`Выбрано: …` / `Трасса не выбрана`), затем `LazyColumn`.
- **Первая опция списка всегда «Трасса не выбрана»** — сброс выбора; далее отфильтрованный перечень (номер + название, выбранная строка выделена). Пустой фильтр → **«Трасса не найдена»**.
- Фильтрация переиспользует существующий `filterRoadRoutes` (live при вводе, по номеру/названию/названию-заголовку, `lowercase(Locale.ROOT)`): «255», «Каспий», «м-4»; счётчик — `roadSearchCountLabel`. Атрибуция OSM/ODbL в разделе сохранена.
- Выбор из отфильтрованного списка идёт через прежний `onSelectedRouteChange(route.ref)` → `changeSelectedRoute` → `MonitoringEngine.setSelectedRouteRef` → `UserPreferences` (persist); чип, подсветка, буфер 50 км не менялись. Сброс через «Трасса не выбрана» передаёт `null`.

### 6.3. Кнопка «Поиск трассы» в шапке главного

- В `DangerControlColumn` в строке шапки рядом с логотипом/чипами добавлена круглая иконка `Icons.Filled.Search` (`Surface`, 30 dp, стиль существующих иконок) с `contentDescription = "Поиск трассы"`.
- Клик: `onRouteSearchClick` в DangerScreen → `onSettingsOpened()`, `autoFocusRouteSearch = true`, `showSettings = true`. Открывается существующая `SettingsSheet` (диалоги не дублируются).
- `SettingsSheet` → `SettingsContent` → `RouteSelector` получают `autoFocusRouteSearch`; `LaunchedEffect` вызывает `bringIntoViewRequester.bringIntoView()` и `focusRequester.requestFocus()` — раздел прокручивается в видимую область, поле получает фокус. Обычная кнопка настроек открывает раздел без автофокуса (`autoFocusRouteSearch=false`), при закрытии флаг сбрасывается.

### Тесты правки 6

- `RoutePickerFilterTest` (5 тестов): фильтр по номеру/названию/регистру; пустой запрос/неизвестный запрос, счётчик и «Трасса не найдена»; **в диалоге тапа поиска нет**, пересечения на месте; в настройках поле → счётчик → список, первая опция «Трасса не выбрана»; кнопка в шапке и цепочка автофокуса/прокрутки.
- `CorroborationBadgeUiTest` обновлён под встроенный список настроек.

## Правка 7 · Рассинхрон состояния трассы

### Диагностика

- **Источник истины выбранной трассы:** `UserPreferences.selectedRouteRef` (DataStore key `selected_route_ref`) → `MonitoringEngine._userPreferences` → `DangerViewModel.uiState` → `DangerScreenState.selectedRouteRef`. Никакого второго persistent-хранилища нет.
- **Временная подсветка:** локальный `transientRouteRef` в DangerScreen (`remember`, не `rememberSaveable`, не DataStore); в чип и настройки не передаётся, в `UserPreferencesRepository` отсутствует.
- В исходниках после правок 1–5 оба места уже читали `state.selectedRouteRef`; симптом «А-106 на чипе / не выбрана в настройках» в этой кодовой базе не воспроизводится. Чтобы исключить рассинхрон из-за разных локальных чтений, введена явная единая проекция.

### Фикс

- `RouteSelectionProjection(persistentRef, transientRef)` (в `RouteThreats.kt`): `chipRef` и `settingsRef` оба возвращают **`persistentRef`**; `transientRef` используется только картой. Методы `afterSettingsChoice` (сбрасывает transient), `afterReset` (оба null), `afterTransientTap` (меняет только transient), `afterEmptyTap`.
- `DangerScreen` строит `routeSelection = RouteSelectionProjection(state.selectedRouteRef, transientRouteRef)` и передаёт: чипу `chipRef`, `SettingsSheet` — `selectedRouteRef = settingsRef`, `RoutePickerDialog` — `settingsRef`, карте — `transientRef = routeSelection.transientRef`. `SettingsSheet`/`SettingsContent`/`RouteSelector` принимают явный `selectedRouteRef`.
- Итог: выбор/сброс в настройках мгновенно меняет чип и раздел (оба из одного `state.selectedRouteRef`); временная подсветка линии не показывает чип и не меняет настройки; сброс даёт «Трасса не выбрана» и в чипе (чип скрыт), и в разделе.

### Тесты правки 7

- `RouteThreatsTest.chipAndSettingsAlwaysReadSamePersistentRefAndTransientNeverLeaks`: выбор `А-106` → `chipRef == settingsRef == А-106`; transient `Р-158` → чип и настройки остаются `А-106`, меняется только transient; без выбора transient → оба null; сброс → оба null и transient null; выбор из отфильтрованного списка `А-106` нормализуется/персистится.
- UI-source: `RouteSelectionProjection(...)`, `routeSelection.chipRef`, `routeSelection.settingsRef` в DangerScreen; transient в DataStore отсутствует.

## Тесты (итог)

`:data:testDebugUnitTest :ui:testDebugUnitTest` → **304 теста (73 data + 231 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01035-fixes6-7-tests-final.log`). Промежуточные прогоны: `...tests1.log` (ошибка компиляции, исправлена opt-in/импорт), `...tests2.log` (1 source-order тест, исправлен), `...tests3.log` (UI 231 OK).

## Пересборка и установка

- **Superseded APK:** `dist/karta-opasnosti_v0.10.35_2026-12-27.apk` до правок 6–7 — **3 297 142 Б**, SHA-256 **`0E579A8D420BA4670F8652F80FDEFC2EA6F7B5AE1CB5BC85F31ED71383BE390F`**; удалён из `dist/` (проверено), аудит сохранён `.tooling/v01035-audit-superseded-0e57.json`.
- `:app:assembleRelease --no-daemon --offline` → **BUILD SUCCESSFUL in 2m 26s** (`.tooling/v01035-build-release-fixes67.log`).
- **Новый APK:** `dist/karta-opasnosti_v0.10.35_2026-12-27.apk` — **3 297 910 Б**, SHA-256 **`FBA2A30AFA86126CE896FCDC6BA9CACE195855536EC9F443FAD0B3AE57E71142`**.
  - к superseded: **+768 Б (+0,02 %)**; к v0.10.34: +96 727 Б (+3,02 %).
- `aapt badging`: package `ru.kartaopasnosti.app`, **versionCode 65**, **versionName 0.10.35**, EXIT 0.
- `apksigner verify --verbose --print-certs`: **Verifies, v2=true**, Android Debug cert SHA-256 `2474b7a3…45121`, EXIT 0. `zipalign -c -v 4`: **Verification succesful**, EXIT 0.
- R8: 4373 класса, 4258 переименовано, 115 сохранено; mapping 33 865 783 Б. `federal_roads.json` в APK: raw 179 285 / compressed 60 543 Б, SHA `25657AB…14FB6`. DEX-строки OSM-атрибуции, route speech, «ТРАССА: », corroboration-бейджей присутствуют. Секретный скан: APK **0**, tracked source **0** (481 файл на момент аудита). Логи: `.tooling/v01035-audit.json`, `.tooling/v01035-audit.log`, `...signature.log`, `...zipalign.log`, `...badging.log`.
- **Установка:** `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.35_2026-12-27.apk` → **Success**, INSTALL_EXIT=0; `dumpsys package`: versionCode **65**, versionName **0.10.35**, lastUpdateTime **2026-12-27 17:22:17** (`.tooling/v01035-adb-install.log`). Живая приёмка — владелец.

## Изменённые файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/FederalRoads.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/roads/RouteThreats.kt`
- `app/src/main/assets/federal_roads.json` (+ `.tooling/build_federal_roads.py`)
- `ui/src/test/java/ru/kartaopasnosti/ui/map/RoutePickerFilterTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/CorroborationBadgeUiTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/roads/RouteThreatsTest.kt`
- `reports/v01035-fixes6-7-report.md`, `reports/v01035-acceptance-fixes.md` (пометка superseded), дневник, HANDOFF, `.tooling`-логи/аудит.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. После повторной приёмки владелец даст отдельное слово на публикацию.
