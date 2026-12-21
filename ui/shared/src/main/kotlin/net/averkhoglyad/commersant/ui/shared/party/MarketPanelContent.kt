package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames

/**
 * Построение готового состояния окна рынка из полного снимка партии (`game/market-ui`,
 * требования «Выбор доступного предложения актива», «Шаг подтверждения покупки»,
 * «Детерминированный показ»; design `refactor-level-asset-vo` §«Общий UI: рынок,
 * имущество и сообщения по ключу»).
 *
 * Единственная точка преобразования фактов снимка в представление: доступные предложения
 * из `assetOffers` с наименованиями из контент-слоя ([AssetNames.displayName]), ценами и
 * признаком сломанной модели, текущие ключ, наименование из контент-слоя, стоимость и
 * признак страховки (`car.insurance.insured` / `house.insurance.insured`) из `Estate`.
 * Процент покрытия и сумма премии не читаются и не показываются. Цены и стоимости только
 * форматируются общим форматтером UI-слоя ([PartyMoneyFormat]); арифметики зачёта,
 * премии, достаточности средств и итогового баланса нет, справочных запросов к ядру нет —
 * читаются только поля снимка.
 */
internal object MarketPanelContent {

    /** Собирает состояние окна на разделах из текущего снимка партии. */
    fun state(session: GameSession): MarketPanelState =
        MarketPanelState(sections = sections(session))

    /** Готовые разделы окна: автомобили и дома. */
    private fun sections(session: GameSession): MarketSectionsState =
        MarketSectionsState(
            car = section(
                asset = LevelAsset.CAR,
                owned = session.estate.car,
                offers = session.assetOffers.cars,
            ),
            house = section(
                asset = LevelAsset.HOUSE,
                owned = session.estate.house,
                offers = session.assetOffers.houses,
            ),
        )

    /**
     * Раздел актива: текущие ключ, наименование, стоимость и признак страховки из снимка
     * и доступные предложения снимка.
     */
    private fun section(
        asset: LevelAsset,
        owned: OwnedAsset,
        offers: List<AssetOffer>,
    ): MarketSectionState =
        MarketSectionState(
            asset = asset,
            currentKey = owned.key,
            currentName = owned.key?.let { key -> AssetNames.displayName(key) },
            currentValue = PartyMoneyFormat.formatGrobels(owned.value),
            offers = offers.map { offer -> offerState(offer) },
            insured = owned.insurance.insured,
        )

    /**
     * Готовая строка предложения: ключ, каноническое наименование из контент-слоя, цена
     * целыми гроблями и признак сломанной модели автомобиля из предложения снимка.
     */
    private fun offerState(offer: AssetOffer): MarketOfferState =
        MarketOfferState(
            key = offer.key,
            name = AssetNames.displayName(offer.key),
            price = PartyMoneyFormat.formatGrobels(offer.price),
            brokenModel = offer.brokenModel,
        )
}
