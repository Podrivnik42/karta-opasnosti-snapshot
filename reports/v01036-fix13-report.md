# ОТЧЁТ №15 · v0.10.36 · Правка 13 (Д-12) — полный слой НП РФ по зуму

Дата: 27.12.2026. Уточнение правки 12: справочник распространён на все НП страны; для событийных НП поведение 1.0/2.0 сохранено. Сборка APK не запускалась.

## 1. Сбор и ассет

- Источник: **OpenStreetMap Overpass API**, запрос `[out:json][timeout:240]; area["ISO3166-1"="RU"][admin_level=2]->.a; (node["place"~"^(city|town)$"](area.a);); out body;`; `osm_base = 2026-12-27T11:59:50Z`; сырой ответ 3 108 537 Б сохранён `.tooling/cities_russia_overpass.json` (в APK не входит).
- Скрипт: **`.tooling/fetch_cities_russia.py`** (повторный запуск с `--fetch`; при наличии raw — только сборка ассета; редакторы `--fetch`/офлайн). Результат: **`app/src/main/assets/cities_russia.json`** — **152 059 Б** (148,5 КиБ, ~100–150 КБ raw-ориентир), SHA-256 `21F4B4BCC391C61679ADB79CD73CF5DEDD0EA0D58B91E087D916BA894AC70EA2`.
- **2673 точки** OSM `place=city/town` (уникальные name+lat+lon; координаты округлены до 4 знаков), компактные ключи `n`, `lat`, `lon`, `m` (major), `t` (tier; для tier 5 ключ опущен как default).
- **major**: 103 точки в справочнике; `major-список` = федеральные центры/миллионники/областные центры/города-герои из скрипта ∪ существующий `CITY_LABEL_MAJOR_NAMES` (117 имён, без дублей). В `CityDirectoryCodec` major также объединяется с `CITY_LABEL_MAJOR_NAMES`.

## 2. Пять эшелонов (уточнение Д-12)

Пороги в `CityDirectory.kt` (для полного справочника):

| Эшелон | Порог logZoom | Состав | Кол-во точек |
|---:|---:|---|---:|
| 1 | **1.0** | Москва, Санкт-Петербург, миллионники, центры федеральных округов | 18 |
| 2 | **1.5** | областные центры и города 500 тыс.+ | 72 |
| 3 | **2.5** | крупные города 100–500 тыс. | 95 |
| 4 | **3.5** | малые города <100 тыс. | 953 |
| 5 | **4.5** | все ПГТ и прочие НП (не-города) | 1535 |

- **Приоритет определения tier:** для городов первичен тег `population` из OSM (пороги 1 млн / 500 тыс. / 100 тыс.); ПГТ/рабочие/городские посёлки и не-города — tier 5. Без `population` — fallback по статусу: федеральные центры/миллионники → 1, областные центры → 2, прочие города → 4, ПГТ/не-города → 5. Проверено: Москва/СПб/Новосибирск = 1; Белгород/Курск = 2; Старый Оскол = 3; Шебекино = 4; Калевала = 5; без population: Можга/Новоульяновск (города) = 4, Усть-Баргузин/Мулловка (ПГТ) = 5.
- **Событийные НП** (CityHotPoint: города из `cities-hot-points.json`, по которым приходят события) сохраняют прежнюю лестницу правки 12: до 1.0 скрыты, 1.0 — major по `CITY_LABEL_MAJOR_NAMES`, 2.0 — все; их эшелон не применяется. Они имеют приоритет и не дублируются справочником: `directoryCitiesWithoutEventCities` исключает совпадения по нормализованному имени и алиасам (например, Белгород/Шебекино из событий не рисуются второй раз).
- **Обратный зум:** `directoryCityLabelVisibleAtZoom` = `logZoom >= directoryCityMinLogZoom(tier)`; при снижении от 4.5 к 1.0 гасятся эшелоны 5→4→3→2→1, ниже 1.0 — все.

## 3. Рендер и производительность

- `DangerScreen` загружает `cities_russia.json` через `CityDirectoryAssetLoader.load(assets)` (в `MapLoadState.Ready.settlements`), передаёт `settlements` в `DangerMapCanvas`.
- **Viewport-фильтр до отрисовки:** `visibleDirectoryCityLabels` сначала отсекает по зум-лестнице, затем проецирует точку и оставляет только `x/y` в пределах canvas + margin 24 px; в `drawOutlinedMapLabel` попадают только видимые точки. Полный справочник не рисуется целиком (на Z0 фильтр вообще возвращает пустой список).
- **Collision-skip:** маркеры событий заносятся в `placedLabels` (квадрат 6 dp); подписи частей/регионов → `drawRoadBadges` (без изменений) → событийные НП → справочник НП; для справочника `drawOutlinedMapLabel(..., skipOnCollision=true)` — при занятом месте подпись **пропускается**, не ставится поверх. Маркеры/трассы/регионы/плашки не перекрываются.

## 4. Атрибуция

Добавлена строка **«Справочник населённых пунктов © участники OpenStreetMap (лицензия ODbL)»**:

- в `LegalInfoBottomSheet` (после атрибуции дорожной сети);
- в настройках, в разделе выбранной трассы (рядом с `ROAD_DATA_ATTRIBUTION`).

## 5. Тесты

Новый `CityDirectoryTest` (6 тестов, `ui/src/test/.../map/CityDirectoryTest.kt`):
1. ассет 2673 точки /103 major /≤200 КБ; распределение `1:18, 2:72, 3:95, 4:953, 5:1535`; population-тиры известных городов (Москва/СПб/Новосибирск/Белгород/Курск/Старый Оскол/Шебекино/Калевала); major-флаг (Керчь/Губкин true, Шебекино false);
2. fallback без population: Можга/Новоульяновск → 4 (города), Усть-Баргузин/Мулловка → 5 (ПГТ);
3. пять эшелонов: скрытие до порога, появление на 1.0/1.5/2.5/3.5/4.5, обратный порядок гашения 5→4→3→2→1→0;
4. отсутствие дублей с событийными НП (по имени/алиасам), без событий справочник полный;
5. viewport-фильтр на каждом из пяти эшелонов: видна только точка в viewport, дальняя отсечена; до 1.0 пусто;
6. collision-skip/порядок слоёв и атрибуция в LegalInfo/настройках/ассете.

Существующие `CityLabelZoomTest` (лестница событийных НП 1.0/2.0) и все прежние тесты проходят. Итог: **348 тестов (81 data + 267 UI), 0 failures, 0 errors** (полный прогон — `.tooling/v01036-fix13-tests-all-final.log`; targeted 6 тестов `CityDirectoryTest` — `.tooling/v01036-fix13-tests-final.log`).

## Изменённые файлы правки 13

- `.tooling/fetch_cities_russia.py` (новый), `.tooling/cities_russia_overpass.json` (сырой источник, не в APK)
- `app/src/main/assets/cities_russia.json` (новый)
- `ui/src/main/java/ru/kartaopasnosti/ui/map/CityDirectory.kt` (новый)
- `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/settings/LegalInfoBottomSheet.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/map/CityDirectoryTest.kt` (новый)

**APK не пересобирался; версия остаётся v0.10.36 / versionCode 66.** Публикация не выполнялась; пересборка — после отдельного одобрения владельца.
