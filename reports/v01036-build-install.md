# v0.10.36 (code 66) — сборка, проверки, установка

> **SUPERSEDED после правок 10–12.** APK из этого отчёта (SHA `81CE1BB4…586E7`, 3 314 294 Б) удалён из `dist/` и заменён пересобранным APK с тем же именем/версией; актуальный артефакт — SHA `EBD3E5BB…F4583`, 3 314 294 Б, см. `reports/v01036-fixes10-12-build-install.md`.

Дата: 27.12.2026. Основание: явное одобрение владельца **«да, одобряю сборку APK v0.10.36»**. Блок: задачи 1–7 (Д-6, Д-3, Д-4, Д-5, Д-7, Д-8, Д-9) + приоритетная правка 9.

## Сборка и размер

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 3m 25s** (`.tooling/v01036-build-release.log`).
- Окружение: JDK17, workspace `GRADLE_USER_HOME=.tooling/gradle-home`, `ANDROID_HOME=.tooling/android-sdk`, `ANDROID_USER_HOME=.tooling/android-home`.
- APK: `app/build/outputs/apk/release/app-release.apk` → **`dist/karta-opasnosti_v0.10.36_2026-12-27.apk`**.
- **Размер 3 314 294 Б**. v0.10.35: 3 297 910 Б. **Дельта +16 384 Б (+0,50 %)**.
- **SHA-256 `81CE1BB4A6871B60D7328162B23A7EBBF1B2B353D9B93B604ADE4C22A9B586E7`** (build и dist совпали).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 66**, **versionName 0.10.36** (`sdkVersion 26`, `targetSdk 34`), EXIT 0 (`.tooling/v01036-badging.log`).
- Основной прирост — `classes.dex` compressed +15 259 Б (raw +33 484 Б); `federal_roads.json` и остальные ключевые ассеты не менялись. Полный листинг — `.tooling/v01036-audit.json`.

## Проверки

- **apksigner verify --verbose --print-certs:** `Verifies`, **APK Signature Scheme v2=true**, v1/v3=false; CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, EXIT 0 (`.tooling/v01036-signature.log`).
- **zipalign -c -v 4:** `Verification succesful`, EXIT 0 (`.tooling/v01036-zipalign.log`).
- **R8/mapping:** 4393 класса, 4277 переименовано, 116 сохранено; mapping 34 514 282 Б; early-классов 36; `FederalRoads`, `RoutePickerDialog`, `Corroboration`, `routeThreatSpeechText` присутствуют.
- **Ассет:** `assets/federal_roads.json` raw 179 285 / compressed 60 543 Б, SHA-256 `25657AB331073326A3D227424E0F0DC1D03C82D7088EA4E507AD271F8AD14FB6` — совпадает с исходным.
- **DEX-строки:** OSM-атрибуция, route speech, «ТРАССА: », corroboration-бейджи, «ПОДТВЕРЖДЁННЫХ: », «Очистить ленту событий?», «Фоновый режим выключен в настройках приложения», «Фоновый сервис приостановлен системой», «Работает» — все найдены.
- **Секретный скан:** APK **0** совпадений; tracked source **0** (540 файлов на момент аудита). `.tooling/v01036-audit.json`, `.tooling/v01036-audit.log`.
- **Тесты:** `:data:testDebugUnitTest :ui:testDebugUnitTest` → **336 тестов (81 data + 255 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01036-final-tests.log`). Python-тесты раннего слоя/пайплайна — **14 OK** (`.tooling/v01036-python-early-tests.log`).

## Установка

`adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`.

```
adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.36_2026-12-27.apk
Performing Streamed Install
Success
INSTALL_EXIT=0
```

Установленная версия подтверждена `dumpsys package`: **versionCode=66**, **versionName=0.10.36**, lastUpdateTime **2026-12-27 18:35:54**. Лог: `.tooling/v01036-adb-install.log`. Живая приёмка — владелец по чек-листу.

## Границы

Сборка и установка выполнены по одобрению; **публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push не выполнялись**. Публикация — после приёмки владельца отдельным словом.
