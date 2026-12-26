# TZ-MULTISRC-V3 · «КОНВЕЙЕР ДОВЕРИЯ» (волна 3) — отчёт о внесении

Дата: 27.12.2026. Редакция ТЗ: 27.12.2026 04:21 (финальная). Область: только внесение ТЗ, реестр/валидатор, схемные фикстуры и тесты. **Верификация волны 3 (27 каналов + 2 control) не начиналась.** APK, runtime-коннекторы, `early_signals.py`, `mchs_connector.py`, `early_sources.json`, снапшоты продакшна и MS-2b/2c не изменялись.

## Изменённые/добавленные файлы

- `reports/tz-multi-source.md` — **создан** (в рабочей копии отсутствовал) как документ-дополнение к разделам 1.1 и 3; внесены И-1…И-7 без переписывания существующих MS-шагов. `reports/plan-multisrc-v3-6601.md` не изменялся.
- `source_registry.json` — обновлены все 53 прежние записи (`role`, `trust_score`), добавлены `nc1_airports` и `nc2_map_aggregator`; обновлены `updated_at` и `notes`. Итого **55 записей**.
- `source_registry.py` — новые допустимые роли, обязательный `trust_score` 0–100, проверки layer/poll-инвариантов для новых ролей, вывод распределения ролей в CLI.
- `corroboration.py` — **новый**: расчёт `corroboration` по ролям (`strong|weak|none`), валидатор объекта corroboration и минимальная схема `snapshot_v2`.
- `fixtures/snapshot-v2/strong_official_primary.json`, `weak_primary_aggregator.json`, `weak_control_text.json`, `none_same_role_echo.json` — **новые статичные фикстуры** snapshot_v2 с corroboration.
- `tests/test_source_registry.py` — обновлены ожидания ролей/реестра, добавлены тесты trust_score, NC-1/NC-2, отсутствия волны 3 в реестре, валидации role/trust_score.
- `tests/test_corroboration.py` — **новый**: тесты ролей strong/weak/none, эхо одной роли, валидации объекта и статичных snapshot_v2-фикстур.

## Статус реестра

`python source_registry.py` → **`OK sources=55 official=25 primary=12 aggregator=12 control=6 trust_scored=55`**, EXIT 0.

| Роль | Кол-во | Начальный trust_score |
|---|---:|---|
| `official` | 25 | 70 |
| `primary` | 12 | 9 × lpr1-сеть = 80; 3 прочих community-primary = 50 |
| `aggregator` | 12 | 11 × marketly «Радар» = 0; `locatorru` = 50 |
| `control` | 6 | 4 существующих web-control + NC-1 + NC-2 = 50 |

Распределение trust_score: **70 — 25, 80 — 9, 50 — 10, 0 — 11** (всего 55; у каждой записи `role` и `trust_score` есть).

### Как назначены роли/trust

- 25 записей `source_type=official` → `role=official`, `trust_score=70`.
- lpr1-сеть (8 lpr1-каналов + `LPRalarm`, всего 9) → `role=primary`, `trust_score=80`.
- Существующие 11 Radar/bpla-каналов сети marketly «Радар»: `radar_russia_monitor`, `bplarussiaru`, `radarrussiia`, `radar_plus_bpla`, `radar_ru_russiaa`, `radar_moscoww`, `radar_peterburg`, `radar_rostovv`, `radar_bryanskk`, `radar_ru_smolensk`, `radarb31` → `role=aggregator`, **`trust_score=0`**. Двое из них (`radarrussiia`, `radar_plus_bpla`) сохраняют `layers=["control"]` — только контроль, не генерируют события.
- `locatorru` → `role=aggregator`, `trust_score=50`; `bplarussia_web`, `maxln_web`, `bplaalert_web`, `bpla911_web` → `role=control`, `trust_score=50`.
- `BelgorodDRONE`, `radar_lnr`, `crimea_radar82` — прочие community-primary (не lpr1 и не Radar-сеть) → `role=primary`, `trust_score=50` (стартовое значение по умолчанию до первого суточного расчёта; И-4 отдельных значений для этой группы не задаёт).
- Для control/NC-источников, не перечисленных в И-4 отдельно, принят стартовый `trust_score=50` (порог контроля/агрегации ≥40).

### NC-1 и NC-2 (role=control)

- **`nc1_airports`** — «NC-1 airports — NOTAM/статусы аэропортов»; `network=web`, `url=https://www.favt.gov.ru/`, `source_type=official`, `role=control`, `trust_score=50`, `layers=["control"]`, `poll_seconds=21600`, `parser_profiles={"control":"notam_airport_status"}`, `enabled=true`. В notes: окно сопоставления **±60 мин**, только корроборация, самостоятельных событий не создаёт, парсинг — MS-5.
- **`nc2_map_aggregator`** — «NC-2 map-aggregator — gdeletit.ru»; выбран **`gdeletit.ru`** (публичная HTML-страница с JS JSON fetch-клиентом — удобнее для кванта 5 мин, чем статичные HTML-снимки), `url=https://gdeletit.ru/`, `network=web`, `source_type=community`, `role=control`, `trust_score=50`, `layers=["control"]`, `poll_seconds=21600`, `parser_profiles={"control":"map_aggregator_5min"}`, `enabled=true`. В notes: **квант 5 мин**, только корроборация, самостоятельных событий не создаёт, парсинг — MS-5.
- Оба имеют только `layers=["control"]`, в `battle`/`early` не входят; их самостоятельные события запрещены. `poll_seconds=21600` — действующая политика control в схеме; квант 5 мин/окно ±60 мин относятся к сопоставлению корроборации.

### Чего НЕ делалось

- **Верификация волны 3 не начиналась**: GET-проверок 27 каналов/2 control и записей `vrv_radar`, районной сети, официальных РСЧС-каналов в реестре нет; `info_bpla_*`, `CHUrazovo`, `p_volokonovka`, `Info_bpla_Shebekino`, `vrv_radar` и т.п. отсутствуют.
- Watchlist marketly «Радар» (~40 каналов) не добавлялся и не верифицировался.
- Runtime-проводка ролей/trust_score, суточный job, `mchs_connector.py`, `early_signals.py`, `early_sources.json`, APK — не менялись. В `snapshot_v2` продакшна corroboration пока не добавлялся; схемные тесты выполнены на статичных фикстурах.
- `reports/plan-multisrc-v3-6601.md` и существующие MS-шаги не переписывались.

## Тесты

`python -m unittest discover -s tests -v` → **Ran 33 tests in 0.087s, OK, EXIT 0** (лог `.tooling/tz-multisrc-v3-tests1.log`):

- `tests/test_source_registry.py` — **17 тестов**: валидность реестра 55 записей, обязательность `role`/`trust_score`, допустимые значения, начальные trust-значения, контрольные роли/layers, NC-1/NC-2, отсутствие волны 3, legacy-поля, негативные проверки валидатора.
- `tests/test_corroboration.py` — **6 тестов**: strong/weak/none по ролям, эхо одной роли (20 aggregator → none), official+control → strong, control+text → weak, валидатор, 4 статичные snapshot_v2-фикстуры, отклонение `sources_count`, отсутствия corroboration и неверного strength.
- `tests/test_early_signals.py` — **10 существующих тестов** — OK (не изменялись).

## Токены

DSH `tokenUsage`, снимок seq 7153 (turn=21, steps=1061): uncached input **9 746 143** + cache read **474 795 520** + output **1 000 805** + cache write 0 = **485 542 468** за сессию №2 (накопленно).
