# ОТЧЁТ №2 · FIX-CHIP-HIERARCHY (v0.10.33)

Дата: 27.12.2026. Маркер: **FIX-CHIP-HIERARCHY**. Версия: `versionCode 63` / `versionName "0.10.33"`. **Сборка v0.10.33 выполнена, проверки пройдены, APK установлен на a3da2329 (adb Success, INSTALL_EXIT=0); см. `reports/v01033-build-install.md`. Публикация не выполнялась.**

## Стили чипов (общий `MapChip`)

- **«Активных угроз: N» (`MapStatusChip(..., activeThreats = true)`):**
  - точка — **`DangerColors.Danger`** (`#FF4756`), полная непрозрачность; при pulsing — существующая пульсация альфы;
  - текст — **`Color.White`**, **`FontWeight.Bold`** (typography/размеры прежние: 9/11 sp, lineHeight 12/14 sp, letterSpacing 0.1 sp);
  - рамка при **N>0** — **`DangerColors.Danger.copy(alpha = 0.70f)`**, толщина **1 dp**, только контур (фон не заливается красным);
  - фон — прежний `DangerColors.Panel.copy(alpha = 0.86f)`;
  - при **N=0** — dot остаётся сигнально-красной, текст белый жирный, рамка нейтральная `BorderBright.copy(alpha = 0.55f)`, без пульсации (красная рамка только при N>0).
- **«⚡ РАННИХ: N» (`EarlyCounterChip`):**
  - точка — `earlyWarningVisualStyle().accent` = WARNING accent `#FFD166` (полная альфа);
  - текст — тот же accent с **alpha = 0.72f** (приглушённый жёлтый), `FontWeight.SemiBold`, `⚡ РАННИХ: N` сохранены;
  - рамка — accent с **alpha = 0.55f**, толщина **0.5 dp** (вдвое тоньше прежней 1 dp);
  - фон — **`DangerColors.Panel.copy(alpha = 0.42f)`** (полупрозрачный вместо прежних 0.86);
  - геометрия/высота/радиус/типографика — из общего `MapChip`, как у боевого чипа; маркер-точка золотая; чип скрыт при `N=0` и при «Только официальные».
- **Иерархия:** боевой чип — белый жирный текст + красная точка/рамка; ранний — приглушённый жёлтый, тонкая рамка и полупрозрачный фон; `MapControls` (зум) не менялся и остаётся нейтральным. Расположение: «Активных угроз: N» → «⚡ РАННИХ: N» → зум.
- **Кликабельность чипа РАННИХ не реализовывалась** (остаётся отложенной).

## Кликабельность ранней строки ленты

- `EventFeedPanel` получил `onEarlyNotificationClick: (EarlySignal) -> Unit = {}`; `EarlyNotificationRow` стал `clickable(role = Role.Button, onClick = onClick)` — как боевой `EventRow`.
- `MapFocus.kt`: выделен общий `focusTargetForPlace(place, regionCode, cities, world)`; `focusTargetForEvent` и новый `focusTargetForEarlySignal` используют одну и ту же логику выбора: город из справочника → `MapFocusTarget.City`, иначе регион → `MapFocusTarget.Region`.
- `DangerScreen.kt`: единая команда `focusMapTarget = { target -> model.poseForFocus(target); camera.animateTo(pose, durationMillis = 800) }`; и боевой, и ранний тап вызывают её через `focusTargetForEvent(...)?.let(focusMapTarget)` / `focusTargetForEarlySignal(...)?.let(focusMapTarget)`. Новый механизм навигации не писался.

## Тесты

- Новый `ui/src/test/java/ru/kartaopasnosti/ui/early/ChipHierarchyTest.kt` — **4 теста**: боевой чип (dot Danger, White, Bold, красная рамка 1 dp только при N>0), ранний чип (dot accent, фон 0.42, рамка 0.5 dp/0.55, текст 0.72), N=0 (ранний скрыт, боевой «Активных угроз: 0» с нейтральной рамкой), единый тап ранней строки через `focusMapTarget`.
- `MapFocusTest` дополнен тестом `earlyRowTapSelectsSameCityOrRegionTargetAsBattleRow` — для города и региона ранняя цель и pose совпадают с боевыми.
- Итог: **data 67 + ui 200 + bootstrap 5 = 272 теста, 0 failures, 0 skipped** (`:ui:testDebugUnitTest` BUILD SUCCESSFUL).

## Файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/components/MapControls.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EarlyCounterChip.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/EventFeed.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapFocus.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/early/ChipHierarchyTest.kt` (новый), `ui/src/test/java/ru/kartaopasnosti/ui/map/MapFocusTest.kt`

**ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.33**
