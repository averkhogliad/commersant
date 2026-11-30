@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Основной игровой экран: шапка стартовой партии и после смены дня, панель
 * показателей == снапшот, индикация паузы, Space транслируется в intent паузы.
 * Локаль тестов фиксирована (названия дней — слой рендеринга).
 */
class PartyScreenTest {

    private lateinit var defaultLocale: Locale

    @BeforeEach
    fun fixLocale() {
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale("ru", "RU"))
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `header shows start date and weekday`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        onNodeWithText("Сегодня :").assertExists()
        onNodeWithText("1.1.1999, Пятница").assertExists()
    }

    @Test
    fun `header updates after day change`() = runDesktopComposeUiTest {
        val session = mutableStateOf(TestSessions.startOfDay)
        setContent {
            PartyScreen(session.value, paused = false, onTogglePause = {})
        }

        runOnIdle { session.value = TestSessions.nextDay }

        onNodeWithText("2.1.1999, Суббота").assertExists()
    }

    @Test
    fun `panel labels come from kernel content verbatim`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Подписи контента ядра — корпус `docs/original/9` §13, дословно
        val labels = listOf(
            "Сегодня :",
            "У Вас на счету:",
            "Вы должны     :",
            "Вам должны    :",
            "Плата за дом :",
            "Плата за землю :",
            "Процент под кредит:",
            "Процент под долг  :",
            "Подоходный налог:",
            "BC:",
        )
        labels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Подписи цен — константы контента ядра вне корпуса §13 (минимальные наименования)
        listOf(StatusPanel.LAND_PRICE, StatusPanel.OIL_PRICE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `panel values match the snapshot`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Значения == снапшот, вычислений на верске нет
        val values = listOf(
            "50000",                    // баланс
            "1200",                     // Вам должны (вклады)
            "3000",                     // Вы должны (займы)
            "уровень 2, стоимость 2500", // машина
            "уровень 3, стоимость 8000", // дом
            "200",                      // нефть
            "75",                       // земля
            "7 %",                      // плата за дом
            "6 %",                      // плата за землю
            "2 %",                      // подоходный налог
            "12 %",                     // процент под кредит
            "9 %",                      // процент под долг
            "6000",                     // BC (заметность)
            "250",                      // цена земли
            "30",                       // мировая цена нефти
        )
        values.forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `money values keep whole-number view`() = runDesktopComposeUiTest {
        setContent { PartyScreen(TestSessions.startOfDay, paused = false, onTogglePause = {}) }

        // Денежные BigDecimal панели — целый вид, знаки scale 2 не рендерятся
        val fractional = listOf(
            "50000.00",
            "1200.00",
            "3000.00",
            "уровень 2, стоимость 2500.00",
            "уровень 3, стоимость 8000.00",
            "250.00",                   // цена земли — целый вид
            "30.00",                    // мировая цена нефти — целый вид
        )
        fractional.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `pause indicator appears and disappears with pause state`() = runDesktopComposeUiTest {
        val paused = mutableStateOf(false)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = paused.value,
                onTogglePause = { paused.value = !paused.value },
            )
        }

        // Во время паузы индикация появляется
        onAllNodesWithText("Пауза").assertCountEquals(0)
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        onNodeWithText("Пауза").assertExists()

        // После возобновления индикация исчезает
        onRoot().performKeyInput { pressKey(Key.Spacebar) }
        onAllNodesWithText("Пауза").assertCountEquals(0)
    }

    @Test
    fun `space key calls the pause intent`() = runDesktopComposeUiTest {
        val toggles = mutableStateOf(0)
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = { toggles.value += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, toggles.value)
    }
}
