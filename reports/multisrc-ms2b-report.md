# ОТЧЁТ №1 · MS-2b — MAX-адаптер коннектора

Дата: 27.12.2026. Основание: задача MS-2b + ночной предодобренный блок. APK не менялся, сборки нет, дедуп (MS-3) не выполнялся, публикуемый снапшот/пуш не трогались.

## Что сделано (файлы)

- **`max_adapter.py`** (новый) — публичный MAX HTML-адаптер: GET без cookies/API-ключей; direct-страницы через `Python-urllib/3.13`, `/join/*` — через мобильный UA; `parse_max_posts` по `li.channel-posts__item` / `a[href]` / `p.channel-post__content` / `time[datetime]`; ISO → aware UTC; `post_id` = href поста (идемпотентность); пустая/битая разметка → `[]`; `MaxPostRing` на 200 постов; `fetch_max_html` с backoff 1/2/4 с на 429/5xx/сеть; `MaxRequestStats`.
- **`mchs_connector.py`** — `_build_max_official_channels()` читает `source_registry.json` и добавляет в `build_candidates()` включённые `network=max`, `role=official`, `enabled=true`, `layers=[battle]`; `scan_channel` для MAX идёт через `max_adapter` (GET без cookies), кольцо постов на канал (`_MAX_RINGS`, 200), далее существующие `parse_post`/`consolidate`; источник получает `source_type=official`.
- **`early_signals.py`** — `parse_max_html` делегирован `max_adapter.parse_max_posts`; `fetch_public` выбирает UA адаптера для `max.ru`; `build_from_store` различает `role=official` (боевой поток) и `role=primary` при `source_type=official` (районная сеть → ранний `r_signals`). Существующие backoff, кольцо 200 и лог R-SIGNAL не изменялись.
- **`source_registry.json`** — `enabled=true` ровно у 11 каналов ниже; role/trust_score не менялись. LPRalarm join-каналы остались `enabled=false`; в их notes добавлено «не включается в сбор — join-лендинг без публичных постов; карта источников до MS-5/фазы 2».
- **`early_sources.json`** — добавлены 7 районных MAX (`parser=max_html`, `source_type=official`, `role=primary`, `enabled=true`); пул: 18 записей, 15 enabled / 3 disabled; верхний `poll_seconds=60` сохранён; TG-записи не менялись.
- **`tests/test_max_adapter.py`** (новый), **`tests/test_early_signals.py`**, **`tests/test_source_registry.py`** — тесты адаптера/планировщика/интеграции/реестра.
- **`fixtures/max-connector/`** — реальные GET-снапшоты (не синтетика): `official_id5027285419_gos.html`, `official_id3328480152_gos.html`, `official_opovspb.html`, `district_info_bpla_borisovka.html`, `empty_info_bpla_volokonovka.html`.

## Включённые каналы (11; enabled=true в реестре)

### Официальные РСЧС MAX — боевой поток, `role=official`, `source_type=official`, `layers=[battle]` (4)

`id5027285419_gos` (РСЧС Московская область), `id3328480152_gos` (РСЧС Владимирская область), `opovspb` (ОПОВЕЩЕНИЕ населения Санкт-Петербурга), `id2721208619_gos2` (РСЧС Хабаровский край).

### Районная сеть Белгородской области — ранний слой, `role=primary`, `source_type=official`, `layers=[early]` (7)

`info_bpla_borisovka`, `info_bpla_grayvoron`, `CHUrazovo`, `p_volokonovka`, `info_bpla_yaruga_rakitnoe`, `Info_bpla_Shebekino`, `info_bpla_volokonovka`.

Не включены: 10 LPRalarm join-каналов, агрегаторы `vrv_radar`/`locatorru_max` (control, disabled), а также остальной реестр. `role`, `trust_score` у включённых не менялись (official 70; районные primary 70; LPRalarm 80 остались disabled).

## Тесты

- `python -m unittest discover -s tests -v` → **Ran 46 tests, OK, EXIT 0** (`.tooling/ms2-tests.log`).
- В `test_max_adapter.py` 11 тестов: реальные фикстуры (ISO UTC, post_id href, идемпотентность), ISO-таймстампы (+03:00/Z/naive), mobile UA для join vs Python UA для direct, битая разметка → `[]`, кольцо 200/дедуп, backoff 429→success со статистикой, скользящее окно 2 каналов + латентность 20 с + изоляция ошибки канала, бюджет 11×60 (660/час, 0.1833/с), согласованность enabled/реестра/коннектора, реальный official fixture → `parse_post`/`consolidate` (missile active, cancel), реальный district fixture → ранний `r_signals` (missile, cleared_by_source).
- `test_early_signals.py`: пул 15 enabled / 3 disabled (18), старые TG-тесты зелёные.
- `source_registry.py` → `OK sources=78 official=29 primary=29 aggregator=14 control=6 trust_scored=78`, EXIT 0.

## Живой прогон (реальные страницы, без публикации)

Окно: **2026-12-27 04:37:37Z** (11:37 НСК). Скрипт `.tooling/ms2_live_run.py`; вывод только в `.tooling/ms2-live/` (корневые `snapshot.json`/`snapshot_v2.json` не изменялись).

- **11 GET** (4 official через `mchs_connector.scan_channel` + 7 district через `early_signals.collect_source`): **11×200, 0×429, 0×5xx, 0 сетевых ошибок**, 284 305 Б, 2.844 с.
- Official: по 10 постов на канал (всего **40 постов**), сырых `parse_post`-событий **7** (все у `id3328480152_gos`: ракетная/беспилотная опасность и отбои); после `consolidate` и TTL **активных записей 0** — посты в живом окне уже старее 120 мин (последние отбои 26.12 ~06:03 UTC). Это честный результат прогона, а не ошибка парсера.
- District: в store записано **69 постов** (9+10+10+10+10+10+10); `build_from_store` → **8 r_signals** (2 confident, 6 weak; 3 `cleared_by_source`, 5 `expired_unconfirmed`, 0 active на момент 04:37Z). Отбой/истечение TTL не скрываются.
- Артефакты: `.tooling/ms2-live/run_summary.json`, `official_report.json`, `official_snapshot.json` (0 записей), `r_signals_max.json` (8), `early-store/`; лог `.tooling/ms2-live-run.log`.

## Вывод по LPRalarm join-каналам (п.3)

- **Проверено:** публичный join-лендинг с мобильным UA отвечает 200 и показывает имя/аватар канала, но **0 постов**; SvelteKit `__data.json` join-ссылки содержит только `linkInfo`/`channel.title`/`canonical`, без posts; прямые slug-варианты без токена дают общую заглавную MAX или 404. Получить посты join-канала публичным GET без cookies/вступления — **не удалось**.
- Следовательно, 10 LPRalarm-каналов **НЕ включаются в сбор** (`enabled=false`), остаются в реестре со статусом «живой, пуст (join)» как **«карта источников»** до решения в MS-5/фазе 2. События их территорий поступают через другие источники. В адаптере мобильный UA для join поддержан (на будущее), но в рантайм-цикл эти каналы не входят.

## Границы

APK/ресурсы Android не менялись; `snapshot.json`/`snapshot_v2.json`/`latest.json` не публиковались; push не выполнялся; MS-3-дедуп не начинался. **ОЖИДАНИЕ ОДОБРЕНИЯ:** публикация/пуш прод-снапшота с включёнными MAX-каналами → внешнее обновление; без отдельной команды владельца не выполняется.
