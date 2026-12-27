# v0.10.37 — пересборка после правок 14–16 и установка

Дата: 27.12.2026. versionCode **67** / versionName **0.10.37**. Публикация не выполнялась. В блок вошли правка 14 (Д-16.1), правка 15 (Д-18) и правка 16 (Д-14.1); отчёты №4, №5, №6.

## Superseded

Предыдущий APK v0.10.37 (до правок 14–16): 3 846 621 Б, SHA-256 `41CFF4C58F57C3A92297B795BC5EA14825160686234C70CDD811F892564D60CC`; удалён из `dist/`, аудит `.tooling/v01037-audit-superseded-before-fix14.json`, хэш `.tooling/v01037-superseded-before-fix14.txt`.

## Сборка и APK

- `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 1m 54s**, 119 tasks, EXIT 0 (`.tooling/v01037d-build-release.log`).
- **Финальный APK:** `dist/karta-opasnosti_v0.10.37_2026-12-27.apk` — **4 276 332 Б**, SHA-256 **`19B5543982725345E948C4CC99C7FE89BF859AB1778A20928FEA85951C24521B`**.
- Относительно предыдущей сборки v0.10.37: **+429 711 Б**; относительно v0.10.36: +904 915 Б.
- `aapt`: `ru.kartaopasnosti.app`, **versionCode 67**, **versionName 0.10.37**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01037d-badging.log`).
- `apksigner`: **Verifies**, v2=true, сертификат `2474b7a3…45121` — EXIT 0 (`.tooling/v01037d-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01037d-zipalign.log`).

## Аудит

`.tooling/v01037-audit.json` / `.tooling/v01037d-audit.log`:

- R8: **4468 классов**, 4352 renamed, 116 kept; mapping 35 547 475 Б; в mapping присутствуют CityCard, CityBoundaries, RouteCityBindingKt, Rivers, wgs84ToUtm.
- `cities_russia.json`: **217 590 Б** raw / 58 376 compressed, SHA `A51E7D948916BE2D2C5CA838E68696399A84AAEF33372D8B7F1FC5B31E73206D`; 2673, tiers 18/72/95/953/1535, population 2643, типы 1138/810/725, **elevation 2673/2673**.
- `city_boundaries.json`: **2 403 970 Б** raw / 757 684 compressed, SHA `E3BE4BFE000FDD72DFC4A57CB854418EFD4E3F9A719246418A1B1FF9D48C9040`; **2673 полигона = 516 фактических + 2157 условных**, радиусы 8.0/5.0/3.0/1.5/0.8 км.
- `rivers_russia.json`: **229 879 Б** raw / 79 771 compressed, SHA `AF72C30A06EFF6F31D1E9D1794899631333C4951AD15BAB2036B456534BC887B`; 151 река, 28 столбовых.
- `federal_roads.json`: 224 588 Б raw, SHA `136438D1…712F`, 128 маршрутов/2146 привязок — без изменений относительно предыдущей сборки.
- `russia-ukraine-border.json`: 60 750 Б, 1452 сегмента — без изменений.
- DEX-строки новых правок — true: «Плоские координаты (UTM)», «Высота», «Река», «Граница условная (в OSM не нанесена)»; прежние строки карточки/трасс/TTS/экспорта/поиска/атрибуции — true.
- Секретный скан: **APK 0, tracked source 0** (636 файлов).

## Тесты

**380 тестов (81 data + 299 UI), 0 failures/errors** — `.tooling/v01037d-tests-final.log`. Новые/обновлённые: CityBoundariesTest (2673 покрытие, радиусы, стиль 1.4 dp + fill alpha .08, viewport/tier), RiversTest (5), UtmElevationTest (2).

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.37_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01037d-adb-install.log`).
- `dumpsys`: versionCode **67**, versionName **0.10.37**, lastUpdateTime **2026-12-27 20:55:11** (`.tooling/v01037d-dumpsys.log`).
- Запуск `monkey`: событие инжектировано; процесс жив, **PID 16626**; FATAL EXCEPTION в последних logcat нет. Живая повторная приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7 и push **не выполнялись** — только после приёмки владельцем отдельным словом.
