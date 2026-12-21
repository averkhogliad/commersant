package net.averkhoglyad.commersant.core.application.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.GameEvent
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.event.YearClosed
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.MonthlyStructures
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Доставка `YearClosed` и отсутствие годовых эффектов оригинала (change `add-year-events`,
 * R-Y3, R-Y5, R-Y6).
 *
 * Файл отдельный от `GameEngineTest.kt`: здесь доказывается поведение события в потоке
 * (at-most-once, отсутствие replay, неизменность снапшота при потреблении) и отсутствие
 * годовых эффектов/полей оригинала. Собственный счётный стаб [CountingRandomSource]
 * фиксирует, что годовой переход не добавляет розыгрышей сверх месячных.
 */
private class CountingRandomSource(vararg values: Int) : RandomSource {

    private val intQueue = ArrayDeque(values.toList())
    private val doubleQueue = ArrayDeque<Double>()

    /** Диапазоны всех запрошенных `nextInt` в порядке вызова. */
    val requestedBounds = mutableListOf<IntRange>()

    /** Число целых розыгрышей, запрошенных у источника. */
    val drawCount: Int get() = requestedBounds.size

    /** Число дробных розыгрышей, запрошенных у источника. */
    val doubleCount: Int get() = doublesRequested

    private var doublesRequested: Int = 0

    /** Добавляет скриптованные значения `nextDouble` (сезонное отопление фазы A). */
    fun withDoubles(vararg values: Double): CountingRandomSource = apply {
        doubleQueue.addAll(values.toList())
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedBounds += fromInclusive until untilExclusive
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double {
        doublesRequested += 1
        return doubleQueue.removeFirstOrNull()
            ?: error("unexpected nextDouble(): no scripted values left")
    }

    /** Число неиспользованных розыгрышей; ненулевое значение означает лишний вызов. */
    val remaining: Int get() = intQueue.size + doubleQueue.size
}

/** Подставной тикер: в тестах дельты подаются прямыми вызовами [GameEngine.advance]. */
private class EngineTickerStub : GameTicker {
    override val deltas: Flow<Long> = emptyFlow()
    override val paused: StateFlow<Boolean> = MutableStateFlow(false)
    override fun pause() = Unit
    override fun resume() = Unit
}

private val DEC_31_1999: LocalDate = LocalDate.of(1999, 12, 31)
private val JAN_1_2000: LocalDate = LocalDate.of(2000, 1, 1)
private val DEC_31_2000: LocalDate = LocalDate.of(2000, 12, 31)
private const val DAY_MILLIS: Long = 3_000

/** Индекс месячного слота банка фикстуры: месяц 1 (`m − 1`). */
private const val FIXTURE_BANK_SLOT = 0

private fun engine(
    scope: CoroutineScope,
    session: GameSession,
    random: RandomSource,
    config: GameTimeConfig = GameTimeConfig(),
): GameEngine = GameEngine(
    scope = scope,
    session = session,
    random = random,
    config = config,
    ticker = EngineTickerStub(),
)

/**
 * Сессия с наблюдаемыми денежными величинами для проверки эффектов декабря.
 *
 * Банк несёт один ненулевой месячный слот (месяц 1, индекс 0): вклад [depositSlot]
 * со ставкой [depositSlotRate] и кредит [loanSlot] со ставкой [loanSlotRate].
 * Значения по умолчанию после начисления блока 4 дают `1000.00 × 10 % → 1100.00`
 * и `500.00 × 20 % → 600.00`; итоговые суммы — пересумма начисленных слотов.
 */
private fun moneySession(
    date: LocalDate = DEC_31_1999,
    balance: String = "1000.00",
    depositsTotal: String = "1000.00",
    loansTotal: String = "500.00",
    depositSlot: String = "1000.00",
    depositSlotRate: Double = 10.0,
    loanSlot: String = "500.00",
    loanSlotRate: Double = 20.0,
    landPrice: String = "250.00",
    oilPrice: String = "30.00",
    creditInterest: Int = 10,
    debtInterest: Int = 20,
): GameSession {
    val base = TestGameSessions.assembled(date = date)
    return base.copy(
        world = base.world
            .withPriceRevision(landPrice = BigDecimal(landPrice), oilPrice = BigDecimal(oilPrice))
            .copy(
                creditInterest = creditInterest,
                debtInterest = debtInterest,
            ),
        player = base.player.copy(
            balance = BigDecimal(balance),
        ),
        bank = base.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
            deposits = base.bank.deposits.toMutableList().also { it[FIXTURE_BANK_SLOT] = BigDecimal(depositSlot) },
            loans = base.bank.loans.toMutableList().also { it[FIXTURE_BANK_SLOT] = BigDecimal(loanSlot) },
            depositRates = base.bank.depositRates.toMutableList().also { it[FIXTURE_BANK_SLOT] = depositSlotRate },
            loanRates = base.bank.loanRates.toMutableList().also { it[FIXTURE_BANK_SLOT] = loanSlotRate },
        ),
    )
}

/**
 * Эталон снапшота после декабрьского закрытия месяца, собранный из входов кейса и
 * известной арифметики `MonthClose`, без чтения состояния движка.
 *
 * Арифметика эталона: баланс уменьшен на сумму начислений (передаётся через [balance]);
 * блок 4 начисляет единственный слот фикстуры — вклад `1000.00 × 10 % / 100` → `1100.00`,
 * кредит `500.00 × 20 % / 100` → `600.00`, итоги равны пересумме начисленных слотов
 * (поэтому слоты эталона берутся равными [depositsTotal]/[loansTotal]); порог блока 6c
 * не пройден — цены земли и нефти не изменены и записаны текущими значениями в слот
 * наступившего месяца (`date.monthValue - 1`).
 */
private fun expectedAfterDecemberClose(
    date: LocalDate,
    balance: String,
    landPrice: String,
    oilPrice: String,
    depositsTotal: String = "1100.00",
    loansTotal: String = "600.00",
    heatingOilCost: String = "22.50",
): GameSession {
    val base = moneySession(
        date = date,
        depositSlot = depositsTotal,
        loanSlot = loansTotal,
    )
    val monthIndex = date.monthValue - 1
    return base.copy(
        world = base.world
            .withNewMonthPrices(landPrice = BigDecimal(landPrice), oilPrice = BigDecimal(oilPrice))
            .copy(
                heatingOilCost = BigDecimal(heatingOilCost),
                // Блок 5: 8000 × (0.1 + 0 + 0.5/3) → 2136; clamp 6a заменяет долговую на 31.
                creditInterest = 2136,
                debtInterest = 31,
            ),
        player = base.player.copy(
            balance = BigDecimal(balance),
        ),
        bank = base.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
        ),
        monthly = base.monthly.copy(
            landHistory = base.monthly.landHistory.toMutableList().also {
                it[monthIndex] = BigDecimal(landPrice)
            },
            oilHistory = base.monthly.oilHistory.toMutableList().also {
                it[monthIndex] = BigDecimal(oilPrice)
            },
        ),
    )
}

/**
 * Эталон payload декабря: те же входы и арифметика `MonthClose`, без чтения события движка.
 *
 * Блок 4 по RE-формуле: слот вклада `1000.00 × 10 % / 100 = 100.00` → `1100.00`,
 * слот кредита `500.00 × 20 % / 100 = 100.00` → `600.00`; итоги — пересумма слотов.
 * Отчёт о выплатах: три налоговых пункта `-100.00`, `-200.00`, `-50.00` и итог `-350.00`;
 * событий срока нет — банковских пунктов нет.
 */
private fun expectedDecemberMonthClosed(): MonthClosed = MonthClosed(
    closedMonth = YearMonth.of(1999, 12),
    estate = Estate(
        car = OwnedAsset(
            key = AssetKeyCatalog.carKey(3),
            value = BigDecimal("20000.00"),
            insurance = AssetInsurance(insured = false, coveragePercent = 75),
        ),
        house = OwnedAsset(
            key = AssetKeyCatalog.houseKey(3),
            value = BigDecimal("10000.00"),
            insurance = AssetInsurance(insured = false, coveragePercent = 75),
        ),
        oil = 200.0,
        land = 75.0,
    ),
    taxes = listOf(
        TaxCharge(kind = TaxKind.INCOME, amount = BigDecimal("100.00")),
        TaxCharge(kind = TaxKind.HOUSE, amount = BigDecimal("200.00")),
        TaxCharge(kind = TaxKind.LAND, amount = BigDecimal("50.00")),
    ),
    bankUpdate = BankUpdate(
        deposits = MoneyDelta(previous = BigDecimal("1000.00"), current = BigDecimal("1100.00")),
        loans = MoneyDelta(previous = BigDecimal("500.00"), current = BigDecimal("600.00")),
    ),
    priceUpdates = emptyList(),
    payoutReport = PayoutReport(
        items = listOf(
            PayoutItem(kind = PayoutKind.INCOME_TAX, amount = BigDecimal("-100.00"), direction = PayoutDirection.WRITE_OFF),
            PayoutItem(kind = PayoutKind.HOUSE_BILL, amount = BigDecimal("-200.00"), direction = PayoutDirection.WRITE_OFF),
            PayoutItem(kind = PayoutKind.LAND_BILL, amount = BigDecimal("-50.00"), direction = PayoutDirection.WRITE_OFF),
        ),
        total = BigDecimal("-350.00"),
    ),
)

private fun TestScope.collectEvents(engine: GameEngine): MutableList<GameEvent> {
    val events = mutableListOf<GameEvent>()
    backgroundScope.launch { engine.events.collect { event -> events += event } }
    runCurrent()
    return events
}

/** Признаки годовых эффектов оригинала, которых не должно быть в полях состояния. */
private val FORBIDDEN_STATE_FIELD_TOKENS = listOf("year", "lottery", "score", "time_played", "timeplayed")

/** Упоминания годовых артефактов оригинала, которых не должно быть в коде ядра. */
private val FORBIDDEN_SOURCE_TOKENS = listOf("leaderboard", ".rec", "year_index", "time_played", "lottery")

/** Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE — корень репозитория. */
private fun coreModuleRoot(): File {
    val candidates = listOf(File("").absoluteFile, File("core").absoluteFile)
    return candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }
        ?: error("cannot locate core module root from ${File("").absolutePath}")
}

/** Относительные пути файлов модуля вне каталогов сборки. */
private fun filesOutsideBuild(root: File): Set<String> =
    root.walkTopDown()
        .onEnter { dir -> dir.name !in setOf("build", ".gradle", ".kotlin") }
        .filter { it.isFile }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .toSet()

private fun coreMainSources(): List<File> =
    File(coreModuleRoot(), "src/main/kotlin")
        .walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

/**
 * Поля типа как карта «имя → тип»: проверка фиксирует состав полей и их типы,
 * не завися от порядка объявления полей.
 */
private fun declaredFieldTypes(type: Class<*>): Map<String, Class<*>> =
    type.declaredFields.associate { field -> field.name to field.type }

class YearClosedEngineTest {

    // R-Y5: доставка события — снапшот обновляется без подписчика, движок не падает

    @Test
    fun `no subscriber on december transition keeps snapshot updated without failure`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        engine.advance(DAY_MILLIS)
        runCurrent()

        assertEquals(JAN_1_2000, engine.state.value.date)
        assertEquals(BigDecimal("650.00"), engine.state.value.player.balance)
        assertEquals(BigDecimal("250.00"), engine.state.value.world.landPrice)
        assertEquals(BigDecimal("30.00"), engine.state.value.world.globalOilPrice)
        assertEquals(
            expectedAfterDecemberClose(
                date = JAN_1_2000,
                balance = "650.00",
                landPrice = "250.00",
                oilPrice = "30.00",
            ),
            engine.state.value,
        )
    }

    @Test
    fun `late subscriber receives neither year closed nor month closed of the past transition`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        engine.advance(DAY_MILLIS) // декабрь закрыт без подписчика
        runCurrent()

        val events = collectEvents(engine)
        assertEquals(emptyList(), events)

        engine.advance(DAY_MILLIS) // 1 января → 2 января: обычная смена дня
        runCurrent()
        assertEquals(emptyList(), events)
    }

    @Test
    fun `consuming year closed does not change the snapshot`() = runTest {
        val session = moneySession(date = DEC_31_1999)
        val engine = engine(
            backgroundScope,
            session,
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        // Коллекторы на UnconfinedTestDispatcher возобновляются синхронно внутри tryEmit:
        // снапшот и число эмиссий читаются в момент публикации, а не после возврата из advance.
        val states = mutableListOf<GameSession>()
        var snapshotAtYearClosed: GameSession? = null
        var emissionsAtYearClosed = -1
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.state.collect { snapshot -> states += snapshot }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.events.collect { event ->
                if (event is YearClosed) {
                    snapshotAtYearClosed = engine.state.value
                    emissionsAtYearClosed = states.size
                }
            }
        }
        runCurrent()
        assertEquals(listOf(session), states)

        engine.advance(DAY_MILLIS)
        runCurrent()

        val expected = expectedAfterDecemberClose(
            date = JAN_1_2000,
            balance = "650.00",
            landPrice = "250.00",
            oilPrice = "30.00",
        )
        val observed = snapshotAtYearClosed ?: error("year closed was not received")
        assertEquals(expected, observed)

        // Ровно две эмиссии: начальный снапшот и снапшот с эффектами декабря.
        // Обработка YearClosed не добавляет ни одной.
        assertEquals(2, emissionsAtYearClosed)
        assertEquals(listOf(session, expected), states)

        assertEquals(expected, engine.state.value)
        assertEquals(observed, engine.state.value)
    }

    // R-Y3: изменения состояния годового перехода равны эффектам декабрьского закрытия месяца

    @Test
    fun `year transition state equals hardcoded december month close effects`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )

        engine.advance(DAY_MILLIS)
        runCurrent()

        // Снапшот целиком сверяется с эталоном из входов и арифметики MonthClose:
        // 1000.00 − (100.00 + 200.00 + 50.00) = 650.00; слот вклада 1000.00 × 10 %
        // → 1100.00, слот кредита 500.00 × 20 % → 600.00; порог блока 6c не пройден —
        // цены 250.00 и 30.00 нетронуты; история — слот января.
        assertEquals(
            expectedAfterDecemberClose(
                date = JAN_1_2000,
                balance = "650.00",
                landPrice = "250.00",
                oilPrice = "30.00",
            ),
            engine.state.value,
        )
    }

    // R-Y3: отдельного поля года, флага лотереи и годового индекса в состоянии нет

    @Test
    fun `game session and nested structures declare no year lottery or year index fields`() {
        val types = listOf(
            GameSession::class.java,
            World::class.java,
            Player::class.java,
            MonthlyStructures::class.java,
        )

        val suspicious = types.flatMap { type ->
            type.declaredFields
                .filter { field ->
                    FORBIDDEN_STATE_FIELD_TOKENS.any { token -> field.name.contains(token, ignoreCase = true) }
                }
                .map { field -> "${type.simpleName}.${field.name}" }
        }
        assertEquals(emptyList(), suspicious)

        val yearTyped = types.flatMap { type ->
            type.declaredFields
                .filter { field -> field.type == Year::class.java }
                .map { field -> "${type.simpleName}.${field.name}" }
        }
        assertEquals(emptyList(), yearTyped)

        // Год партии выводится из календарной даты снапшота — единственного её источника.
        assertEquals(LocalDate::class.java, GameSession::class.java.getDeclaredField("date").type)
    }

    // R-Y6: условие юбилея и лотерея оригинала не вычисляются

    @Test
    fun `year divisible by five closes without anniversary or lottery in payload and state`() = runTest {
        val transitions = listOf(
            DEC_31_1999 to 1999, // наступивший 2000 — порог условия юбилея оригинала
            DEC_31_2000 to 2000, // закрывшийся 2000 кратен пяти
        )

        for ((previousDate, closedYear) in transitions) {
            val engine = engine(
                backgroundScope,
                moneySession(date = previousDate),
                CountingRandomSource(1, 1, 1, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
            )
            val events = collectEvents(engine)

            engine.advance(DAY_MILLIS)
            runCurrent()

            assertEquals(2, events.size)
            val yearClosed = events[1] as YearClosed
            assertEquals(closedYear, yearClosed.closedYear)
            assertEquals(
                mapOf<String, Class<*>>("closedYear" to Int::class.javaPrimitiveType!!),
                declaredFieldTypes(YearClosed::class.java),
            )

            // Состояние несёт только эффекты декабря: налоги 3 × 0.01, цены без изменений.
            assertEquals(
                expectedAfterDecemberClose(
                    date = previousDate.plusDays(1),
                    balance = "999.97",
                    landPrice = "250.00",
                    oilPrice = "30.00",
                ),
                engine.state.value,
            )
        }
    }

    // R-Y5, R-Y6: показатель года не публикуется, событие года — ровно одно

    @Test
    fun `year transition publishes only the month and year pair without year metrics`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )
        val events = collectEvents(engine)

        engine.advance(DAY_MILLIS)
        runCurrent()

        assertEquals(listOf(MonthClosed::class, YearClosed::class), events.map { event -> event::class })
        assertEquals(1, events.count { event -> event is YearClosed })

        engine.advance(DAY_MILLIS) // 1 января → 2 января: обычная смена дня
        runCurrent()

        // Ни score, ни time_played не появляются как события: кроме пары ничего не публикуется.
        assertEquals(2, events.size)
        assertEquals(listOf("closedYear"), YearClosed::class.java.declaredFields.map { field -> field.name })
    }

    // R-Y6: записи лидерборда и файл REC не создаются; код ядра к ним не обращается

    @Test
    fun `core sources reference no leaderboard rec or original year artefacts`() {
        val offenders = coreMainSources().flatMap { file ->
            val text = file.readText().lowercase()
            FORBIDDEN_SOURCE_TOKENS
                .filter { token -> text.contains(token) }
                .map { token -> "${file.name}: $token" }
        }

        assertEquals(emptyList(), offenders)
    }

    @Test
    fun `year transition creates no files outside build`() = runTest {
        val root = coreModuleRoot()
        val before = filesOutsideBuild(root)

        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )
        engine.advance(DAY_MILLIS)
        runCurrent()

        val after = filesOutsideBuild(root)
        assertEquals(before, after)

        // Файл рекордов оригинала (REC) не появляется ни под каким именем.
        assertEquals(
            emptyList(),
            after.filter { path -> path.substringAfterLast('/').startsWith("rec", ignoreCase = true) },
        )
    }

    // R-Y3, R-Y6: семантика MonthClosed и денежные величины не переопределены

    @Test
    fun `december month closed payload keeps month semantics`() = runTest {
        val engine = engine(
            backgroundScope,
            moneySession(date = DEC_31_1999),
            CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75),
        )
        val events = collectEvents(engine)

        engine.advance(DAY_MILLIS)
        runCurrent()

        assertEquals(2, events.size)
        assertEquals(expectedDecemberMonthClosed(), events[0])
        assertEquals(
            mapOf<String, Class<*>>(
                "closedMonth" to YearMonth::class.java,
                "estate" to Estate::class.java,
                "taxes" to List::class.java,
                "bankUpdate" to BankUpdate::class.java,
                "priceUpdates" to List::class.java,
                "payoutReport" to PayoutReport::class.java,
            ),
            declaredFieldTypes(MonthClosed::class.java),
        )
    }

    // R-Y6: годовой переход не добавляет розыгрышей RandomSource сверх месячных

    @Test
    fun `year transition adds no random draws beyond the december close`() = runTest {
        val random = CountingRandomSource(10_000, 20_000, 5_000, 0, 0, 0).withDoubles(0.5, 0.5, 0.0, 0.5, 0.0, 0.75)
        val engine = engine(backgroundScope, moneySession(date = DEC_31_1999), random)

        engine.advance(DAY_MILLIS)
        runCurrent()

        assertEquals(
            listOf(1..100_000, 1..100_000, 1..100_000, 0..14, 0..6, 0..8),
            random.requestedBounds,
        )
        assertEquals(6, random.drawCount)
        assertEquals(6, random.doubleCount)
        assertEquals(0, random.remaining)
    }
}
