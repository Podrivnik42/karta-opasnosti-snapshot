# MS-3a — corroboration в snapshot_v2 (локальный прогон; публикация не выполнялась)

Дата: 27.12.2026. Одна задача — один отчёт. APK/Android не менялись; MS-3b и клиентская часть не начинались; push/Pages не выполнялись. `snapshot.json` legacy-контракт сохранён без нового поля.

## Изменённые файлы

- **`corroboration.py`** — добавлены `roles_lookup(registry)` (id / display_name / aliases / legacy → role) и `resolve_role(source, lookup)`: явный `role` → реестр → fallback по `source_type` (`official` → official). Существующие `corroborate`/валидаторы не менялись.
- **`mchs_connector.py`** — `dedup(items, role_lookup=...)` сохраняет прежний выбор лучшего источника/ключ/сортировку, но собирает роли **всех** участников группы и добавляет `corroboration`; `build_snapshot` загружает роли из `source_registry.json`, пишет `snapshot.json` **без** corroboration (legacy), а `snapshot_v2.events` — с corroboration и всеми прежними полями. `official`-события с corroboration передаются в early-связку. Ранний store теперь workspace-local `.early-store-tmp` (фикс Windows cleanup, чтобы слой 2 не терял snapshot_v2).
- **`early_signals.py`** — `extract` добавляет роль источника; `make_signals` считает `corroboration` по `source_ids`/ролям; при официальной связке (region/type в окне 3 ч) объединяет роли официального события (его `corroboration.types` как вход, fallback official по `source_type`). `confirmations`/`confidence`/статусы и TTL 15 мин / окно 3 ч **не изменены**. `build_from_store` передаёт роли реестра.
- **`tests/test_corroboration_pipeline.py`** (новый, 4 теста) — гетерогенные роли, эхо, official+control, weak, явный role/official fallback, early-связка и счётчики/TTL, legacy vs v2 + валидатор.
- **`.tooling/ms3a_live_run.py`, `.tooling/ms3a_annotate_baseline.py`** — воспроизводимые локальные прогоны; результаты в `.tooling/ms3a-live/` и `.tooling/ms3a/`.

## Что подключено

1. Для каждого `snapshot_v2.events[]` добавлен ровно объект:
   `"corroboration": {"types": [...], "strength": "strong|weak|none"}`.
   `types` — уникальные роли (в порядке `official`, `primary`, `aggregator`, `control`), эхо одной роли не увеличивает strength.
2. Официальный `source_type=official` при отсутствии явной роли даёт вклад `official`; явная роль district MAX (`role=primary`, `source_type=official`) сохраняется как `primary` по И-5.
3. `snapshot_v2.events` сохраняют все прежние поля (`region_code`, `danger_type`, `level`, `status`, `updated_at`, `activated_at`, `place`, `source`, `note`, `source_type`) и получают только дополнительное `corroboration`; `snapshot.json` — прежний массив без `corroboration`.
4. В `r_signals` также добавлен `corroboration` (это ранние сигналы, не `events`): базовые роли из `source_ids`; при `confirmed_official` учитывается официальный вклад/типы `corroboration` связанного official-события. Старые поля и счётчики `confirmations`/`confidence` сохранены; TTL 15 мин / 3 ч не расширялись.

## Тесты

`python -m unittest discover -s tests -v` → **Ran 50 tests, OK, EXIT 0** (`.tooling/ms3a-tests.log`).

Новые проверки MS-3a:

- `dedup` с `role_lookup`: official + primary → `{"types":["official","primary"],"strength":"strong"}`; два primary (эхо) → `["primary"]`, `none`; official + control → `["official","control"]`, `strong`; primary + aggregator → `weak`.
- Сравнение с `dedup` без ролей: прежние поля/выбор представителя/количество не изменились; у legacy-события нет `corroboration`.
- Явный `role=control` при `source_type=official` имеет приоритет; неизвестный official `source_type` → official; district MAX `info_bpla_borisovka` остаётся primary при `source_type=official`.
- Early: 2 primary-источника → `confirmations=2`, `confidence=confident`, corroboration `none` (счётчики прежние, эхо не усиливает). Primary + official-связка через 20 мин → `confirmed_official`, `delay_minutes=20`, `confirmations=1`, `confidence=weak`, corroboration `official+primary=strong`; `display_until=first+15m`, `link_until=first+3h`. Официальный пост за пределами 3 ч не связывается; `official` с corroboration `official+control` передаёт control как вход связки.
- `build_snapshot` на мок-скане: `snapshot.json` без corroboration, `snapshot_v2.events` с corroboration и прежними полями; `validate_snapshot_v2` → `[]`.

## Живой локальный прогон

Окно: **2026-12-27 04:50:55Z** (11:50 НСК). `.tooling/ms3a-live/`: `snapshot.json` (4 Б, `[]` legacy), `snapshot_v2.json` (6 099 Б), `r_signals.json` (6 058 Б), `run_summary.json`, `official_report.json`, `early-store/`; лог `.tooling/ms3a-live-run.log`.

- Живой прогон выполнен по 11 включённым MAX-каналам (4 official + 7 district); TG-источники в этой сессии недоступны (t.me timeout), поэтому полный live-обход TG не заявляется.
- Official: 40 постов, сырых `parse_post`-событий 7 (у `id3328480152_gos`), после TTL/consolidate **активных боевых событий 0**; `events` пуст. District: 69 постов в store → **8 r_signals** (2 confident, 6 weak; 3 cleared_by_source, 5 expired_unconfirmed, 0 active).
- **Распределение strength живого MAX-прогона:** `events`: strong 0, weak 0, none 0 (0 событий); `r_signals`: strong 0, weak 0, none 8 (все `types=["primary"]`).
- `validate_snapshot_v2(snapshot_v2)` → **[]** (0 ошибок); все 8 r_signals имеют валидный corroboration → 0 ошибок; `legacy_has_corroboration=false`.

### Дополнительный контроль на последнем полном baseline

Чтобы проверить непустое распределение на реальных данных, тем же кодом пересчитан `.tooling/baseline-multisrc/snapshot_v2.json` (`generated_at=2026-12-26T17:58:16Z`; 36 events / 69 r_signals) → `.tooling/ms3a/baseline-annotated-snapshot_v2.json`:

- **events:** `none` **36** (primary 22, aggregator 13, official 1), strong 0, weak 0 — у каждого события один источник.
- **r_signals:** `strong` **34** (`official+primary`), `none` **35** (`primary`), weak 0; счётчики/статусы прежние.
- `validate_snapshot_v2` → **[]**. Это контрольный пересчёт baseline, а не публикация; живой MAX-прогон выше — отдельный факт.

## Границы (до публикации)

APK, Android-ресурсы и клиентские парсеры не менялись. На момент локального прогона корневые `snapshot.json`/`snapshot_v2.json`/`r_signals.json`/`latest.json` не обновлялись; push на GitHub/Pages не выполнялся; MS-3b (клиент) и последующие шаги не начинались.

## Публикация по одобрению владельца — выполнена 27.12.2026 ~12:22 НСК (05:22 UTC)

Основание: явное одобрение владельца **«да, одобряю публикацию snapshot_v2 с corroboration»**.

- В remote `main` отправлен runtime-коммит **`61149a4c379483780ed4387ebbcbcc2d4cc0409b`** (`publish(ms3a): enable MAX sources and attach role-based corroboration to snapshot_v2`): `corroboration.py`, `max_adapter.py`, `early_signals.py`, `mchs_connector.py`, `source_registry.json`, `early_sources.json`; существующие данные и workflow `.github/workflows/update.yml` сохранены.
- Штатный `update-snapshot` запущен через `workflow_dispatch` (manifest_only=false): run **52061950095** → **success** (created 05:19:25Z, updated 05:21:18Z, head `61149a4…`); job `update` success, `python mchs_connector.py --out snapshot.json` + auto-commit success.
- Auto-commit GitHub Actions: **`d28a71c244a62bdbcef64dd5527a878b206b7bf2`** — `update snapshot` (27.12.2026 05:21:14Z).
- Pages deployment: run **52062148494** → **success** (created 05:21:17Z, updated 05:22:06Z, head `d28a71…`); build/deploy job success.

### Проверка публичного Pages (GET с cache-buster)

| Файл Pages | Байт | SHA-256 | Проверка |
|---|---:|---|---|
| `snapshot_v2.json` | **56 358** | `a346e6a01c40635e553eb6f10f037ce945d57df566906b27f321e8f3573e3c04` | `generated_at=2026-12-27T05:21:14.022177+00:00`; 3 events, 80 r_signals; `validate_snapshot_v2` → **[]**; corroboration есть у всех 3 events и всех 80 r_signals |
| `snapshot.json` (legacy) | 1 130 | `f687cfd8185c699c7ccfcda504e9cb77abacb529e2d02d6e21bbd07db6b78def` | 3 events; **corroboration отсутствует** — legacy-контракт сохранён |
| `r_signals.json` | 54 775 | `ce330ea75c6052fb90eee85bc9a053c27529bfdfe2a8cc784df035f010828efd` | 80 r_signals; у всех есть corroboration |
| `latest.json` | 3 141 | `821301ec965b5e70f69d8af0cdd3ed93ab008a2b442c80c77a13f44184f15148` | не изменился: code=64, v0.10.34, SHA APK `ca9fd2f0…1b3a` |

**Распределение strength опубликованного snapshot_v2 (05:21:14Z):**

| Массив | strong | weak | none | types |
|---|---:|---:|---:|---|
| `events` (3) | 0 | 0 | **3** | `["aggregator"]` ×3 (все RU-KDA, drone) |
| `r_signals` (80) | 0 | 0 | **80** | `["primary"]` ×80; 1 expired_display, 6 cleared_by_source, 73 expired_unconfirmed |

Публичный URL: https://podrivnik42.github.io/karta-opasnosti-snapshot/snapshot_v2.json (проверен GET 200; SHA совпал с main auto-commit `d28a71…`). APK и `latest.json` не менялись; публикация выполнена штатным workflow, без ручной подмены файлов. MS-3b и дедуп-клиент не начинались.
