# ОТЧЁТ · v0.10.36 · ПРАВКА 9 — убрать поиск из чипа «ИНФОРМ БЮРО», защита фокуса

Дата: 27.12.2026. Отдельная задача приоритетного блока; сборка APK не запускалась.

## Что сделано

- **Иконка поиска удалена из чипа «ИНФОРМ БЮРО»**: `DangerControlColumn` возвращён к чистому `MapHeader(...)` с `showRightControls = false`; удалены `RouteSearchButton`, `onRouteSearchClick`, `ROUTE_SEARCH_BUTTON_SLOT_DP` и обёртка `Row` вокруг логотипа. Чип больше не содержит `.clickable`, `IconButton`, `onClick`, `contentDescription` действий; доступен только обычный логотип «ИНФОРМ БЮРО / мониторинг регионов».
- **Кнопка «Поиск трассы» с главного экрана не размещается.** `DangerScreen` больше не содержит `onRouteSearchClick`, `autoFocusRouteSearch = true`/state; поиск трасс доступен только в настройках, раздел «ВЫБРАННАЯ ТРАССА» (раскрываемая карточка + `OutlinedTextField`, поиск/счётчик/пустой результат работают как прежде).

## Диагностика краша

- Причина класса «фокус до композиции»: старая header-иконка по клику синхронно ставила `autoFocusRouteSearch = true` и открывала `SettingsSheet`; `RouteSelector` в `LaunchedEffect(autoFocusSearch)` вызывал `editor = editor.open()`, а следующий `LaunchedEffect(editor.expanded, editor.focusPending)` в том же цикле немедленно вызывал `BringIntoViewRequester.bringIntoView()` и `FocusRequester.requestFocus()` **до того, как целевой `OutlinedTextField` был вкомпонован/привязан к ноде**. Это гонка `FocusRequester/BringIntoViewRequester is not initialized` (IllegalStateException) — та же цепочка использовалась и при раскрытии редактора тапом из настроек.
- **Защита:** в `RouteSelector` и `RegionSelector` оба вызова выполняются только после `withFrameNanos { }` (два кадра — гарантия компоновки/лейаута), каждый обёрнут в `runCatching { ... }`, затем `focusPending` сбрасывается. Для входа из настроек (`editor = editor.open()` по тапу/ВЫБРАТЬ) и автофокуса из `autoFocusRouteSearch` используется один и тот же защищённый `LaunchedEffect(editor.expanded, editor.focusPending)`. Прямых `focusRequester.requestFocus()`/`bringIntoView()` вне `runCatching` в `SettingsSheet` не осталось.

## Тесты

- `RoutePickerFilterTest.brandChipHasNoSearchIconAndSettingsSearchStillWorks`: в `DangerControlColumn` нет `contentDescription="Поиск трассы"`, `onRouteSearchClick`, `RouteSearchButton`, `Icons.Filled.Search`; блок от `MapHeader` до `MapControls` не содержит `.clickable`/`IconButton`/`onClick`; в `DangerScreen` нет `onRouteSearchClick`/`autoFocusRouteSearch = true`; поиск в настройках присутствует (`OutlinedTextField`, `filterRoadRoutes`, `roadSearchCountLabel`, `ROAD_SEARCH_EMPTY_TEXT`) и защита фокуса (`withFrameNanos { }`, `runCatching { bringIntoViewRequester.bringIntoView() }`, `runCatching { focusRequester.requestFocus() }`).
- Регресс поиска в настройках: `RoutePickerFilterTest` (фильтр по номеру/названию/регистру, счётчик, «Трасса не найдена») и `RouteCardUiTest` (раскрытие/выбор/сброс/автофокус) продолжают проходить; UI-тесты после правки — **255 UI**, 0 failures/errors.
- Итог: 336 тестов (81 data + 255 UI), 0 failures/errors.

## Изменённые файлы правки 9

- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/RoutePickerFilterTest.kt`
- `reports/v01036-task9-report.md` (этот отчёт)
