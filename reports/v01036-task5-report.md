# ОТЧЁТ №5 · v0.10.36 · Д-7 — TTL ранних регионов 120 минут и переход в красный

Дата: 27.12.2026. Сборка APK не запускалась.

## Реализация

- **Сервер:** `early_signals.py` `TTL_DISPLAY = timedelta(minutes=120)` (было 15); при `now >= display_until` активный сигнал переходит в **`expired_unconfirmed`** (раньше — `expired_display`). `LINK_WINDOW = timedelta(hours=3)` не изменён; `cleared_by_source` по-прежнему снимает сигнал до TTL. Обновлён серверный тест.
- **Клиент:** `EARLY_NOTIFICATION_TTL_MS = 15 минут` не изменён (плашки/уведомления ленты живут 15 мин); добавлен **`EARLY_MAP_TTL_MS = 120 минут`**, `EarlySignal.mapExpiresAt = maxOf(displayUntil, activatedAt + 120 мин)` (не менее серверного `display_until`, раннее исчезновение исключено). `EarlySignalMonitor.advance` больше не переводит ACTIVE в `expired_display` на 15-й минуте; при достижении `mapExpiresAt` → **`EXPIRED_UNCONFIRMED`**. `EarlySignalParser.DISPLAY_TTL_MS = 120 минут`; отсутствие статуса в старом снапшоте трактуется по новому TTL.
- **Карта:** `earlySignalVisibleOnMap(signal, now)` — ACTIVE и `now < mapExpiresAt`; `earlyYellowRegionCodes(signals, enabled, now, activeRegionCodes)` исключает регионы с активным боевым событием (не дублирует жёлтый под красным). `DangerScreen` строит `earlyYellowRegionCodes` из `state.earlySignals` и нового 120-минутного окна, а не из 15-минутных `earlyNotifications`; выключенный слой по-прежнему скрывает жёлтые регионы.
- **Подтверждение → красный:** `earlyConfirmedRegionCodes` (статус `CONFIRMED_OFFICIAL`) добавляется в `activeRegionCodes` → регион рисуется красной боевой палитрой, не жёлтой; `earlyYellowRegionCodes` содержит только ACTIVE. `earlyNotificationVisible` для CONFIRMED_OFFICIAL и бейдж «подтверждено» сохранены; при активном официальном событии того же региона ранний слой под ним визуально не дублируется.
- **Уведомления ленты** (15 минут) не изменены: `EARLY_NOTIFICATION_TTL_MS=15*60_000`, `earlyNotificationVisible` и `earlyVisibleNotifications` оставлены; изменился только TTL карты/статуса.
- Серверные тесты `tests.test_early_signals` и `tests.test_corroboration_pipeline` — 14 тестов OK (`.tooling/v01036-python-early-tests.log`).

## Тесты

- `EarlyNotificationTtlTest`: обновлён `notificationTtlIs15MinutesAndMapTtlIs120Minutes` (15 мин — уведомление/бейдж, карта жёлтая до 119:59, на 120 → `EXPIRED_UNCONFIRMED`); московский offset-тест переведён на 120-минутный TTL; добавлен `confirmedSignalIsRedNotYellowAndActiveOfficialRegionHasNoDuplicateYellow` (жёлтый только ACTIVE, confirmed → red-список, под активным официальным не дублируется, 15/120/3ч константы).
- `EarlySignalMonitorTest`: `mapTtl120MinutesAndLinkWindow3HoursAreIndependent` (15 мин не меняет статус, 120 → expired_unconfirmed, link 3ч не меняется); `lateOfficialEventLinksSignalAfterDisplayExpiryWithDelayMinutes` обновлён (после 15 мин статус ещё ACTIVE; связка в окне 3ч работает).
- `EarlyLayerVisibilityTest`/`EarlyNotificationLogTest` — существующие 15-минутные уведомления продолжают проходить.
- Итог: 336 тестов (81 data + 255 UI), 0 failures/errors + 14 Python-тестов OK.

## Изменённые файлы задачи 5

- `early_signals.py`, `tests/test_early_signals.py`
- `data/src/main/java/ru/kartaopasnosti/data/model/EarlySignalModels.kt`
- `data/src/main/java/ru/kartaopasnosti/data/early/EarlySignalMonitor.kt`
- `data/src/main/java/ru/kartaopasnosti/data/source/EarlySignalParser.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `data/src/test/java/ru/kartaopasnosti/data/early/EarlyNotificationTtlTest.kt`
- `data/src/test/java/ru/kartaopasnosti/data/early/EarlySignalMonitorTest.kt`
