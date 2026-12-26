# ОТЧЁТ №1 · FIX-MAP-RETURN (v0.10.34)

Дата: 27.12.2026. Маркер: **FIX-MAP-RETURN** (+ ДОПОЛНЕНИЕ-1 владельца 04:02). Версия: `versionCode 64` / `versionName "0.10.34"`. **Сборка v0.10.34 выполнена, проверки пройдены, APK установлен на a3da2329 (adb Success, INSTALL_EXIT=0); см. `reports/v01034-build-install.md`. Публикация v0.10.34 выполнена 27.12.2026 — см. `reports/v01034-publication.md`.**

## Что сделано

- **Фиксированный таймер 10 с** добавлен в `PipelineConstants`: `MAP_IDLE_RETURN_MILLIS = 10_000L`; длительность возврата `MAP_RETURN_ANIMATION_MILLIS = 500L`. В настройках UI не выводится.
- **Чистая политика** `MapIdleReturnPolicy` (`MapIdleReturn.kt`): `shouldReturn`/`remainingMillis` не срабатывают при активном жесте или анимации; таймер стартует только после отпускания пальца. `returnTarget(model)` всегда возвращает `model.overview` — стартовый центр + Z0, согласовано с `MIN_LOG_ZOOM = 0f`.
- **Касания карты:** в `DangerMapCanvas` добавлен наблюдатель `awaitEachGesture`/`awaitFirstDown(requireUnconsumed=false)` (не потребляет transform-события). `onMapTouchStart` отменяет текущий отсчёт, `onMapTouchEnd` ставит `mapIdleSince = SystemClock.uptimeMillis()` — новый жест/тап сбрасывает таймер и запускает его заново.
- **Пауза во время взаимодействия:** `MapCameraState` получил `animationInProgress` (выставляется в `animateTo`, сбрасывается в `stopAnimation`/`configure`/завершении). `DangerScreen` при активном `animationInProgress` обнуляет `mapIdleSince`; после завершения анимации, если возврат взведён, заново ставит `mapIdleSince = now` — 10 с идут после окончания анимации.
- **Возврат:** через `delay(remaining)` → `scope.launch { camera.animateTo(target = model.overview, durationMillis = 500) }`; это тот же `animateTo` с `FastOutSlowInEasing`, что у фокуса, длительность **500 мс ≤ 500 мс**. При Z0-центре, смещённом паном, `returnTarget` — тот же `overview` с `logZoom=0`, поэтому меняется только центр (зум не меняется).
- **Согласованность с FIX-ZOOM-FLOOR:** возврат идёт в `model.overview`/Z0; ниже `MIN_LOG_ZOOM=0f` камера не уходит; `configure` при повороте/смене размеров сам пересчитывает Z0 и сбрасывает старый таймер. Работает на всех четырёх конфигурациях, так как `model.overview` строится из фактического viewport/safe rect.

## Расширение ДОПОЛНЕНИЯ-1 (тап-фокус ленты)

- Триггером автовозврата считается **любое смещение вида**: пан-жест пальцем **или** тап-фокус по строке ленты.
- Покрыты **обе строки**: боевое уведомление (`onEventClick` → `focusTargetForEvent`) и раннее (`onEarlyNotificationClick` → `focusTargetForEarlySignal`). Обе вызывают общую `focusMapTarget`; она взводит `mapReturnArmed = true` и ставит временную метку.
- **Таймер 10 с после тап-фокуса стартует после завершения анимации фокуса** (`animateTo(..., 800)`, затем эффект `animationInProgress=false` ставит `mapIdleSince=now`); пользователь успевает рассмотреть регион. Если повторный тап пришёлся на ту же позу (анимация no-op), метка уже стоит — 10 с также отсчитываются.
- Если текущий зум уже Z0, но центр смещён, возврат идёт **только по центру** в `overview`; `logZoom` остаётся 0.
- Возврат использует ту же кривую `animateTo` (`FastOutSlowInEasing`), что фокус; длительность 500 мс.

## Тесты

Новый `ui/src/test/java/ru/kartaopasnosti/ui/map/MapIdleReturnTest.kt` — **8 тестов**:

1. `fixedTimerIsTenSecondsInPipelineConstants` — 10 000 мс в `PipelineConstants`.
2. `returnFiresExactlyAfterTenSecondsOfIdle` — на 9 999 мс ещё нельзя, на 10 000 мс — возврат.
3. `newGestureResetsCountdownFromRelease` — новый жест/отпускание сбрасывает и заново запускает 10 с.
4. `activeGestureAndZoomAnimationPauseTimer` — во время жеста/анимации таймер не тикает.
5. `returnAnimationIsAtMost500MsAndTargetIsAlwaysZ0Overview` — 500 мс, цель = `overview`, `logZoom=0` на всех четырёх конфигурациях.
6. `returnStartsTenSecondsAfterBattleAndEarlyFeedFocusAnimation` — возврат через 10 с после тап-фокуса **боевой** и **ранней** строки; проверяется общая `focusMapTarget` и запуск после `animationInProgress=false`.
7. `zoomAlreadyAtZ0ButCenterOffsetReturnsCenterOnlyToOverview` — частный случай: зум уже Z0, центр смещён → возврат только по центру.
8. `uiWiresTouchReleaseTimerAndAnimationPauseToOverviewReturn` — тач-обсервер, `delay(remaining)`, пауза по `camera.animationInProgress`, `FastOutSlowInEasing`.

Итог: **data 67 + ui 211 + bootstrap 5 = 283 теста, 0 failures, 0 skipped** (`:ui:testDebugUnitTest` BUILD SUCCESSFUL; лог `.tooling/fix-v01034-tests2.log`; первый прогон выявил несовпадение `Long`→`Int` длительности, исправлено `.toInt()`).

## Файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/alerts/PipelineConstants.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapIdleReturn.kt` (новый)
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapCameraState.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/MapIdleReturnTest.kt` (новый)

**ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.34**
