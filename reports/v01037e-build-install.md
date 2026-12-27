# v0.10.37 — пересборка после правки 17 и установка

Дата: 27.12.2026. versionCode **67** / versionName **0.10.37**. Публикация не выполнялась. Вошла правка 17 / Д-18.1 (ОТЧЁТ №7) поверх правок 14–16.

## Superseded

Предыдущий APK v0.10.37 (после правок 14–16): 4 276 332 Б, SHA-256 `19B5543982725345E948C4CC99C7FE89BF859AB1778A20928FEA85951C24521B`; удалён из `dist/`, аудит `.tooling/v01037-audit-superseded-before-fix17.json`, хэш `.tooling/v01037-superseded-before-fix17.txt`.

## Сборка и APK

- `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 1m 58s**, 119 tasks, EXIT 0 (`.tooling/v01037e-build-release.log`).
- **Финальный APK:** `dist/karta-opasnosti_v0.10.37_2026-12-27.apk` — **4 276 592 Б**, SHA-256 **`A5D088F874DAA56BFE48A0D54583CB0829B2F503DCE66C46EEA9774DEDE1716C`**.
- Относительно предыдущей сборки: +260 Б (изменились ассет рек с OSM-атрибутами и DEX).
- `aapt`: `ru.kartaopasnosti.app`, versionCode **67**, versionName **0.10.37**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01037e-badging.log`).
- `apksigner`: **Verifies**, v2=true — EXIT 0 (`.tooling/v01037e-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01037e-zipalign.log`).

## Аудит

`.tooling/v01037-audit.json` / `.tooling/v01037e-audit.log`:

- R8: **4471 класс**, 4355 renamed, 116 kept; mapping 35 683 920 Б; `RiverCard` присутствует; прежние CityCard/CityBoundaries/Rivers/StatisticsExport/UTM — на месте.
- `rivers_russia.json`: raw **231 019**, compressed **80 030** Б, SHA-256 `2B24AB5D677659903219DC7A39E0265A6F1C05024FEF4416C4659F64E69545F3`; 151 река, 28 столбовых, OSM-атрибуты major (26/28).
- `cities_russia.json`: 217 590 Б, 2673, elev 2673 — без изменений относительно правок 14–16.
- `city_boundaries.json`: 2 403 970 Б, 2673 = 516 фактических + 2157 условных — без изменений.
- `federal_roads.json`: 224 588 Б, 128 маршрутов / 2146 привязок — без изменений.
- DEX-строки правки 17 — true: «Закрыть карточку реки», «Города на реке», «Скорость течения», «Судоходная»; все прежние строки карточки/рек/трасс/TTS/экспорта/поиска/атрибуции — true.
- Секретный скан: **APK 0, tracked source 0** (669 файлов).

## Тесты

**384 теста (81 data + 303 UI), 0 failures/errors** — `.tooling/v01037e-tests-final.log`. Новый `RiverCardTest` (4) + прежние.

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.37_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01037e-adb-install.log`).
- `dumpsys`: versionCode **67**, versionName **0.10.37**, lastUpdateTime **2026-12-27 21:11:37** (`.tooling/v01037e-dumpsys.log`).
- Запуск `monkey`: событие инжектировано; процесс жив, **PID 19148**; FATAL EXCEPTION в последних logcat нет. Живая повторная приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись** — только после приёмки владельцем отдельным словом.
