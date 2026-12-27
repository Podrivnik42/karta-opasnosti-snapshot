# ОТЧЁТ №7 · v0.10.36 · Д-9 — переразмещение чипов и зум-панели

Дата: 27.12.2026. Сборка APK не запускалась.

## Реализация

- **Бар ленты событий** (`EventFeed.kt`): `FlowRow` в заголовке ленты с порядком **«Лента событий» → «Активных угроз: N» → «⚡ РАННИХ: N» → «ПОДТВЕРЖДЁННЫХ: N» → «ЗАПИСЕЙ: N»**. Активный чип — существующий `MapStatusChip` (`activeThreatCounter`), ранний — существующий `EarlyCounterChip` с прежним `earlyCounterShouldShow(enabled,count)`, подтверждённый — новый `ConfirmedEarlyCounterChip` (скрыт при 0). `FlowRow` с `horizontalArrangement=spacedBy(4.dp)` и `verticalArrangement=spacedBy(3.dp)` переносит чипы на вторую строку на телефонной ширине; корзина «Очистить» остаётся в шапке справа.
- **Левая колонка** (`DangerControlColumn.kt`): `MapHeader` → сразу `MapControls` (зум «+», «−», домой/фокус, обновить; существующие `onZoomIn/onZoomOut/onOverview/onRefresh`, `horizontal=true`, `compact`) → чип «ТРАССА: …» при выборе (alert-логика/тап не менялись) → error notice → зона плашек. `MapStatusChip`/`EarlyCounterChip` из колонки удалены; `activeCount`/`earlyCount`/`earlyEnabled` из её параметров удалены.
- `DangerScreen` передаёт active/early/confirmed счётчики в `EventFeedPanel`; колбэки зума/обновления по-прежнему передаются в `DangerControlColumn`; `onConfirmedEarlyClick` — в ленту. Функционал кнопок/чипов не менялся: тапы, переключение слоёв через настройки, счётчики и alert-чип — прежние.
- `DangerScreen` больше не имеет header-кнопки поиска (правка 9); `autoFocusRouteSearch` удалён из экрана.

## Тесты

- Новый `FeedBarChipsTest` (третий тест): порядок заголовок → активных → ранних → подтверждённых → записей; `FlowRow`/vertical spacing для телефонного переноса; N=0 скрыт; `confirmedEarlyCount`/`onConfirmedEarlyClick`/newest; `MapHeader` < `MapControls`; «ТРАССА»/alert в колонке; колонка без `MapStatusChip`/`EarlyCounterChip`.
- Обновлены старые source-тесты: `MainLayoutTest` (логотип → MapControls → route chip, колонка без счётчиков), `EarlySignalUiAuditTest` (ранний чип в EventFeed, порядок в баре), `ChipHierarchyTest` (activeThreats в EventFeed, кликабельность только у нового confirmed-чипа).
- Итог: **336 тестов (81 data + 255 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01036-final-tests.log`).

## Изменённые файлы задачи 7

- `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/components/FeedBarChipsTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/MainLayoutTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlySignalUiAuditTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/early/ChipHierarchyTest.kt`
