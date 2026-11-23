package net.averkhoglyad.commersant.ui.gui.screens

import java.time.LocalDate
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.MonthlyStructures
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.World

/**
 * Подставной снапшот партии для compose UI-тестов верстки: значения фиксируются
 * явно, ассерты сверяют текст узлов ровно с этими значениями.
 */
object TestSessions {

    private const val MONTHS: Int = MonthlyStructures.MONTHS_COUNT
    private const val LEVELS: Int = AssetPrices.LEVELS_COUNT

    val startOfDay: GameSession = GameSession(
        date = LocalDate.of(1999, 1, 1),
        world = World(
            houseTaxMultiplier = 0.07,
            landTaxMultiplier = 0.06,
            landPrice = 250.0,
            globalOilPrice = 30.0,
            heatingOilCost = 0.04,
            incomeTaxRate = 2.0,
            creditInterest = 12,
            debtInterest = 9,
            carPayoutRoll = 60,
            insurancePercent = 70,
            brokenCarModels = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        ),
        player = Player(
            name = "Игрок",
            notability = 6000.0,
            balance = 50000.0,
            oil = 200.0,
            land = 75.0,
            depositsTotal = 1200.0,
            loansTotal = 3000.0,
            carLevel = 2,
            houseLevel = 3,
            carValue = 2500.0,
            houseValue = 8000.0,
            birthday = LocalDate.of(1970, 7, 15),
            mafiaPercent = 0,
        ),
        monthly = MonthlyStructures(
            landHistory = List(MONTHS) { 250.0 },
            oilHistory = List(MONTHS) { 30.0 },
            loanDue = List(MONTHS) { 0.0 },
            depositMaturity = List(MONTHS) { 0.0 },
            deposits = List(MONTHS) { 0.0 },
            loans = List(MONTHS) { 0.0 },
            loanRates = List(MONTHS) { 0.0 },
            depositRates = List(MONTHS) { 0.0 },
        ),
        prices = AssetPrices(
            carByLevel = List(LEVELS) { 0.0 },
            houseByLevel = List(LEVELS) { 0.0 },
        ),
    )

    /** Снапшот после смены дня: 2.1.1999, следующий день недели. */
    val nextDay: GameSession = startOfDay.copy(date = LocalDate.of(1999, 1, 2))
}
