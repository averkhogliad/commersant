package net.averkhoglyad.commersant.core.domain.session

/**
 * Интент сделки с имуществом партии: покупка или продажа уровневого актива
 * ([LevelAsset]) либо запасного актива ([StockAsset]) на величину сделки.
 *
 * Интент — только намерение вызывающего: правила цен, проверок и отказов живут
 * в чистой функции `EstateTrade.apply` (`core/application/estate`). Запасные сделки
 * и продажа детерминированы и не расходуют источник случайности партии; успешная
 * покупка уровневого актива расходует ровно один `RandomReal` на страховку.
 *
 * Источник: `openspec/changes/add-estate-market/specs/game/estate-trade/spec.md`,
 * design §«Контракт интентов и причин отказа».
 */
sealed class EstateTradeIntent {

    /**
     * Покупка авто или дома на целевой уровень [targetLevel] с зачётом текущей
     * стоимости актива и признаком оформления страховки [insurance] в той же операции.
     */
    data class BuyLevelAsset(
        val asset: LevelAsset,
        val targetLevel: Int,
        val insurance: Boolean,
    ) : EstateTradeIntent()

    /** Продажа авто или дома целиком с переходом в уровень 0 (отсутствие актива). */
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
 * Уровни — целые величины в границах `[0..11]`; уровень `0` означает отсутствие
 * актива и имеет стоимость `0`, доступные для покупки уровни `1..11` берут
 * ненулевую стоимость из таблиц [AssetPrices]
 * (`openspec/changes/add-estate-market/specs/game/estate-trade/spec.md`).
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
 * Порядок проверок в `EstateTrade.apply` фиксирован: для покупки уровневого актива —
 * доступность уровня → сломанная модель авто → достаточность средств; для продажи
 * уровневого актива — наличие актива (уровень не 0); для запасных сделок — величина →
 * средства или запас. Первая непрошедшая проверка определяет причину
 * (design §«Покупка уровневого актива: проверки и зачёт», §«Продажа целиком»).
 */
enum class EstateTradeRejectionReason {

    /** `balance + текущая стоимость <= цена` покупки (строгое превышение). */
    INSUFFICIENT_FUNDS,

    /** Целевой уровень вне `1..11` или его цена в таблице не положительна. */
    LEVEL_UNAVAILABLE,

    /** Целевая модель авто отмечена в мире как сломанная. */
    BROKEN_CAR_MODEL,

    /** Продажа уровневого актива при уровне 0: актива нет. */
    ASSET_ABSENT,

    /** Величина продажи запасного актива больше текущего запаса. */
    STOCK_BOUNDS,

    /** Величина запасной сделки нулевая или отрицательная. */
    NON_POSITIVE_AMOUNT,
}
