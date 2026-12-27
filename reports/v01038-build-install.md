# v0.10.38 (versionCode 68) — сборка и установка по директиве на отсутствие владельца

Дата: 27.12.2026. Основание: директива владельца «предодобрено: сборка APK v0.10.38 после всех пяти отчётов; установка на a3da2329». Публикация НЕ выполнялась; после установки — **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.38**.

## Состав

Д-17, правки 1–5 (ОТЧЁТЫ №1–5): расстояния/зоны центров регионов во всех разрезах статистики и выгрузке; кликабельные зоны «Удалённости»; полный скролл статистики; скролл карточек города и реки с фиксированной шапкой; UI-зоны выше подписей карты. Версия **versionCode 68 / versionName 0.10.38**.

## Сборка

- `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 1m 56s**, 119 tasks, EXIT 0 (`.tooling/v01038-build-release.log`).
- **APK:** `dist/karta-opasnosti_v0.10.38_2026-12-27.apk` — **4 296 000 Б**, SHA-256 **`CB3460D4D9B06B3431D71EEF0ABF9AEDA67C1BB5E703FA43AC15CA29EB57808E`**.
- `aapt`: `ru.kartaopasnosti.app`, **versionCode 68**, **versionName 0.10.38**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01038-badging.log`).
- `apksigner`: **Verifies**, v2=true — EXIT 0 (`.tooling/v01038-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01038-zipalign.log`).

## Аудит

`.tooling/v01038-audit.json` / `.tooling/v01038-audit.log`:

- R8: **4481 классов**, 4365 renamed, 116 kept, mapping 35 793 128 Б; `RegionCenters` в mapping; секретный скан **APK 0, tracked source 0** (705 файлов).
- `region_centers.json`: raw **10 168**, compressed **2 900** Б, SHA-256 `1656F54CE620419C5020CB0A7228B3F07376BCDD5D11291E84BD5A643A730152`, **89 центров**.
- DEX-строки Д-17 — true: «РАЗРЕЗЫ ПО ТИПАМ И РЕГИОНАМ (24/48 ч)», «По регионам», «Выбранные регионы: », «Нет данных о удалённости в старом журнале»; прежние строки функций и атрибуции — true.
- Городские/речные/дорожные ассеты без изменений относительно v0.10.37.

## Тесты

**392 теста (81 data + 311 UI), 0 failures/errors** — `.tooling/v01038-tests-final.log`. Новые `StatisticsD17Test` (6), `D17CardsAndUiLayerTest` (2), обновлён `BorderDistanceUiTest`.

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.38_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01038-adb-install.log`).
- `dumpsys`: **versionCode=68**, **versionName=0.10.38**, lastUpdateTime **2026-12-27 21:38:48**, firstInstallTime 2026-12-22 03:33:37 (`.tooling/v01038-dumpsys.log`).
- Запуск `monkey`: событие инжектировано; процесс жив, **PID 21702**; FATAL EXCEPTION в последних logcat нет.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. v0.10.38 опубликован не будет до отдельного одобрения владельца. Предыдущий v0.10.37 остаётся опубликованным.
