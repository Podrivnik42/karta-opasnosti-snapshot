package ru.kartaopasnosti.data.source

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.kartaopasnosti.data.model.DangerKey
import ru.kartaopasnosti.data.model.DangerLevel
import ru.kartaopasnosti.data.model.DangerRecord
import ru.kartaopasnosti.data.model.DangerStatus
import ru.kartaopasnosti.data.model.DangerType
import ru.kartaopasnosti.data.model.DangerUpdate
import ru.kartaopasnosti.data.model.DataSourceMode
import ru.kartaopasnosti.data.model.RegionCatalog

/**
 * Встроенный генератор DEMO. Не использует сеть.
 *
 * Первое срабатывание наступает через 24–29 секунд (в пределах 20–40 секунд,
 * но с запасом к контрольной точке «через 30 секунд»). Каждое следующее
 * событие — тревога или отбой — происходит через случайные 20–40 секунд.
 * Первое событие всегда тревога; одновременно поддерживается не более
 * [maxConcurrentThreats] активных угроз, чтобы очередь плашек оставалась наглядной.
 * Тип выбирается из четырёх канонических значений, уровень — warning или attack.
 */
class DemoDangerDataSource(
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val firstDelayRangeMillis: LongRange = 24_000L..29_000L,
    private val delayRangeMillis: LongRange = 20_000L..40_000L,
    private val maxConcurrentThreats: Int = 3,
    private val activationProbability: Float = 0.55f,
    private val alternationStore: DemoAlternationStore = InMemoryDemoAlternationStore(),
    private val myRegionCode: () -> String? = { null },
) : DangerDataSource {

    override val mode: DataSourceMode = DataSourceMode.DEMO

    init {
        require(firstDelayRangeMillis.first > 0 && firstDelayRangeMillis.last >= firstDelayRangeMillis.first) {
            "Некорректный диапазон первой задержки DEMO"
        }
        require(delayRangeMillis.first > 0 && delayRangeMillis.last >= delayRangeMillis.first) {
            "Некорректный диапазон задержки DEMO"
        }
        require(maxConcurrentThreats in 1..RegionCatalog.all.size) {
            "Число одновременных угроз DEMO вне допустимого диапазона"
        }
        require(activationProbability in 0f..1f) {
            "Вероятность тревоги DEMO должна быть от 0 до 1"
        }
    }

    override fun observe(): Flow<DangerUpdate> = flow {
        emit(DangerUpdate.Connecting)
        // Пустой снимок сразу переводит монитор в ONLINE: генератор запущен и готов к работе.
        emit(DangerUpdate.Snapshot(emptyList(), clock()))
        val active = LinkedHashMap<DangerKey, DangerRecord>()
        var first = true

        while (true) {
            val range = if (first) firstDelayRangeMillis else delayRangeMillis
            delay(random.nextLong(range.first, range.last + 1))
            val now = clock()
            val stamp = Instant.ofEpochMilli(now).toString()
            // v0.10.18: демо-событие несёт полный ISO-8601 с offset локальной зоны устройства.
            // Раньше здесь было только HH:mm: TZ-парсер трактовал его как московское,
            // и на устройстве UTC+7 свежая демо-тревога выглядела «из будущего»/устаревшей.
            val activatedAt = Instant.ofEpochMilli(now)
                .atZone(ZoneId.systemDefault())
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

            val ordinal = alternationStore.count + 1
            alternationStore.count = ordinal
            val homeRegion = if (demoKindForOrdinal(ordinal) == DemoAlternationKind.HOME) {
                myRegionCode()?.let { RegionCatalog.find(it) }
            } else null
            val occupiedRegions = active.keys.mapTo(HashSet()) { it.regionCode }
            val freeRegions = RegionCatalog.all.filter { it.code !in occupiedRegions }
            val canActivate = active.size < maxConcurrentThreats && freeRegions.isNotEmpty()
            val activate = homeRegion != null || active.isEmpty() || (canActivate && random.nextFloat() < activationProbability)

            if (homeRegion != null) {
                // Чётное событие: выбранный «Мой регион»; без выбора ветка идёт как случайная.
                val region = homeRegion
                val home = DangerRecord(
                    regionCode = region.code,
                    regionName = region.name,
                    dangerType = DangerType.DRONE,
                    level = DangerLevel.ATTACK,
                    status = DangerStatus.ACTIVE,
                    activatedAt = activatedAt,
                    updatedAt = stamp,
                    place = region.name,
                )
                // Освежаем домашнюю запись, не раздувая число активных; при переполнении вытесняем случайную.
                active.remove(home.key)
                while (active.size >= maxConcurrentThreats) {
                    val victim = active.keys.firstOrNull { it != home.key } ?: break
                    active.remove(victim)
                }
                active[home.key] = home
                emit(DangerUpdate.Snapshot(active.values.toList(), now))
            } else if (activate) {
                val region = freeRegions[random.nextInt(freeRegions.size)]
                val type = DangerType.entries[random.nextInt(DangerType.entries.size)]
                val level = DangerLevel.entries[random.nextInt(DangerLevel.entries.size)]
                active[DangerKey(region.code, type)] = DangerRecord(
                    regionCode = region.code,
                    regionName = region.name,
                    dangerType = type,
                    level = level,
                    status = DangerStatus.ACTIVE,
                    activatedAt = activatedAt,
                    updatedAt = stamp,
                    // Для областного демо-события место — название региона, как в боевом потоке.
                    place = region.name,
                )
                emit(DangerUpdate.Snapshot(active.values.toList(), now))
            } else {
                val key = active.keys.elementAt(random.nextInt(active.size))
                val old = active.remove(key)
                if (old != null) {
                    val allClear = old.copy(status = DangerStatus.CANCEL, updatedAt = stamp)
                    // Полный снимок: остальные действующие тревоги плюс запись отбоя.
                    emit(DangerUpdate.Snapshot(active.values.toList() + allClear, now))
                }
            }
            first = false
        }
    }
}
