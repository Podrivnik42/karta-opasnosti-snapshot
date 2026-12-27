# ОТЧЁТ №3 · v0.10.37 · Д-16 — административные границы городов по зуму

Дата: 27.12.2026. versionCode **67**, versionName **0.10.37**. Сборка APK не запускалась.

## Сбор ассета

- Источники OSM (ODbL): `.tooling/admin6_overpass.json` — `boundary=administrative`, `admin_level=6` по РФ, 288 351 128 Б (сырой, в APK не входит), `osm_base 2026-12-27T13:03:01Z`; `.tooling/city_boundaries_overpass.json` — `place=city/town` + `boundary=administrative`, 2 576 789 Б, 100 relations. Общий объём сырых данных — 290,9 МБ, в APK не включается.
- `.tooling/build_city_boundaries.py`: Shapely `unary_union`/`polygonize`, сопоставление с `cities_russia.json` по имени и вхождению точки города в полигон; кандидаты — городские округа/поселения и city/town-relations. Генерализация **0.004°** (~400 м), только внешние кольца, округление координат до 5 знаков.
- **`app/src/main/assets/city_boundaries.json`:** **506 полигонов**, **1 161 297 Б** raw (ориентир 0.5–1.5 МБ соблюдён), SHA-256 `933A9B4C344B00A05705E35EDC691F3832140F8FE61947CFDE11F4B3DBF6DEDA`. Справочник содержит 2673 НП; для городов без найденного в OSM полигона подпись рисуется без границы — слой не падает и не требует записи для каждого города.

## Отрисовка

- `CityBoundaries.kt`: `CityBoundaryAssetLoader.decode/load` проецирует кольца в Альбера, хранит bbox; `visibleCityBoundaries` применяет **тот же tier-порог**, что `directoryCityLabelVisibleAtZoom` (1.0/1.5/2.5/3.5/4.5), и **viewport-фильтр** по bbox полигона (margin 24 px). До порога — не рисуется; обратный зум гасит.
- Слой в `DangerMapCanvas` вставлен **после заливки регионов, до выбранных/временных трасс, госграницы, маркеров, бейджей и подписей**: тонкая приглушённая линия 0.6 dp (`Color(0xFF8FA8BC)` alpha 0.24), collision-skip для полигонов не требуется. Подписи городов/маркеры/трассы остаются поверх, дублей подписей нет.
- `CityBoundaries` загружается в `MapLoadState.Ready.boundaries`; APK получает полигоны локально.

## Тесты

`CityBoundariesTest` (3): ассет 506 полигонов, все имена есть в справочнике, вес в диапазоне 0.5–1.5 МБ, город без полигона не ломает слой; появление/гашение по tier (0.99→1.0, tier5→4.5/4.4) и viewport-фильтр; порядок слоя ниже трасс/маркеров/подписей и сохранение collision-skip. Итог: **373 теста (81 data + 292 UI), 0 failures/errors**.

**APK не пересобирался.**
