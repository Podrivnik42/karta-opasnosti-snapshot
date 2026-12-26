# Сводный отчёт MS-0 + MS-1 — `TZ-MULTISRC-V3-6601`

Дата: 27.12.2026 ~01:25 НСК. Статус: **MS-0 и MS-1 выполнены; MS-2 не начат** (ждём отдельной команды). Реализация не выходила за baseline/реестр: `mchs_connector.py`, `early_signals.py`, `early_sources.json`, снапшоты, APK и панель не изменялись.

## Решения ревью Алисы (зафиксированы в дневнике)

- Ключ дедупа: `(region, danger_type, place если есть, квант ≤60 с)`; окно 120 с; разные НП не схлопываются; без-place мержится только с без-place.
- `lpr1_Bryansk_alarm = community`, также включается в ранний слой (`early_sources.json`); `lpr1_Belgorod_alarm`-подобное поведение приемлемо.
- «Подтверждено N источниками» — в этом же цикле: 3a — сервер (`sources_count` + список в `snapshot_v2`), 3b — клиент; релиз после обеих частей.
- Латентность ≤3 мин — до публикации в боевом снапшоте, не до клиента.
- MAX-каналы — поимённо волнами 10–15, ручная верификация, отчёт с первым наблюдаемым постом.
- Community в боевой ленте — обычные с пометкой источника; при official того же ключа community-запись не удаляется, получает бейдж «подтверждено официально» и список источников.
- План принят, порядок MS-0 → MS-8 утверждён; массовое включение MAX только после MS-3a. Разрешены MS-0 и MS-1.

## MS-0 — baseline (подробно: `reports/multisrc-baseline.md`)

Снято с опубликованного Pages по cache-buster; файлы-срезы — `.tooling/baseline-multisrc/`.

| Показатель | Значение |
|---|---|
| `snapshot_v2.generated_at` | 2026-12-26T17:58:16.505643+00:00 |
| `snapshot.json` / `snapshot_v2` events | **36 / 11 регионов** |
| Размеры и SHA | snapshot 13 519 Б `C90AB18D…`; snapshot_v2 55 780 Б `884E8260…`; r_signals 41 358 Б `E343CDD8…` |
| Типы/уровни боевого слоя | drone 36; attack 35 / warning 1; все active |
| `source_type` событий | **aggregator 35 / official 1** |
| `r_signals` | 69: weak 61 / confident 8; active 1, confirmed_official 26, cleared_by_source 3, expired_display 11, expired_unconfirmed 28 |
| Коннектор сейчас | 39 кандидатов: 21 `mchsNN` + 18 special; `mchs*` и `gubernator_46` — official, остальные — aggregator |
| Ранний пул сейчас | 11 источников, 8 enabled / 3 disabled (`LPRalarm`, `radar_lnr`, `crimea_radar82`) |

> В ТЗ/аудите было 38/11; живой снимок 17:58Z — 36/11 (скользящее окно TTL). Оскудение official подтверждено: **1 official-событие из 36**.

### Дефекты дублей в цифрах

Срез приёмки `.tooling/published-snapshot_v2.json` (`2026-12-26T08:00:01.696151+00:00`, **47 событий / 14 регионов**):

- старый exact-ключ `(region,type,activated_at,place)`: **0 дублей** (поэтому фикс по точной секунде не помогает);
- группировка `(region,type,place)`: **13 групп, 19 лишних строк** (`excess = count-1`);
- названные в ТЗ: **8 групп, 9 лишних строк** — Пермский край `×3` (09:02:47, 09:04:22, 10:46:18; лишних 2); Запорожская — 3 пары×2 `Мелитополь/Новобогдановка/Терпенье` (10:03:29 / 10:04:06; лишних 3); Херсонская — 4 пары×2 `Новоалексеевка/Рыково/Скадовск/Чаплынка` (пары 10:36:09/10:40:35, 10:26:58/10:30:40, 10:24:09/10:24:50; лишних 4);
- остальные 5 групп (лишних 10): Воронеж ×5, Курск ×4, Астрахань ×2, Липецк ×2, Удмуртия ×2;
- ещё сохранённые срезы: 08:07:46Z (51 событие) — 13 групп/23 лишних; 08:13:19Z (47) — 10/19.

Текущий baseline 17:58:16Z: old exact-ключ 0; `(region,type,place)` 7 групп/7 лишних. По утверждённому правилу: квант минуты без окна — 0; скользящее окно 120 с — **2 пары/2 лишних** (`RU-LNR/drone/без place` 20:47:10 + 20:48:26; `RU-LNR/drone/Марковка` 20:54:17 + 20:55:03). Остальные повторы разнесены >120 с и автоматически не схлопываются. 31 запись в 6 группах `(region,type)` без `place` — это разные НП, не дубли.

### Инвентаризация (кратко)

- `mchs_connector.py`: `CHANNELS_SPECIAL` 18 + `_build_alive_mchs()` 21 = 39; `scan_channel()` строки 603–606 — official для `mchs*` и cfg `official`, иначе aggregator; `source_priority()` 622–631 — эвристика по имени; `dedup()` 634–663 — старый exact-ключ; `build_snapshot()` 666; официального MAX-адаптера нет (TODO в шапке).
- `early_signals.py`: `parse_max_html()` 46 — только community-ранний MAX HTML; `make_signals()` 144 — связка official в окне 3 ч; `build_from_store()` 259–280; official CLI 295.
- Схема snapshot_v2 event: `region_code,danger_type,level,status,updated_at,activated_at,place,source,note,source_type`; APK `DangerRecord` не содержит source/source_type — новые поля добавлять аддитивно (MS-3b).
- `RU-KUR` в старом early-конфиге → канонический `RU-KRS` в реестре (в APK уже есть нормализация).

## MS-1 — реестр источников

Файлы:

- **`source_registry.json`** — единый канонический реестр (53 записи);
- **`source_registry.py`** — валидатор (stdlib), CLI `python source_registry.py` → `OK sources=53 primary=46 control=7`;
- **`tests/test_source_registry.py`** — 14 тестов (уникальность id/url, роли/слои, poll-политика, покрытие legacy-конфигов, негативные кейсы);
- `.tooling/build_source_registry.py` — сборка реестра из `mchs_connector.build_candidates()` и `early_sources.json`.

Состав реестра:

| Разрез | Значения |
|---|---|
| всего / роль | **53** = primary **46** + control **7** |
| source_type | official **25**, community **28** |
| сеть | tg **47**, web **4**, max **2** |
| слои | battle-only **34**, early-only **9**, battle+early **3**, control **7** |
| enabled | 50 enabled / 3 disabled (`LPRalarm`, `radar_lnr`, `crimea_radar82`) |

Ключевые классификации:

- **Первая волна:** `tularegion71` — official/60 с; `gusev_36` — official/60 с; `gubernator_46` — official/60 с (battle+early); `lpr1Bryansk_alarm` — **community/120 с**, layers battle+early. Фактический id канала после переименования — `lpr1Bryansk_alarm` (без подчёркивания после lpr1); запрошенное имя `lpr1_Bryansk_alarm` сохранено как `aliases`. Старый `lpr1_bryansk_alarm` сеть объявила не относящимся к ресурсу (комментарий в `mchs_connector.py`).
- **`operativno31`** — target official/60 с (оперштаб по TZ 2.1; в текущем runtime был aggregator, в early-конфиге без source_type). Это изменение только в реестре; проводка — позже.
- **Control-only (7):** `radarrussiia`, `radar_plus_bpla` (оба сейчас ошибочно в боевом runtime-снапшоте — вывод в MS-3/MS-5), `locatorru` (новый), веб-платформы `bplarussia_web`, `maxln_web`, `bplaalert_web`, `bpla911_web`. Все control: `role=control`, `layers=["control"]`, poll 21600 с, `source_type=community`, в боевую FIFO не входят. `bpla911_web` включён как контрольная платформа из TZ 1.3 (бот `@BPLA911bot` не используется).
- Остальные действующие radar/bpla Telegram-каналы (`radar_russia_monitor`, `bplarussiaru`, `radar_ru_russiaa`, `radar_moscoww`, `radar_peterburg`, `radar_rostovv`, `radar_bryanskk`, `radar_ru_smolensk`, `radarb31`) — community primary (в текущем runtime aggregator; цель — community) — 9 шт.; плюс `lpr1Bryansk_alarm`, `Lpr1LDPR_alarm`, `lpr1Kherson_alarm` — community primary.
- Ранний слой: 9 early-only community + 3 общих (`operativno31`, `gubernator_46`, `lpr1Bryansk_alarm`); disabled-эшелон сохранён 3/3, MAX-эквиваленты `LPRalarm`/`crimea_radar82` пока disabled (MS-4 проверит отдельно).

## Совместимость со старыми полями

- **Runtime не мигрировал:** `mchs_connector.py`, `early_signals.py`, `early_sources.json`, `app/src/main/assets/early_sources.json`, `snapshot*.json`, `r_signals.json`, APK/панель не изменялись. Старые потребители продолжают работать как раньше.
- В каждом registry-entry сохранён блок `legacy`: для боевого коннектора — `battle_source` (старая строка `source`) и `battle_source_type` (`official|aggregator`); для раннего пула — `early_label` и `early_source_type`. Проверено тестами: все 39 текущих кандидатов коннектора и все 11 текущих early-источников присутствуют в реестре.
- Правило будущего экспорта: старые поля `source` (строка), `source_type` и `place` не переименовываются и не удаляются; `display_name` реестра = старая строка `source`; новые `sources_count` и `sources` (по ревью Алисы) добавляются в `snapshot_v2` аддитивно. Сегодняшний APK-парсер игнорирует неизвестные поля (`ignoreUnknownKeys=true`), панель v02.4 читает `event.source` и early `source_type` — реестр их не меняет.
- Старый `aggregator` не теряется: он остаётся в `legacy.battle_source_type`; в новой модели ему соответствуют `source_type=community` для primary и `role=control` для контрольных. `official` остаётся `official`. `source_type` в реестре — только `official|community`; `role` — `primary|control`.
- Ранний слой сохраняет старую строку `early_label` и отсутствие source_type как `null` в legacy; классификация реестра `community` добавляет её как новую целевую, без правки старого JSON до соответствующего подшага. `RU-KUR`→`RU-KRS` — только канонизация реестра, старый `early_sources.json` не тронут.

## Проверки и коммиты

- `python source_registry.py` → `OK sources=53 primary=46 control=7`, EXIT 0.
- `python -m unittest discover -s tests` → **24 теста, OK** (14 новых `test_source_registry` + 10 существующих `test_early_signals`), EXIT 0.
- Изменён только новый слой реестра/документация; существующие runtime-файлы не менялись.

Коммиты: `docs(multisrc): record Alice review decisions` (дневник/HANDOFF) → `docs(multisrc): MS-0 baseline ...` → `feat(multisrc): MS-1 source registry ...` → отчётный коммит (см. git log).

## Открытые пункты для Алисы / следующего шага

1. Подтвердить включение `bpla911_web` в control-реестр (TZ 1.3 его называет, TZ 2.5 перечисляет три веб-API; в реестре он только control, не источник событий).
2. Подтвердить, что `operativno31` в целевом реестре `official` (по TZ 2.1 оперштаб), хотя в текущем runtime/early-конфиге он ещё не official; это будет учитываться при проводке.
3. MS-2 (MAX-адаптер) не начат — жду отдельной команды.

## Токены

DSH `tokenUsage`, снимок seq 3060 (turn=7, steps=446): uncached input **5 591 360** + cache read **204 811 008** + output **473 049** + cache write 0 = **210 875 417** за сессию №2 (накопленно).
