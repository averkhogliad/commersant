package net.averkhoglyad.commersant.core.domain.session

/**
 * Интент сделки с имуществом партии: покупка или продажа уровневого актива
 * ([LevelAsset]) либо запасного актива ([StockAsset]) на величину сделки.
 *
 * Интент — только намерение вызывающего: правила цен, границ и отказов живут
 * в чистой функции `EstateTrade.apply` (`core/application/estate`). Сделки
 * детерминированы и не используют источник случайности партии.
 *
 * Источник: `openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`,
 * design §«Форма интентов и результата».
 */
sealed class EstateTradeIntent {

    /** Покупка следующего уровня авто или дома. */
    data class BuyLevelAsset(val asset: LevelAsset) : EstateTradeIntent()

    /** Продажа текущего уровня авто или дома. */
    data class SellLevelAsset(val asset: LevelAsset) : EstateTradeIntent()

    /**
     * Покупка нефти или земли на [amount] по текущей рыночной цене мира.
     * Величина — не-денежное количество `Double`, как запасы [Estate].
     */
    data class BuyStockAsset(
        val asset: StockAsset,
        val amount: Double,
    ) : EstateTradeIntent()

    /**
     * Продажа нефти или земли на [amount] по текущей рыночной цене мира.
     * Величина — не-денежное количество `Double`, как запасы [Estate].
     */
    data class SellStockAsset(
        val asset: StockAsset,
        val amount: Double,
    ) : EstateTradeIntent()
}

/**
 * Уровневый актив имущества: авто ([CAR]) или дом ([HOUSE]).
 *
 * Уровни — целые величины в границах `[1..7]`; стоимость уровня берётся из
 * таблиц [AssetPrices] (`openspec/changes/add-estate-state/specs/game/estate/spec.md`).
 */
enum class LevelAsset {

    /** Авто: уровень и стоимость — поля [Estate.carLevel], [Estate.carValue]. */
    CAR,

    /** Дом: уровень и стоимость — поля [Estate.houseLevel], [Estate.houseValue]. */
    HOUSE,
}

/**
 * Запасный актив имущества: нефть ([OIL]) или земля ([LAND]).
 *
 * Запасы — не-денежные величины `Double`; цена сделки — текущая рыночная цена
 * мира ([World.globalOilPrice], [World.landPrice]).
 */
enum class StockAsset {

    /** Нефть: запас — поле [Estate.oil], цена мира — [World.globalOilPrice]. */
    OIL,

    /** Земля: запас — поле [Estate.land], цена мира — [World.landPrice]. */
    LAND,
}

/**
 * Явный результат применения торгового интента: применено ([Accepted]) или
 * отказ с причиной ([Rejected]).
 *
 * Отказ не меняет снимок партии: вызывающий получает входной снимок тождественно
 * (`openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`,
 * «Явный результат интента», «Отказ при недостатке средств»).
 */
sealed class EstateTradeResult {

    /** Интент применён: снимок партии обновлён. */
    data object Accepted : EstateTradeResult()

    /** Интент отклонён; снимок партии остался входным. */
    data class Rejected(val reason: EstateTradeRejectionReason) : EstateTradeResult()
}

/**
 * Причина отказа торгового интента.
 *
 * Порядок проверок в `EstateTrade.apply` фиксирован: величина (для запасных) →
 * границы → средства; первая непрошедшая проверка определяет причину
 * (design §«Правила цен и отказов в чистой функции»).
 */
enum class EstateTradeRejectionReason {

    /** Баланс игрока меньше цены покупки (строгое сравнение). */
    INSUFFICIENT_FUNDS,

    /** Уровень на границе: покупка при уровне 7 или продажа при уровне 1. */
    LEVEL_BOUNDS,

    /** Величина продажи запасного актива больше текущего запаса. */
    STOCK_BOUNDS,

    /** Величина запасной сделки нулевая или отрицательная. */
    NON_POSITIVE_AMOUNT,
}
