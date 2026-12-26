# v0.10.33 (code 63) — сборка, проверки, установка

Дата: 27.12.2026. Блок задач: **FIX-ZOOM-FLOOR + FIX-CHIP-HIERARCHY + FIX-MAP-FLIGHT-REMOVE**.

**Статус:** APK v0.10.33 собран, проверки apksigner/zipalign/R8/секреты пройдены, установлен на подключённое устройство `a3da2329`. Публикация не выполнялась (ЖЁЛТАЯ зона); MS-2b не начинался.

## Сборка и APK

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 20s** (`.tooling/v01033-build-release.log`).
- APK: `app/build/outputs/apk/release/app-release.apk` = `dist/karta-opasnosti_v0.10.33_2026-12-27.apk`.
- **Размер 2 864 987 Б**; **SHA-256 `F6E08A538363FF749C3EE8CB77D049776E629BD574BDF742E823485681136584`** (совпадает у build и dist).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 63**, **versionName 0.10.33** (`.tooling/v01033-badging.log`).
- **Тесты: 272** (data 67 + ui 200 + bootstrap 5), 0 failures, 0 skipped.

## Проверки

- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2=true, CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, exit 0 (`.tooling/v01033-signature.log`).
- `zipalign -c -v 4`: **Verification succesful**, exit 0 (`.tooling/v01033-zipalign.log`).
- R8/mapping: **4300 классов, 4185 переименовано, 115 сохранено**, mapping 32 910 268 Б; early-классов/методов 34 (`.tooling/v01033-audit.log`).
- **Запрошенная проверка mapping (`.tooling/v01033-mapping-check.log`):**
  - `EarlySignalPanel` — **отсутствует (False)**;
  - `earlyFlightSignals` — **отсутствует (False)**;
  - `EarlyCounterChip` — **присутствует (True)**.
  - Дополнительно: `EarlyMapMarker` отсутствует (False), `EarlyVisualsKt` присутствует (True).
- Секретный скан: **APK 0**, tracked source **0** (342 файла) (`.tooling/v01033-audit.json`).

## Установка

`adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`.

```
adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.33_2026-12-27.apk
Performing Streamed Install
Success
INSTALL_EXIT=0
```

Лог: `.tooling/v01033-adb-install.log`. APK установлен; живая приёмка — владелец по чек-листу. После отчёта агент остановился.

## Публикация

**Публикация v0.10.33 (GitHub Release/latest.json/Pages/02_Релизы) не выполнялась — ЖЁЛТАЯ зона**; push не выполнялся; MS-2b не начинался.

**ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.33**

## Токены

DSH `tokenUsage`, снимок seq 6110 (turn=17, steps=904): uncached input **9 087 229** + cache read **408 805 120** + output **853 734** + cache write 0 = **418 746 083** за сессию №2 (накопленно).
