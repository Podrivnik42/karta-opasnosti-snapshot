# v0.10.37 — сборка APK (versionCode 67) и установка

Дата: 27.12.2026. Владелец одобрил сборку. Публикация не выполнялась. Задача 4 блока (статистика) пропущена по решению владельца.

## Что вошло

- **Д-14 / ОТЧЁТ №1:** карточка города по тапу подписи справочного/событийного НП (регион point-in-polygon, tier, тип, population, координаты, расстояние/зона РФ—Украина, трассы, площадь «—»), «События: N» → фильтр ленты, закрытие X/Back/тап вне.
- **Д-15 / ОТЧЁТ №2:** привязка трасс к НП, бейджи «М-4 · Кашира», TTS «…, город Домодедово», карточка «Трассы: …».
- **Д-16 / ОТЧЁТ №3:** 506 полигонов границ городов по tier/viewport, тонкий слой под трассами и подписями.
- Сохранены все функции 0.10.36 (Д-10/11/12/13, статистика, поиск города, экспорт).

## Сборка и APK

- Команда: `.\gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 1s**, 119 tasks, EXIT 0 (`.tooling/v01037-build-release.log`).
- **Финальный APK:** `dist/karta-opasnosti_v0.10.37_2026-12-27.apk` — **3 846 621 Б**, SHA-256 **`41CFF4C58F57C3A92297B795BC5EA14825160686234C70CDD811F892564D60CC`**.
- Относительно v0.10.36 (3 371 417 Б, SHA 5DFA9CEE…773F): **+475 204 Б (+14,1 %)**; основной прирост — `city_boundaries.json` compressed 413 951 Б и дорожная привязка.
- `aapt dump badging`: `ru.kartaopasnosti.app`, **versionCode 67**, **versionName 0.10.37**, minSdk 26, targetSdk 34 — EXIT 0 (`.tooling/v01037-badging.log`).
- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2 = true, сертификат Android Debug SHA-256 `2474b7a3…45121` — EXIT 0 (`.tooling/v01037-signature.log`).
- `zipalign -c -v 4`: **Verification succesful** — EXIT 0 (`.tooling/v01037-zipalign.log`).

## Аудит содержимого

`.tooling/v01037-audit.json` / `.tooling/v01037-audit.log`:

- R8: **4457 классов**, 4341 переименовано, 116 сохранено; mapping 35 449 312 Б; присутствуют `CityCard`, `CityBoundaries`, `CitySearch`, `StatisticsExport`, `RouteCityBindingKt` (проверено по mapping).
- `cities_russia.json`: raw **189 023**, compressed **52 296** Б, SHA `E04081507FE11DDE00FBAEA3F0B3C19CD0CEF7BB0B6422D4831D857702993287`; 2673 точки, tiers 18/72/95/953/1535, major 103, **population 2643**, типы 1138 город / 810 ПГТ / 725 прочие.
- `federal_roads.json`: raw **224 588**, compressed **74 748** Б, SHA `136438D188D281C93CF8B9341EE093F240CBE8DC399E572674B8150824A0712F`; **128 маршрутов, 2146 привязок**.
- `city_boundaries.json`: raw **1 161 297**, compressed **413 951** Б, SHA `933A9B4C344B00A05705E35EDC691F3832140F8FE61947CFDE11F4B3DBF6DEDA`; **506 полигонов**.
- `russia-ukraine-border.json`: raw **60 750**, compressed **18 648** Б, SHA `5FA1040B247DB15B438610F2660AFC7E01BB2B4B842BE726A5D1A76F230C034F`; **1452 сегмента** (метрика карточки города в APK).
- DEX-строки новых функций — все true: «Закрыть карточку», «До границы с Украиной», «События: », «Площадь», «Трассы», «ГОРОД: », «Угроза на выбранной трассе »; также все прежние строки Д-10–Д-13/атрибуции.
- Секретный скан: **APK 0, tracked source 0** (626 файлов).

## Тесты

До сборки: **373 теста (81 data + 292 UI), 0 failures/errors** — `.tooling/v01037-tests-final.log`.

## Установка

- `adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.37_2026-12-27.apk` → **Success**, INSTALL_EXIT=0 (`.tooling/v01037-adb-install.log`).
- `dumpsys package`: **versionCode=67**, **versionName=0.10.37**, lastUpdateTime **2026-12-27 20:23:22**, firstInstallTime 2026-12-22 03:33:37 (`.tooling/v01037-dumpsys.log`).
- Запуск через launcher (`monkey`): событие инжектировано; процесс `ru.kartaopasnosti.app` жив, **PID 9251**; в последних logcat нет FATAL EXCEPTION. Живая визуальная приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. Публикация v0.10.36 и v0.10.37 — только после приёмки владельцем отдельным словом.
