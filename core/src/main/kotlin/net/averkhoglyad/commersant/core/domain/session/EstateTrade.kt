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
     * Покупка авто или дома по строковому ключу предложения [key] с зачётом текущей
     * стоимости актива и признаком оформления страховки [insurance] в той же операции.
     * Ключ универсален и сам определяет категорию актива и предложение снимка
     * [GameSession.assetOffers].
     */
    data class BuyLevelAsset(
        val key: String,
        val insurance: Boolean,
    ) : EstateTradeIntent()

    /** Продажа авто или дома целиком: ключ и стоимость очищаются, страховка сохраняется. */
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
 * Отсутствие актива выражается отсутствующим ключом [OwnedAsset.key] и стоимостью
 * `0`, владение — непустым ключом и положительной стоимостью; доступные для покупки
 * позиции определяются предложениями снимка [GameSession.assetOffers].
 */
enum class LevelAsset {

    /** Авто: ключ, стоимость и страховка — поля [Estate.car]. */
    CAR,

    /** Дом: ключ, стоимость и страховка — поля [Estate.house]. */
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
 * доступность предложения по ключу → сломанная модель авто → достаточность средств; для
 * продажи уровневого актива — наличие ключа актива; для запасных сделок — величина →
 * средства или запас. Первая непрошедшая проверка определяет причину
 * (`openspec/changes/refactor-level-asset-vo/specs/game/estate-trade/spec.md`,
 * «Проверки покупки актива по ключу предложения», «Продажа актива по ключу целиком»).
 */
enum class EstateTradeRejectionReason {

    /** `balance + текущая стоимость <= цена предложения` покупки (строгое превышение). */
    INSUFFICIENT_FUNDS,

    /** Ключ неизвестен или предложение с этим ключом отсутствует в снимке. */
    LEVEL_UNAVAILABLE,

    /** Предложение автомобиля отмечено признаком сломанной модели. */
    BROKEN_CAR_MODEL,

    /** Продажа уровневого актива при отсутствующем ключе: актива нет. */
    ASSET_ABSENT,

    /** Величина продажи запасного актива больше текущего запаса. */
    STOCK_BOUNDS,

    /** Величина запасной сделки нулевая или отрицательная. */
    NON_POSITIVE_AMOUNT,
}
