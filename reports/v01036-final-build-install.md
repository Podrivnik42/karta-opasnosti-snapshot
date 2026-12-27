# v0.10.36 — финальная пересборка APK (Д-10, Д-11, Д-12/13, Д-13) и установка

Дата: 27.12.2026. **Владелец одобрил финальную пересборку**; версия остаётся **v0.10.36 / versionCode 66**. Публикация не выполнялась.

## Что вошло

- Правки 10–12 (трассовый чип, зелёные контуры выбранных регионов, подписи городов) — из установленного ранее APK.
- Правка 13 / Д-12: полный справочник НП РФ `cities_russia.json` (2673 точки OSM, 5 эшелонов), viewport-фильтр, collision-skip, атрибуция OSM/ODbL.
- Д-10 / ОТЧЁТ №13: метрика **только до границы РФ—Украина** (отдельный контур OSM relation 60199 + кеш), `border_distance_km`/`border_zone` в `snapshot_v2.events[]`, постоянная вкладка «Удалённость» 24/48 ч, нули/«—», фокус newest, строка «Расстояния считаются от границы с Украиной».
- Д-11 / ОТЧЁТ №14: кнопка «ВЫГРУЗИТЬ СТАТИСТИКУ», TXT-сводка и CSV-журнал (UTF-8 BOM, `;`, комментарий о границе Украины), FileProvider/system share sheet, очистка cache-файлов.
- Д-13 / ОТЧЁТ №16: чип «ПОИСК ГОРОДА» под зум-панелью, до 8 подсказок из справочника, регион point-in-polygon, tier-зум 1.2/1.7/2.7/3.7/4.7, защищённый автофокус, закрытие/повторное открытие.

## Сборка

- **Superseded APK до финальной пересборки:** `dist/karta-opasnosti_v0.10.36_2026-12-27.apk` — 3 314 294 Б, SHA-256 `EBD3E5BB35FA703AAB9B980D7F7D9AC8A193449AA6EC0BAA62AD2B3BD46F4583` (правки 10–12). Удалён из `dist/`; аудит сохранён `.tooling/v01036-audit-superseded-before-final.json`, хэш — `.tooling/v01036-superseded-before-final.txt`.
- Команда: `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 10s**, EXIT 0 (`.tooling/v01036-build-release-final.log`).
- **Финальный APK:** `dist/karta-opasnosti_v0.10.36_2026-12-27.apk` — **3 371 417 Б**, SHA-256 **`5DFA9CEEDC222CECCB92A31125ECA1B195AE84450FE3B6E197141F96CC82773F`**.
  - относительно v0.10.35: +73 507 Б (+2,23 %);
  - относительно superseded v0.10.36: +57 123 Б (+1,72 %), в т.ч. новый `assets/cities_russia.json` raw 152 059 / compressed 40 554 Б.
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 66**, **versionName 0.10.36**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01036-final-badging.log`).
- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2 = true, Android Debug cert SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121` — EXIT 0 (`.tooling/v01036-final-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01036-final-zipalign.log`).

## Аудит содержимого

`.tooling/v01036-audit.json` / `.tooling/v01036-final-audit.log`:

- R8: **4429 классов**, 4313 переименовано, 116 сохранено; mapping 35 141 636 Б; классы `CityDirectory`, `CitySearch`, `StatisticsExport` присутствуют.
- `assets/cities_russia.json`: raw 152 059 Б, compressed 40 554 Б, SHA-256 `21F4B4BCC391C61679ADB79CD73CF5DEDD0EA0D58B91E087D916BA894AC70EA2`; **2673 точки**, tier-распределение **18/72/95/953/1535**, major 103 — совпадает с правкой 13.
- `assets/federal_roads.json` без изменений: raw 179 285 / compressed 60 543 Б, SHA-256 `25657AB331073326A3D227424E0F0DC1D03C82D7088EA4E507AD271F8AD14FB6`.
- DEX-строки — **все true**: атрибуция OSM дорог и НП, «Удалённость», «Расстояния считаются от границы с Украиной», «ВЫГРУЗИТЬ СТАТИСТИКУ», комментарий CSV `# Расстояния считаются от границы с Украиной`, заголовок «Расстояние до границы с Украиной, км», «ПОИСК ГОРОДА», «Регион не определён», «Ничего не найдено», а также прежние строки маршрутов/статусов/бейджей.
- Секретный скан: **APK — 0 совпадений, tracked source — 0** (598 файлов).

## Тесты до сборки

- Kotlin: **362 теста (81 data + 281 UI), 0 failures/errors** — `.tooling/v01036-d10-d11-d13-tests4.log`.
- Python: **20 тестов OK** (`test_border_distance`, `test_early_signals`, `test_corroboration_pipeline`) — `.tooling/v01036-d10-python-tests-final.log`.

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.36_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01036-final-adb-install.log`).
- `dumpsys package`: **versionCode=66**, **versionName=0.10.36**, lastUpdateTime **2026-12-27 19:51:05**, firstInstallTime 2026-12-22 03:33:37 (`.tooling/v01036-final-dumpsys.log`).
- Запуск через launcher (`monkey`): события инжектированы; процесс `ru.kartaopasnosti.app` жив, PID 4735 на момент проверки. Живая визуальная приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. Публикация возможна только после приёмки владельца отдельным словом.
