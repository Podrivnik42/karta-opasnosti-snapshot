# v0.10.34 (code 64) — сборка, проверки, установка

Дата: 27.12.2026. Блок: **FIX-MAP-RETURN (+ДОПОЛНЕНИЕ-1) + ГД-1**. **Публикация v0.10.34 выполнена 27.12.2026 05:01 НСК** (GitHub Release + latest.json + Pages; см. `reports/v01034-publication.md`); MS-2b не начинался.

## Сборка и размер

- `gradlew.bat :app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 3s** (финальная сборка; `.tooling/v01034-build-release3.log`). Предварительные прогоны дорабатывались только для видимости символа в mapping (см. ниже).
- APK: `app/build/outputs/apk/release/app-release.apk` = `dist/karta-opasnosti_v0.10.34_2026-12-27.apk`.
- **Размер 3 201 183 Б**. Предыдущий v0.10.33: **2 864 987 Б**. **Дельта: +336 196 Б (+328,3 КиБ; +11,73 %)**.
- **SHA-256 `CA9FD2F01C4A29BF4EDF51A17C3A39A1C57428CD8AD838501727437375061B3A`** (совпадает у build и dist).
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 64**, **versionName 0.10.34** (`.tooling/v01034-badging.log`).
- **Тесты: 283** (data 67 + ui 211 + bootstrap 5), 0 failures, 0 skipped.

### Причина дельты размера (геоданные)

Сравнение содержимого APK v0.10.33 → v0.10.34:

| Элемент | v0.10.33 | v0.10.34 | Дельта |
|---|---:|---:|---:|
| `assets/rf-border-line.json` raw | 94 433 Б | 1 112 962 Б | +1 018 529 Б |
| он же compressed в APK | 41 124 Б | 377 322 Б | **+336 198 Б** |
| `classes.dex` compressed | 1 421 283 Б | 1 422 842 Б | +1 559 Б |
| `baseline.prof` | 4 555 Б | 4 589 Б | +34 Б |
| `AndroidManifest.xml` | 3 130 Б | 3 129 Б | −1 Б |

Итог: **APK-дельта +336 196 Б практически полностью = сжатый прирост новой жёлтой границы (+336 198 Б)**; raw-геометрия выросла на ~1,02 МБ (1,11 МБ новый файл), но в APK сжимается до +328 КиБ. Код/манифест дают около +1,6 КБ compressed.

## Проверки

- `apksigner verify --verbose --print-certs`: **Verifies**, APK Signature Scheme v2=true, CN=Android Debug, сертификат SHA-256 `2474b7a3d594c44446e30020e7afcf5440ba7e8f6db5a776cda63d0250445121`, **exit 0** (`.tooling/v01034-signature.log`).
- `zipalign -c -v 4`: **Verification succesful**, **exit 0** (`.tooling/v01034-zipalign.log`).
- R8/mapping: **4308 классов, 4193 переименовано, 115 сохранено**, mapping 33 108 588 Б; early-классов/методов 34 (`.tooling/v01034-audit.log`).
- **Запрошенная проверка mapping (`.tooling/v01034-mapping-check.log`):**
  - **`MAP_IDLE_RETURN` — присутствует (True)**; точнее `MAP_IDLE_RETURN_MILLIS` (`long MAP_IDLE_RETURN_MILLIS -> a`) и `MAP_RETURN_ANIMATION_MILLIS -> b`;
  - **`EarlyMapMarker` — отсутствует (False)**;
  - дополнительно: `MapIdleReturnPolicy` присутствует, `EarlyCounterChip` присутствует, `EarlySignalPanel` отсутствует, `earlyFlightSignals` отсутствует.
- **Нюанс R8:** изначально `const val MAP_IDLE_RETURN_MILLIS` был инлайнен и отсутствовал в mapping. Константы переведены в runtime-поля `@JvmField val` (`PipelineConstants`), добавлено точечное `-keepclassmembers,allowobfuscation` правило; после пересборки точный символ `MAP_IDLE_RETURN` в mapping есть. Размер APK при этом не изменился (3 201 183 Б), финальный SHA — указанный выше. UI-тест обновлён под `val`-объявление.
- Секретный скан: **APK 0 / tracked source 0** (366 файлов).

## Установка

`adb devices -l`: `a3da2329 device product:uke_global model:2410CRP4CG`.

```
adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.34_2026-12-27.apk
Performing Streamed Install
Success
INSTALL_EXIT=0
```

Лог: `.tooling/v01034-adb-install.log`. APK установлен; живая приёмка — владелец по чек-листу. После отчёта — стоп.

## Публикация

**Публикация v0.10.34 (GitHub Release/latest.json/Pages) выполнена 27.12.2026** по явному одобрению владельца; подробности и проверки — `reports/v01034-publication.md`. `02_Релизы`/Шаг 7 и push не выполнялись; MS-2b не начинался.

## Токены

DSH `tokenUsage`, снимок seq 6818 (turn=19, steps=1010): uncached input **9 438 386** + cache read **449 074 688** + output **948 210** + cache write 0 = **459 461 284** за сессию №2 (накопленно).
