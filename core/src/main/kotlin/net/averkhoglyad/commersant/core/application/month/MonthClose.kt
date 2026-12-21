package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxCharge
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Месячный расчёт на границе месяца (требования R-M5, R-M5b, R-M5c, R-M6, R-M7).
 *
 * Расчёт чистый по отношению к снимку: входной [GameSession] не мутируется, результат —
 * [MonthCloseResult] с новым снимком и событием [MonthClosed]. Все эффекты месяца
 * применяются к снимку до публикации события, поэтому снимок остаётся источником истины.
 *
 * Что делает расчёт на каждом закрытии месяца:
 * - начисляет налог, счёт за дом и счёт за землю одним розыгрышем каждый в диапазоне
 *   `0.01..1000.00` и списывает их с баланса (отрицательный баланс допустим);
 * - фаза A (change `add-month-recalc`): пересчитывает сезонную стоимость отопления
 *   `heatingOilCost := globalOilPrice × (1 + R) / K` (коэффициент `K` выбирается по
 *   закрывшемуся месяцу), а также доли налогов на дом (месяц кратен трём) и на землю
 *   (месяц кратен четырём);
 * - блок 4 (change `add-bank-accrual`): начисляет проценты по месячным слотам вкладов
 *   и кредитов единого банковского состояния (`GameSession.bank`) и пересуммирует
 *   итоговые суммы из начисленных слотов; ставки слотов, сроки и мировые ставки
 *   не пересчитываются (`reverse/STATE_7.48.md` §10, блок 4, `0B4C..0E7E`);
 * - блок 5 (change `add-month-recalc`, уточнение `validate-month-formulas`): пересчитывает
 *   каждую ставку по собственной паре розыгрышей по персональной заметности игрока
 *   `Player.notability` — четыре `RandomReal` в месяц: сначала долговая ставка, затем
 *   кредитная, в паре сначала `R1`, затем `R2`; затем блок 6a ограничивает долговую
 *   ставку диапазоном `[31..39]` при превышении порога `40`;
 * - блок 6c (change `add-month-recalc`, уточнение `validate-month-formulas`): всегда
 *   потребляет один `RandomReal`; при `R < 0.75` пересчитывает обе цены формулами
 *   `UpdatePrices` §10 (земля и нефть одним вызовом, raw-розыгрыши `[0..n−1]`: земля —
 *   сначала вычитаемое, затем добавка; нефть — сначала добавка, затем вычитаемое; сброс
 *   за границами `[22.0..500.0]` и `[140.0..180.0]`), при `R ≥ 0.75` оставляет цены
 *   нетронутыми и публикует пустой `priceUpdates`;
 * - блок 7: записывает цены наступившего месяца в истории цен текущими значениями
 *   каждый месяц, независимо от результата блока 6c; `World` месяца формируется только
 *   через `World.withNewMonthPrices` — в дополнение к слотам `monthly` дописывается по
 *   одной записи в `World.landPriceHistory`/`World.oilPriceHistory` (change
 *   `add-price-history`), поэтому инвариант «последняя запись = текущая цена» держится
 *   и при закрытии без пересчёта;
 * - обработка сроков (change `add-bank-payouts`): после истории цен тикает сроки
 *   вкладов и кредитов по всем 12 слотам, выплачивает вклады и погашает кредиты,
 *   достигшие срока: сумма слота вклада начисляется на баланс, сумма слота кредита
 *   списывается с баланса (отрицательный баланс допустим), итоговые суммы вкладов
 *   и кредитов уменьшаются на слот, месячный слот и срок обнуляются. Обращений
 *   к источнику случайности нет;
 * - payload события (change `add-bank-payouts`): поля `depositPayout`/`loanRepayment`
 *   получают суммарные выплату и погашение этого закрытия; без событий срока оба поля
 *   остаются `null` (значения по умолчанию декларации).
 * - отчёт о расходах месяца (change `polish-month-report`): после обработки сроков
 *   собирается [PayoutReport] только из месячных начислений — расходные пункты со знаком
 *   минус и направлением `WRITE_OFF`. Пункт, сумма которого после округления `HALF_UP`
 *   до целых гроблей равна `0`, исключается; итог — отрицательная сумма округлённых
 *   значений отображаемых пунктов (`BigDecimal` scale 2). Банковские пункты в отчёт
 *   не входят: выплата и погашение остаются полями `BankUpdate`. Отчёт не расходует
 *   случайность и не меняет формулы.
 * - раздел имущества в payload (change `add-estate-state`; change `add-estate-market`):
 *   `estate` берётся из входного снимка (`session.estate`) и равен полю имущества
 *   снимка результата: ключи (или их отсутствие) и стоимости авто и дома (отсутствие
 *   ключа — стоимость 0), страховочные поля авто и дома (флаг и процент покрытия),
 *   запасы нефти и земли; имущество расчётом не меняется, розыгрышей раздел не
 *   расходует, формулы, число и порядок розыгрышей месяца прежние.
 *
 * Не подчиняет счета периодичности оригинала (дом — каждый третий месяц, земля — каждый
 * четвёртый), не трогает запасы имущества (`Estate.oil`/`Estate.land`), таблицы
 * стоимостей активов и банковские операции.
 *
 * Источник: `openspec/changes/add-month-events/specs/game/month/spec.md`;
 * change `add-month-recalc` (фаза A, блоки 5, 6a, 6c, 7), design §«Календарные номера
 * месяца», §«Порядок фаз и розыгрышей месяца», §«Payload и история при не-обновлении цен»;
 * change `add-bank-accrual` (блок 4 по слотам), дельта `game/month` «Начисление процентов
 * банка по слотам», design §«Формула и порядок блока 4»;
 * change `add-bank-payouts` (обработка сроков, выплата вклада), design §«Размещение
 * обработки сроков внутри месячного расчёта», §«Правила выплаты и погашения»;
 * change `add-month-payout-report` (сборка отчёта), design §«Единственная точка сборки
 * отчёта в месячном расчёте»;
 * change `polish-month-report` (отчёт о расходах: только начисления, фильтрация нулевых
 * строк, итог по отображаемым пунктам), design §«Состав отчёта: банковские пункты
 * исключаются в ядре», §«Фильтрация нулевых строк — единая точка в ядре»,
 * §«Итог отчёта: отрицательная сумма отображаемых строк»;
 * RE: `reverse/STATE_7.48.md` §9 (фазы 8 и 10 дневного цикла), §10 (EndOfMonth,
 * `UpdatePrices`), §15 (связка ставок).
 */
object MonthClose {

    /** Минимальное начисление месяца в копейках: `0.01`. */
    const val CHARGE_MIN_CENTS: Int = 1

    /** Верхняя граница розыгрыша начисления (исключающая) в копейках: `1000.00`. */
    const val CHARGE_UNTIL_CENTS: Int = 100_001

    /** Верхняя граница розыгрыша доли налога на дом (исключающая): `nextInt(0, 15)`. */
    private const val HOUSE_TAX_SHARE_UNTIL: Int = 15

    /** Прибавка к розыгрышу доли налога на дом: `+ 7`. */
    private const val HOUSE_TAX_SHARE_MIN: Long = 7L

    /** Верхняя граница розыгрыша доли налога на землю (исключающая): `nextInt(0, 7)`. */
    private const val LAND_TAX_SHARE_UNTIL: Int = 7

    /** Прибавка к розыгрышу доли налога на землю: `+ 1`. */
    private const val LAND_TAX_SHARE_MIN: Long = 1L

    /** Прибавка к формуле ставок блока 5: `+ 3`. */
    private const val BANK_RATE_MIN: Int = 3

    /** Порог clamp-а долговой ставки (включительно): `debtInterest > 40`. */
    private const val DEBT_RATE_CLAMP_THRESHOLD: Int = 40

    /** Верхняя граница розыгрыша замены долговой ставки (исключающая): `nextInt(0, 9)`. */
    private const val DEBT_RATE_CLAMP_UNTIL: Int = 9

    /** Прибавка к розыгрышу замены долговой ставки: `+ 31`. */
    private const val DEBT_RATE_CLAMP_MIN: Int = 31

    /** Порог планового пересчёта цен (блок 6c): при `R < 0.75` цены пересчитываются. */
    private const val PRICE_RECALC_THRESHOLD: Double = 0.75

    /** Верхняя граница raw-розыгрыша добавки цены земли (исключающая): `nextInt(0, 200)` → `[0..199]`. */
    private const val LAND_PRICE_GAIN_UNTIL: Int = 200

    /** База размерности raw-розыгрыша вычитаемого цены земли: `Random(month × 20)` → `[0..month×20−1]`. */
    private const val LAND_PRICE_LOSS_MONTH_FACTOR: Int = 20

    /** Верхняя граница розыгрыша сброса цены земли (исключающая): `nextInt(0, 200)`. */
    private const val LAND_PRICE_RESET_UNTIL: Int = 200

    /** Прибавка к розыгрышу сброса цены земли: `+ 200`. */
    private const val LAND_PRICE_RESET_MIN: Int = 200

    /** Нижняя граница цены земли; при выходе за неё цена сбрасывается. */
    private val LAND_PRICE_MIN: BigDecimal = BigDecimal.valueOf(22L)

    /** Верхняя граница цены земли; при выходе за неё цена сбрасывается. */
    private val LAND_PRICE_MAX: BigDecimal = BigDecimal.valueOf(500L)

    /** База размерности raw-розыгрыша добавки цены нефти: `Random(month × 2)` → `[0..month×2−1]`. */
    private const val OIL_PRICE_GAIN_MONTH_FACTOR: Int = 2

    /** Верхняя граница raw-розыгрыша вычитаемого цены нефти (исключающая): `nextInt(0, 20)` → `[0..19]`. */
    private const val OIL_PRICE_LOSS_UNTIL: Int = 20

    /** Верхняя граница розыгрыша сброса цены нефти (исключающая): `nextInt(0, 20)`. */
    private const val OIL_PRICE_RESET_UNTIL: Int = 20

    /** Прибавка к розыгрышу сброса цены нефти: `+ 20`. */
    private const val OIL_PRICE_RESET_MIN: Int = 20

    /** Нижняя граница мировой цены нефти; при выходе за неё цена сбрасывается. */
    private val OIL_PRICE_MIN: BigDecimal = BigDecimal.valueOf(140L)

    /** Верхняя граница мировой цены нефти; при выходе за неё цена сбрасывается. */
    private val OIL_PRICE_MAX: BigDecimal = BigDecimal.valueOf(180L)

    /** Делитель процентов доли: `7 / 100.0 = 0.07`. */
    private const val PERCENT_DIVISOR: Double = 100.0

    /** Масштаб коэффициента отопления до денежного округления. */
    private const val HEATING_FACTOR_SCALE: Int = 10

    /** Делитель процентов ставки слота: `rate / 100`. */
    private val PERCENT: BigDecimal = BigDecimal.valueOf(100L)

    /**
     * Применяет месячный расчёт к [session] на границе месяца.
     *
     * @param previousDate последний день закрываемого месяца; из него берутся
     *   [MonthClosed.closedMonth] и номер закрывшегося месяца для фазы A
     * @param nextDate первый день наступившего месяца; его номер выбирает слот истории цен
     *   и размерности планового пересчёта цен
     * @param random единый источник случайности партии; фаза A расходует `nextDouble`
     *   отопления и условные розыгрыши долей налогов после трёх начислений, блок 5 —
     *   четыре `nextDouble` после начисления процентов (пара `R1`, `R2` долговой ставки,
     *   затем пара `R1`, `R2` кредитной), clamp 6a — условный `nextInt`, блок 6c — один
     *   `nextDouble` порога и условные розыгрыши `UpdatePrices`
     */
    fun close(
        session: GameSession,
        previousDate: LocalDate,
        nextDate: LocalDate,
        random: RandomSource,
    ): MonthCloseResult {
        val income = charge(random)
        val house = charge(random)
        val land = charge(random)

        val charges = listOf(
            TaxCharge(kind = TaxKind.INCOME, amount = income),
            TaxCharge(kind = TaxKind.HOUSE, amount = house),
            TaxCharge(kind = TaxKind.LAND, amount = land),
        )

        val closedMonth = YearMonth.from(previousDate)
        val heatingOilCost = seasonalHeatingCost(session.world.globalOilPrice, closedMonth.monthValue, random)
        val houseTaxMultiplier = recalculatedHouseTax(session.world.houseTaxMultiplier, closedMonth.monthValue, random)
        val landTaxMultiplier = recalculatedLandTax(session.world.landTaxMultiplier, closedMonth.monthValue, random)

        val balance = MoneyMath.normalize(
            session.player.balance
                .subtract(income)
                .subtract(house)
                .subtract(land),
        )

        val depositsPrevious = session.bank.depositsTotal
        val loansPrevious = session.bank.loansTotal
        val accruedBank = accrueSlots(session.bank)
        val depositsCurrent = accruedBank.depositsTotal
        val loansCurrent = accruedBank.loansTotal

        val nextMonth = nextDate.monthValue
        // Блок 5: у каждой ставки своя пара RandomReal; сначала долговая, затем
        // кредитная, внутри пары — сначала R1 (слагаемое R1/(nextMonth + 2)), затем
        // R2 (слагаемое R2/8.0). Пары не переиспользуются между ставками.
        val debtR1 = random.nextDouble()
        val debtR2 = random.nextDouble()
        val debtRate = recalculatedBankRate(session.player.notability, nextMonth, debtR1, debtR2)
        val creditR1 = random.nextDouble()
        val creditR2 = random.nextDouble()
        val creditRate = recalculatedBankRate(session.player.notability, nextMonth, creditR1, creditR2)
        val debtInterest = clampedDebtRate(debtRate, random)
        val creditInterest = creditRate

        val priceRecalculation = if (random.nextDouble() < PRICE_RECALC_THRESHOLD) {
            recalculatePrices(session.world.landPrice, session.world.globalOilPrice, nextMonth, random)
        } else {
            null
        }
        val landPrice = priceRecalculation?.landPrice ?: session.world.landPrice
        val oilPrice = priceRecalculation?.oilPrice ?: session.world.globalOilPrice

        val monthIndex = nextMonth - 1
        val landHistory = session.monthly.landHistory.toMutableList()
        landHistory[monthIndex] = landPrice
        val oilHistory = session.monthly.oilHistory.toMutableList()
        oilHistory[monthIndex] = oilPrice

        val settled = settleBankTerms(accruedBank, balance)
        val payoutReport = buildPayoutReport(charges)

        // Цена меняется только единой точкой `World`: закрытие месяца дописывает ровно
        // одну запись в каждый ряд (в том числе при отсутствии пересчёта — значение
        // прежней цены), инвариант «последняя запись = текущая цена» держит `init`.
        val updatedWorld = session.world
            .withNewMonthPrices(landPrice = landPrice, oilPrice = oilPrice)
            .copy(
                heatingOilCost = heatingOilCost,
                houseTaxMultiplier = houseTaxMultiplier,
                landTaxMultiplier = landTaxMultiplier,
                creditInterest = creditInterest,
                debtInterest = debtInterest,
            )

        val updatedSession = session.copy(
            world = updatedWorld,
            player = session.player.copy(
                balance = settled.balance,
            ),
            bank = settled.bank,
            monthly = session.monthly.copy(
                landHistory = landHistory,
                oilHistory = oilHistory,
            ),
        )

        val event = MonthClosed(
            closedMonth = closedMonth,
            estate = session.estate,
            taxes = charges,
            bankUpdate = BankUpdate(
                deposits = MoneyDelta(previous = depositsPrevious, current = depositsCurrent),
                loans = MoneyDelta(previous = loansPrevious, current = loansCurrent),
                depositPayout = settled.depositPayout,
                loanRepayment = settled.loanRepayment,
            ),
            priceUpdates = if (priceRecalculation != null) {
                listOf(
                    PriceUpdate(asset = PriceAsset.LAND, previous = session.world.landPrice, current = landPrice),
                    PriceUpdate(asset = PriceAsset.OIL, previous = session.world.globalOilPrice, current = oilPrice),
                )
            } else {
                emptyList()
            },
            payoutReport = payoutReport,
        )

        return MonthCloseResult(session = updatedSession, event = event)
    }

    /** Начисление месяца: один розыгрыш в копейках в диапазоне `0.01..1000.00`. */
    private fun charge(random: RandomSource): BigDecimal =
        MoneyMath.ofCents(random.nextInt(fromInclusive = CHARGE_MIN_CENTS, untilExclusive = CHARGE_UNTIL_CENTS))

    /**
     * Сезонная стоимость отопления: `globalOilPrice × (1 + R) / K`, денежное округление
     * scale 2. [closedMonth] — номер закрывшегося месяца: `K = 2` для `{1, 2, 11, 12}`,
     * `K = 3` для `{3, 10}`, иначе `K = 4`.
     */
    private fun seasonalHeatingCost(
        globalOilPrice: BigDecimal,
        closedMonth: Int,
        random: RandomSource,
    ): BigDecimal {
        val seasonalFactor = BigDecimal.valueOf(1.0 + random.nextDouble())
            .divide(BigDecimal.valueOf(heatingDivisor(closedMonth).toLong()), HEATING_FACTOR_SCALE, MoneyMath.ROUNDING)
        return MoneyMath.multiplyBy(globalOilPrice, seasonalFactor)
    }

    /** Делитель сезонного коэффициента отопления по номеру закрывшегося месяца. */
    private fun heatingDivisor(closedMonth: Int): Int = when (closedMonth) {
        1, 2, 11, 12 -> 2
        3, 10 -> 3
        else -> 4
    }

    /**
     * Доля налога на дом: при месяце, кратном трём, — `(nextInt(0, 15) + 7) / 100.0`,
     * иначе прежнее значение без розыгрыша.
     */
    private fun recalculatedHouseTax(
        current: Double,
        closedMonth: Int,
        random: RandomSource,
    ): Double = if (closedMonth % 3 == 0) {
        (random.nextInt(fromInclusive = 0, untilExclusive = HOUSE_TAX_SHARE_UNTIL) + HOUSE_TAX_SHARE_MIN) / PERCENT_DIVISOR
    } else {
        current
    }

    /**
     * Доля налога на землю: при месяце, кратном четырём, — `(nextInt(0, 7) + 1) / 100.0`,
     * иначе прежнее значение без розыгрыша.
     */
    private fun recalculatedLandTax(
        current: Double,
        closedMonth: Int,
        random: RandomSource,
    ): Double = if (closedMonth % 4 == 0) {
        (random.nextInt(fromInclusive = 0, untilExclusive = LAND_TAX_SHARE_UNTIL) + LAND_TAX_SHARE_MIN) / PERCENT_DIVISOR
    } else {
        current
    }

    /**
     * Ставка блока 5: `trunc(notability × (1/10 + R2/8.0 + R1/(nextMonth + 2))) + 3`,
     * где `trunc` — усечение вниз положительного результата (`toInt`), `nextMonth` —
     * номер наступившего месяца. Формула вычисляется отдельно для каждой ставки по её
     * собственной паре `R1`/`R2`; долговая затем проходит clamp блока 6a.
     */
    internal fun recalculatedBankRate(
        notability: Double,
        nextMonth: Int,
        r1: Double,
        r2: Double,
    ): Int = (notability * (1.0 / 10.0 + r2 / 8.0 + r1 / (nextMonth + 2))).toInt() + BANK_RATE_MIN

    /**
     * Clamp блока 6a: если ставка больше `40` (то есть `41` и выше), долговая ставка
     * заменяется на `nextInt(0, 9) + 31` из диапазона `[31..39]`, иначе остаётся прежней.
     * `nextInt(0, 9)` — raw-семантика розыгрыша `Random(9)` (`[0..8]`), эквивалентная
     * обёртке `0DB6:19C0` оригинала. Кредитная ставка clamp-ом не меняется.
     */
    private fun clampedDebtRate(rate: Int, random: RandomSource): Int =
        if (rate > DEBT_RATE_CLAMP_THRESHOLD) {
            random.nextInt(fromInclusive = 0, untilExclusive = DEBT_RATE_CLAMP_UNTIL) + DEBT_RATE_CLAMP_MIN
        } else {
            rate
        }

    /**
     * Блок 4 (`reverse/STATE_7.48.md` §10, `0B4C..0E7E`): начисление процентов по
     * месячным слотам вкладов и кредитов.
     *
     * Воспроизводит последовательность оригинала: итоговые суммы `loans_sum[P]` /
     * `deposits_sum[P]` сначала обнуляются (`0B53..0B5B` / `0B72..0B7C`), затем одним
     * проходом `m = 1..12` (`0B8E`/`0B95`/`0E77`/`0E7E`) для каждого месяца начисляется
     * сначала кредитный слот, потом вкладной:
     * - `loans[m][P] > 0`: `loans[m][P] += loans[m][P] × loan_rate[m][P] / 100.0`
     *   (ставка `430Ch + M×5 + P` @`0BE7`; запись `@0C8C`), затем
     *   `loans_sum[P] += loans[m][P]` (@`0CFC`);
     * - `deposits[m][P] > 0`: `deposits[m][P] += deposits[m][P] × deposit_rate[m][P] / 100.0`
     *   (ставка `4348h + M×5 + P` @`0D56`; запись `@0DFB`), затем
     *   `deposits_sum[P] += deposits[m][P]` (@`0E6B`).
     *
     * Итоги накапливаются внутри прохода из уже начисленных (нормированных) слотов,
     * поэтому они всегда равны сумме слотов и расходящиеся сохранённые итоги
     * исправляются. Нулевые слоты пропускаются полностью (`ja` по нулю): ни записи,
     * ни прибавления к итогу. Слот со ставкой `0` начисляет `+0` и входит в итог;
     * участвуют только слоты строго больше нуля.
     *
     * Ставки слотов связаны с мировыми ставками на момент открытия операции (§15:
     * `loan_rate := credit_interest`, `deposit_rate := debt_interest`); начисление
     * читает сохранённые ставки как есть и мировые ставки не пересчитывает.
     *
     * Арифметика: `BigDecimal.valueOf(rate)` даёт точное десятичное представление `Double`;
     * деление на 100 точное (без округления); умножение — [MoneyMath.multiplyBy];
     * слот записывается с одним округлением `HALF_UP` до scale 2 (граница записи
     * слота); итоги суммируются из уже нормированных слотов.
     */
    private fun accrueSlots(bank: BankState): BankState {
        val loans = bank.loans.toMutableList()
        val deposits = bank.deposits.toMutableList()
        var loansTotal = BigDecimal.ZERO
        var depositsTotal = BigDecimal.ZERO
        for (month in 0 until BankState.MONTHS_COUNT) {
            if (loans[month] > BigDecimal.ZERO) {
                loans[month] = accrueSlot(loans[month], bank.loanRates[month])
                loansTotal += loans[month]
            }
            if (deposits[month] > BigDecimal.ZERO) {
                deposits[month] = accrueSlot(deposits[month], bank.depositRates[month])
                depositsTotal += deposits[month]
            }
        }
        return bank.copy(
            depositsTotal = MoneyMath.normalize(depositsTotal),
            loansTotal = MoneyMath.normalize(loansTotal),
            deposits = deposits,
            loans = loans,
        )
    }

    /** Слот с процентами по ставке [rate] (в процентах): `slot + slot × rate / 100`. */
    private fun accrueSlot(slot: BigDecimal, rate: Double): BigDecimal {
        val interest = MoneyMath.multiplyBy(slot, BigDecimal.valueOf(rate).divide(PERCENT))
        return MoneyMath.normalize(slot.add(interest))
    }

    /**
     * Тик сроков, выплата вкладов и погашение кредитов, достигших срока
     * (change `add-bank-payouts`).
     *
     * Выполняется после начисления процентов и истории цен, до сборки снапшота и payload:
     * 1. срок каждого ненулевого `depositMaturity[i]` / `loanDue[i]` уменьшается на
     *    единицу по всем 12 слотам ([tickedTerm]); слоты с нулевым сроком не тикаются;
     * 2. вклад, срок которого тиком обнулился, выплачивается: сумма слота начисляется
     *    на баланс (`balance + slot`), итоговая сумма вкладов уменьшается ровно на слот,
     *    месячный слот и срок обнуляются (`reverse/STATE_7.48.md` §9, фаза 10:
     *    `balance += deposits[m][P]; deposits_sum -= deposits[m][P]`);
     * 3. кредит, срок которого тиком обнулился, погашается: сумма слота списывается
     *    с баланса (`balance − slot`, отрицательный баланс допускается — банкротство
     *    не выполняется), итоговая сумма кредитов уменьшается ровно на слот, месячный
     *    слот и срок обнуляются (design §«Правила выплаты и погашения»).
     *
     * Сумма выплаты и погашения — слот целиком, включая проценты того же закрытия
     * (начисление блока 4 уже применено). Источник случайности не используется. Слот
     * с ненулевым сроком и нулевой суммой (невозможное состояние механики) закрывается
     * без денежного движения.
     *
     * Суммы выплаты и погашения собираются по всем слотам вида, закрывшимся этим
     * закрытием: в декларации payload на каждый вид приходится одно поле, поэтому в него
     * попадает суммарная величина всех событий срока закрытия (design §«Заполнение
     * payload-полей и совместимость консюмеров», drift D3 плана цикла). Вид без событий
     * срока возвращается как `null` — соответствующее поле payload остаётся без значения.
     *
     * Решение design по `loansTotal`: постановка называет уменьшение итоговой суммы
     * только для вклада; для кредита оно принимается по симметрии с вкладом
     * и семантикой «общая сумма активных обязательств». Без уменьшения `loansTotal`
     * перестаёт совпадать с суммой активных слотов, что искажает начисления следующих
     * закрытий и прежний состав payload (design §«Правила выплаты и погашения»,
     * обоснование).
     */
    private fun settleBankTerms(bank: BankState, balance: BigDecimal): BankTermsSettlement {
        val depositMaturity = bank.depositMaturity.toMutableList()
        val loanDue = bank.loanDue.toMutableList()
        for (month in 0 until BankState.MONTHS_COUNT) {
            depositMaturity[month] = tickedTerm(depositMaturity[month])
            loanDue[month] = tickedTerm(loanDue[month])
        }

        val deposits = bank.deposits.toMutableList()
        var depositsTotal = bank.depositsTotal
        val loans = bank.loans.toMutableList()
        var loansTotal = bank.loansTotal
        var settledBalance = balance
        var depositPayout: BigDecimal? = null
        var loanRepayment: BigDecimal? = null
        for (month in 0 until BankState.MONTHS_COUNT) {
            val reachedTerm = bank.depositMaturity[month] > 0.0 && depositMaturity[month] == 0.0
            if (reachedTerm && deposits[month] > BigDecimal.ZERO) {
                val closingSum = deposits[month]
                settledBalance = MoneyMath.normalize(settledBalance.add(closingSum))
                depositsTotal = MoneyMath.normalize(depositsTotal.subtract(closingSum))
                depositPayout = sumOfTermEvents(depositPayout, closingSum)
                deposits[month] = MoneyMath.of(0)
            }
        }
        for (month in 0 until BankState.MONTHS_COUNT) {
            val reachedTerm = bank.loanDue[month] > 0.0 && loanDue[month] == 0.0
            if (reachedTerm && loans[month] > BigDecimal.ZERO) {
                val closingSum = loans[month]
                settledBalance = MoneyMath.normalize(settledBalance.subtract(closingSum))
                loansTotal = MoneyMath.normalize(loansTotal.subtract(closingSum))
                loanRepayment = sumOfTermEvents(loanRepayment, closingSum)
                loans[month] = MoneyMath.of(0)
            }
        }

        return BankTermsSettlement(
            bank = bank.copy(
                depositsTotal = depositsTotal,
                loansTotal = loansTotal,
                deposits = deposits,
                loans = loans,
                depositMaturity = depositMaturity,
                loanDue = loanDue,
            ),
            balance = settledBalance,
            depositPayout = depositPayout,
            loanRepayment = loanRepayment,
        )
    }

    /** Сумма событий срока одного вида: накопленное значение плюс закрывшийся слот. */
    private fun sumOfTermEvents(accumulated: BigDecimal?, closingSum: BigDecimal): BigDecimal =
        MoneyMath.normalize((accumulated ?: BigDecimal.ZERO).add(closingSum))

    /**
     * Отчёт о расходах закрытия месяца (change `polish-month-report`): единственная точка
     * сборки, из тех же начислений, что попадают в `taxes` события.
     *
     * Пункты — только месячные начисления (`charges`) в их порядке, со знаком минус
     * и направлением [PayoutDirection.WRITE_OFF]. Банковские события срока в отчёт
     * не входят: их суммы остаются полями `BankUpdate`. Пункт, сумма которого после
     * округления `HALF_UP` до целых гроблей равна `0`, исключается. Итог — отрицательная
     * сумма округлённых значений отображаемых пунктов, `BigDecimal` scale 2; пустой
     * отчёт допустим. Источник случайности не используется.
     */
    private fun buildPayoutReport(charges: List<TaxCharge>): PayoutReport {
        val items = charges.mapNotNull { charge ->
            val amount = charge.amount.negate()
            if (roundedGrobels(amount).signum() == 0) {
                null
            } else {
                PayoutItem(
                    kind = charge.kind.toPayoutKind(),
                    amount = amount,
                    direction = PayoutDirection.WRITE_OFF,
                )
            }
        }
        val total = MoneyMath.normalize(
            items.fold(BigDecimal.ZERO) { sum, item -> sum.add(roundedGrobels(item.amount)) },
        )
        return PayoutReport(items = items, total = total)
    }

    /** Сумма, округлённая `HALF_UP` до целых гроблей: общее правило фильтрации и итога отчёта. */
    private fun roundedGrobels(amount: BigDecimal): BigDecimal = amount.setScale(0, MoneyMath.ROUNDING)

    /** Вид статьи отчёта, соответствующий виду месячного начисления. */
    private fun TaxKind.toPayoutKind(): PayoutKind = when (this) {
        TaxKind.INCOME -> PayoutKind.INCOME_TAX
        TaxKind.HOUSE -> PayoutKind.HOUSE_BILL
        TaxKind.LAND -> PayoutKind.LAND_BILL
    }

    /** Срок после месячного тика: положительный уменьшается на единицу, нулевой не меняется. */
    private fun tickedTerm(term: Double): Double = if (term > 0.0) term - 1.0 else term

    /**
     * Результат обработки сроков: банк после тика/выплат, новый баланс игрока и суммарные
     * выплата/погашение закрытия (`null` — событий срока этого вида не было).
     */
    private data class BankTermsSettlement(
        val bank: BankState,
        val balance: BigDecimal,
        val depositPayout: BigDecimal?,
        val loanRepayment: BigDecimal?,
    )

    /**
     * Плановый пересчёт цен (`UpdatePrices` §10, блок 6c) одним вызовом.
     *
     * Границы розыгрышей — raw `[0..n−1]` (`Random(n)` → `1462:0E4F`, STATE §10):
     * - Земля: сначала вычитаемое `Random(month × 20)` из `[0..month×20−1]` (@1304),
     *   затем добавка `Random(200)` из `[0..199]` (@1317);
     *   `landPrice += добавка − вычитаемое`. При выходе за `[22.0..500.0]` цена
     *   заменяется на `Random(200) + 200` из `[200..399]`.
     * - Нефть: сначала добавка `Random(month × 2)` из `[0..month×2−1]` (@139F), затем
     *   вычитаемое `Random(20)` из `[0..19]` (@13B2);
     *   `globalOilPrice += добавка − вычитаемое`. При выходе за `[140.0..180.0]` цена
     *   заменяется на `Random(20) + 20` из `[20..39]`.
     *
     * [month] — номер наступившего месяца. Границы условий сброса включительно: цена,
     * равная границе, сбросом не заменяется. Розыгрыш сброса потребляется только при
     * выходе за границы; порядок «сначала земля, затем нефть».
     */
    private fun recalculatePrices(
        landPrice: BigDecimal,
        oilPrice: BigDecimal,
        month: Int,
        random: RandomSource,
    ): PriceRecalculation {
        val landLoss = random.nextInt(fromInclusive = 0, untilExclusive = month * LAND_PRICE_LOSS_MONTH_FACTOR)
        val landGain = random.nextInt(fromInclusive = 0, untilExclusive = LAND_PRICE_GAIN_UNTIL)
        val recalculatedLand = MoneyMath.normalize(landPrice.add(BigDecimal.valueOf((landGain - landLoss).toLong())))
        val newLandPrice = if (recalculatedLand < LAND_PRICE_MIN || recalculatedLand > LAND_PRICE_MAX) {
            MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = LAND_PRICE_RESET_UNTIL) + LAND_PRICE_RESET_MIN)
        } else {
            recalculatedLand
        }

        val oilGain = random.nextInt(fromInclusive = 0, untilExclusive = month * OIL_PRICE_GAIN_MONTH_FACTOR)
        val oilLoss = random.nextInt(fromInclusive = 0, untilExclusive = OIL_PRICE_LOSS_UNTIL)
        val recalculatedOil = MoneyMath.normalize(oilPrice.add(BigDecimal.valueOf((oilGain - oilLoss).toLong())))
        val newOilPrice = if (recalculatedOil < OIL_PRICE_MIN || recalculatedOil > OIL_PRICE_MAX) {
            MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = OIL_PRICE_RESET_UNTIL) + OIL_PRICE_RESET_MIN)
        } else {
            recalculatedOil
        }

        return PriceRecalculation(landPrice = newLandPrice, oilPrice = newOilPrice)
    }

    /** Результат планового пересчёта цен: новые цена земли и мировая цена нефти. */
    private data class PriceRecalculation(
        val landPrice: BigDecimal,
        val oilPrice: BigDecimal,
    )
}
