# ОТЧЁТ №4 · v0.10.38 · Д-17 правка 4 — скролл карточек города и реки

Дата: 27.12.2026. versionCode **68** / versionName **0.10.38**. Сборка APK не запускалась.

- `CityCardOverlay` и `RiverCardOverlay`: шапка (название + крестик) — фиксированная `Row`; тело — `Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))`. Внешняя карточка ограничена `.heightIn(max = 560.dp)` и `.clickable(enabled = true, onClick = {})`.
- Длинные карточки (например, Моршанск с условной границей; река с 8 городами) прокручиваются до последней строки; крестик/«Назад»/тап вне сохраняются (`BackHandler`, `onClose`, `onMapEmptyTap`).
- Прокрутка тела карточки потребляет вертикальный drag внутри карточки; карта под карточкой не получает жест (карточка — clickable/scrollable поверх, вне карточки жесты карты не блокируются).
- Тесты: `D17CardsAndUiLayerTest.cityAndRiverCardsHaveFixedHeaderScrollableBodyAndGestureIsolation` (порядок header→body, verticalScroll, heightIn, clickable, BackHandler/крестик, оверлеи и закрытие). Полный прогон: **392 теста (81 data + 311 UI), 0 failures/errors**.

**APK не пересобирался.**
