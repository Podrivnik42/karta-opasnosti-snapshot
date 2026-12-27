# ОТЧЁТ №6 · v0.10.36 · Д-8 — чип «ПОДТВЕРЖДЁННЫХ: N»

Дата: 27.12.2026. Сборка APK не запускалась.

## Реализация

- `EarlySignal` получил `corroboration: Corroboration? = null`; `EarlySignalParser` толерантно разбирает `corroboration` из `r_signals` snapshot_v2 (`types`/`strength`, как в боевом парсере).
- `EarlySignal.hasOfficialConfirmation()` = `status == CONFIRMED_OFFICIAL` **или** `corroboration.strength == STRONG && "official" in types`. `confirmedEarlySignals(signals)` фильтрует только подтверждённые; `newestConfirmedEarlySignal` — max по `lastAt`; `confirmedEarlyCounterShouldShow(N)` = N>0; `confirmedEarlyCounterText(N)` = «ПОДТВЕРЖДЁННЫХ: N». ACTIVE/expired/cleared/weak не считаются; cleared/expired автоматически вычитаются при обновлении снапшота.
- `ConfirmedEarlyCounterChip` в `EarlyCounterChip.kt`: `MapChip`, точка `DangerColors.Danger` (#FF4756), белый Bold текст, приглушённые фон/рамка как у раннего; N=0 → composable возвращается без отрисовки; `Modifier.clickable(Role.Button)` вызывает `onClick`.
- **Бар ленты:** `EventFeedPanel` получил `activeCount`, `earlyCount`, `earlyEnabled`, `confirmedEarlyCount`, `onConfirmedEarlyClick`. В заголовке ленты порядок: «Лента событий» → `MapStatusChip` «Активных угроз: N» → `EarlyCounterChip` «⚡ РАННИХ: N» (при `earlyCounterShouldShow`, как раньше) → `ConfirmedEarlyCounterChip` (только N>0) → счётчик «ЗАПИСЕЙ: N».
- **Тап:** `DangerScreen` передаёт `confirmedEarlyCount = confirmedEarly.size` и `onConfirmedEarlyClick`, который берёт `newestConfirmedEarlySignal(state.earlySignals)` и вызывает `focusTargetForEarlySignal(...).let(focusMapTarget)` (city→region, как у ранней строки ленты). Поведение раннего чипа (не кликабелен/скрыт при выключенном слое) не изменено.

## Тесты

- Новый `FeedBarChipsTest` (3 теста):
  - подсчёт confirmed по статусу и strong official corroboration, исключение active/expired/cleared/weak; N=0 → скрыт; `newestConfirmedEarlySignal` по lastAt; уменьшение/скрытие после cleared;
  - парсинг snapshot_v2 с `corroboration` и статусами r_signals: 2 подтверждённых из 3 (cleared не считается), newest — confirmed с большим lastAt;
  - порядок чипов в баре, FlowRow/перенос, скрытие при N=0, `confirmedEarlyCount`/`onConfirmedEarlyClick`/newest в DangerScreen, зум под логотипом, «ТРАССА» в колонке и alert сохранены.
- `EarlySignalParser`-совместимость: старые JSON без corroboration дают null.
- Итог: 336 тестов (81 data + 255 UI), 0 failures/errors.

## Изменённые файлы задачи 6

- `data/src/main/java/ru/kartaopasnosti/data/model/EarlySignalModels.kt`
- `data/src/main/java/ru/kartaopasnosti/data/source/EarlySignalParser.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/components/FeedBarChipsTest.kt` (новый)
