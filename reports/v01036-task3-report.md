# ОТЧЁТ №3 · v0.10.36 · Д-4 — вкладки статистики

Дата: 27.12.2026. Сборка APK не запускалась.

## Реализация

- `StatisticsScreen` получил три вкладки: **«Все»**, **«Выбранные регионы»**, **«Трасса»**. «Все» сохраняет прежний экран/уровни OVERVIEW/TYPES/REGIONS/REGION без изменений. Вкладка «Трасса» отсутствует в `visibleTabs`, пока `roads?.find(selectedRouteRef) == null`; при сбросе выбора `LaunchedEffect` возвращает на «Все».
- **«Выбранные регионы»:** `StatisticsAggregator.selectedRegionsAlerts` (ALERT-события за 24/48 ч, фильтр по `selectedRegionCodes`; пустой список = фильтр не активен), счётчики обоих окон, `topSettlements` — топ-5 населённых пунктов по числу ALERT за выбранный период (24/48, сортировка по count, затем name, limit 5). Строки НП кликабельны → `focusPlace` → `focusTargetForPlace` → `onFocusTarget`.
- **«Трасса»:** `routeAlerts` — ALERT за 24/48 ч, прошедшие `RouteThreatPolicy.match` (буфер 50 км / регион без геопривязки Д-2); `routeRows` группирует по НП/региону; строки кликабельны → `focusPlace` → `focusTargetForPlace`. Показываются оба счётчика 24/48 и список событий за период.
- `focusTargetForPlace` в `MapFocus.kt` сделан публичным и используется как общий city→region fallback (как у строк ленты). `DangerScreen` передаёт `onFocusTarget = { target -> focusMapTarget(target); showStatistics = false }`; для существующего «Все» кнопка «Показать на карте» и `onShowRegionOnMap` сохранены.
- **Источник счётчиков:** статистика читает `StatisticsJournal` (`journal.read(now)`), а не `state.events` (историю ленты). `refreshKey = state.events.maxOfOrNull { it.id } ?: 0L` только перезапускает чтение журнала при обновлении снапшота; очистка ленты Д-6 не удаляет записи журнала и не обнуляет статистику. `records = remember(refreshKey) { journal.read(now) }`.
- Стиль вкладок — существующие скруглённые чипы/кнопки DangerColors, периоды 24/48 ч — существующий `PeriodSelector`/кнопки.

## Тесты

- Новый `StatisticsTabsTest` (4 теста):
  - 24/48 ч по выбранным регионам, ALERT vs ALL_CLEAR, не выбранные исключены, пустой список = без фильтра;
  - топ-5 НП: сортировка/лимит/исключение пустых мест и невыбранных регионов;
  - вкладка «Трасса»: буфер 50 км (Москва внутри, Тула вне), `ON_ROUTE_REGION` без места, окна 24/48, ALL_CLEAR не считается, `routeRows` метки;
  - скрытие «Трассы» до выбора, наличие `onFocusTarget`/`focusPlace(row.place,row.regionCode)`, чтение журнала по `refreshKey`, проводка в DangerScreen; «Все» — прежний `when (level)`.
- Существующий `StatisticsTest` (24/48/overview/72h retention) продолжает проходить без изменений.
- Итог: 336 тестов (81 data + 255 UI), 0 failures/errors.

## Изменённые файлы задачи 3

- `ui/src/main/java/ru/kartaopasnosti/ui/statistics/Statistics.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/statistics/StatisticsScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapFocus.kt` (`focusTargetForPlace` public)
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt` (передача selected regions/route/cities/world/refreshKey/onFocusTarget)
- `ui/src/test/java/ru/kartaopasnosti/ui/statistics/StatisticsTabsTest.kt` (новый)
