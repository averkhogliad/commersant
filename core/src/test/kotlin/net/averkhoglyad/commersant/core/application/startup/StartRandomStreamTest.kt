package net.averkhoglyad.commersant.core.application.startup

import net.averkhoglyad.commersant.core.application.month.MonthClose
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Инвариант потока случайности старта (change `add-estate-state`, задача 1.2).
 *
 * Доказывает, что выделение `Estate` — перестройка конструкции без смещения потока
 * [RandomSource]: два прогона с одним сидом дают равные сессии вместе с имуществом,
 * старт расходует эталонные 40 целочисленных и 50 дробных розыгрышей, а тот же экземпляр
 * источника продолжает каноническим сценарием закрытия мая (`MonthDrawOrderTest`:
 * 3 `int` + 6 `double` в прежнем порядке).
 *
 * Payload `MonthClosed` тест не конструирует и не читает: раздел имущества события
 * добавляется отдельной задачей (`add-estate-state`, задача 2.1) и на последовательность
 * розыгрышей не влияет.
 *
 * Источник: `openspec/changes/add-estate-state/specs/game/estate/spec.md` (scenarios
 * «Те же розыгрыши, то же состояние», «Контрольные значения старта сохраняются»);
 * `openspec/specs/game/month/spec.md` («Единый поток случайности»);
 * design `add-estate-state` §«Создание Estate стартом без смещения розыгрышей».
 */
class StartRandomStreamTest {

    @Test
    fun `same seed reproduces estate and the whole session`() {
        val first = newSession(SEED)
        val second = newSession(SEED)

        // Явная проверка имущества локализует требование дельты `game/estate`;
        // равенство полной сессии покрывает имущество как часть снимка.
        assertEquals(first.estate, second.estate)
        assertEquals(first, second)
    }

    @Test
    fun `start spends the reference draws and leaves the month script untouched`() {
        val random = StartThenMonthScriptedRandomSource(seed = SEED, monthScript = mayNineDrawScript())

        startNewGame("Игрок", StartGameConfig(), random)

        // Эталон старта: 40 целочисленных розыгрышей (мир 4, истории цен 24, глобальные
        // параметры 5, имущество и баланс 5, паспорт 2) и 50 дробных (заметность и
        // отопление 2 + таблица 11 уровней: 4 × 7 + 5 × 4). Выделение Estate не добавило
        // ни одного обращения — иначе счётчики выросли бы.
        assertEquals(START_INT_DRAWS, random.startIntDraws)
        assertEquals(START_DOUBLE_DRAWS, random.startDoubleDraws)

        // Скрипт месяца не тронут: старт не заглядывает в месячную последовательность.
        assertEquals(MAY_NINE_DRAWS, random.remainingMonthDraws)
    }

    @Test
    fun `after start the same source continues the canonical may close script`() {
        val random = StartThenMonthScriptedRandomSource(seed = SEED, monthScript = mayNineDrawScript())
        val started = startNewGame("Игрок", StartGameConfig(), random)

        assertEquals(START_INT_DRAWS, random.startIntDraws)
        assertEquals(START_DOUBLE_DRAWS, random.startDoubleDraws)

        // Источник не пересоздаётся: тот же экземпляр после стартовых розыгрышей
        // переключается на позиционный скрипт закрытия мая.
        random.beginMonthScript()
        val closeResult = MonthClose.close(
            session = mayCloseSession(started),
            previousDate = MAY_31,
            nextDate = JUNE_1,
            random = random,
        )

        // Канонический сценарий закрытия мая (`MonthDrawOrderTest`): 3 int + 6 double
        // в прежнем порядке. Лишних обращений нет — скрипт исчерпан ровно девятью
        // розыгрышами, каждый совпал по типу, границам и значению.
        assertEquals(MAY_NINE_DRAW_ORDER, random.monthCalls)
        assertEquals(MAY_NINE_DRAWS, random.monthCalls.size)
        assertEquals(0, random.remainingMonthDraws)

        // Стартовое имущество без дополнительных розыгрышей доходит до payload закрытия:
        // ключи из розыгрышей 1..7, проценты мира и флаги false сохранены, payload равен снимку.
        assertEquals(started.estate, closeResult.event.estate)
        assertEquals(closeResult.session.estate, closeResult.event.estate)
        assertTrue(closeResult.event.estate.car.key in AssetKeyCatalog.carKeys.take(7))
        assertTrue(closeResult.event.estate.house.key in AssetKeyCatalog.houseKeys.take(7))
        assertEquals(
            AssetInsurance(insured = false, coveragePercent = started.world.carPayoutRoll),
            closeResult.event.estate.car.insurance,
        )
        assertEquals(
            AssetInsurance(insured = false, coveragePercent = started.world.insurancePercent),
            closeResult.event.estate.house.insurance,
        )
    }

    private fun newSession(seed: Long): GameSession =
        startNewGame("Игрок", StartGameConfig(), SeededRandomSource(seed))

    /**
     * Сессия закрытия мая с параметрами канонического сценария `MonthDrawOrderTest`:
     * заметность `340` (ставка блока 5 `trunc(340 × 0.1) + 3 = 37` не превышает порог
     * clamp-а), цена земли `250.00` и мировая цена нефти `30.00`. Остальное состояние —
     * стартовая сессия: продолжение потока доказывается на реальном старте, а не на
     * сборной фикстуре.
     *
     * Цены задаются единой точкой изменения цены — ревизией последней записи
     * (`World.withPriceRevision`): переход месяца не имитируется, поэтому ряд остаётся
     * с одной записью.
     */
    private fun mayCloseSession(started: GameSession): GameSession = started.copy(
        world = started.world.withPriceRevision(
            landPrice = BigDecimal("250.00"),
            oilPrice = BigDecimal("30.00"),
        ),
        player = started.player.copy(notability = 340.0),
    )
}

/** Сид обоих прогонов инварианта (`reverse/STATE_7.48.md` §8.1.0). */
private const val SEED: Long = 42

/** Целочисленных розыгрышей в стартовом сценарии эталона. */
private const val START_INT_DRAWS: Int = 40

/**
 * Дробных розыгрышей старта: заметность и отопление (2) и таблица стоимостей уровней
 * `1..11` — по 4 розыгрыша на уровни `1..7` и по 5 на уровни `8..11`. Порог таблицы
 * ограничен уровнем `11` при любой заметности, поэтому число не зависит от сида.
 */
private const val START_DOUBLE_DRAWS: Int = 50

/** Число розыгрышей канонического закрытия мая (`MonthDrawOrderTest`). */
private const val MAY_NINE_DRAWS: Int = 9

private val MAY_31: LocalDate = LocalDate.of(1999, 5, 31)
private val JUNE_1: LocalDate = LocalDate.of(1999, 6, 1)

/**
 * Ожидаемый розыгрыш скрипта месяца: граница запроса и выданное значение.
 *
 * Канонический скрипт `MonthDrawOrderTest` задаётся списком ожиданий по порядку; источник
 * проверяет каждое обращение позиционно, поэтому скрипт доказывает и порядок фаз, и
 * границы формул, и точное число обращений одновременно.
 */
private sealed interface MonthDraw {

    /** Ожидаемый `nextInt(fromInclusive, untilExclusive)`, возвращающий [value]. */
    data class Numbers(val fromInclusive: Int, val untilExclusive: Int, val value: Int) : MonthDraw

    /** Ожидаемый `nextDouble()`, возвращающий [value]. */
    data class Real(val value: Double) : MonthDraw
}

/** Ожидание целого розыгрыша: границы запроса и значение. */
private fun numbers(fromInclusive: Int, untilExclusive: Int, value: Int): MonthDraw =
    MonthDraw.Numbers(fromInclusive = fromInclusive, untilExclusive = untilExclusive, value = value)

/** Ожидание дробного розыгрыша: значение. */
private fun real(value: Double): MonthDraw = MonthDraw.Real(value)

/**
 * Канонический скрипт закрытия мая без условных ветвей (`MonthDrawOrderTest`): три
 * начисления, отопление, `R1`/`R2` долговой пары блока 5, `R1`/`R2` кредитной пары
 * и порог 6c `0.75` — пересчёта цен нет.
 */
private fun mayNineDrawScript(): List<MonthDraw> = listOf(
    numbers(1, 100_001, 1), // начисление налога
    numbers(1, 100_001, 2), // счёт за дом
    numbers(1, 100_001, 3), // счёт за землю
    real(0.5), // отопление: закрылся май, K = 4
    real(0.0), // R1 долговой пары блока 5
    real(0.0), // R2 долговой пары блока 5
    real(0.0), // R1 кредитной пары блока 5
    real(0.0), // R2 кредитной пары блока 5
    real(0.75), // порог 6c: R >= 0.75 — пересчёта нет
)

/** Ожидаемый журнал девяти розыгрышей мая: порядок и границы обращений. */
private val MAY_NINE_DRAW_ORDER: List<String> = listOf(
    "int(1,100001)",
    "int(1,100001)",
    "int(1,100001)",
    "double",
    "double",
    "double",
    "double",
    "double",
    "double",
)

/**
 * Источник случайности старта, продолжающийся позиционным скриптом закрытия месяца.
 *
 * Стартовая фаза делегирует розыгрыши обычному [SeededRandomSource] с тем же сидом и
 * считает обращения. После [beginMonthScript] каждое обращение проверяется позиционно по
 * скрипту (тип, границы, значение) и возвращает значение скрипта: лишний или пропущенный
 * розыгрыш падает сразу, а неопрошенный хвост виден через [remainingMonthDraws]. Один
 * экземпляр обслуживает обе фазы — тест доказывает, что после старта поток продолжается
 * без пересоздания источника.
 *
 * Позиционная проверка повторяет приватный скриптованный источник `MonthDrawOrderTest`
 * (его типы приватны, а сам тест по задаче цикла не правится).
 */
private class StartThenMonthScriptedRandomSource(
    seed: Long,
    private val monthScript: List<MonthDraw>,
) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    private var monthPhase: Boolean = false
    private var monthCursor: Int = 0

    /** Целочисленных розыгрышей стартовой фазы. */
    var startIntDraws: Int = 0
        private set

    /** Дробных розыгрышей стартовой фазы. */
    var startDoubleDraws: Int = 0
        private set

    /** Фактические обращения месячной фазы в порядке вызова: `int(from,until)` и `double`. */
    val monthCalls: MutableList<String> = mutableListOf()

    /** Число неопрошенных скриптованных розыгрышей месяца. */
    val remainingMonthDraws: Int get() = monthScript.size - monthCursor

    /** Включает скрипт закрытия месяца; стартовая фаза на этом завершена. */
    fun beginMonthScript() {
        monthPhase = true
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        if (!monthPhase) {
            startIntDraws += 1
            return delegate.nextInt(fromInclusive, untilExclusive)
        }

        monthCalls += "int($fromInclusive,$untilExclusive)"
        val expected = monthScript.getOrNull(monthCursor)
            ?: error(
                "unexpected nextInt($fromInclusive, $untilExclusive) at draw #${monthCursor + 1}: " +
                    "the close drew more than the scripted ${monthScript.size} draws",
            )
        if (expected !is MonthDraw.Numbers ||
            expected.fromInclusive != fromInclusive ||
            expected.untilExclusive != untilExclusive
        ) {
            mismatch(expected, "nextInt($fromInclusive, $untilExclusive)")
        }
        check(expected.value in fromInclusive until untilExclusive) {
            "draw #${monthCursor + 1}: value ${expected.value} is outside [$fromInclusive, $untilExclusive)"
        }
        monthCursor += 1
        return expected.value
    }

    override fun nextDouble(): Double {
        if (!monthPhase) {
            startDoubleDraws += 1
            return delegate.nextDouble()
        }

        monthCalls += "double"
        val expected = monthScript.getOrNull(monthCursor)
            ?: error(
                "unexpected nextDouble() at draw #${monthCursor + 1}: " +
                    "the close drew more than the scripted ${monthScript.size} draws",
            )
        if (expected !is MonthDraw.Real) mismatch(expected, "nextDouble()")
        check(expected.value >= 0.0 && expected.value < 1.0) {
            "draw #${monthCursor + 1}: value ${expected.value} is outside [0.0, 1.0)"
        }
        monthCursor += 1
        return expected.value
    }

    private fun mismatch(expected: MonthDraw, actual: String): Nothing = throw IllegalStateException(
        "draw #${monthCursor + 1}: expected ${describe(expected)}, actual $actual",
    )

    private fun describe(draw: MonthDraw): String = when (draw) {
        is MonthDraw.Numbers -> "nextInt(${draw.fromInclusive},${draw.untilExclusive}) = ${draw.value}"
        is MonthDraw.Real -> "nextDouble() = ${draw.value}"
    }
}
