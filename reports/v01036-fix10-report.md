# ОТЧЁТ №10 · v0.10.36 · Правка 10 — чип трассы в бар ленты

Дата: 27.12.2026. Сборка не запускалась до завершения отчётов.

## Реализация

- Чип **«ТРАССА: …»** перенесён из левой колонки в бар ленты: новый `SelectedRouteChip` (`ui/components/RouteChip.kt`) с прежней логикой: обычный — Accent/голубой, alert — красное мигание `DangerColors.Danger/DangerBright` (infinite 0.30↔1.0, 480 мс), `clickable(role=Role.Button)`; тап alert → `onSelectedRouteAlertClick` (фокус самого нового события), обычный → `onClearSelectedRoute` (сброс). Логика в `DangerScreen` не менялась.
- `DangerControlColumn` больше не принимает/не рисует трассовый чип: удалены `selectedRouteRef`, `onClearSelectedRoute`, `selectedRouteAlert`, `onSelectedRouteAlertClick`, блок `if (!selectedRouteRef.isNullOrBlank())` и импорт `selectedRouteChipText`. Слева остаются логотип `MapHeader`, зум-панель `MapControls`, error notice и зона плашек.
- `EventFeedPanel` получил `selectedRouteRef`, `selectedRouteAlert`, `onClearSelectedRoute`, `onSelectedRouteAlertClick`; в `FlowRow` после `ConfirmedEarlyCounterChip` добавляется `SelectedRouteChip` только при непустом ref. Сброс выбора → чип исчезает; вкладка «Трасса» статистики скрывается по тому же `selectedRouteRef` (Д-4).
- **Порядок в баре:** «Лента событий» → «Активных угроз» → «⚡ РАННИХ» → «ПОДТВЕРЖДЁННЫХ» → «ТРАССА: …» (в FlowRow) → отдельный блок **«ЗАПИСЕЙ: N»** справа, за `Spacer(Modifier.width(6.dp))` → корзина `IconButton` (🗑). «ЗАПИСЕЙ: N» вынесен из FlowRow вправо, рядом с корзиной, как компактное окно статистики.
- На телефонной ширине FlowRow переносит чипы счётчиков и трассовый; «ЗАПИСЕЙ: N» и корзина закреплены последними справа. Бейджи/счётчики/подсказки не менялись.

## Тесты

- `FeedBarChipsTest.feedBarOrderAndPhoneWrapAndFocusWiring` обновлён: `SelectedRouteChip` в EventFeed после `ConfirmedEarlyCounterChip`; колонка без `selectedRouteChipText`/`selectedRouteAlert`; `Spacer(width=6.dp)` перед `eventHistoryCounterText`; корзина после счётчика; `RouteChip.kt` содержит `DangerColors.DangerBright`, `rememberInfiniteTransition`, `onClick`; FlowRow сохранён.
- `CorroborationBadgeUiTest` проверяет `SelectedRouteChip`/`onSelectedRouteAlertClick` в EventFeed и отсутствие трассового чипа в колонке; `MainLayoutTest` — колонка без `SelectedRouteChip`/`selectedRouteChipText`.
- UI-тесты после правок 10–12: **261 UI, 0 failures/errors** (`.tooling/v01036-fixes10-12-tests3.log`).

## Изменённые файлы правки 10

- `ui/src/main/java/ru/kartaopasnosti/ui/components/RouteChip.kt` (новый)
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/components/FeedBarChipsTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/CorroborationBadgeUiTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/MainLayoutTest.kt`
