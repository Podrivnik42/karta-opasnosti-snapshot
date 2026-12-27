# v0.10.36 — пересборка после правок 10–12 и установка

Дата: 27.12.2026. Версия остаётся **v0.10.36 / versionCode 66**. Публикация не выполнялась.

## Что вошло в пересборку

- Правка 10: чип «ТРАССА: …» перенесён в бар ленты (после «ПОДТВЕРЖДЁННЫХ», перед отдельным правым блоком «ЗАПИСЕЙ: N» и корзиной); alert/тап без изменений; колонка без трассового чипа.
- Правка 11: все выбранные регионы «Мои регионы» подсвечиваются зелёными контурами одновременно; сброс снимает контур сразу; первый выбранный сохраняет TTS/стартовый приоритет.
- Правка 12: подписи городов скрыты до `logZoom=1.0`; на 1.0 — только областные центры/крупные (38 имён), на 2.0 — все НП; collision-skip (`skipOnCollision=true`), маркеры/регионы/трассовые бейджи учитываются; трассовые бейджи не менялись.

## Сборка

- **Superseded APK:** `dist/karta-opasnosti_v0.10.36_2026-12-27.apk` до правок 10–12 — **3 314 294 Б**, SHA-256 **`81CE1BB4A6871B60D7328162B23A7EBBF1B2B353D9B93B604ADE4C22A9B586E7`**; удалён из `dist/`, аудит сохранён `.tooling/v01036-audit-superseded-81ce.json`.
- `:app:assembleRelease --no-daemon --console=plain --offline` → **BUILD SUCCESSFUL in 2m 34s** (`.tooling/v01036-build-release-fixes10-12.log`).
- **Новый APK:** `dist/karta-opasnosti_v0.10.36_2026-12-27.apk` — **3 314 294 Б**, SHA-256 **`EBD3E5BB35FA703AAB9B980D7F7D9AC8A193449AA6EC0BAA62AD2B3BD46F4583`**.
  - Размер совпадает с superseded, SHA изменился; относительно v0.10.35: +16 384 Б (+0,50 %).
- `aapt badging`: package `ru.kartaopasnosti.app`, **versionCode 66**, **versionName 0.10.36**, EXIT 0.
- `apksigner verify --verbose --print-certs`: **Verifies, v2=true**, Android Debug cert SHA-256 `2474b7a3…45121`, EXIT 0.
- `zipalign -c -v 4`: **Verification succesful**, EXIT 0.
- R8: 4394 класса, 4278 переименовано, 116 сохранено; mapping 34 554 561 Б; early36. `federal_roads.json` raw 179 285 / compressed 60 543 Б, SHA `25657AB…14FB6` — без изменений. DEX-строки OSM/route speech/ТРАССА/бейджей/ПОДТВЕРЖДЁННЫХ/Очистить ленту/статусов мониторинга — все true. Секретный скан: APK **0**, tracked source **0** (549 файлов). Логи: `.tooling/v01036-audit.json`, `.tooling/v01036-audit.log`, `.tooling/v01036-badging.log`, `.tooling/v01036-signature.log`, `.tooling/v01036-zipalign.log`.
- **Тесты:** `:data:testDebugUnitTest :ui:testDebugUnitTest` → **342 теста (81 data + 261 UI), 0 failures, 0 errors**, `BUILD SUCCESSFUL`, EXIT 0 (`.tooling/v01036-fixes10-12-tests-final.log`).

## Установка

`adb -s a3da2329 install -r dist\karta-opasnosti_v0.10.36_2026-12-27.apk` → **Success**, INSTALL_EXIT=0.

`dumpsys package`: **versionCode=66**, **versionName=0.10.36**, lastUpdateTime **2026-12-27 18:56:16** (`.tooling/v01036-adb-install.log`). Живая приёмка — владелец.

## Границы

Публикация GitHub Release/latest.json/Pages, RuStore, `02_Релизы`/Шаг 7, push — **не выполнялись**. Публикация — после приёмки владельца отдельным словом.
