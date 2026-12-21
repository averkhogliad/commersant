package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.EstateMessages
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Сообщения окна рынка (spec `game/market-ui`, требования «Сообщение результата покупки»,
 * «Тексты окна рынка»): успех называет актив из контент-слоя по ключу интента и факт
 * страховки без премии; отказ — канонический заголовок и вторая строка для каждой
 * причины движка; единая очередь сообщений и негатив — маппинг без `else`, покрывающий
 * все причины явно.
 */
class MarketOperationMessagesTest {

    @Test
    fun `successful insured car purchase names purchase asset from content layer and insurance without premium`() {
        val intent = EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-2141", insurance = true)
        val message = MarketOperationMessages.accepted(intent, marketResultSession())

        assertNull(message.title)
        assertEquals("Куплено: Москвич-2141, со страховкой", message.line)
        assertEquals(
            message,
            MarketOperationMessages.accepted(intent, marketResultSession()),
        )
        assertNull(message.yearGreeting)
        assertNull(message.payoutReport)
        assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")
        assertFalse(message.line.contains("уровень", ignoreCase = true), "success must not name a numeric level")
    }

    @Test
    fun `successful uninsured house purchase names the asset from content layer and absence of insurance`() {
        val intent = EstateTradeIntent.BuyLevelAsset(key = "property.02", insurance = false)
        val message = MarketOperationMessages.accepted(intent, marketResultSession())

        assertNull(message.title)
        assertEquals("Куплено: 2-комнатный, без страховки", message.line)
        assertFalse(message.line.contains("преми", ignoreCase = true), "success must not name the premium")
        assertNull(message.yearGreeting)
        assertNull(message.payoutReport)
    }

    @Test
    fun `purchase message preserves exact canonical names with trailing spaces historical spelling and full house names`() {
        val cases = listOf(
            EstateTradeIntent.BuyLevelAsset(key = "car.luaz-969", insurance = false) to
                "Куплено: ЛуАЗ-969    , без страховки",
            EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-412", insurance = true) to
                "Куплено: Москвич-412 , со страховкой",
            EstateTradeIntent.BuyLevelAsset(key = "car.mercedes", insurance = true) to
                "Куплено: Мерседесс   , со страховкой",
            EstateTradeIntent.BuyLevelAsset(key = "car.audi", insurance = false) to
                "Куплено: Ауди        , без страховки",
            EstateTradeIntent.BuyLevelAsset(key = "property.01", insurance = false) to
                "Куплено: 1-комнатный, без страховки",
            EstateTradeIntent.BuyLevelAsset(key = "property.11", insurance = true) to
                "Куплено: 11-комнатный, со страховкой",
        )

        cases.forEach { (intent, expectedLine) ->
            val message = MarketOperationMessages.accepted(intent, marketResultSession())

            assertNull(message.title, "intent: $intent")
            assertEquals(expectedLine, message.line, "intent: $intent")
            assertFalse(message.line.contains("уровень", ignoreCase = true), "intent: $intent")
        }
    }

    @Test
    fun `purchase message falls back to the key itself for an unknown asset key`() {
        val intent = EstateTradeIntent.BuyLevelAsset(key = "car.unknown", insurance = false)

        val message = MarketOperationMessages.accepted(intent, marketResultSession())

        assertEquals("Куплено: car.unknown, без страховки", message.line)
    }

    @Test
    fun `success message does not depend on balance or insurance coverage percent`() {
        val intent = EstateTradeIntent.BuyLevelAsset(key = "car.moskvich-2141", insurance = true)
        val rich = marketResultSession(balance = "100000.00", coveragePercent = 104)
        val negative = marketResultSession(balance = "-250.00", coveragePercent = 80)

        val message = MarketOperationMessages.accepted(intent, rich)

        assertEquals(message, MarketOperationMessages.accepted(intent, negative))
        assertEquals("Куплено: Москвич-2141, со страховкой", message.line)
        assertFalse(message.line.contains("100000"))
        assertFalse(message.line.contains("-250"))
        assertFalse(message.line.contains("104"))
        assertFalse(message.line.contains("80"))
    }

    private fun marketResultSession(
        balance: String = "50000.00",
        coveragePercent: Int = 80,
    ): GameSession {
        val base = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        )
        return base.copy(
            player = base.player.copy(balance = BigDecimal(balance)),
            estate = base.estate.copy(
                car = base.estate.car.copy(
                    insurance = AssetInsurance(insured = true, coveragePercent = coveragePercent),
                ),
                house = base.estate.house.copy(
                    insurance = AssetInsurance(insured = true, coveragePercent = coveragePercent),
                ),
            ),
        )
    }

    @Test
    fun `broken car model rejection shows the mechanic title and the broken car line`() {
        val message = MarketOperationMessages.rejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL)

        assertEquals(MarketMessages.MECHANIC, message.title)
        assertEquals("Механик", message.title)
        assertEquals(MarketMessages.BROKEN_CAR, message.line)
        assertEquals("Эта машина сломана!", message.line)
        assertNull(message.yearGreeting)
        assertNull(message.payoutReport)
    }

    @Test
    fun `insufficient funds rejection shows the sorry title without a second line`() {
        val message = MarketOperationMessages.rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS)

        assertEquals(EstateMessages.SORRY, message.title)
        assertEquals("Простите", message.title)
        assertEquals("", message.line)
        assertNull(message.yearGreeting)
        assertNull(message.payoutReport)
    }

    @Test
    fun `other purchase rejection reasons show the sorry title without a second line`() {
        listOf(
            EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTradeRejectionReason.ASSET_ABSENT,
            EstateTradeRejectionReason.STOCK_BOUNDS,
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
        ).forEach { reason ->
            val message = MarketOperationMessages.rejected(reason)

            assertEquals(EstateMessages.SORRY, message.title, "title for $reason")
            assertEquals("", message.line, "second line for $reason must be absent")
            assertNull(message.yearGreeting, "refusal for $reason carries no banner")
            assertNull(message.payoutReport, "refusal for $reason carries no payout report")
        }
    }

    @Test
    fun `every engine rejection reason is covered by the mapping`() {
        val expected = linkedMapOf(
            EstateTradeRejectionReason.BROKEN_CAR_MODEL to
                (MarketMessages.MECHANIC to MarketMessages.BROKEN_CAR),
            EstateTradeRejectionReason.LEVEL_UNAVAILABLE to
                (EstateMessages.SORRY to ""),
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS to
                (EstateMessages.SORRY to ""),
            EstateTradeRejectionReason.ASSET_ABSENT to
                (EstateMessages.SORRY to ""),
            EstateTradeRejectionReason.STOCK_BOUNDS to
                (EstateMessages.SORRY to ""),
            EstateTradeRejectionReason.NON_POSITIVE_AMOUNT to
                (EstateMessages.SORRY to ""),
        )

        assertEquals(
            EstateTradeRejectionReason.entries.toSet(),
            expected.keys,
            "the expected set must list every engine rejection reason",
        )
        expected.forEach { (reason, texts) ->
            val message = MarketOperationMessages.rejected(reason)

            assertEquals(texts.first, message.title, "title for $reason")
            assertEquals(texts.second, message.line, "second line for $reason")
        }
    }

    @Test
    fun `rejection message joins the unified party message queue in arrival order`() {
        val center = MessageCenter()
        val monthly = PartyMessage(title = null, line = "месячное сообщение")
        val rejection = MarketOperationMessages.rejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS)

        center.enqueue(listOf(monthly))
        center.enqueue(listOf(rejection))

        assertEquals(monthly, center.message.value, "the earlier message stays on top")
        center.confirmCurrentMessage()
        assertEquals(rejection, center.message.value, "the rejection message waits in the same queue")
        assertTrue(center.isOpen)
        center.confirmCurrentMessage()
        assertNull(center.message.value)
        assertFalse(center.isOpen, "the last confirmation closes the unified queue")
    }

    @Test
    fun `rejection mapping when has no else and names every engine reason explicitly`() {
        val source = Files.readString(rejectionMappingSource())

        assertFalse(
            Regex("""\belse\s*->""").containsMatchIn(source),
            "the rejection mapping must stay exhaustive without an else branch",
        )
        EstateTradeRejectionReason.entries.forEach { reason ->
            assertTrue(
                source.contains("EstateTradeRejectionReason.${reason.name}"),
                "reason $reason must be listed explicitly to break compilation when a new reason appears",
            )
        }
    }

    /**
     * Исходник маппинга ищется от корня репозитория по `settings.gradle.kts` среди рабочего
     * каталога и его предков: рабочий каталог Gradle-теста — каталог модуля `ui/shared`,
     * а не корень.
     */
    private fun rejectionMappingSource(): Path {
        var directory: Path? = Paths.get("").toAbsolutePath()
        while (directory != null) {
            if (Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
                return directory.resolve(
                    "ui/shared/src/main/kotlin/net/averkhoglyad/commersant/" +
                        "ui/shared/party/MarketOperationMessages.kt",
                )
            }
            directory = directory.parent
        }
        error("settings.gradle.kts не найден среди рабочего каталога и его предков")
    }
}
