package net.averkhoglyad.commersant.core.domain.session

import java.time.LocalDate

/**
 * Тестовый фиксатор сборной сессии.
 *
 * Минимальное состояние сессии (игрок, мир, даты) для модульных тестов движка,
 * без розыгрышей: сборная сессия. Источник: design `add-game-time`
 * §«Минимальное состояние сессии с запасом».
 */
object TestGameSessions {

    /** Собранная сессия; [date] — переменная часть (переносы календаря в тестах). */
    fun assembled(date: LocalDate = GameSession.START_DATE): GameSession = GameSession(
        date = date,
        world = World(
            houseTaxMultiplier = 0.07,
            landTaxMultiplier = 0.01,
            landPrice = 250.0,
            globalOilPrice = 25.0,
            heatingOilCost = 5.0,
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
            balance = 100_000.0,
            oil = 200.0,
            land = 75.0,
            depositsTotal = 0.0,
            loansTotal = 0.0,
            carLevel = 3,
            houseLevel = 3,
            carValue = 20_000.0,
            houseValue = 10_000.0,
            birthday = LocalDate.of(1975, 3, 15),
            mafiaPercent = 0,
        ),
        monthly = MonthlyStructures(
            landHistory = List(MonthlyStructures.MONTHS_COUNT) { 250.0 + it },
            oilHistory = List(MonthlyStructures.MONTHS_COUNT) { 25.0 + it },
            loanDue = zeros(),
            depositMaturity = zeros(),
            deposits = zeros(),
            loans = zeros(),
            loanRates = zeros(),
            depositRates = zeros(),
        ),
        prices = AssetPrices(
            carByLevel = List(AssetPrices.LEVELS_COUNT) { (it + 1) * 5_000.0 },
            houseByLevel = List(AssetPrices.LEVELS_COUNT) { (it + 1) * 2_500.0 },
        ),
    )

    private fun zeros(): List<Double> = List(MonthlyStructures.MONTHS_COUNT) { 0.0 }
}
