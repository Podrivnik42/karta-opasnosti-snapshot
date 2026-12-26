# ОТЧЁТ №3 · FIX-MAP-FLIGHT-REMOVE (v0.10.33)

Дата: 27.12.2026. Маркер: **FIX-MAP-FLIGHT-REMOVE**. Версия: `versionCode 63` / `versionName "0.10.33"`. **Сборка v0.10.33 выполнена, проверки пройдены, APK установлен на a3da2329 (adb Success, INSTALL_EXIT=0); см. `reports/v01033-build-install.md`. Публикация не выполнялась.**

## Что удалено с карты

- Из `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt` полностью удалён map-слой ранних полётов, добавленный в FIX-FEED-EARLY-ANIM: параметр `earlyFlightSignals`, `earlyFlightRegions`, `flightClock`/`flightElapsed`, цикл рисования trail-кривых/силуэтов ракет и самолётов, импорты `FeedMotion`-функций (`feedMotionSpec`, `feedHorizontalProgress`, `feedTrailPoints`, `feedVerticalOffset`, `feedSlopeDegrees`), `rotate`, `earlyMotionEventId`, `earlySignalAccent`, `earlySignalBattleDangerType`.
- `DangerScreen.kt` больше не передаёт `earlyFlightSignals = earlyNotifications` в карту.
- Дополнительно удалён мёртвый слой ранних городских точек (`EarlyMapMarker`, `earlyMarkers`, `onEarlyMarkerClick`, `detectTapGestures`-обработчик и блок рисования жёлтых точек) — карта теперь для ранних отображает **только регионы**.
- **На карте нет силуэтов/траекторий/полос ни ранних, ни боевых.** `DangerMapCanvas` содержит только региональные слои: жёлтые мигающие `earlyPaths` (неподтверждённые ранние, WARNING) под красным боевым `activePaths`; подтверждённые ранние регионы добавляются в `activeRegionCodes` (красный слой). Боевой приоритет сохранён: красный слой рисуется после жёлтого.

## Что сохранено

- **Лента `EventFeedPanel` не трогалась в части анимаций:** `EarlyNotificationRow` и боевой `EventRow` по-прежнему используют `EventMotionBand` + `DangerTypeIcon`, trail-кривые и силуэты живут только в ленте.
- TTL 15 мин, бейджи, заголовок `⚡ РАННИЕ УВЕДОМЛЕНИЯ · 15 МИН`, порядок строк, счётчики, on-screen плашка и R-SIGNAL-логи не изменялись.
- Компактный чип `⚡ РАННИХ: N` и on-screen плашка остаются на своих местах (жёлтые/красные регионы — единственный ранний map-рендер).

## Тесты

- Обновлён `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlySignalUiAuditTest.kt`: карта не содержит `earlyFlightSignals`, `EventMotionBand`, `feedMotionSpec`, `feedTrailPoints`, `feedHorizontalProgress`, `feedVerticalOffset`, `feedSlopeDegrees`, `flightClock`, `earlyMarkers`, `EarlyMapMarker`, `onEarlyMarkerClick`; `DangerScreen` не содержит `earlyFlightSignals`; при этом карта сохраняет `earlyRegionCodes`/`earlyPaths`, а лента — `EventMotionBand`/`DangerTypeIcon`.
- Итог: **data 67 + ui 200 + bootstrap 5 = 272 теста, 0 failures, 0 skipped** (`:ui:testDebugUnitTest` BUILD SUCCESSFUL).

## Файлы

- `ui/src/main/java/ru/kartaopasnosti/ui/map/DangerMapCanvas.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/DangerScreen.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/early/EarlySignalUiAuditTest.kt`

**ОЖИДАНИЕ ОДОБРЕНИЯ: сборка APK v0.10.33**

## Токены

DSH `tokenUsage`, снимок seq 6013 (turn=16, steps=890): uncached input **9 043 704** + cache read **404 697 984** + output **845 641** + cache write 0 = **414 587 329** за сессию №2 (накопленно).
