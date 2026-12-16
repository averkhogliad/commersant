package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel

/**
 * Фабрика сообщений результата операции с имуществом для единой очереди сообщений партии.
 *
 * Формулировки успеха — хром UI-адаптера; отказ — канонические тексты контент-слоя общего UI-модуля
 * ([EstateMessages], корпус §14.4–§14.6): общий заголовок «Простите», вторая строка только
 * для недостатка запаса. Маппинг причин отказа исчерпывающий: общие причины
 * ([EstateTradeRejectionReason.ASSET_ABSENT], [EstateTradeRejectionReason.LEVEL_UNAVAILABLE],
 * [EstateTradeRejectionReason.BROKEN_CAR_MODEL], [EstateTradeRejectionReason.INSUFFICIENT_FUNDS],
 * [EstateTradeRejectionReason.NON_POSITIVE_AMOUNT]) дают канонический заголовок,
 * [EstateTradeRejectionReason.STOCK_BOUNDS] — каноническую строку отсутствия земли или нефти
 * ([EstateMessages.NO_LAND]/[EstateMessages.NO_OIL]); собственных игровых текстов у адаптера
 * нет. Сообщение встаёт в ту же очередь, что начисления, поздравления и
 * результаты банковских операций: отдельного канала, оверлея и паузы у операций нет
 * (design `add-estate-trade-ui` §4; design `add-estate-market` §«Совместимость старта,
 * месяца и UI»).
 */
object EstateOperationMessages {

    /** Хром адаптера: успешная покупка. */
    private const val BOUGHT_PREFIX: String = "Куплено: "

    /** Хром адаптера: успешная продажа. */
    private const val SOLD_PREFIX: String = "Продано: "

    /** Хром адаптера: разделитель уровня уровневого актива. */
    private const val LEVEL_MARKER: String = ", уровень "

    /**
     * Сообщение успешной операции: заголовка нет, строка называет операцию, актив и
     * уровень или количество.
     *
     * Уровень уровневого актива читается из снапшота после сделки ([session]); после
     * продажи целиком снимок несёт уровень 0, поэтому сообщение показывает уровень 0 как
     * результат продажи целиком, не вычисляя его. Подписи активов — константы
     * [StatusPanel]. Количество запасной операции передаётся движку целым
     * (`EstatePanelState.parsedQuantity`), поэтому показывается целым числом, а единица —
     * канонический текст контента ([EstateMessages.ACRES]/[EstateMessages.BARRELS]).
     * `when` по подтипу [EstateTradeIntent] исчерпывающий, без `else`: новый интент ломает
     * компиляцию.
     *
     * @param intent интент, применённый движком
     * @param session снапшот партии после сделки
     */
    fun accepted(intent: EstateTradeIntent, session: GameSession): PartyMessage =
        PartyMessage(
            title = null,
            line = when (intent) {
                is EstateTradeIntent.BuyLevelAsset ->
                    BOUGHT_PREFIX + levelAssetLabel(intent.asset) + LEVEL_MARKER +
                        session.estate.level(intent.asset)

                is EstateTradeIntent.SellLevelAsset ->
                    SOLD_PREFIX + levelAssetLabel(intent.asset) + LEVEL_MARKER +
                        session.estate.level(intent.asset)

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

    /** Подпись уровневого актива — константа [StatusPanel]. */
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
     * контракту движка возникает только у запасной продажи; уровневые интенты в этой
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

    private fun Estate.level(asset: LevelAsset): Int =
        when (asset) {
            LevelAsset.CAR -> carLevel
            LevelAsset.HOUSE -> houseLevel
        }
}
