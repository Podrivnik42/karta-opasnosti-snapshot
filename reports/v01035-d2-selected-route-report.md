# ОТЧЁТ №2 · Д-2 — выбранная трасса и угрозы на ней (v0.10.35, локальная реализация)

Дата: 27.12.2026. APK не собирался; сборка ждёт отдельного одобрения. APK/Android-ресурсы v0.10.34 не публиковались и не пересобирались.

## Выбор, персистентность и сброс

- **Тап по трассе:** `DangerMapCanvas` в observer касаний ловит короткий тап (смещение ≤ touch slop), переводит экранную точку через `RoadGeometry.hitTest` в ближайшую трассу (допуск 14 px) и вызывает `onRoadTap(ref)`. Открывается **`RoutePickerDialog`** с заголовком **«ТРАССА: <номер> <название>»** (например, «ТРАССА: Р-158 Нижний Новгород — … Саратов») и перечнем всех 128 трасс; выбранная/нажатая поднята в начало списка.
- **Одна выбранная трасса (MVP):** `UserPreferences.selectedRouteRef` в DataStore (`selected_route_ref`), `UserPreferencesRepository.setSelectedRouteRef`, `MonitoringEngine.setSelectedRouteRef` (валидирует через `normalizeSelectedRouteRef`), `DangerViewModel.uiState.selectedRouteRef`; переживает перезапуск. Смена — тем же перечнем/селектором настроек.
- **Чип:** в `DangerControlColumn` после счётчиков показывается чип **«ТРАССА: Р-158»** (бирюзовая рамка/текст, `selectedRouteChipText`); тап по чипу — `onClearSelectedRoute` → `setSelectedRouteRef(null)`.
- **Настройки:** новый раздел **«ВЫБРАННАЯ ТРАССА»** в `SettingsSheet` — текущий выбор или **«Трасса не выбрана»**, список выбора, кнопка **«Сбросить»**. Раздел не зависит от `earlySignalsEnabled`, поэтому работает и при «Только официальные».
- **Геолокация:** не запрашивается и не используется; выбор только ручной.

## Буфер 50 км и регион без геопривязки

- Новый **`ui/src/main/java/ru/kartaopasnosti/ui/roads/RouteThreats.kt`**:
  - `RoadGeometry.distanceKmToRoute` — расстояние до ближайшего отрезка каждой линии в локальной тангенциальной плоскости (радиус Земли 6371,0088 км);
  - `RouteThreatPolicy.match(place, regionCode, cityDirectory, route)` — точка города из `cities-hot-points.json` по `place`; внутри/на границе **≤50 км включительно** → `ON_ROUTE` с точным `distanceKm`, маркер **«🛣 на трассе»**; вне 50 км → не на трассе;
  - если геопривязки нет (place null/неизвестен) и `regionCode` входит в `route.regions` (пересечение полилинии с `regions.json`, рассчитано для всех 128 трасс) → `ON_ROUTE_REGION`, **слабее**, `distanceKm=null`, маркер **«🛣 на трассе (регион)»**;
  - `match(signal, …)` — та же логика для ранних сигналов.
- Пересечение регионов рассчитано Shapely при генерации ассета; у каждой трассы `regions` непуст (М-4 — 7 регионов, Р-158 — 4, Р-217 — 8, М-12 — 8).
- **Строки ленты:** `EventFeedPanel(routeHitForEvent, routeHitForEarly)` → `EventRow` и `EarlyNotificationRowWithRoute` показывают маркер трассы (боевые и ранние строки). Точки на карте остаются как обычно; выбранная трасса подсвечена бирюзовым.

## Уведомления, TTS, приоритет

- `AlertNotifier.notifyRouteAlert()` (default → обычный сигнал; `ToneAlertNotifier` — тот же системный тон/вибрация) вызывается для боевого события на трассе; `AlertEffects` передаёт номер трассы в `routeRefForEvent`.
- **Формула TTS:** `routeThreatSpeechText(routeRef, regionName)` = **«Угроза на выбранной трассе {номер}, {регион}»**. Используется:
  - для боевого события на трассе — `EventSpeechAnnouncer.announceRouteThreat` / `CompletionAwareSpeechAnnouncer.announceRouteThreatWithCompletion` (Android TTS, pitch 0.8, rate 0.95);
  - для раннего **confident (≥2 источников)** на трассе — `EarlySignalEffects` (тот же отдельный TTS-поток, свой лог R-SIGNAL);
  - **weak-ранние на трассе — без TTS** (остаётся прежний тихий beep/вибрация); при выключенном звуке/раннем звуке — по существующим правилам.
- **Порядок:** `RouteNotificationPriority`: `BATTLE(0) > ROUTE(1) > ORDINARY(2)`; `routeNotificationPriority(isBattle,onRoute)` и `orderEarlySignalsForRoute` ставят confident/on-route ранние раньше обычных; боевые обрабатываются боевым конвейером и уже имеют приоритет (ранние уступают боевому баннеру). Порядок/логика боевых плашек и TTL 15 мин / 3 ч не изменялись.

## Файлы

- Новые: `ui/src/main/java/ru/kartaopasnosti/ui/roads/RouteThreats.kt`, `ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt`, `ui/src/test/java/ru/kartaopasnosti/ui/roads/RouteThreatsTest.kt`, `ui/src/test/java/ru/kartaopasnosti/ui/CorroborationBadgeUiTest.kt` (часть 2 проверяет UI-обвязку выбора/сброса).
- Изменены: `DangerMapCanvas.kt` (highlight/tap), `DangerScreen.kt` (state/route hits/picker), `DangerControlColumn.kt` (чип), `SettingsSheet.kt` (секция), `MonitoringEngine.kt`, `DangerViewModel.kt`, `UserPreferencesRepository.kt`, `AlertNotifier.kt`, `BellBlinkController.kt`, `EventSpeech.kt`, `EarlySignalEffects.kt`, `EventFeed.kt`.

## Тесты

- `RouteThreatsTest` — 5 тестов: 50 км внутри/ровно на границе/снаружи; регион fallback и «слабее»; персистентность/сброс (`UserPreferences`, `normalizeSelectedRouteRef`, чип); TTS-решения (боевой/confident/weak/не на трассе); порядок уведомлений (BATTLE > ROUTE > ORDINARY) и сортировка ранних.
- `CorroborationBadgeUiTest.selectedRouteUiIsWiredToChipPickerSettingsAndReset` — UI-обвязка Canvas/route picker/чипа/настроек/сброса.
- Полный прогон: **295 тестов, 0 failures, 0 errors** (73 data + 222 ui), EXIT 0. Сборка APK не запускалась.

## Границы

Только локальные исходники/тесты. APK, подпись, RuStore, GitHub/Pages не менялись. Следующий отчёт — MS-3b.
