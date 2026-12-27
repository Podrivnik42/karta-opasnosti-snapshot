# ОТЧЁТ №4 · v0.10.36 · Д-5 — честный статус мониторинга

Дата: 27.12.2026. Сборка APK не запускалась.

## Реализация

- Добавлена чистая модель `MonitoringCardState { BACKGROUND_DISABLED, SUSPENDED_BY_SYSTEM, WORKING }` и функции `monitoringCardState(backgroundEnabled, diagnostics)`, `monitoringCardStatusText`, `monitoringCardHintText` в `MonitoringDiagnosticsFormatting.kt`.
- Состояние вычисляется **по тумблеру и фактическому `diagnostics.serviceState`**, а не по `lastErrorMessage`:
  - тумблер выключен → «Фоновый режим выключен в настройках приложения», подсказка «Данные обновляются при открытии приложения», кнопка **«Включить фон»** (`onBackgroundMonitoringChange(true)`) прямо в карточке;
  - тумблер включён, сервис не ACTIVE (STOPPED/FAILED) → «Фоновый сервис приостановлен системой», подсказка «Проверьте настройки батареи и автозапуск», кнопка **«Настройки батареи»** (существующая `openBatteryOptimizationSettings`); при FAILED дополнительно показывается причина;
  - тумблер включён и сервис ACTIVE → **«Работает»**, зелёная точка (как раньше); кнопка «Настройки батареи» остаётся.
- `MonitoringStatusSection` принимает `backgroundEnabled` и `onBackgroundMonitoringChange`; вызов из `SettingsContent` обновлён. `monitoringStatusText(diagnostics)` оставлен для прежних тестов/диагностики, карточка использует новый статус.
- **Персистентность тумблера:** DataStore читает `background_monitoring_enabled` через `resolveBackgroundMonitoring(stored, hasKey)`; дефолт false применяется только при отсутствии ключа, существующее true/false не перезатирается при обновлении APK. `setBackgroundMonitoringEnabled` пишет DataStore как раньше.

## Тесты

- `MonitoringDiagnosticsFormattingTest` добавлены 3 теста: три состояния/тексты/подсказки; пустая последняя ошибка при STOPPED не делает статус WORKING; смерть сервиса → SUSPENDED; переключение тумблера меняет состояние; UI-source проверяет «Включить фон»/«Настройки батареи»/`monitoringCardState`.
- Новый `BackgroundMonitoringPersistenceTest` (2 теста): отсутствие ключа → false, сохранённые true/false сохраняются; DataStore-маппинг использует `hasKey = prefs.contains(...)`, а не безусловный `?: false`.
- Итог: 336 тестов (81 data + 255 UI), 0 failures/errors.

## Изменённые файлы задачи 4

- `ui/src/main/java/ru/kartaopasnosti/ui/monitoring/MonitoringDiagnosticsFormatting.kt`
- `data/src/main/java/ru/kartaopasnosti/data/settings/UserPreferencesRepository.kt`
- `ui/src/main/java/ru/kartaopasnosti/ui/settings/SettingsSheet.kt`
- `ui/src/test/java/ru/kartaopasnosti/ui/monitoring/MonitoringDiagnosticsFormattingTest.kt`
- `data/src/test/java/ru/kartaopasnosti/data/settings/BackgroundMonitoringPersistenceTest.kt` (новый)
