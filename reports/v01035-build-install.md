# v0.10.35 (code 65) — сборка, проверки, установка

> **SUPERSEDED после блока правок по приёмке.** APK из этого отчёта (SHA `80C23E58…2154E`, 3 280 758 Б) удалён из `dist/` и заменён пересобранным APK с тем же именем и версией; далее тот APK (SHA `0E579A8D…BE390F`) также заменён после правок 6–7. Актуальный артефакт — SHA `FBA2A30A…71142`, 3 297 910 Б, см. `reports/v01035-fixes6-7-report.md`.

Дата: 27.12.2026. Основание: явное одобрение владельца **«да, одобряю сборку APK v0.10.35»**. Блок: **Д-1 (федеральные трассы + OSM-атрибуция) + Д-2 (выбранная трасса) + MS-3b (бейджи corroboration)**.

## Сборка и размер

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 16s** (`.tooling/v01035-build-release2.log`).
- Окружение: JDK17, workspace `GRADLE_USER_HOME=.tooling/gradle-home`, `ANDROID_HOME=.tooling/android-sdk`, `ANDROID_USER_HOME=.tooling/android-home` (keystore). Первая попытка с дефолтным `C:\Users\Turist\.android` не дошла до подписи: `AccessDeniedException: debug.keystore.lock`; повтор с workspace Android home успешен.
- APK: `app/build/outputs/apk/release/app-release.apk` → **`dist/karta-opasnosti_v0.10.35_2026-12-27.apk`**.
- **Размер 3 280 758 Б**. v0.10.34: 3 201 183 Б. **Дельта +79 575 Б (+2,49 %)**.
- **SHA-256 `80C23E581DC3CFD08328A4258F52AE0D6D910D9EDABC9D640A696EB80FF2154E`** (build и dist совпали).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 65**, **versionName 0.10.35** (`sdkVersion 26`, `targetSdk 34`), EXIT 0 (`.tooling/v01035-badging.log`).

### Дельта размера

| Элемент | v0.10.34 (raw / compressed) | v0.10.35 (raw / compressed) | Δ compressed |
|---|---:|---:|---:|
| `assets/federal_roads.json` | — | 175 197 / **59 774** | **+59 774** |
| `classes.dex` | 2 957 484 / 1 422 842 | 3 013 704 / 1 449 052 | +26 210 |
| `resources.arsc` | 118 568 / 118 568 | 121 896 / 121 896 | +3 328 |
| `AndroidManifest.xml` | 13 920 / 3 129 | 13 920 / 3 130 | +1 |
| `assets/cities-hot-points.json` | 36 094 / 5 578 | 34 534 / 5 539 | −39 (только LF-нормализация) |
| `assets/rf-border-line.json` | 1 112 962 / 377 322 | 1 112 962 / 377 322 | 0 |
| `assets/regions.json` | 1 676 958 / 584 899 | 1 676 958 / 584 899 | 0 |

Основной вклад — сжатый локальный ассет трасс (+59 774 Б compressed при 175 197 Б raw), затем dex (+26 210 Б) и ресурсы строк/подписей (+3 328 Б); остальное частично компенсировано shrink/resources. Полный листинг — `.tooling/v01035-audit.json`.

## Проверки

- **apksigner verify --verbose --print-certs:** `Verifies`, **APK Signature Scheme v2=true**, v1/v3=false; CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, EXIT 0 (`.tooling/v01035-signature.log`).
- **zipalign -c -v 4:** `Verification succesful`, EXIT 0 (`.tooling/v01035-zipalign.log`).
- **R8/mapping:** 4358 классов, 4243 переименовано, 115 сохранено; mapping 33 673 087 Б; early-классов 35. В mapping присутствуют `FederalRoads`, `RoutePickerDialog`, `Corroboration`, `routeThreatSpeechText`; `RouteThreatPolicy` как отдельный символ отсутствует после R8-инлайна/оптимизации — его строки и поведение проверены в dex-строках ниже.
- **Новый ассет в APK:** `assets/federal_roads.json` присутствует; raw 175 197 Б, compressed 59 774 Б, SHA-256 `175079995D3A22E2D4F39CB6259324C2503D217B4D98811CFD2905394C539F3B` — совпадает с исходным ассетом.
- **Строки в скомпилированном dex:** найдены MUTF-8 строки `Данные дорожной сети © участники OpenStreetMap (лицензия ODbL)`, `Угроза на выбранной трассе `, `ТРАССА: `, `ПОДТВЕРЖДЕНО ОФИЦИАЛЬНО`, `ЧАСТИЧНО ПОДТВЕРЖДЕНО` — атрибуция и новые UI-тексты не вырезаны R8.
- **Секретный скан:** APK **0** совпадений; tracked source **0** (462 файла). `.tooling/v01035-audit.json`, `.tooling/v01035-audit.log`.
- **Тесты (после атрибуции):** `:data:testDebugUnitTest :ui:testDebugUnitTest` → **295 тестов** (73 data + 222 ui), 0 failures, 0 errors, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01035-tests-final.log`). Новые тесты под атрибуцию не добавлялись; `:ui:compileDebugKotlin` после неё — BUILD SUCCESSFUL (`.tooling/v01035-attribution-compile.log`).

## Установка

`adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`.

```
adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.35_2026-12-27.apk
Performing Streamed Install
Success
INSTALL_EXIT=0
```

Установленная версия подтверждена `dumpsys package`: `versionCode=65`, `versionName=0.10.35`, lastUpdateTime 2026-12-27 16:31:51. Лог: `.tooling/v01035-adb-install.log`. Живая приёмка — владелец по чек-листу.

## Границы

Сборка и установка выполнены по одобрению; **публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push не выполнялись**. Живой цикл наблюдения/48 ч приёмка — отдельно, по команде владельца.
