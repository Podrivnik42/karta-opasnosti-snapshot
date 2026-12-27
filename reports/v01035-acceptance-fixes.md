# v0.10.35 — блок правок по приёмке, пересборка и установка

> **SUPERSEDED после правок 6–7.** APK из этого отчёта (SHA `0E579A8D…BE390F`, 3 297 142 Б) удалён из `dist/` и заменён новым APK с тем же именем; актуальный артефакт — SHA `FBA2A30A…71142`, 3 297 910 Б, см. `reports/v01035-fixes6-7-report.md`.

Дата: 27.12.2026. Версия остаётся **v0.10.35 / versionCode 65**. APK пересобран под тем же именем; старый артефакт приёмки удалён из `dist/` и зафиксирован как **superseded**. Публикация не выполнялась.

## Правка 1 · Приглушение бейджей номеров трасс

- Фон бейджа: alpha **0.92 → 0.36** для обычных (`ROAD_BADGE_BG_ALPHA`), 0.40 для выбранной; рамка обычных — `ROAD_COLOR` alpha 0.32 вместо 0.72.
- Текст номера: приглушённый `ROAD_BADGE_TEXT_ARGB=#A9BCCB` вместо `#DCE8F2`; шрифт **8.5 → 7.5 sp** (`ROAD_BADGE_FONT_SP`), высота бейджа 17 → 15 dp, padding 5.5 → 4.5 dp.
- Шаг подписей: **`ROAD_LABEL_MIN_SPACING_PX = 280f`** (был 160f).
- Видимость: `shouldShowRoadBadge(ref, selectedRef, logZoom)`: на **Z0** показывается только бейдж выбранной трассы; все бейджи — при `logZoom >= 1.0` (`ROAD_BADGE_MIN_ZOOM`). Бейдж выбранной трассы рисуется первым и при коллизии/отсутствии кандидата получает допустимую позицию — всегда виден, включая Z0.
- Тесты (`FederalRoadsTest`): шаг 280, alpha/шрифт, отсутствие бейджей невыбранных на Z0, наличие на ≥1 и у выбранной на Z0; существующий тест частоты подписей теперь использует 280 px.

## Правка 2 · Поиск в перечне трасс

- В `RoutePickerDialog` **сверху списка** добавлено поле `OutlinedTextField` с placeholder «Поиск по номеру или названию».
- Live-фильтрация `filterRoadRoutes(roads, query)` по `ref`, `name` и `title`, регистронезависимо (`lowercase(Locale.ROOT)`), с trim. Примеры: «255» → Р-255, «Каспий» → Р-22, «м-4» → М-4.
- Под полем — счётчик **«Найдено: N»** (`roadSearchCountLabel`); при пустом результате — **«Трасса не найдена»** (`ROAD_SEARCH_EMPTY_TEXT`).
- Заголовок «ТРАССА: …», сортировка selected/initial, выбор/смена и закрытие не менялись.
- Новый `RoutePickerFilterTest` (3 теста): номер/название/регистр; пустой запрос/неизвестный запрос и тексты счётчика; исходный порядок поля поиска → счётчик → список/пустое состояние.

## Правка 3 · Тап по линии = полная временная подсветка

- **Верификация выбора:** выбранная трасса уже рисуется одним `roadPaths[ref]`; `roadPaths` строится из `ProjectedRoadRoute.paths`, а `project → paths` включает **все** линии исходного маршрута. Добавлен тест на маршрут из двух линий: `paths.size == 2`, `roadHighlights(selectedRef, …)` возвращает весь ref; логика не сломана.
- `resolveRoadTap`: сначала проверяются прямоугольники бейджей (`RoadBadgeHitRegistry`, заполняется при отрисовке), затем hit-test полилинии (14 px), иначе `Empty`.
- **Тап по линии:** `onRoadLineTap(ref)` → `transientRouteRef = ref` в DangerScreen (`remember`, не `rememberSaveable`, не DataStore/UserPreferences). Рисуется слабее выбранной: бирюзовый `#4CDDF7` с **alpha 0.55**, 1.8 dp, **без тёмной подложки**, по всем линиям ref.
- **Тап по бейджу:** `onRoadTap(ref)` → прежний `RoutePickerDialog` с заголовком/выбором.
- **Тап в пустоту:** `onMapEmptyTap()` → `transientRouteRef = null`; персистентный выбор не меняется. Смена выбранной трассы также сбрасывает временную подсветку.
- Тесты (`FederalRoadsTest`): линия → `RoadTapTarget.Line`; бейдж поверх линии → `Badge`; пустое место → `Empty`; `roadHighlights` selected/transient; проверка всех сегментов; UI-source проверяет `remember`-состояние и отсутствие transient в `UserPreferencesRepository`.

## Правка 4 · Слой выбранной/подсвеченной трассы над боевым

- Невыбранные/невременные трассы остались **под** ранними и боевыми слоями.
- Выбранная (тёмная подложка + бирюза 2.4 dp) и временная (alpha 0.55, 1.8 dp, без подложки) рисуются **после** ранних и боевых заливок, **до** государственной границы, маркеров, подписей, чипов и плашек.
- Иерархия `MapLayer`: `ROAD(1) → EARLY(2) → BATTLE(3) → ROAD_HIGHLIGHT(4) → CHIPS_AND_PLANKS(5)`. `FederalRoadsTest` обновлён: проверяет новые rank’и и исходный порядок: дороги < ранние < боевые < highlight < граница.

## Правка 5 · Чип трассы мигает красным при угрозе на маршруте

- `selectedRouteAlert` вычисляется **из данных**, без отдельного alert-флага: активные боевые `state.active` + видимые ранние `earlyNotifications`, для которых `RouteThreatPolicy.match(...) != null`. Учитываются и `ON_ROUTE` (точные км), и `ON_ROUTE_REGION` (регион без геопривязки).
- Пока списки активных на трассе непусты — чип «ТРАССА: …» мигает красным палитрой боя (`DangerColors.Danger`/`DangerBright`), анимация `rememberInfiniteTransition` 0.30↔1.0, 480 мс. Активное событие истекло/очищено/исчезло → списки пусты → чип возвращается к спокойному голубому (`Accent`). Несколько событий → alert, пока жив хотя бы одно.
- `newestRouteAlertTarget` выбирает самое новое активное событие (`ActiveDanger.since` / `EarlySignal.lastAt`, max timestamp).
- **Тап по alert-чипу:** `onSelectedRouteAlertClick` → `focusTargetForRouteAlertTarget` → `focusMapTarget` (city→region fallback, как у строки ленты), выбор **не снимается**. **Тап по обычному чипу:** прежний `onClearSelectedRoute` → сброс выбора. `selectedRouteChipAction(alert)` закрепляет это правило в тесте.
- Тесты (`RouteThreatsTest` + UI-source): ON_ROUTE и ON_ROUTE_REGION дают alert-target; пустые активные → нет alert/возврат синего; несколько событий и выбор newest; alert-тап → FOCUS_ALERT_EVENT, обычный → CLEAR_SELECTION; UI-проверка наличия focus-ветки и красной палитры.

## Изменённые файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/map/FederalRoads.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/components/RoutePickerDialog.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/roads/RouteThreats.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/map/MapFocus.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/FederalRoadsTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/RoutePickerFilterTest.kt` (новый)
- `ui/src/test/java/ru/kartaopasnosti/ui/roads/RouteThreatsTest.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/CorroborationBadgeUiTest.kt`
- отчёт/дневник/HANDOFF; `.tooling`-логи и аудит.

## Тесты

- `:data:testDebugUnitTest :ui:testDebugUnitTest` → **301 тест: 73 data + 228 UI, 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01035-acceptance-tests-final.log`; предыдущий UI-прогон — `.tooling/v01035-acceptance-tests2.log`).
- Покрыты правки 1–5: новые бейджи/Z0/280 px, поиск/счётчик/пусто, line/badge/empty и все сегменты, иерархия highlight над боем, alert/ON_ROUTE_REGION/несколько/newest/focus-vs-clear, отсутствие transient в персистентности.

## Пересборка (та же версия v0.10.35 / code 65)

- **Superseded артефакт:** `dist/karta-opasnosti_v0.10.35_2026-12-27.apk` (до правок) — **3 280 758 Б**, SHA-256 **`80C23E581DC3CFD08328A4258F52AE0D6D910D9EDABC9D640A696EB80FF2154E`**. Файл удалён из `dist/` (путь проверен; после удаления отсутствовал), его аудит сохранён в `.tooling/v01035-audit-superseded.json`.
- `:app:assembleRelease --no-daemon --offline` → **BUILD SUCCESSFUL in 1m 55s** (`.tooling/v01035-build-release-acceptance.log`).
- **Новый APK:** `dist/karta-opasnosti_v0.10.35_2026-12-27.apk` (то же имя) — **3 297 142 Б**; SHA-256 **`0E579A8D420BA4670F8652F80FDEFC2EA6F7B5AE1CB5BC85F31ED71383BE390F`**.
- Относительно superseded: **+16 384 Б (+0,50 %)**; относительно v0.10.34: +95 959 Б (+3,00 %).
- `aapt badging`: versionCode **65**, versionName **0.10.35**, package `ru.kartaopasnosti.app`, EXIT 0; `apksigner verify`: Verifies, **v2=true**, CN=Android Debug, cert SHA-256 `2474b7a3…45121`, EXIT 0; `zipalign -c -v 4`: Verification succesful, EXIT 0.
- R8/mapping: 4367 классов, 4252 переименовано, 115 сохранено; mapping 33 784 951 Б; `federal_roads.json` в APK raw 175 197 / compressed 59 774 SHA `17507999…`; dex-строки OSM-атрибуции, route speech, «ТРАССА: », corroboration-бейджей присутствуют. Секретный скан: APK **0**, tracked source **0** (472 файла). Аудит — `.tooling/v01035-audit.json`, `.tooling/v01035-audit.log`.
- **Установка на a3da2329:** `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.35_2026-12-27.apk` → **Success**, INSTALL_EXIT=0; `dumpsys package`: versionCode=65, versionName=0.10.35, lastUpdateTime **2026-12-27 16:58:26** (`.tooling/v01035-adb-install.log`). Живая приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. После повторной приёмки владелец даст отдельное слово на публикацию.
