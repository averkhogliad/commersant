package net.averkhoglyad.commersant.core.domain.session

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Тестовый фиксатор сборной сессии.
 *
 * Минимальное состояние сессии (игрок, имущество, мир, даты, банк) для модульных тестов
 * движка, без розыгрышей: сборная сессия. Денежные величины — `BigDecimal` со scale 2,
 * не-денежные — прежних типов (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 * Источник: design `add-game-time` §«Минимальное состояние сессии с запасом».
 */
object TestGameSessions {

    /** Собранная сессия; [date] — переменная часть (переносы календаря в тестах). */
    fun assembled(date: LocalDate = GameSession.START_DATE): GameSession = GameSession(
        date = date,
        world = World(
            houseTaxMultiplier = 0.07,
            landTaxMultiplier = 0.01,
            landPrice = MoneyMath.of(250),
            globalOilPrice = MoneyMath.of(25),
            heatingOilCost = MoneyMath.of(5),
            incomeTaxRate = 2.0,
            creditInterest = 10,
            debtInterest = 10,
            carPayoutRoll = 75,
            insurancePercent = 75,
            brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        ),
        player = Player(
            name = "Аркадий",
            notability = 8_000.0,
            balance = MoneyMath.of(100_000),
            birthday = LocalDate.of(1975, 3, 15),
            mafiaPercent = 0,
        ),
        estate = Estate(
            car = OwnedAsset(
                key = AssetKeyCatalog.carKey(3),
                value = MoneyMath.of(20_000),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
            house = OwnedAsset(
                key = AssetKeyCatalog.houseKey(3),
                value = MoneyMath.of(10_000),
                insurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
            oil = 200.0,
            land = 75.0,
        ),
        bank = BankState(
            depositsTotal = MoneyMath.of(0),
            loansTotal = MoneyMath.of(0),
            deposits = moneyZeros(),
            loans = moneyZeros(),
            loanRates = zeros(),
            depositRates = zeros(),
            depositMaturity = zeros(),
            loanDue = zeros(),
        ),
        monthly = MonthlyStructures(
            landHistory = List(MonthlyStructures.MONTHS_COUNT) { MoneyMath.of(250 + it) },
            oilHistory = List(MonthlyStructures.MONTHS_COUNT) { MoneyMath.of(25 + it) },
        ),
        assetOffers = AssetOffers(
            cars = AssetKeyCatalog.carKeys.mapIndexed { index, key ->
                AssetOffer(key = key, price = MoneyMath.of((index + 1) * 5_000))
            },
            houses = AssetKeyCatalog.houseKeys.mapIndexed { index, key ->
                AssetOffer(key = key, price = MoneyMath.of((index + 1) * 2_500))
            },
        ),
    )

    private fun zeros(): List<Double> = List(MonthlyStructures.MONTHS_COUNT) { 0.0 }

    private fun moneyZeros(): List<BigDecimal> =
        List(MonthlyStructures.MONTHS_COUNT) { MoneyMath.of(0) }
}
