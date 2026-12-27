# v0.10.39 (versionCode 69) — сборка и установка

Дата: 27.12.2026. Основание: одобрение владельца «да, одобряю сборку APK v0.10.39». Публикация не выполнялась.

## Состав

Д-19 (единый `ScrollableSheet`/`ScrollableBody`, карточки и статистика) и Д-20 (baseline на устройстве, кэш путей карты и агрегатов статистики), ОТЧЁТЫ №1–2. Версия **versionCode 69 / versionName 0.10.39**.

## Сборка и проверки

- `:app:assembleRelease --no-daemon --offline` → **BUILD SUCCESSFUL in 2m 25s**, 119 tasks (`.tooling/v01039-build-release.log`).
- **APK:** `dist/karta-opasnosti_v0.10.39_2026-12-27.apk` — **4 296 004 Б**, SHA-256 **`CB8363893A88C263B86AD95C8DDE1BE63A9AE669C374A1E29E9677D33FB3C4BE`**.
- `aapt`: `ru.kartaopasnosti.app`, **versionCode 69**, **versionName 0.10.39**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01039-badging.log`).
- `apksigner`: **Verifies**, v2=true — EXIT 0 (`.tooling/v01039-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01039-zipalign.log`).
- R8: **4478 классов**, 4362 renamed, 116 kept, mapping 36 001 212 Б; `ScrollableSheet` в mapping; секреты **APK 0, tracked source 0** (740 файлов); `region_centers.json` 10 168 Б / 89 центров (`.tooling/v01039-audit.json`).
- Тесты до сборки: **395 (81 data + 314 UI), 0 failures/errors** (`.tooling/v01039-tests-final.log`).

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.39_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01039-adb-install.log`).
- `dumpsys`: **versionCode=69**, **versionName=0.10.39**, lastUpdateTime **2026-12-27 23:43:51** после повторной установки для честного сравнения сценариев ДО/ПОСЛЕ (первичная установка 23:37:40); versionCode69/0.10.39, PID 9039 на момент проверки.
- Запуск `monkey`: FATAL EXCEPTION в последних logcat нет. Для снятия «ДО» v0.10.38 временно переустанавливался (23:42), затем v0.10.39 возвращён (23:43:51).

## Метрики ДО/ПОСЛЕ

См. обновлённый ОТЧЁТ №2 `reports/v01039-d20-report.md`: холодный старт медиана **459 → 406 мс**, тёплый **75 → 72 мс**, PSS 567 865 → 603 428 КБ (другой прогон/шум). Три обязательных сценария отдельно: **А** 50.00 % → 50.00 % janky (p90 250→300); **Б** 50.67 % → 0.40 % (p50 200→13, p90 250→150); **В** 50.00 % → 0.00 % (p50 200→13, p90 300→101). Perfetto Б: 16 374 994 → 15 222 605 Б. Тайловая архитектура — **ОЖИДАНИЕ РЕШЕНИЯ ВЛАДЕЛЬЦА**.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**.
