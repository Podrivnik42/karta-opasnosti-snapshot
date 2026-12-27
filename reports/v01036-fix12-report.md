# ОТЧЁТ №12 · v0.10.36 · Правка 12 — названия городов как зум-слой

Дата: 27.12.2026. Сборка не запускалась до завершения отчётов.

## Пороги и классификация

- **`CITY_LABEL_MAJOR_MIN_LOG_ZOOM = 1.0f`** — первый порог (аналогично трассовым бейджам `logZoom ≥ 1`): показываются только **областные центры и крупные города**.
- **`CITY_LABEL_ALL_MIN_LOG_ZOOM = 2.0f`** — второй порог: показываются **все** НП справочника.
- До 1.0 подписи городов **не рисуются вовсе** (не alpha-приглушение; `visibleCityLabels` возвращает пустой список).
- `CITY_LABEL_MAJOR_NAMES` — 38 имён из справочника: Белгород, Курск, Брянск, Донецк, Луганск, Херсон, Запорожье, Симферополь, Севастополь, Керчь, Мариуполь, Макеевка, Горловка, Алчевск, Енакиево, Кадиевка, Антрацит, Красный Луч, Снежное, Шахтёрск, Старый Оскол, Губкин, Железногорск, Курчатов, Мелитополь, Бердянск, Энергодар, Новая Каховка, Каховка, Ялта, Евпатория, Феодосия, Джанкой, Бахчисарай, Армянск, Красноперекопск, Судак, Алушта.

## Реализация

- Новый `ui/map/CityLabelZoom.kt`: `cityLabelVisibleAtZoom(city, logZoom)` (0..<1 — false; 1..<2 — только `CITY_LABEL_MAJOR_NAMES`; ≥2 — все) и `visibleCityLabels(cities, logZoom)` — фильтр по зуму, крупные первыми.
- `DangerMapCanvas`: в экранном слое подписей:
  1. маркеры городов добавляются в `placedLabels` как занятые квадраты (радиус 6 dp) — подписи/бейджи их не перекрывают;
  2. подписи островных частей/регионов рисуются как раньше (collision-aware);
  3. трассовые бейджи `drawRoadBadges` — без изменений логики/порогов, используют `placedLabels`;
  4. затем `visibleCityLabels(cityMarkers, currentPose.logZoom)` рисует подписи НП с `skipOnCollision = true`: при отсутствии свободного места подпись **пропускается** (`if (skipOnCollision) return`), а не ставится поверх;
  5. контуры выбранных регионов — верхний слой.
- При зуме туда-обратно `visibleCityLabels` пересчитывается от текущего `pose.logZoom`: 0 → пусто, 1 → major-only, 2 → все, обратно 1/0 → снова скрытие.
- Трассовые бейджи не менялись: `roadLayerVisibleAtZoom`/`ROAD_LABEL_MIN_SPACING_PX=280f`/`ROAD_BADGE_MIN_ZOOM=1f` прежние.

## Тесты

- Новый `CityLabelZoomTest` (3 теста):
  - до порога обе категории false; на 1.0 major true, other false; на 1.99 other false; на 2.0 оба true; пороги 1.0/2.0;
  - `visibleCityLabels`: Z0 пусто, 1.0 только major, 2.0 все, обратно на Z0 пусто, обратно на 1.0 без остальных;
  - UI-source: `visibleCityLabels(cityMarkers, currentPose.logZoom)`, `skipOnCollision = true`, маркеры в `placedLabels`, `if (skipOnCollision) return`, порядок partLabels → drawRoadBadges → city labels; нет alpha-приглушения.
- Итог: 342 теста (81 data + 261 UI), 0 failures/errors.

## Изменённые файлы правки 12

- `ui/src/main/java/ru/kartaopasnosti/ui/map/CityLabelZoom.kt` (новый)
- `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/CityLabelZoomTest.kt` (новый)
