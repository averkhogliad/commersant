package net.averkhoglyad.commersant.ui.gui.screens

import java.math.BigDecimal
import java.time.LocalDate
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.MonthlyStructures
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.World

/**
 * Подставной снапшот партии для compose UI-тестов верстки: значения фиксируются
 * явно, ассерты сверяют текст узлов ровно с этими значениями.
 *
 * Денежные величины — [BigDecimal] со scale 2
 * (`openspec/changes/add-month-events/specs/game/money/spec.md`); не-денежные —
 * прежних типов (`Double`, ставки и сроки банка — списки `Double`). Имущество —
 * [Estate] с активами [OwnedAsset] по строковым ключам; предложения снимка —
 * [AssetOffers] с положительными ценами.
 * Банковские суммы вкладов и кредитов — в отдельном состоянии
 * [net.averkhoglyad.commersant.core.domain.session.BankState] снапшота.
 */
object TestSessions {

    private const val MONTHS: Int = MonthlyStructures.MONTHS_COUNT

    /** Строковые ключи автомобилей в порядке уровней 1..11. */
    private val CAR_KEYS: List<String> = listOf(
        "car.luaz-969",
        "car.moskvich-412",
        "car.moskvich-2141",
        "car.vaz-2106",
        "car.vaz-2109",
        "car.gaz-24",
        "car.gaz-3102",
        "car.audi",
        "car.mercedes",
        "car.ford",
        "car.rolls-royce",
    )

    /** Строковые ключи домов в порядке уровней 1..11. */
    private val HOUSE_KEYS: List<String> = listOf(
        "property.01",
        "property.02",
        "property.03",
        "property.04",
        "property.05",
        "property.06",
        "property.07",
        "property.08",
        "property.09",
        "property.10",
        "property.11",
    )

    val startOfDay: GameSession = GameSession(
        date = LocalDate.of(2000, 1, 1),
        world = World(
            houseTaxMultiplier = 0.07,
            landTaxMultiplier = 0.06,
            landPrice = BigDecimal("250.00"),
            globalOilPrice = BigDecimal("30.00"),
            heatingOilCost = BigDecimal("0.04"),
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
            balance = BigDecimal("50000.00"),
            birthday = LocalDate.of(1970, 7, 15),
            mafiaPercent = 0,
        ),
        estate = Estate(
            car = OwnedAsset(
                key = "car.moskvich-412",
                value = BigDecimal("2500.00"),
                insurance = AssetInsurance(insured = false, coveragePercent = 60),
            ),
            house = OwnedAsset(
                key = "property.03",
                value = BigDecimal("8000.00"),
                insurance = AssetInsurance(insured = false, coveragePercent = 70),
            ),
            oil = 200.0,
            land = 75.0,
        ),
        bank = BankState(
            depositsTotal = BigDecimal("1200.00"),
            loansTotal = BigDecimal("3000.00"),
            deposits = List(MONTHS) { BigDecimal("0.00") },
            loans = List(MONTHS) { BigDecimal("0.00") },
            loanRates = List(MONTHS) { 0.0 },
            depositRates = List(MONTHS) { 0.0 },
            depositMaturity = List(MONTHS) { 0.0 },
            loanDue = List(MONTHS) { 0.0 },
        ),
        monthly = MonthlyStructures(
            landHistory = List(MONTHS) { BigDecimal("250.00") },
            oilHistory = List(MONTHS) { BigDecimal("30.00") },
        ),
        assetOffers = AssetOffers(
            cars = CAR_KEYS.mapIndexed { index, key ->
                AssetOffer(key = key, price = BigDecimal("${(index + 1) * 100}.00"))
            },
            houses = HOUSE_KEYS.mapIndexed { index, key ->
                AssetOffer(key = key, price = BigDecimal("${(index + 21) * 100}.00"))
            },
        ),
    )

    /** Снапшот после смены дня: 2.1.2000, следующий день недели. */
    val nextDay: GameSession = startOfDay.copy(date = LocalDate.of(2000, 1, 2))
}
