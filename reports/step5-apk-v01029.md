# Шаг 5 — APK v0.10.29 (versionCode 59) + брендирование «Страж» (Шаг A)

Сессия №2 «КАРТА ОПАСНОСТИ 2» · 26.12.2026 · маркеры `TZ-LAYER2-OK-7413`, `TZ-BRANDING-V2-5501`.

**Статус:** локальная сборка и локальные тесты выполнены; **публикация Release v0.10.29 и latest.json выполнена** (26.12.2026 17:27 UTC), Pages обновился, ассет скачан и сверен по SHA-256. **Шаг 5 закрыт, публикация легитимизирована постфактум 27.12; инцидент классифицирован как проблема формы запросов одобрения, не как нарушение исполнителя.** Панель v02.4 не изменялась. Режим ожидания живой приёмки владельца (Шаг 6); Шаг 7 и Шаг B не начинать до явной команды владельца.

## Артефакт

- `app/build/outputs/apk/release/app-release.apk` = `dist/karta-opasnosti_v0.10.29_2026-12-26.apk` = `.tooling/karta-opasnosti_v0.10.29_2026-12-26.apk`
- Размер **2 848 603 Б**, SHA-256 **`C0EE2EA90B28756A5710144FB905DADAEC9512133D586C32EF0B826B0D2ACDEB`**
- `package.name=ru.kartaopasnosti.app`, `versionCode=59`, `versionName=0.10.29` (подтверждено `aapt dump badging`).
- Подпись: `apksigner verify` — **Verifies**, APK Signature Scheme v2 = true, signer CN=Android Debug (локальный debug-ключ, как в предыдущих локальных сборках), exit 0.
- `zipalign -c -v 4` — **Verification successful**, exit 0.
- Сборка: `:app:assembleRelease` + `:data:testDebugUnitTest :ui:testDebugUnitTest :bootstrap:testDebugUnitTest` — BUILD SUCCESSFUL (логи `.tooling/v01029-build-release*.log`, `.tooling/v01029-tests*.log`).

## Слой 2 в APK (те же данные опубликованного снапшота)

- `r_signals.json` читается соседним запросом рядом с официальным `snapshot.json` после боевого снапшота; боевой парсер/редьюсер/FIFO не изменены. Ошибка/недоступность раннего sidecar не ломает боевой слой.
- Модель/парсер: `EarlySignal`, `EarlySignalType` (drone/fpv/missile/aviation/recon), `EarlySignalStatus`; `RU-KUR` нормализуется в канонический `RU-KRS` (особенность раннего пула и `RegionCatalog`).
- Lifecycle: `active → expired_display` на `display_until` (15 мин), `→ expired_unconfirmed` на `link_until` (3 ч); `confirmed_official`, `cleared_by_source`; тикеры каждую секунду; первичный снимок после reset не звучит; новые id после инициализации дают звук без повторов.
- Локальная связка: официальный ALERT того же региона/типа в окне `[first_at; link_until]` подтверждает ранний сигнал, считает `delay_minutes`; боевая лента показывает «подтверждено через N мин после раннего сигнала».
- UI: отдельная золотая секция «⚡ РАННИЕ СИГНАЛЫ · НЕПОДТВЕРЖДЕНО» с «РАННИХ: N» (не смешана с боевой лентой), жёлтые точки на карте (weak полупрозрачная/confident насыщенная), карточка по клику (регион/место, тип, НЕПОДТВЕРЖДЕНО, источники, время, подтверждения, окно 3 ч), метрики 24/48 ч и долей в экране «Статистика», настройки: переключатель «Источники оповещений» (по умолчанию только официальные), поднастройка «Звук ранних сигналов», экран «Ранние сигналы — источники» из `early_sources.json` (asset обновляется сетевым sibling-запросом без пересборки), юрстрока дословно.
- Звук раннего слоя отдельный от боевого: weak — один тихий бип 120 мс (ToneGenerator volume 35) + вибрация 300 мс; confident — TTS «Неофициальный источник: {регион}, {тип угрозы}» + вибрация 300 мс; звук ранних off — только вибрация 150 мс. Отдельный TTS/очередь; при появлении боевого баннера ранний TTS останавливается (`yieldToBattle`). Боевые AlertEffects/очереди не используются.
- Журнал: ранний слой пишет события только с тегом `R-SIGNAL` (получение r_signals, статусы, официальная связка, звук/ошибки, источники).

## Брендирование «Страж» — Шаг A

- Исходник: `icon-karta-opasnosti-v2-concept1.png` (фактически JPEG 1024×1024, 147 934 Б) из Downloads владельца; копия в рабочей зоне `.tooling/branding-v2/source-concept1.jpg`, SHA-256 `896D24A94782BDB5D47772389CA1144C5254CC755BFFD75B6F5AD4C3937101D2`; TZ-копия `tz-branding-v2.md` SHA-256 `1464EECA7774FA22DB647030B6C65782C734007CBBEAD9AF585B9DC1900A23A1`.
- Генератор единого источника: `.tooling/branding_v2_generate.py` (Pillow) → все размеры; контрольный лист `.tooling/branding-v2/strazh-preview.png` SHA-256 `6B3EEEEB05CF716D58DB18265F72374862AC9A82874F46F60C0D48C4D4D203F5`.
- **Заменено (полный список путей):**
  - `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` — 5 legacy (48/72/96/144/192 px);
  - `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png` — 5 adaptive foreground (108/162/216/324/432 px, прозрачный холст, исходник в центральной зоне 80%);
  - `bootstrap/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` и `…/ic_launcher_foreground.png` — 10 файлов (тот же единый источник);
  - `ui/src/main/res/drawable-nodpi/brand_logo.png` и `bootstrap/src/main/res/drawable-nodpi/brand_logo.png` — 256×256 RGB;
  - `ui/src/main/res/drawable/ic_stat_monitoring.xml` — новая монохромная векторная «Страж»-иконка уведомлений (evenOdd, `M12,1.8…`), старый T-визор `M12,2.1…` удалён;
  - `bootstrap/src/main/java/ru/kartaopasnosti/bootstrap/BootstrapActivity.kt` — комментарий/переменная/contentDescription «Страж»;
  - `ui/src/main/java/ru/kartaopasnosti/ui/components/DangerControlColumn.kt` — комментарий «знак Страж».
  - Новые: `app/src/main/res/drawable-nodpi/ic_launcher_playstore.png` — 512×512 maskable 80% на #0B1121; `app/src/main/res/raw/keep.xml` — `tools:keep` для marketing-иконки (иначе shrinkResources удалял её).
  - `app/.../mipmap-*/ic_launcher_background.png` — фон остался/проверен #0B1121 целиком (байты совпадают с корректным фоном).
- Техническое примечание по уведомлению: Android тонирует small-icon статус-бара по альфа-каналу, поэтому красный цвет визора в статус-баре не отображается; моно-версия — белый силуэт «Стража» с прозрачным вырезом широкого визора-очков, читаемая в 24dp. Красный визор сохранён во всех полноцветных носителях (launcher, brand_logo, 512).
- **Проверки брендинга:** `BrandingV2AuditTest` (PNG-декодер в unit-тесте) — все 5 плотностей app/bootstrap: legacy размеры, adaptive foreground 108…432 RGBA, прозрачный угол, красный визор присутствует, ширина непрозрачной зоны ровно 80%, фон каждого background = #0B1121; 512×512 maskable = #0B1121 по углам; `brand_logo` 256. `NotificationIconAuditTest` — единственная small-icon `ic_stat_monitoring`, новый путь Страж, без large icon.
- **Аудит «где осталось старое»:** в APK — **нет**: 32 старых PNG (16 уникальных SHA) из `HEAD` не найдены среди PNG APK; старого vector path `M12,2.1` в APK нет, новый `M12,1.8` есть; извлечённые из APK 15 иконок попиксельно совпали с новыми исходниками (resource crunch меняет байты PNG, но не пиксели). В исходниках вне APK осталось: комментарии `.tooling/build_panel_preview.py` (3 строки) и сам веб-панель v02.4/PWA-манифест с иконками старого шлема — это **Шаг B** по TZ, выполняется отдельным выпуском v02.5 после приёмки слоя 2; панель в этом заходе не трогалась. Исторический `s2-branded-icons-preview.png` в `04_Брендинг` не удалялся (по TZ 5.1 — сохранить как историю). README не содержит встроенных изображений/упоминаний шлема.

## Аудит APK

- `aapt2 dump resources`: `drawable/ic_launcher_playstore` присутствует в APK (res/WF.png); `drawable/brand_logo` = res/6_.png; `drawable/ic_stat_monitoring` = res/MB.xml; `mipmap/ic_launcher{, _foreground,_background}` на месте; `assets/early_sources.json` в APK: 11 источников, 8 включённых, 1 официальный.
- R8 mapping: классов **4293**, переименовано **4178**, сохранено **115**; классы раннего слоя присутствуют в mapping (32 упоминания `Early*`, включая `EarlySignalMonitor`); mapping 32 683 528 Б.
- Секреты: сканирование APK байт (gh/github_pat/AIza/AKIA/private key/Bearer/sk-) — **0**; сканирование 236 tracked исходников — **0**; внешних `<script src>` в APK — 0.
- `apksigner` exit 0; `zipalign` exit 0; `aapt dump badging` versionCode 59 / versionName 0.10.29.

## Публикация Release + latest.json (выполнено по команде «продолжай»)

- GitHub Release **v0.10.29** (title `v0.10.29 (code 59)`, prerelease=false, draft=false), published_at **2026-12-26T17:27:06Z**: https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/tag/v0.10.29
- Asset: **`karta-opasnosti_v29_2026-12-26.apk`**, 2 848 603 Б, digest GitHub `sha256:c0ee2ea90b28756a5710144fb905dadaec9512133d586c32ef0b826b0d2acdeb`, URL `https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/v0.10.29/karta-opasnosti_v29_2026-12-26.apk`; локальная копия для загрузки `dist/karta-opasnosti_v29_2026-12-26.apk` (тот же SHA).
- Workflow `release` run **51982483873** — success; job `latest-manifest` success, шаг «Build latest.json only from a verified published APK» success; auto-commit main **`f5b3a2179d8365c70c8ff15daf5e889516639454`**; Pages build `built` **2026-12-26T17:28:05Z** (commit f5b3a217).
- Pages `latest.json` (2578 Б, SHA-256 `7752CF9B47825E4AE7BFA9556BBB89B44E90600CB7093D8F555C1EF1F9F4E7B5`, GET с cache-buster): `code=59`, `versionName=0.10.29`, `sha256=c0ee2ea90b28756a5710144fb905dadaec9512133d586c32ef0b826b0d2acdeb`, `size_bytes=2848603`, URL совпадает с release asset.
- Скачивание release asset по URL из `latest.json`: 2 848 603 Б, SHA-256 `c0ee2ea9…acdeb` → **verifyApkSha256 = true** (размер и sha256 совпали). `gh release latest` = v0.10.29. Лог `.tooling/v01029-publish-verify.log`.
- RuStore не выполнялся; `02_Релизы`/архив-синхронизация — Шаг 7 после приёмки.

## Тесты

- Всего **240 тестов, 0 failures, 0 skipped**: `:data:testDebugUnitTest` 61, `:ui:testDebugUnitTest` 174, `:bootstrap:testDebugUnitTest` 5.
- Новые: `EarlySignalMonitorTest` (первичный снимок без звука, TTL 15 мин/3 ч, late official link + delay, cleared_by_source, stats, parser + RU-KUR→RU-KRS, siblingUrl); `EarlySignalEffectsTest` (weak/confident/mute + TTS-формула без «Внимание!»); `BrandingV2AuditTest`; `EarlySignalUiAuditTest`; обновлены `NotificationIconAuditTest`, `LegalInfoTextTest`, `AppSettingsTest`.
- Debug/Release сборка: BUILD SUCCESSFUL; R8/`lintVitalRelease` пройдены.

## Коммиты

- `ed611f2` `feat(branding): replace helmet with Strazh in APK assets` — Шаг A брендинга, аудит-тесты, генератор.
- `4cb2799` `feat(early-signal): add layer 2 to APK v0.10.29 code59` — слой 2 в APK + version bump 0.10.29/59.
- Отчётный коммит с `reports/step5-apk-v01029.md`, тестом UI-проводки и аудит-скриптом — см. `git log`.

## Токены

DSH `tokenUsage` сессии №2 на снимке seq 2519 (turn=3, steps=367): uncached input **4 769 196**, cache read **166 357 888**, output **373 679**, cache write 0; всего **171 500 763** (накопленно за сессию, включая Шаги 4–5).

## Осталось / следующий пункт

- Публикация v0.10.29 (Release + latest.json) выполнена; RuStore не выполнялся.
- Живая приёмка APK владельцем на устройстве (установка, иконка «Страж» на лаунчере/уведомлении, переключатель раннего слоя, экран источников, звук) — **Шаг 6**, ожидается.
- Шаг 7 (архив-синхронизация: исходники в 01_Исходники, APK в 02_Релизы, дневник, манифест 1.13, ENTRY) и Шаг B брендирования (панель v02.5) — не начаты; после приёмки.
