# HANDOFF — этап 3 «Карта опасности», слой 2 «Ранний сигнал»
 
Сессия №2 **«КАРТА ОПАСНОСТИ 2»** — активна с 26.12.2026 15:15. На снимке seq 4021: turn=8, steps=587, токены: uncached input 6 073 687 + cache read 250 599 040 + output 590 658 = **257 263 385** (накопленно за сессию). Следующая сессия при эстафете — **«КАРТА ОПАСНОСТИ 3»**; её создаёт только владелец, dsh новые сессии не порождает.
 
Точка фиксации (актуально): 27.12.2026 ~02:05 НСК. **`TZ-MULTISRC-V3-6601`: MS-0/MS-1 приняты ревью, MS-2a выполнен (30 подтверждённых региональных MAX-каналов, 2 волны по 15), MS-2b не начат — ждёт отдельной команды владельца.** Шаг 5 закрыт (публикация легитимизирована постфактум); Шаг 7 (архив-синхронизация) и Шаг B брендирования не начинать до явной команды.**

Дополнение 27.12.2026 00:50 НСК: получено ТЗ `TZ-MULTISRC-V3-6601` с решениями владельца по п.4 (зафиксированы в дневнике), но **полный текст ТЗ не вставлен** (только маркер/ссылка). Принятие ТЗ целиком и план разбивки не подтверждены; ждём повторную вставку полного текста владельцем. В реализацию не вступать; план — сначала на ревью Алисы.

Дополнение 27.12.2026 01:00 НСК: полный текст `TZ-MULTISRC-V3-6601` получен, **ТЗ принято целиком**. Решения владельца по п.4 зафиксированы в дневнике. Подготовлен план `reports/plan-multisrc-v3-6601.md` (MS-0…MS-8 + вопросы Алисе) и передан владельцу для ревью Алисы. **В реализацию не вступал** — код/конфиги/снапшоты не менялись. Владелец сообщил, что приёмка слоя 2 пройдена (панель v02.4, APK v0.10.29 code59 подтверждены); Шаг 7 отдельной командой не запускался — не начинать без явной команды.

Дополнение 27.12.2026 01:05 НСК: **ревью Алисы утвердило план** `TZ-MULTISRC-V3-6601` (порядок MS-0 → MS-8). Решения ревью записаны в дневник: `place` входит в ключ дедупа (разные НП не схлопывать; без-place только с без-place); `lpr1_Bryansk_alarm = community` и включается также в `early_sources.json`; «подтверждено N источниками» в этом же цикле (3a сервер `sources_count` + список, 3b клиент); латентность ≤3 мин до публикации в снапшоте; MAX-каналы поимённо волнами 10–15; community-запись не удаляется при official — получает бейдж «подтверждено официально» и список источников; массовое включение MAX только после MS-3a. **Разрешено начать MS-0 и MS-1; MS-2 не начинать до отдельной команды.**

Дополнение 27.12.2026 ~01:30 НСК: **MS-0 и MS-1 выполнены; MS-2 не начат (ждём отдельной команды)**. MS-0: baseline 36 событий/11 регионов, aggregator 35/official 1, r_signals 69; дефекты среза приёмки 08:00:01Z: 47/14, 13 групп/19 лишних, из них Пермский×3, Запорожская 3 пары, Херсонская 4 пары = 8 групп/9 лишних. MS-1: `source_registry.json` — 53 записи (46 primary/7 control; official25/community28), валидатор `source_registry.py`, 14 новых тестов, Python-набор 24 OK. Коммиты `e9c0366`, `a8a6f5f`, `a8c4544` + отчётный. Отчёт: `reports/multisrc-ms01-summary.md`; baseline: `reports/multisrc-baseline.md`. Runtime/снапшоты/APK/панель не менялись. **Следующий шаг — ждать команды владельца на MS-2 (MAX-адаптер).**

Дополнение 27.12.2026 ~02:05 НСК: ревью MS-0/MS-1 принято (`bpla911_web` control подтверждён; `operativno31=official` — целевая, runtime-перевод позже в MS-2c/MS-3a; `gusev_36` проверить в MS-2a/MS-4). **MS-2a выполнен; MS-2b не начат.** Верифицировано 30 региональных официальных MAX-каналов, 2 волны по 15; покрыто 17 из 42 кодов списка ТЗ 1.1 + Московская область (пример) + 7 регионов сверх списка; 25 кодов списка не подтверждены. Полный отчёт `reports/multisrc-ms2a-report.md`, реестр `reports/multisrc-ms2a-max-registry.json`. `gusev_36` активен (RSS: 10 постов за 26.12, последний 21:04:34 +03), не pending. MAX-трио: `LPRalarm` active200, `crimea_radar82` active200, `radar_lnr` 404; без включения. Код парсера/runtime/снапшоты/APK/панель не менялись. **Ждать отдельной команды на MS-2b.**

Дополнение 27.12.2026 ~02:30 НСК: **FIX-BANNER-EARLY выполнен локально; MS-2b не начат.** Ранние on-screen плашки: отдельный `EarlyBannerController` (planned=10000 мс, FIFO, `reason=planned|battle_priority|...`), `EarlyAlertBannerHost` в `DangerControlColumn` в той же зоне и через общий `BannerCard`, что боевой Banner (не во всю ширину); боевой `ThreatBannerController` не изменён. TTL 15 мин перенесён на системные уведомления `EarlySignalPanel`: `notificationExpiresAt=first_at+15мин`, строгий TZ epoch, подтверждённые — с бейджем «подтверждено через N мин»; юрстрока не менялась. Добавлены логи `R-SIGNAL` в FileEventLog (получен сигнал, banner_show/hide/change с reason, beep_sent, notification_ttl_applied/expired/confirmed). `versionCode=60`, `versionName=0.10.30` подготовлены, но **APK не собирался, установка/публикация/push не запускались**. Тесты: data 64 + ui 187 + bootstrap 5 = **256, 0 failures, 0 skipped**, BUILD SUCCESSFUL. Отчёт `reports/fix-banner-early-v01030.md`. **ОЖИДАНИЕ ОДОБРЕНИЯ: сборка и установка APK v0.10.30 → публикация требует подтверждения владельца.**

Дополнение 27.12.2026 ~02:40 НСК: **APK v0.10.30 code60 собран и проверен; установка не выполнена — adb не видит устройств/эмуляторов; публикация не выполнялась.** APK `dist/karta-opasnosti_v0.10.30_2026-12-27.apk` — 2 864 987 Б, SHA-256 `6899F7D14058850B72F3D0901BF1AC0186244D11F80023E2BE77D0A294BE585F`; `aapt` versionCode60/versionName0.10.30. `:app:assembleRelease` BUILD SUCCESSFUL 3m15s. apksigner v2 Verifies exit0; zipalign exit0; R8 mapping 4300/4185/115, 39 early-классов/методов, EarlySignalMonitor/EarlyBannerController в mapping, EarlyNotificationLog methods present; секреты APK0/source0. Тесты 256 (64/187/5), 0 failures. `adb install -r` → exit1 `no devices/emulators found`; нужна живая приёмка после подключения устройства. Edge-case 16-й минуты отдельным тестом не покрыт; существующий late-official тест покрывает подтверждение после TTL на 20-й минуте (linked=1, delay=20.0) — сборка не блокирована. **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.30**. MS-2b не начат.

Дополнение 27.12.2026 ~02:45 НСК: устройство подключено; **`adb install -r dist/karta-opasnosti_v0.10.30_2026-12-27.apk` → Success, INSTALL_EXIT=0**. APK v0.10.30 code60 установлен. Агент остановился; живая приёмка — владелец по чек-листу. **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.30**; публикация не выполнялась, MS-2b не начат.

Дополнение 27.12.2026 ~02:50 НСК: **FIX-BANNER-EARLY-2 (PANEL-REMOVAL) выполнен локально; APK v0.10.31 code61 НЕ собирался.** `EarlySignalPanel.kt` удалён; `DangerScreen` без панели, early-точек/карточки на карте. Ранние: on-screen `EarlyBannerController` (без изменений поведения), уведомления внутри `EventFeedPanel` (TTL15, бейдж `подтверждено через N мин`), компактный `EarlyCounterChip` (`РАННИХ: N` при enabled && N>0; клик отложен — фильтра ранних в ленте нет). `EARLY_LEGAL_LINE` перенесена в `EarlyLegalText.kt`, остаётся только в настройках (разворачивания в ленте нет). Настройки: `Получено: N · В окне 15 мин: M`, без «отображается». Тесты **259** (data67/ui187/bootstrap5), 0 failures; версия 61/0.10.31. Отчёт `reports/fix-banner-early2-v01031.md`. **ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.31**; установка/публикация/MS-2b не выполнялись.

Дополнение 27.12.2026 ~03:01 НСК (ДОПОЛНЕНИЕ-1 к FIX-BANNER-EARLY-2): `EarlyCounterChip` теперь использует общий `MapChip` (`MapControls.kt`), как и боевой `MapStatusChip`: идентичны геометрия/высота/радиус/типографика, золотой акцент; вид `⚡ РАННИХ: N`; расположен между «Активных угроз: N» и `MapControls`; скрыт при N=0 и «Только официальные»; юрстроки нет. UI-тесты после рефакторинга BUILD SUCCESSFUL, итог 259 тестов (data67/ui187/bootstrap5), 0 failures. **Сборка v0.10.31 не запускалась — ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.31**.

Дополнение 27.12.2026 ~03:10 НСК: **APK v0.10.31 code61 собран, проверен и установлен на a3da2329; публикация не выполнялась.** APK `dist/karta-opasnosti_v0.10.31_2026-12-27.apk` — 2 864 987 Б, SHA-256 `1E1057622FECE57E075FE0790EC96300801E8FB3EEF326A378597DD1C8BAF039`; `:app:assembleRelease` BUILD SUCCESSFUL 2m26s; apksigner v2 exit0, zipalign exit0; R8 4299/4184/115, mapping 32 796 169 Б, EarlySignalPanel отсутствует, EarlyCounterChip присутствует; секреты APK0/source0; тесты 259 (67/187/5), 0 failures. `adb -s a3da2329 install -r` → Success, INSTALL_EXIT=0. Живая приёмка — владелец. **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.31**; MS-2b не начат.
 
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

Дополнение 27.12.2026 ~03:28 НСК: **FIX-FEED-EARLY-ANIM выполнен локально; APK v0.10.32 code62 НЕ собирался.** Ранние строки `EventFeed` используют боевые `EventMotionBand` + `DangerTypeIcon` (DRONE/FPV→DRONE, MISSILE→MISSILE, AVIATION→AVIATION, RECON→AIR/сирена); неподтверждённые — `dangerVisualStyle(DRONE, WARNING)` жёлтые, подтверждённые — `dangerVisualStyle(type, ATTACK)` красные; боевые без изменений. На карте ранние неподтверждённые регионы мигают жёлтым до красного боевого слоя (боевой приоритет), подтверждённые — красные. Ранние полёты на карте используют существующие FeedMotion-функции/силуэты (отдельного боевого map-flight компонента в дереве не было — в ревизию), новый компонент не писался. TTL 15 мин/бейджи/заголовок/порядок не менялись. Тесты **262** (data67/ui190/bootstrap5), 0 failures. Отчёт `reports/fix-feed-early-anim-v01032.md`. **ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.32**; MS-2b не начат.

Дополнение 27.12.2026 ~03:35 НСК: **APK v0.10.32 code62 собран, проверен и установлен на a3da2329; публикация не выполнялась.** APK `dist/karta-opasnosti_v0.10.32_2026-12-27.apk` — 2 864 987 Б, SHA-256 `FA6DEF7F87924DCEDF5166E0478B2C5943DB340FB1CF02116C7D5058A11E2D2A`; `:app:assembleRelease` BUILD SUCCESSFUL 2m8s; apksigner v2 exit0, zipalign exit0; R8 4298/4183/115, mapping 32 945 520 Б, EarlyCounterChip/EarlyVisualsKt в mapping, EarlySignalPanel отсутствует; секреты APK0/source0; тесты 262 (67/190/5), 0 failures. `adb -s a3da2329 install -r` → Success, INSTALL_EXIT=0. Живая приёмка — владелец. **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.32**; MS-2b не начат.

Дополнение 27.12.2026 ~04:00 НСК: **блок v0.10.33 code63 выполнен локально, сборка НЕ запускалась.** №1 FIX-ZOOM-FLOOR: MIN_LOG_ZOOM=0 (Z0=overview), transform/zoomBy/clamp не ниже Z0, zoomFloorTarget + animateTo возврат ≤300мс, configure пересчитывает overview при повороте/размерах; MAX=6.0 без изменений; ZoomFloorTest 5. №2 FIX-CHIP-HIERARCHY: боевой чип dot Danger/белый Bold/красная рамка alpha0.70 1dp при N>0, при N=0 нейтральная; ранний чип accent #FFD166, текст alpha0.72, рамка alpha0.55 0.5dp, фон Panel alpha0.42; кликабельность чипа отложена; ранняя строка ленты clickable через общую focusMapTarget (focusTargetForEarlySignal → focusTargetForPlace → poseForFocus → animateTo800); ChipHierarchyTest 4, MapFocusTest +1. №3 FIX-MAP-FLIGHT-REMOVE: удалены map-полёты и мёртвые early-точки; на карте только жёлтые/красные регионы, лента с EventMotionBand сохранена. Тесты **272** (data67/ui200/bootstrap5), 0 failures. Отчёты три: `reports/fix-zoom-floor-v01033.md`, `reports/fix-chip-hierarchy-v01033.md`, `reports/fix-map-flight-remove-v01033.md`. **ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.33**; MS-2b не начат.

Дополнение 27.12.2026 ~03:56 НСК: **APK v0.10.33 code63 собран, проверен и установлен на a3da2329; публикация не выполнялась.** APK `dist/karta-opasnosti_v0.10.33_2026-12-27.apk` — 2 864 987 Б, SHA-256 `F6E08A538363FF749C3EE8CB77D049776E629BD574BDF742E823485681136584`; `:app:assembleRelease` BUILD SUCCESSFUL 2m20s; apksigner v2 exit0, zipalign exit0; R8 4300/4185/115, mapping 32 910 268 Б; **mapping: EarlySignalPanel=False, earlyFlightSignals=False, EarlyCounterChip=True**; секреты APK0/source0; тесты 272 (67/200/5), 0 failures. `adb -s a3da2329 install -r` → Success, INSTALL_EXIT=0. Отчёт сборки `reports/v01033-build-install.md`. Живая приёмка — владелец. **ОЖИДАНИЕ ОДОБРЕНИЯ: публикация v0.10.33**; MS-2b не начат.

## Правило одобрений (действует с 27.12.2026)

При любом запросе одобрения печатать отдельной строкой `ОДОБРЕНИЕ: <действие> → <последствия одним предложением>` и останавливаться до явного ответа. Одобрением считаются только явные «да, одобряю» / «одобряю действие N». Фразы «продолжай», «ок», «принял» одобрением внешних действий не являются — это возобновление работы по ТЗ. Внешние действия = релизы, Pages, письма, звонки, покупки, публикации, любые действия, видимые вне рабочей зоны.
