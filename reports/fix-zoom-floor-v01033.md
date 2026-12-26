# ОТЧЁТ №1 · FIX-ZOOM-FLOOR (v0.10.33)

Дата: 27.12.2026. Маркер: **FIX-ZOOM-FLOOR**. Версия: `versionCode 63` / `versionName "0.10.33"`. **Сборка v0.10.33 выполнена, проверки пройдены, APK установлен на a3da2329 (adb Success, INSTALL_EXIT=0); см. `reports/v01033-build-install.md`. Публикация не выполнялась.**

## Что сделано

- **Z0 = overview стартового вписывания России.** `MapCameraModel.MIN_LOG_ZOOM` изменён с `-0.75f` на **`0f`**. `overviewScale` по-прежнему вычисляется из географических `worldBounds` и фактического `overviewRect` (safe viewport): `min(rect.width/world.width, rect.height/world.height) * OVERVIEW_FILL(0.96)`. `overview.logZoom = 0f`; ниже него масштаб запрещён.
- **Жест/кнопка «−».** `transform`, `zoomAround`, `zoomBy`, `clamp`, `fitRegion`, `focusOnPoint` используют `MIN_LOG_ZOOM=0f`: при достижении Z0 дальнейший зум-аут не уменьшает карту. Зум-ин и `MAX_LOG_ZOOM=6.0f` не менялись.
- **Инерция/анимация.** Добавлен `MapCameraModel.zoomFloorTarget(target, durationMillis)` и `ZoomFloorTarget`: цель ниже Z0 клампится к полу; если цель ушла ниже Z0, длительность возврата ограничивается `ZOOM_FLOOR_RETURN_MILLIS = 300` мс. `MapCameraState.animateTo` теперь пропускает цель через этот клампинг. Отдельного fling-детектора в текущем коде нет (жесты идут через `detectTransformGestures`); контур инерционной/анимационной цели покрыт `zoomFloorTarget` и тестом на перелёт ниже Z0.
- **Динамический Z0.** `MapCameraState.configure` при изменении размеров/повороте берёт `nextModel.overview` (новый Z0 из новых bounds/viewport), а при pose на/ниже Z0 — также `nextModel.overview`. `DangerScreen` передаёт `overviewRect` из `overviewRectForFeed(screenClass, isLandscape, width, height, feedTopPx)` и `width/height` фактического viewport; старт приложения — `nextModel.overview`.
- **Safe areas.** Расчёт использует переданный `overviewRect` (а не пиксельные пороги); в тестах четыре конфигурации проверяются с safe rect, отличным от полного экрана.

## Тесты

Новый `ui/src/test/java/ru/kartaopasnosti/ui/map/ZoomFloorTest.kt` — **5 тестов**:

1. `z0IsComputedFromWorldBoundsAndSafeViewportForAllFourConfigurations` — phone portrait/landscape, tablet portrait/landscape: Z0, углы России в safe rect, 4 разных Z0.
2. `gestureZoomOutAndZoomButtonNeverGoBelowZ0` — pinch-out, кнопка «−» и клампинг цели с -0.75 к 0.
3. `stateGestureAndZoomButtonClampAtZ0` — `MapCameraState.applyGesture`/`zoomBy` не уходят ниже 0.
4. `inertialOrAnimationTargetBelowFloorReturnsToZ0Within300Ms` — перелёт цели ниже Z0 → пол 0, длительность ≤300 мс; обычная анимация не укорачивается.
5. `rotationRecomputesZ0AndReturnsToNewOverviewForPhoneAndTablet` — поворот пересчитывает overviewScale и возвращает pose в новый overview/Z0.

Итог прогона: **data 67 + ui 200 + bootstrap 5 = 272 теста, 0 failures, 0 skipped** (`:ui:testDebugUnitTest` BUILD SUCCESSFUL, лог `.tooling/fix-v01033-tests1.log`).

## Файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/map/Camera.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapCameraState.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/ZoomFloorTest.kt` (новый)
- `app/build.gradle.kts` — version 63/0.10.33

**ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.33**
