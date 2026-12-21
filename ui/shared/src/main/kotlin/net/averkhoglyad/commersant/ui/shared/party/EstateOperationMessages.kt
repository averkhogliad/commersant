package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel

/**
 * Фабрика сообщений результата операции с имуществом для единой очереди сообщений партии.
 *
 * Формулировки успеха — хром UI-адаптера; отказ — канонические тексты контент-слоя общего
 * UI-модуля ([EstateMessages], корпус §14.4–§14.6): общий заголовок «Простите», вторая
 * строка только для недостатка запаса. Маппинг причин отказа исчерпывающий: общие причины
 * ([EstateTradeRejectionReason.ASSET_ABSENT], [EstateTradeRejectionReason.LEVEL_UNAVAILABLE],
 * [EstateTradeRejectionReason.BROKEN_CAR_MODEL], [EstateTradeRejectionReason.INSUFFICIENT_FUNDS],
 * [EstateTradeRejectionReason.NON_POSITIVE_AMOUNT]) дают канонический заголовок,
 * [EstateTradeRejectionReason.STOCK_BOUNDS] — каноническую строку отсутствия земли или нефти
 * ([EstateMessages.NO_LAND]/[EstateMessages.NO_OIL]); собственных игровых текстов у адаптера
 * нет. Сообщение встаёт в ту же очередь, что начисления, поздравления и результаты
 * банковских операций: отдельного канала, оверлея и паузы у операций нет
 * (design `refactor-level-asset-vo` §«Общий UI: рынок, имущество и сообщения по ключу»).
 */
object EstateOperationMessages {

    /** Хром адаптера: успешная покупка. */
    private const val BOUGHT_PREFIX: String = "Куплено: "

    /** Хром адаптера: успешная продажа. */
    private const val SOLD_PREFIX: String = "Продано: "

    /**
     * Сообщение успешной операции: заголовка нет, строка называет операцию, актив по
     * каноническому наименованию из контент-слоя ([AssetNames.displayName]) или количество.
     *
     * Покупка авто или дома называет актив по ключу интента ([EstateTradeIntent.BuyLevelAsset.key]);
     * продажа — по ключу проданного актива до сделки ([soldKey]), переданному компонентом
     * панели имущества (после продажи ключ в снимке отсутствует). Если ключ продажи не
     * передан, строка называет актив подписью контент-слоя [StatusPanel]. Количество
     * запасной операции передаётся движку целым (`EstatePanelState.parsedQuantity`),
     * поэтому показывается целым числом, а единица — канонический текст контента
     * ([EstateMessages.ACRES]/[EstateMessages.BARRELS]). `when` по подтипу
     * [EstateTradeIntent] исчерпывающий, без `else`: новый интент ломает компиляцию.
     *
     * @param intent интент, применённый движком
     * @param session снапшот партии после сделки
     * @param soldKey ключ проданного актива из снимка до сделки; `null` — покупка или запас
     */
    fun accepted(
        intent: EstateTradeIntent,
        session: GameSession,
        soldKey: String? = null,
    ): PartyMessage =
        PartyMessage(
            title = null,
            line = when (intent) {
                is EstateTradeIntent.BuyLevelAsset ->
                    BOUGHT_PREFIX + AssetNames.displayName(intent.key)

                is EstateTradeIntent.SellLevelAsset ->
                    SOLD_PREFIX + (
                        soldKey?.let { key -> AssetNames.displayName(key) }
                            ?: levelAssetLabel(intent.asset)
                        )

                is EstateTradeIntent.BuyStockAsset ->
                    BOUGHT_PREFIX + quantity(intent.amount) + stockUnit(intent.asset)

                is EstateTradeIntent.SellStockAsset ->
                    SOLD_PREFIX + quantity(intent.amount) + stockUnit(intent.asset)
            },
        )

    /**
     * Сообщение отказа: канонический заголовок [EstateMessages.SORRY] — и есть текст
     * отказа; вторая строка задаётся только для [EstateTradeRejectionReason.STOCK_BOUNDS]
     * ([EstateMessages.NO_LAND]/[EstateMessages.NO_OIL]). Для общих причин, включая новые
     * причины отказа движка ([EstateTradeRejectionReason.ASSET_ABSENT],
     * [EstateTradeRejectionReason.LEVEL_UNAVAILABLE],
     * [EstateTradeRejectionReason.BROKEN_CAR_MODEL],
     * [EstateTradeRejectionReason.INSUFFICIENT_FUNDS],
     * [EstateTradeRejectionReason.NON_POSITIVE_AMOUNT]), канонического объяснения в корпусе
     * нет: [PartyMessage.line] пустая механически, оверлей её не рисует, собственные
     * формулировки не придумываются.
     *
     * `when` по [EstateTradeRejectionReason.entries] исчерпывающий, без `else`: новая
     * причина ломает компиляцию.
     *
     * @param intent интент, отклонённый движком; для `STOCK_BOUNDS` задаёт актив
     * @param reason причина отказа движка
     */
    fun rejected(
        intent: EstateTradeIntent,
        reason: EstateTradeRejectionReason,
    ): PartyMessage =
        PartyMessage(
            title = EstateMessages.SORRY,
            line = when (reason) {
                EstateTradeRejectionReason.ASSET_ABSENT,
                EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
                EstateTradeRejectionReason.BROKEN_CAR_MODEL,
                EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
                -> ""

                EstateTradeRejectionReason.STOCK_BOUNDS -> stockBoundLine(intent)
            },
        )

    /** Подпись актива на случай продажи без переданного ключа — константа [StatusPanel]. */
    private fun levelAssetLabel(asset: LevelAsset): String =
        when (asset) {
            LevelAsset.CAR -> StatusPanel.CAR
            LevelAsset.HOUSE -> StatusPanel.HOUSE
        }

    /** Единица запаса с ведущим пробелом — канонический текст [EstateMessages]. */
    private fun stockUnit(asset: StockAsset): String =
        when (asset) {
            StockAsset.OIL -> EstateMessages.BARRELS
            StockAsset.LAND -> EstateMessages.ACRES
        }

    /**
     * Строка недостатка запаса по активу отправленного интента. `STOCK_BOUNDS` по
     * контракту движка возникает только у запасной продажи; имущественные интенты в этой
     * ветке недостижимы и получают механически пустую строку, а не придуманный текст.
     */
    private fun stockBoundLine(intent: EstateTradeIntent): String =
        when (intent) {
            is EstateTradeIntent.BuyStockAsset -> stockBoundLine(intent.asset)
            is EstateTradeIntent.SellStockAsset -> stockBoundLine(intent.asset)
            is EstateTradeIntent.BuyLevelAsset,
            is EstateTradeIntent.SellLevelAsset,
            -> ""
        }

    private fun stockBoundLine(asset: StockAsset): String =
        when (asset) {
            StockAsset.OIL -> EstateMessages.NO_OIL
            StockAsset.LAND -> EstateMessages.NO_LAND
        }

    /** Количество запасной операции — целое число, как его разобрала панель. */
    private fun quantity(amount: Double): String = amount.toLong().toString()
}
