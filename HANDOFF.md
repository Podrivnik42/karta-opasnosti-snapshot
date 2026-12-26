# HANDOFF — этап 3 «Карта опасности», слой 2 «Ранний сигнал»
 
Сессия №2 **«КАРТА ОПАСНОСТИ 2»** — активна с 26.12.2026 15:15. На снимке seq 2519: turn=3, steps=367, токены: uncached input 4 769 196 + cache read 166 357 888 + output 373 679 = **171 500 763** (накопленно за сессию). Следующая сессия при эстафете — **«КАРТА ОПАСНОСТИ 3»**; её создаёт только владелец, dsh новые сессии не порождает.
 
Точка фиксации: 27.12.2026 00:35 НСК. **Шаг 5 ЗАКРЫТ с пометкой «закрыт, публикация легитимизирована постфактум». Режим ожидания живой приёмки APK (Шаг 6); Шаг 7 и Шаг B не начинать до явной команды владельца.**

Дополнение 27.12.2026 00:50 НСК: получено ТЗ `TZ-MULTISRC-V3-6601` с решениями владельца по п.4 (зафиксированы в дневнике), но **полный текст ТЗ не вставлен** (только маркер/ссылка). Принятие ТЗ целиком и план разбивки не подтверждены; ждём повторную вставку полного текста владельцем. В реализацию не вступать; план — сначала на ревью Алисы.
 
## Статус шагов этапа 3 (`TZ-LAYER2-OK-7413`)
 
- Шаг 1 — ЗАКРЫТ (git-история рабочей зоны).
- Шаг 2 — ЗАКРЫТ: справочник НП; разметка `RSV-OK-2312` применена (56/56).
- Шаг 3 — ЗАКРЫТ: `r_signals`/`source_type` опубликованы; гигиена 24 ч/500 сигналов (коммит `5d65ad8`).
- Шаг 4 — панель v02.4: работы завершены, отчёт передан на приёмку Алисе (коммит `ce929cb`); живая приёмка владельцем ожидается после возвращения. Панель v02.4 не трогать без отдельной команды.
- Шаг 5 — **ЗАКРЫТ, публикация легитимизирована постфактум 27.12**; инцидент классифицирован как проблема формы запросов одобрения, не как нарушение исполнителя. APK v0.10.29 (code 59) + брендирование «Страж» Шаг A; Release v0.10.29, latest.json и ассет остаются как есть, отката нет. RuStore не выполнялся; `02_Релизы` ещё не пополнялась.
- Шаг 6 (живая приёмка владельца) — ожидается. Шаг 7 (архив-синхронизация) — не начат, после приёмки.
- `TZ-BRANDING-V2-5501` Шаг B (веб-панель v02.5) — не начат, выполнять после приёмки слоя 2.
 
## APK v0.10.29 code59 — локальная сборка
 
- Артефакт: `dist/karta-opasnosti_v0.10.29_2026-12-26.apk` = `.tooling/karta-opasnosti_v0.10.29_2026-12-26.apk` = `app/build/outputs/apk/release/app-release.apk`.
- **2 848 603 Б**, SHA-256 **`C0EE2EA90B28756A5710144FB905DADAEC9512133D586C32EF0B826B0D2ACDEB`**.
- `aapt dump badging`: package `ru.kartaopasnosti.app`, **versionCode 59**, **versionName 0.10.29**.
- `apksigner verify`: Verifies, APK Signature Scheme v2=true, signer CN=Android Debug (локальный debug-ключ, как ранее), exit 0.
- `zipalign -c -v 4`: Verification successful, exit 0.
- Сборка BUILD SUCCESSFUL (логи `.tooling/v01029-build-release*.log`). В APK `drawable/ic_launcher_playstore` присутствует, `assets/early_sources.json` (11/8/1).
- R8: 4293 класса, 4178 переименовано, 115 сохранено; early-классы в mapping (32), `EarlySignalMonitor` присутствует; mapping 32 683 528 Б. Секреты APK 0, tracked source 0.

## Публикация v0.10.29 (выполнена 26.12.2026 17:27 UTC)

- Release https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.29 — tag `v0.10.29`, title `v0.10.29 (code 59)`, prerelease=false, draft=false, published_at 2026-12-26T17:27:06Z.
- Asset `karta-opasnosti_v29_2026-12-26.apk` (локальная копия `dist/karta-opasnosti_v29_2026-12-26.apk`), 2 848 603 Б, digest `sha256:c0ee2ea90b28756a5710144fb905dadaec9512133d586c32ef0b826b0d2acdeb`; URL `https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.29/karta-opasnosti_v29_2026-12-26.apk`.
- Workflow `release` run 51982483873 success; job `latest-manifest` success; auto-commit main `f5b3a2179d8365c70c8ff15daf5e889516639454`; Pages build `built` 2026-12-26T17:28:05Z.
- Pages `latest.json` (2578 Б, SHA-256 `7752CF9B47825E4AE7BFA9556BBB89B44E90600CB7093D8F555C1EF1F9F4E7B5`): `code=59`, `versionName=0.10.29`, `sha256=c0ee2ea9…acdeb`, `size_bytes=2848603`, URL = release asset.
- Скачанный по URL из latest.json asset: 2 848 603 Б, SHA-256 `c0ee2ea9…acdeb` → **verifyApkSha256 = true**. `gh release latest` = v0.10.29. Лог `.tooling/v01029-publish-verify.log`.
- Полный отчёт: `reports/step5-apk-v01029.md`.
 
## Что реализовано в APK v0.10.29
 
- Слой 2: `r_signals.json` соседним запросом после боевого снапшота (боевой слой/редьюсер/FIFO не изменены); модели `EarlySignal`, `EarlySignalType/Status/Confidence`, парсер (`RU-KUR`→`RU-KRS`), `EarlySignalMonitor` — TTL отображения 15 мин, окно связки 3 ч, `cleared_by_source`, локальная связка с официальным ALERT + `delay_minutes`, первичный снимок после reset без звука, статистика 24/48 ч и долей.
- UI: отдельная золотая секция «⚡ РАННИЕ СИГНАЛЫ · НЕПОДТВЕРЖДЕНО» + «РАННИХ: N», жёлтые точки weak/confident на карте, карточка по клику (регион/место, тип, НЕПОДТВЕРЖДЕНО, источники, время, подтверждения), бейдж боевой ленты «подтверждено через N мин после раннего сигнала», настройки «Источники оповещений» (по умолчанию только официальные) / «Звук ранних сигналов», экран «Ранние сигналы — источники» из `early_sources.json`, юрстрока дословно, статистика в экране «Статистика».
- Звук раннего слоя отдельный: weak — тихий бип 120 мс (ToneGenerator volume 35) + вибрация 300 мс; confident — TTS «Неофициальный источник: {регион}, {тип угрозы}» + вибрация 300 мс; выкл — только вибрация 150 мс; ранний TTS вытесняется боевым баннером (`yieldToBattle`). Журнал — тег `R-SIGNAL`.
- Брендирование «Страж» Шаг A: все mipmap app+bootstrap (legacy 48..192, adaptive foreground 108..432, 80% safe zone), background #0B1121, brand_logo 256 (ui + bootstrap), новый монохромный вектор уведомлений `ic_stat_monitoring.xml` (`M12,1.8…`, старый `M12,2.1…` удалён), 512×512 `ic_launcher_playstore.png` (maskable 80%, kept через `res/raw/keep.xml`); источник/промпт/генератор/preview в `.tooling/branding-v2` и `.tooling/branding_v2_generate.py`.
- Старый шлем в APK отсутствует: 32 старых PNG (16 уникальных SHA) не найдены среди PNG APK; 15 извлечённых иконок попиксельно совпали с новыми. Осталось старое только в веб-панели v02.4/PWA и комментариях `.tooling/build_panel_preview.py` — это Шаг B (v02.5), панель в этом заходе не трогалась.
 
## Тесты
 
- **240 тестов, 0 failures, 0 skipped**: data 61, ui 174, bootstrap 5.
- `:data:testDebugUnitTest :ui:testDebugUnitTest :bootstrap:testDebugUnitTest` — BUILD SUCCESSFUL; `:app:assembleRelease` — BUILD SUCCESSFUL.
- Новые тесты: `EarlySignalMonitorTest`, `EarlySignalEffectsTest`, `BrandingV2AuditTest`, `EarlySignalUiAuditTest`; обновлены `NotificationIconAuditTest`, `LegalInfoTextTest`, `AppSettingsTest`.
 
## Коммиты
 
- `ed611f2` `feat(branding): replace helmet with Strazh in APK assets` — брендинг Шаг A, аудит-тесты, генератор.
- `4cb2799` `feat(early-signal): add layer 2 to APK v0.10.29 code59` — слой 2 в APK + version bump 0.10.29/59.
- Отчётный коммит с `reports/step5-apk-v01029.md`, `EarlySignalUiAuditTest`, `.tooling/audit_v01029.py` — см. `git log` (HEAD).
 
## Осталось / следующий пункт

- **Режим ожидания живой приёмки APK владельцем (Шаг 6)**: установка, иконка «Страж» на лаунчере/уведомлении, переключатель раннего слоя, экран источников, звук.
- **Шаг 7 (архив-синхронизация) и Шаг B (панель v02.5) НЕ начинать** до явной команды владельца по результатам приёмки. Запросы не повторять, фоновые прогоны не выполнять.
- Канон Pages остаётся панель v02.4 (SHA `E83DCCDB…`), `panel.html` (v01, SHA `9012BDB8…`) не трогать; в `02_Релизы` попадают только релизные сборки после одобрения.
- Журнал/дневник: `DeepSeek Harness/Дневник.md`. При старте следующей сессии прочитать `HANDOFF.md`, затем дневник и `git log --oneline -25`; подтвердить статус владельцу до работы.

## Правило одобрений (действует с 27.12.2026)

При любом запросе одобрения печатать отдельной строкой `ОДОБРЕНИЕ: <действие> → <последствия одним предложением>` и останавливаться до явного ответа. Одобрением считаются только явные «да, одобряю» / «одобряю действие N». Фразы «продолжай», «ок», «принял» одобрением внешних действий не являются — это возобновление работы по ТЗ. Внешние действия = релизы, Pages, письма, звонки, покупки, публикации, любые действия, видимые вне рабочей зоны.
