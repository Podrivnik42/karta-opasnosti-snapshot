# MS-0 — baseline мультиисточниковости боевого слоя (TZ-MULTISRC-V3-6601)

Дата снятия: **27.12.2026 ~01:20 НСК (26.12.2026 18:20 UTC)**. Кодовый baseline — `HEAD 6d1c9af` (плюс документарные записи ревью Алисы; runtime-код в MS-0 не менялся).

Источник данных: опубликованный канон Pages с cache-buster: `https://podrivnik42.github.io/karta-opasnosti-snapshot/`. Копии снятых файлов — `.tooling/baseline-multisrc/`.

## 1. Живые счётчики (baseline)

| Файл | Размер, Б | SHA-256 | Содержимое |
|---|---:|---|---|
| `snapshot.json` | 13 519 | `C90AB18DFEA46CE4590C29CF47343F45C814B4EAE5B97DC753BE883709615ED8` | 36 записей, 11 регионов |
| `snapshot_v2.json` | 55 780 | `884E8260D65255432DF036D08059C4C6E82D3B4D2C354274C2222FBCC5C60BFB` | `generated_at=2026-12-26T17:58:16.505643+00:00`; 36 events, 11 регионов, 69 r_signals |
| `r_signals.json` | 41 358 | `E343CDD85E7A7ECED2235F63D2F275CAD29114B3E460145444E35C9880DBA0E0` | 69 сигналов |
| `latest.json` | 2 578 | `7752CF9B47825E4AE7BFA9556BBB89B44E90600CB7093D8F555C1EF1F9F4E7B5` | `code=59`, `versionName=0.10.29`, без изменений |

`snapshot_v2.events` = 36: все `active`; `danger_type`: drone 36; `level`: attack 35 / warning 1; **`source_type`: aggregator 35 / official 1**; `place=null` у областных, остальные — городские.

Топ источников в боевом снапшоте: `Херсон/Запорожье оповещения (@lpr1Kherson_alarm)` 12; `Радар⚡️Россия (@radar_russia_monitor)` 10; `ЛНР/ДНР оповещения (@Lpr1LDPR_alarm)` 9; `БПЛА Россия (@bplarussiaru)` 3; `Брянск тревога (@lpr1Bryansk_alarm)` 1; `Губернатор Курской области (@gubernator_46)` 1 (единственный official).

`r_signals` (69): confidence weak 61 / confident 8; статусы: active 1, confirmed_official 26, cleared_by_source 3, expired_display 11, expired_unconfirmed 28.

> В контексте ТЗ и MAX-аудита фигурировало 38 записей / 11 регионов. На живом снимке 17:58:16Z — **36 / 11**; разница в 2 записи объясняется скользящим окном TTL/пересборкой, а не ручной правкой. Базовый факт оскудения подтверждается: official-событий в снапшоте **1 из 36**, все 21 живых `mchsNN` не дают текущих событий.

## 2. Дефекты дублей в цифрах

### 2.1 Срез приёмки, на который ссылается ТЗ

Сохранённый опубликованный снимок `.tooling/published-snapshot_v2.json`: `generated_at=2026-12-26T08:00:01.696151+00:00`, **47 событий, 14 регионов** (aggregator 46 / official 1; drone 43 / missile 4).

- Старый ключ `(region, danger_type, activated_at, place)` даёт **0** групп-дублей: текущий `dedup()` в `mchs_connector.py` уже схлопывает совпадение по точной строке `activated_at`.
- Группировка по `(region, danger_type, place)` даёт **13 групп повторов, 19 лишних строк** (excess = сумма `count-1`).
- Названные в ТЗ/приёмке дефекты — **8 групп, 9 лишних строк**:
  - **Пермский край (`RU-PER`, drone, place=null): ×3** — `09:02:47`, `09:04:22`, `10:46:18`; источники `radarrussiia`, `radar_ru_russiaa`, `radar_plus_bpla`; лишних 2;
  - **Запорожская (`RU-ZAP`, drone): 3 пары ×2** — `Мелитополь`, `Новобогдановка`, `Терпенье`; каждая пара `10:03:29` (lpr1Kherson) и `10:04:06` (radar_russia_monitor); лишних 3;
  - **Херсонская (`RU-KHER`, drone): 4 пары ×2** — `Новоалексеевка` (`10:36:09` / `10:40:35`), `Рыково` (`10:36:09` / `10:40:35`), `Скадовск` (`10:26:58` / `10:30:40`), `Чаплынка` (`10:24:09` / `10:24:50`); лишних 4.
- Остальные 5 групп того же среза (лишних 10 строк): Воронежская ×5, Курская ×4, Астраханская ×2, Липецкая ×2, Удмуртия ×2.
- Для ориентира: новый минутный квант без окна дал бы на этом срезе 3 группы/3 лишних; окно 120 с (черновая оценка) — 9 групп/10 лишних. Это подтверждает, что фикс должен работать по кванту/окну, а не только по точной секунде.

### 2.2 Другие сохранённые срезы и текущее состояние

| Срез (UTC) | events / регионов | старый exact-ключ | групп по `(region,type,place)` / лишних |
|---|---:|---:|---:|
| `2026-12-26T08:00:01Z` published | 47 / 14 | 0 / 0 | 13 / 19 |
| `2026-12-26T08:07:46Z` hygiene | 51 / 14 | 0 / 0 | 13 / 23 |
| `2026-12-26T08:13:19Z` final-live | 47 / 14 | 0 / 0 | 10 / 19 |
| `2026-12-26T17:58:16Z` **текущий baseline** | **36 / 11** | **0 / 0** | **7 / 7** |

Текущий baseline (36 событий) детально: 7 групп по `(region,type,place)` с повторами — `RU-KDA` ×2, `RU-LNR` place=null ×2, `RU-LNR` `Белокуракино` ×2, `Марковка` ×2, `Новопсков` ×2, `Старобельск` ×2, `RU-VOR` ×2. Большинство этих пар разнесены по времени более чем на 120 с (например, Белокуракино 20:54:18/20:57:11; Воронеж 20:46:15/20:54:24) и по решению Алисы не должны автоматически схлопываться. Предварительная оценка по утверждённому правилу:

- квант минуты без 120-секундного окна: **0** групп/0 лишних;
- скользящее окно 120 с внутри `(region,type,place)`: **2 пары, 2 лишних** — `RU-LNR/drone/place=null` `20:47:10` + `20:48:26`; `RU-LNR/drone/Марковка` `20:54:17` + `20:55:03`.

Отдельно: 31 запись в 6 группах по `(region,danger_type)` без учёта `place` — это в основном разные НП; по решению Алисы они **не** считаются дублями и не должны схлопываться. `place` входит в ключ: без-place мержится только с без-place.

## 3. Инвентаризация кода и конфигов (точки будущих изменений)

- `mchs_connector.py`:
  - `CHANNELS_SPECIAL` — 18 особых Telegram-каналов (строки 66–97), включая уже присутствующие `gusev_36`, `tularegion71`, `lpr1Bryansk_alarm`;
  - `_build_alive_mchs()` — 21 живой `mchsNN` (строки 348–353); `build_candidates()` = 21 + 18 = **39** кандидатов (строки 356–360);
  - `scan_channel()` — `source_type = official` для `mchs*` и `cfg.source_type=="official"`, иначе `aggregator` (строки 603–606);
  - `source_priority()` — эвристика по подстрокам имени (`мчс`, `оперштаб`, `губернатор`, `тревога`, `область`, `радар`) (строки 622–631); это не приоритет по новому `source_type`;
  - `dedup()` — старый ключ `(region_code, danger_type, activated_at, place)` и замена лучшим по эвристике (строки 634–663);
  - `build_snapshot()` (строка 666) — сборка `snapshot.json`; официального MAX-адаптера в коннекторе нет (TODO в шапке, строки 15+);
  - `early_sources.json` / `early_filters.json` — пул раннего слоя: **11 источников, 8 enabled / 3 disabled** (`LPRalarm`, `radar_lnr`, `crimea_radar82` — disabled).
- `early_signals.py`:
  - `parse_max_html()` (строка 46) — HTML-парсер MAX для раннего community-слоя (`li.channel-posts__item`, `time[datetime]`), не боевой официальный адаптер;
  - `make_signals()` (строка 144) — связка `official` в окне 3 ч; `build_from_store()` (строки 259–280) добавляет official-ALERT из early-источников в список official и исключает их из r_signals; `official` CLI — строка 295.
- Схема боевого снапшота (`snapshot_v2.json` event): `region_code, danger_type, level, status, updated_at, activated_at, place, source, note, source_type`; `source` — строка display name, `source_type` — `official|aggregator`. APK-модель `DangerRecord` эти поля не содержит (только region/type/level/status/place/activatedAt/updatedAt) — новые поля нужно будет добавлять аддитивно и отдельно выводить в клиентах (MS-3b).
- Канонический ранний слой в APK нормализует `RU-KUR`→`RU-KRS`; в новом реестре используем канонический `RU-KRS` (в legacy early-конфиге остаётся `RU-KUR` до миграции).
- Файлы, которые MS-0 **не менял**: `mchs_connector.py`, `early_signals.py`, `early_sources.json`, `early_filters.json`, `app/src/main/assets/early_sources.json`, `snapshot*.json`, `r_signals.json`, панель/APK. MS-0 — только снятие baseline и отчёт.

## 4. Что из этого следует для MS-1…MS-3

- MS-1: реестр должен уметь `official/community` и `primary/control`, хранить legacy-поля отдельно и фиксировать частоту 60/120/21600; см. `source_registry.json` и отчёт `reports/multisrc-ms01-summary.md`.
- MS-3: фикс нужен не только по exact `activated_at`: тест-кейсы должны включать срез 08:00:01Z (Пермь ×3, Запорожье 3 пары, Херсон 4 пары) и границы кванта/окна; ключ включает `place` (без-place отдельно), official > community, community-запись не удаляется при official.
- MS-2: в `mchs_connector.py` нет официального MAX-парсера; `early_signals.parse_max_html` — только ранний community-парсер, его нельзя считать готовым боевым адаптером без фикстур/ручной верификации.
- MS-4/5: текущий боевой пул уже содержит `tularegion71`, `gusev_36`, `lpr1Bryansk_alarm`, но все они сейчас `aggregator`; `radarrussiia` и `radar_plus_bpla` сейчас в боевом снапшоте, хотя по решению владельца должны стать только control. Это предмет проводки реестра в последующих подшагах, не MS-0/MS-1.
