# ОТЧЁТ №1 · v0.10.39 · Д-19 — единый скроллируемый компонент

Дата: 27.12.2026. versionCode **69** / versionName **0.10.39**. APK собран и установлен после отдельного одобрения владельца; публикация не выполнялась.

## Компонент

`ui/src/main/java/ru/kartaopasnosti/ui/components/ScrollableSheet.kt`:

- `ScrollableSheet(title, onClose, modifier, closeContentDescription, maxHeight, showClose, content)` — единый шит: фиксированная шапка «название + крестик» (`Row` вне скролла), тело `Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))`; при нехватке высоты скроллится только тело, при достаточной — прокрутки нет. `BackHandler(onBack)` — системная «Назад»; `.clickable(enabled = true, onClick = {})` — тапы/жесты карточки не передаются карте; закрытие оверлея тапом вне обеспечивает родительский `onMapEmptyTap` (оверлей не полноэкранно-clickable).
- `ScrollableBody(modifier, content)` — тот же единый вертикальный скролл для экранов, задающих собственную поверхность (статистика).
- `maxHeight = 560.dp` по умолчанию; в горизонтали/на телефоне `heightIn` ограничивает высоту, тело скроллится.

## Ревизия окон/экранов

| Экран/окно | Состояние после ревизии |
|---|---|
| Карточка города (`CityCardOverlay`) | **Переведена на `ScrollableSheet`** (фиксированная шапка, скролл тела, X/Back/вне, изоляция). |
| Карточка реки (`RiverCardOverlay`) | **Переведена на `ScrollableSheet`**. |
| Экран статистики (`StatisticsScreen`) | **Переведён на `ScrollableBody`** — полностью прокручиваемый, кнопка выгрузки в потоке. |
| Настройки (`SettingsSheet`, `ModalBottomSheet`) | Уже имеют собственный `Column.verticalScroll` (строка 258) и `LazyColumn` для списков; переполнение скроллится, шапка Material bottom sheet фиксирована. |
| Юридическая информация (`LegalInfoBottomSheet`) | Уже `verticalScroll(rememberScrollState())` (строка 112). |
| Веб-версия (`WebVersionSheet`) | Уже `verticalScroll(rememberScrollState())` (строка 136). |
| Редактор выбора трассы (`SettingsSheet.RouteSelector`) | Уже `LazyColumn` с `heightIn(max=…)` для списка и вертикальный скролл контейнера настроек. |
| Редактор выбора регионов (`SettingsSheet`, список регионов) | Уже `LazyColumn` с ограничением высоты внутри прокручиваемого `SettingsSheet`. |
| `RoutePickerDialog` (список трасс) | `AlertDialog` с `LazyColumn` — список прокручивается; диалог закрывается системной «Назад». |
| Подтверждение очистки ленты (`EventFeed` AlertDialog) | Короткий текст; `AlertDialog` ограничивает/прокручивает текст штатно; отдельных правок не потребовалось. |
| Диалог выгрузки статистики (`StatisticsScreen` AlertDialog) | Три пункта + отмена, помещается; `AlertDialog` штатный. |
| `EarlySourcesDialog`, `AdvancedSettingsDialog` | `Dialog` с собственным `verticalScroll`/`LazyColumn` (SettingsSheet строки 1184/1196). |
| Легенда | В текущем UI отдельного переполняемого экрана легенды нет; существующие информационные тексты находятся в прокручиваемых Settings/Legal. |

**Честное ограничение:** единый компонент применён к карточкам города/реки и телу статистики; остальные перечисленные окна уже имели собственный скролл (сохранён), но не были переписаны на `ScrollableSheet` в этой итерации. Будущие оверлеи следует создавать через `ScrollableSheet`.

## Тесты

`D17CardsAndUiLayerTest` обновлён под `ScrollableSheet`/`ScrollableBody` (фиксированная шапка, скролл тела, X/Back/изоляция). `D17Test.entireStatisticsScreenScrolls…` проверяет `ScrollableBody` и отсутствие `LazyColumn`. `D20CacheTest.reusableScrollableSheetIsUsedByCardsAndStatisticsBody`. Полный прогон: **395 тестов (81 data + 314 UI), 0 failures/errors** (`.tooling/v01039-tests-final.log`).

**APK v0.10.39 собран и установлен; публикация не выполнялась.**
