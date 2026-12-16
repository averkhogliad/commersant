package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel

/**
 * Фабрика сообщений результата покупки в окне рынка для единой очереди сообщений партии.
 *
 * Успех — формулировка хрома UI-адаптера: называет покупку, актив, целевой уровень и
 * факт страховки, сумму премии не называет (design `add-market-purchase-ui` §«Маппинг
 * причин отказа»). Отказ — канонические тексты контент-слоя общего UI-модуля: сломанная
 * модель авто даёт заголовок [MarketMessages.MECHANIC] и вторую строку
 * [MarketMessages.BROKEN_CAR] (`0000:28E7`, `0000:28EF`); остальные причины отказа
 * движка — общий канонический заголовок [EstateMessages.SORRY] без второй строки
 * (отдельной отказной строки рынка в §14.4 нет, конвенция панели имущества). Собственных
 * игровых текстов адаптер не придумывает. Сообщение встаёт в ту же очередь, что
 * начисления, поздравления и результаты банковских и имущественных операций:
 * отдельного канала, оверлея и паузы у покупки нет.
 *
 * Маппинг причин исчерпывающий перечислением, без `else`: `when` по
 * [EstateTradeRejectionReason] покрывает каждую причину движка явной ветвью, поэтому новая
 * причина ломает компиляцию, а не остаётся без сообщения.
 */
object MarketOperationMessages {

    /** Хром адаптера: успешная покупка. */
    private const val BOUGHT_PREFIX: String = "Куплено: "

    /** Хром адаптера: разделитель уровня уровневого актива. */
    private const val LEVEL_MARKER: String = ", уровень "

    /** Хром адаптера: факт страховки — оформлена. */
    private const val INSURED_SUFFIX: String = ", со страховкой"

    /** Хром адаптера: факт страховки — не оформлена. */
    private const val UNINSURED_SUFFIX: String = ", без страховки"

    /**
     * Сообщение успешной покупки уровня в окне рынка: заголовка нет, строка называет
     * покупку, актив, целевой уровень из снимка после сделки и факт страховки [intent].
     * Суммы премии в сообщении нет: премия не входит в публичный результат операции и
     * не называется в тексте (design `add-market-purchase-ui` §«Маппинг причин отказа»).
     *
     * @param intent применённый движком интент покупки уровня с признаком страховки
     * @param session снапшот партии после сделки
     */
    fun accepted(
        intent: EstateTradeIntent.BuyLevelAsset,
        session: GameSession,
    ): PartyMessage =
        PartyMessage(
            title = null,
            line = BOUGHT_PREFIX + levelAssetLabel(intent.asset) + LEVEL_MARKER +
                session.estate.level(intent.asset) + insuranceSuffix(intent.insurance),
        )

    /**
     * Сообщение отказа покупки уровня в окне рынка.
     *
     * @param reason причина отказа движка
     */
    fun rejected(reason: EstateTradeRejectionReason): PartyMessage =
        when (reason) {
            EstateTradeRejectionReason.BROKEN_CAR_MODEL -> PartyMessage(
                title = MarketMessages.MECHANIC,
                line = MarketMessages.BROKEN_CAR,
            )

            EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTradeRejectionReason.ASSET_ABSENT,
            EstateTradeRejectionReason.STOCK_BOUNDS,
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
            -> PartyMessage(
                title = EstateMessages.SORRY,
                line = "",
            )
        }

    /** Подпись уровневого актива — константа [StatusPanel]. */
    private fun levelAssetLabel(asset: LevelAsset): String =
        when (asset) {
            LevelAsset.CAR -> StatusPanel.CAR
            LevelAsset.HOUSE -> StatusPanel.HOUSE
        }

    /** Факт страховки в строке успеха; премия и её сумма не упоминаются. */
    private fun insuranceSuffix(insured: Boolean): String =
        if (insured) {
            INSURED_SUFFIX
        } else {
            UNINSURED_SUFFIX
        }

    private fun Estate.level(asset: LevelAsset): Int =
        when (asset) {
            LevelAsset.CAR -> carLevel
            LevelAsset.HOUSE -> houseLevel
        }
}
