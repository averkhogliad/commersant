package net.averkhoglyad.commersant.core.application.startup

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.MonthlyStructures
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.sqrt

/**
 * Параметры операции «старт партии».
 *
 * Смена даты и длительность игрового дня — конфигурация движка (change `add-game-time`),
 * поэтому в снимке сессии хранится только стартовая дата.
 */
data class StartGameConfig(
    val startDate: LocalDate = GameSession.START_DATE,
)

/**
 * Операция «старт партии»: случайный разбор мира по эталону оригинала.
 *
 * Шаги выполняются в порядке `InitEconomyForAllPlayers` (AC-S3..S9): мир, заметность и
 * отопление, месячные структуры и единое банковское состояние, глобальные параметры,
 * имущество, активы и паспорт игрока. Порядок розыгрышей детерминирован составом
 * операции: при фиксированном источнике случайности результат воспроизводим. Банковское
 * состояние создаётся нулями без обращений к источнику случайности
 * (`reverse/STATE_7.48.md` §8.1.0; `docs/original/2 §10.4`).
 *
 * `UpdatePrices()` на старте не вызывается: эталон §10.6 расходится с задачами среза.
 *
 * Стартовый снимок содержит по одной записи помесячной истории цен земли и нефти,
 * равной разыгранной цене: [World] создаётся конструктором, умолчания которого задают
 * первую запись ряда и инвариант «последняя запись = текущая цена» с первой публикации
 * (`openspec/changes/add-price-history/specs/game/world/spec.md`, сценарий «Старт партии»).
 *
 * Имущество заполняется по разыгранным уровням авто и дома (`Random(7) + 1`): ключ
 * берётся из [AssetKeyCatalog], стоимость — из сгенерированной таблицы цен, страховка —
 * из параметров мира (`carPayoutRoll` для авто, `insurancePercent` для дома) с флагом
 * `false`. Число и порядок обращений к источнику случайности не меняются
 * (`openspec/changes/refactor-level-asset-vo/specs/game/estate/spec.md`).
 *
 * Снимок отдаёт предложения [GameSession.assetOffers], построенные из сгенерированных
 * таблиц цен: только уровни с положительной ценой, ключи из [AssetKeyCatalog], признак
 * сломанной модели авто — из [World.brokenCarModels], у домов всегда `false`. Построение
 * предложений не обращается к источнику случайности.
 *
 * Источник: `docs/original/2 §10`; `reverse/STATE_7.48.md` §10; критерии AC-S3..S9.
 */
fun startNewGame(
    name: String,
    config: StartGameConfig,
    random: RandomSource,
): GameSession {
    require(PlayerName.isValid(name)) {
        "player name must be non-blank and at most ${PlayerName.MAX_LENGTH} characters, was '$name'"
    }

    val houseTaxMultiplier = (random.nextInt(fromInclusive = 0, untilExclusive = 15) + 7) / 100.0
    val landTaxMultiplier = (random.nextInt(fromInclusive = 0, untilExclusive = 7) + 1) / 100.0
    val landPrice = MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = 200) + 200)
    val globalOilPrice = MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = 20) + 20)

    val notability = notability(random.nextDouble())
    val heatingOilCost = heatingOilCost(roll = random.nextDouble(), notability = notability)

    val monthly = initMonthlyStructures(random)
    val bank = zeroBankState()

    val incomeTaxRate = (random.nextInt(fromInclusive = 0, untilExclusive = 3) + 1).toDouble()
    val creditInterest = random.nextInt(fromInclusive = 0, untilExclusive = 10) + 8
    val debtInterest = random.nextInt(fromInclusive = 0, untilExclusive = 10) + 8
    val carPayoutRoll = random.nextInt(fromInclusive = 0, untilExclusive = 50) + 50
    val insurancePercent = random.nextInt(fromInclusive = 0, untilExclusive = 50) + 50

    val brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { false }

    val land = (random.nextInt(fromInclusive = 0, untilExclusive = 50) + 50).toDouble()
    val oil = (random.nextInt(fromInclusive = 0, untilExclusive = 150) + 150).toDouble()
    val balance = initialBalance(
        roll = random.nextInt(fromInclusive = 0, untilExclusive = 20_000),
        land = land,
        landPrice = landPrice,
    )
    val carLevel = random.nextInt(fromInclusive = 0, untilExclusive = 7) + 1
    val houseLevel = random.nextInt(fromInclusive = 0, untilExclusive = 7) + 1

    val prices = generateAssetPrices(
        notability = notability,
        carLevel = carLevel,
        houseLevel = houseLevel,
        random = random,
    )
    val assetOffers = buildAssetOffers(prices = prices, brokenCarModels = brokenCarModels)
    val carKey = AssetKeyCatalog.carKey(carLevel)
    val houseKey = AssetKeyCatalog.houseKey(houseLevel)
    val carPrice = prices.carValue(carLevel)
    val housePrice = prices.houseValue(houseLevel)

    val birthdayMonth = random.nextInt(fromInclusive = 1, untilExclusive = 13)
    val birthdayDay = random.nextInt(
        fromInclusive = 1,
        untilExclusive = daysInMonth(year = config.startDate.year, month = birthdayMonth) + 1,
    )

    return GameSession(
        date = config.startDate,
        world = World(
            houseTaxMultiplier = houseTaxMultiplier,
            landTaxMultiplier = landTaxMultiplier,
            landPrice = landPrice,
            globalOilPrice = globalOilPrice,
            heatingOilCost = heatingOilCost,
            incomeTaxRate = incomeTaxRate,
            creditInterest = creditInterest,
            debtInterest = debtInterest,
            carPayoutRoll = carPayoutRoll,
            insurancePercent = insurancePercent,
            brokenCarModels = brokenCarModels,
        ),
        player = Player(
            name = name,
            notability = notability,
            balance = balance,
            birthday = LocalDate.of(config.startDate.year, birthdayMonth, birthdayDay),
            mafiaPercent = 0,
        ),
        estate = Estate(
            car = OwnedAsset(
                key = carKey,
                value = carPrice,
                insurance = AssetInsurance(insured = false, coveragePercent = carPayoutRoll),
            ),
            house = OwnedAsset(
                key = houseKey,
                value = housePrice,
                insurance = AssetInsurance(insured = false, coveragePercent = insurancePercent),
            ),
            oil = oil,
            land = land,
        ),
        bank = bank,
        monthly = monthly,
        assetOffers = assetOffers,
    )
}

/**
 * Персональная «заметность» игрока: `(√(RandomReal × 50000 + 50000) / 3)²`.
 * Диапазон — `[5556..11112)` (AC-S4). Не-денежная величина, остаётся `Double`.
 */
private fun notability(roll: Double): Double {
    val value = sqrt(roll * 50_000.0 + 50_000.0) / 3.0
    return value * value
}

/**
 * Стартовое отопление: `RandomReal × notability / 4`, денежная величина со scale 2.
 *
 * `notability` — не-денежный коэффициент, переводится в `BigDecimal` на границе без
 * предварительного округления; деление на 4 точное (степень двойки), поэтому округление
 * до денежного масштаба выполняется один раз в конце.
 */
private fun heatingOilCost(roll: Double, notability: Double): BigDecimal =
    MoneyMath.multiplyBy(
        amount = BigDecimal.valueOf(notability),
        factor = BigDecimal.valueOf(roll).divide(BigDecimal.valueOf(4L)),
    )

/**
 * Стартовый баланс: `RandomInt(0..19999) + land × landPrice + 20000`, денежная величина.
 *
 * `land` — не-денежное количество акров, переводится в `BigDecimal` на границе.
 */
private fun initialBalance(roll: Int, land: Double, landPrice: BigDecimal): BigDecimal =
    MoneyMath.normalize(
        MoneyMath.multiplyBy(landPrice, BigDecimal.valueOf(land))
            .add(MoneyMath.of(roll))
            .add(MoneyMath.of(20_000)),
    )

/**
 * Месячные истории цен.
 *
 * Розыгрыши перемежаются по месяцам, как в эталоне: сначала цена земли, затем цена нефти.
 * Истории цен — денежные величины со scale 2.
 */
private fun initMonthlyStructures(random: RandomSource): MonthlyStructures {
    val landHistory = ArrayList<BigDecimal>(MonthlyStructures.MONTHS_COUNT)
    val oilHistory = ArrayList<BigDecimal>(MonthlyStructures.MONTHS_COUNT)

    repeat(MonthlyStructures.MONTHS_COUNT) {
        landHistory += MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = 200) + 200)
        oilHistory += MoneyMath.of(random.nextInt(fromInclusive = 0, untilExclusive = 20) + 20)
    }

    return MonthlyStructures(
        landHistory = landHistory,
        oilHistory = oilHistory,
    )
}

/**
 * Единое банковское состояние на старте: нулевые суммы и нулевые месячные массивы.
 *
 * Эталон §10 обнуляет банковские величины в цикле по месяцам
 * (`reverse/STATE_7.48.md` §8.1.0; `docs/original/2 §10.4`), розыгрышей здесь нет:
 * создание состояния не добавляет и не переставляет обращения к [RandomSource].
 * Суммы — денежные `BigDecimal` со scale 2, ставки и сроки — не-денежные `Double`.
 */
private fun zeroBankState(): BankState {
    val moneyZeros = List(BankState.MONTHS_COUNT) { MoneyMath.of(0) }
    val nonMoneyZeros = List(BankState.MONTHS_COUNT) { 0.0 }

    return BankState(
        depositsTotal = MoneyMath.of(0),
        loansTotal = MoneyMath.of(0),
        deposits = moneyZeros,
        loans = moneyZeros,
        loanRates = nonMoneyZeros,
        depositRates = nonMoneyZeros,
        depositMaturity = nonMoneyZeros,
        loanDue = nonMoneyZeros,
    )
}

/**
 * Таблицы стоимостей по уровням (`GenerateCarAndHouseAssets`).
 *
 * Порог таблицы: `trunc(notability / 20.0) + 6`, не более 11 и не меньше уровней игрока.
 * Для `i < 8` коэффициент `K = 1.0` (без розыгрыша), для `i >= 8` — `1.0 + RandomReal`.
 * `R1..R4` — независимые `RandomReal`, по одному набору на уровень.
 * Денежные формулы считаются в `BigDecimal`; trunc-поведение эталона сохраняется:
 * результат отбрасывается до целого и нормализуется к scale 2. Вырожденная цена авто
 * или дома после trunc поднимается до минимальной цены в целых гроблях (`1.00`), чтобы
 * текущая цена на старте была положительной и совпадала с предложением снимка.
 *
 * Источник: `reverse/STATE_7.48.md` §10; `docs/original/2 §3.1.1`.
 */
private fun generateAssetPrices(
    notability: Double,
    carLevel: Int,
    houseLevel: Int,
    random: RandomSource,
): AssetPrices {
    var threshold = (notability / 20.0).toInt() + 6
    threshold = minOf(threshold, AssetPrices.LEVELS_COUNT)
    threshold = maxOf(threshold, carLevel, houseLevel)

    val carByLevel = MutableList(AssetPrices.LEVELS_COUNT) { MoneyMath.of(0) }
    val houseByLevel = MutableList(AssetPrices.LEVELS_COUNT) { MoneyMath.of(0) }

    for (level in 1..threshold) {
        val k = if (level < 8) {
            BigDecimal.ONE
        } else {
            BigDecimal.ONE + BigDecimal.valueOf(random.nextDouble())
        }
        val r1 = BigDecimal.valueOf(random.nextDouble())
        val r2 = BigDecimal.valueOf(random.nextDouble())
        val r3 = BigDecimal.valueOf(random.nextDouble())
        val r4 = BigDecimal.valueOf(random.nextDouble())

        carByLevel[level - 1] = truncToMoney(
            k.multiply(
                BigDecimal.valueOf(7_000L * level)
                    .add(BigDecimal.valueOf(3_000L * (level - 1)).multiply(r2))
                    .add(BigDecimal.valueOf(1_500L * level).multiply(r1)),
            ),
        ).max(MIN_ASSET_PRICE)
        houseByLevel[level - 1] = truncToMoney(
            k.multiply(BigDecimal.valueOf(800L))
                .multiply(r3)
                .multiply(
                    BigDecimal.valueOf(1_000L * level)
                        .add(BigDecimal.valueOf(800L * (level - 1)).multiply(r4.add(BigDecimal.ONE))),
                )
                .divide(BigDecimal.valueOf(3L), INTERMEDIATE_SCALE, RoundingMode.HALF_UP),
        ).max(MIN_ASSET_PRICE)
    }

    return AssetPrices(carByLevel = carByLevel, houseByLevel = houseByLevel)
}

/**
 * Предложения активов из сгенерированных таблиц цен.
 *
 * Уровни перебираются в возрастании `1..11`: в предложения попадают только позиции
 * с ценой строго больше нуля, ключ берётся из [AssetKeyCatalog], признак сломанной
 * модели авто — из `brokenCarModels[level]` (индекс `0` не используется), у домов
 * `brokenModel` всегда `false`. Построение не обращается к источнику случайности.
 */
internal fun buildAssetOffers(
    prices: AssetPrices,
    brokenCarModels: List<Boolean>,
): AssetOffers {
    val cars = buildList {
        for (level in 1..AssetKeyCatalog.LEVELS_COUNT) {
            val price = prices.carValue(level)
            if (price.compareTo(BigDecimal.ZERO) > 0) {
                add(
                    AssetOffer(
                        key = AssetKeyCatalog.carKey(level),
                        price = price,
                        brokenModel = brokenCarModels[level],
                    ),
                )
            }
        }
    }
    val houses = buildList {
        for (level in 1..AssetKeyCatalog.LEVELS_COUNT) {
            val price = prices.houseValue(level)
            if (price.compareTo(BigDecimal.ZERO) > 0) {
                add(
                    AssetOffer(
                        key = AssetKeyCatalog.houseKey(level),
                        price = price,
                        brokenModel = false,
                    ),
                )
            }
        }
    }
    return AssetOffers(cars = cars, houses = houses)
}

/**
 * Trunc-поведение стартовых таблиц: дробная часть отбрасывается вниз, затем величина
 * нормализуется к денежному масштабу.
 */
private fun truncToMoney(value: BigDecimal): BigDecimal =
    MoneyMath.of(value.setScale(0, RoundingMode.DOWN))

/** Минимальная цена актива в целых гроблях: `1.00`, если trunc дал ноль. */
private val MIN_ASSET_PRICE: BigDecimal = MoneyMath.of(1L)

/**
 * Масштаб промежуточных вычислений — заведомо больше денежного и больше шага trunc,
 * поэтому отбрасывание дробной части не зависит от округления промежуточной суммы.
 */
private const val INTERMEDIATE_SCALE: Int = 12

/** Длина месяца по грегорианскому календарю. */
internal fun daysInMonth(year: Int, month: Int): Int = YearMonth.of(year, month).lengthOfMonth()
