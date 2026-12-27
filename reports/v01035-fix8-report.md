# v0.10.35 — правка 8: сворачиваемая карточка «ВЫБРАННАЯ ТРАССА», пересборка и установка

Дата: 27.12.2026. Версия остаётся **v0.10.35 / versionCode 65**. Публикация не выполнялась.

## Правка 8 · Типовая сворачиваемая карточка

### Свёрнутая карточка (по умолчанию)

- `RouteSelector` переведён на карточку в стиле «Мой регион»: `RoundedCornerShape(17.dp)`, `PanelElevated` alpha 0.55, рамка `Border` alpha 0.9, padding 13 dp, иконка-квадратик 38 dp со скруглением 12 dp.
- Слева — квадратик с собственной иконкой маршрута (`RouteCardIcon`: S-образная линия с двумя точками), tint `DangerColors.Accent`.
- Заголовок **«Выбранная трасса»**, подзаголовок-состояние через `selectedRouteCardSubtitle(route)`:
  - нет выбора → **«Трасса не выбрана»**;
  - выбран М-4 → **М-4 — «Дон»** (формат `<номер> — <название>`; для трассы без отдельного названия — только номер).
- Справа — **«ВЫБРАТЬ»** (Accent, 9 sp, Bold, letterSpacing 0.8) как у «Мой регион».
- По умолчанию `var editor by remember { mutableStateOf(RouteEditorUiState()) }` → `expanded=false`, `focusPending=false`. Это **чисто UI-состояние**, не `rememberSaveable` и не DataStore.
- Вся карточка кликабельна (`Role.Button`): тап по карточке или по «ВЫБРАТЬ» вызывает `editor.open()` → `expanded=true, focusPending=true`.

### Раскрытый редактор

- Раскрывается под карточкой с тем же скруглением/рамкой/фоном и padding 13 dp (стиль списка трасс).
- Первая строка — `OutlinedTextField` **«Поиск по номеру или названию»**; ниже **«Найдено: N»**; затем `LazyColumn`.
- **Первая опция списка всегда «Трасса не выбрана»** — сброс выбора; далее отфильтрованный перечень `filterRoadRoutes` (номер/название, live, регистронезависимо); пусто → **«Трасса не найдена»**.
- Атрибуция OSM/ODbL внизу редактора сохранена.
- Автофокус при раскрытии (тап по карточке или «ВЫБРАТЬ»): `LaunchedEffect(editor.expanded, editor.focusPending)` → `bringIntoViewRequester.bringIntoView()` → `focusRequester.requestFocus()` → `focusPending=false`.
- Кнопка-иконка «Поиск трассы» на главном использует прежнюю цепочку: `autoFocusRouteSearch=true` → `SettingsSheet` → `RouteSelector` → `LaunchedEffect(autoFocusSearch) { editor = editor.open() }` → тот же bringIntoView + FocusRequester. Обычная шестерёнка открывает настройки с `autoFocusRouteSearch=false`, поэтому карточка остаётся свёрнутой.

### Выбор / сброс / повторное открытие

- Выбор строки: `onSelectedRouteChange(route.ref)` + `closeEditor()` (`query=""`, `editor.collapse()`). Подзаголовок обновляется из `selectedRef`/`selectedRoute` — `М-4 — «Дон»`.
- Сброс по «Трасса не выбрана»: `onSelectedRouteChange(null)` + `closeEditor()`; подзаголовок становится **«Трасса не выбрана»**.
- После обоих действий редактор свёрнут; следующий тап по карточке снова `editor.open()` с автофокусом.
- Сохранение и сброс идут прежним путём `onSelectedRouteChange` → `changeSelectedRoute` → `MonitoringEngine.setSelectedRouteRef` → `UserPreferences` (DataStore); чип, подсветка, буфер 50 км и alert-чип не менялись.
- `RouteSelectionProjection` остаётся единственным источником для чипа/настроек (`chipRef == settingsRef == persistentRef`; transient только карте). Раскрытие редактора не пишется в DataStore и не влияет на выбор.

## Тесты правки 8

- Новый `RouteCardUiTest` (4 теста):
  1. свёрнутое состояние по умолчанию (`RouteEditorUiState().expanded == false`) и подзаголовок «Трасса не выбрана» / «М-4 — «Дон»» / только номер без названия;
  2. тап по карточке/«ВЫБРАТЬ» и header-autoFocus открывают редактор, `focusPending=true`, исходники содержат bringIntoView + requestFocus;
  3. выбор и сброс вызывают `closeEditor()`, `editor.collapse()`, `query=""`, подзаголовок обновляется;
  4. раскрытие — UI-only (в `UserPreferencesRepository` нет `RouteEditorUiState`/`autoFocusRouteSearch`/`editor.expanded`), `RouteSelectionProjection` и `routeSelection.chipRef/settingsRef` на месте.
- `CorroborationBadgeUiTest` обновлён под новые подписи карточки; ранее добавленные тесты поиска/автофокуса/синхронизации продолжают проходить.

## Тесты (итог)

`:data:testDebugUnitTest :ui:testDebugUnitTest` → **308 тестов (73 data + 235 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01035-fix8-tests-final.log`; первый UI-прогон — `.tooling/v01035-fix8-tests1.log`).

## Пересборка и установка

- **Superseded APK:** 3 297 910 Б, SHA-256 **`FBA2A30AFA86126CE896FCDC6BA9CACE195855536EC9F443FAD0B3AE57E71142`** — удалён из `dist/`, аудит сохранён `.tooling/v01035-audit-superseded-fba2.json`.
- `:app:assembleRelease --no-daemon --offline` → **BUILD SUCCESSFUL in 2m 15s** (`.tooling/v01035-build-release-fix8.log`).
- **Новый APK:** `dist/karta-opasnosti_v0.10.35_2026-12-27.apk` — **3 297 910 Б**, SHA-256 **`AF54B278E079AD50E8C5D8FB510E468F7D78B38E2A61D8D0370CBE21CEC69ADA`**.
  - Размер совпадает с superseded (дельта 0 Б), SHA изменился; относительно v0.10.34: +96 727 Б (+3,02 %).
- `aapt badging`: package `ru.kartaopasnosti.app`, **versionCode 65**, **versionName 0.10.35**, EXIT 0.
- `apksigner verify --verbose --print-certs`: **Verifies, v2=true**, Android Debug cert SHA-256 `2474b7a3…45121`, EXIT 0. `zipalign -c -v 4`: **Verification succesful**, EXIT 0.
- R8: 4376 классов, 4261 переименовано, 115 сохранено; mapping 33 923 201 Б. `federal_roads.json` в APK: raw 179 285 / compressed 60 543 Б, SHA `25657AB…14FB6` — без изменений. DEX-строки OSM-атрибуции, route speech, «ТРАССА: », corroboration-бейджей присутствуют. Секретный скан: APK **0**, tracked source **0** (490 файлов на момент аудита). Логи: `.tooling/v01035-audit.json`, `.tooling/v01035-audit.log`, `...signature.log`, `...zipalign.log`, `...badging.log`.
- **Установка:** `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.35_2026-12-27.apk` → **Success**, INSTALL_EXIT=0; `dumpsys package`: versionCode **65**, versionName **0.10.35**, lastUpdateTime **2026-12-27 17:37:47** (`.tooling/v01035-adb-install.log`). Живая приёмка — владелец.

## Изменённые файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt` — карточка/редактор, UI-состояние раскрытия, иконка маршрута, автофокус;
- `ui/src/main/java/ru/kartaopasnosti/ui/roads/RouteThreats.kt` — `selectedRouteCardSubtitle`, `ROUTE_NOT_SELECTED_TEXT`, `RouteEditorUiState`;
- `ui/src/test/java/ru/kartaopasnosti/ui/settings/RouteCardUiTest.kt` — новый (4 теста);
- `ui/src/test/java/ru/kartaopasnosti/ui/CorroborationBadgeUiTest.kt` — обновлены ожидания подписей;
- `reports/v01035-fix8-report.md`, `reports/v01035-fixes6-7-report.md` (пометка superseded), дневник, HANDOFF; `.tooling`-логи/аудит.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. После повторной приёмки владелец даст отдельное слово на публикацию.
