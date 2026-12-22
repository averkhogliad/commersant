@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import net.averkhoglyad.commersant.ui.gui.theme.CommersantPalettes
import net.averkhoglyad.commersant.ui.gui.theme.CommersantTheme
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import org.junit.jupiter.api.Test

/**
 * Контракт отрисовки и ось Y от нуля годового графика (`game/year-review`, ADDED «Сменные
 * отрисовки годового графика» и ADDED «База оси Y годового графика от нуля»; design
 * `rework-year-chart-view` §«Контракт отрисовки: интерфейс + реестр реализаций» и §«Ось Y
 * от нуля — общий масштаб обоих рендеров»).
 *
 * Проверяются: подписи оси Y (низ — форматированный ноль, верх — максимум точек), общая ось
 * Y для всех способов отрисовки, горизонталь равных точек без деления на ноль, полнота
 * реестра «способ → реализация» и канонические подписи позиций.
 */
class YearPriceChartTest {

    private val points: List<BigDecimal> = (101..112).map { BigDecimal("$it.00") }
    private val zeroLabel: String = PartyMoneyFormat.formatGrobels(BigDecimal.ZERO)

    @Test
    fun `year price chart shows zero bottom and max top y axis labels`() = runDesktopComposeUiTest {
        setContent {
            CommersantTheme {
                YearPriceChart(points = points)
            }
        }

        onNodeWithTag(YEAR_CHART_Y_AXIS_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("112")
        onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
        onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
        onNodeWithTag(YEAR_CHART_X_AXIS_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `every chart kind renders with the same zero based y axis labels`() = runDesktopComposeUiTest {
        val kind = mutableStateOf(YearChartKind.LINEAR)
        setContent {
            CommersantTheme {
                YearPriceChart(points = points, kind = kind.value)
            }
        }

        YearChartKind.entries.forEach { entry ->
            runOnIdle { kind.value = entry }

            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("112")
            onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
            onNodeWithTag(YEAR_CHART_X_AXIS_TAG, useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun `constant series renders without division by zero and keeps zero bottom label`() =
        runDesktopComposeUiTest {
            setContent {
                CommersantTheme {
                    YearPriceChart(
                        points = listOf(BigDecimal("30.00"), BigDecimal("30.00"), BigDecimal("30.00")),
                        kind = YearChartKind.LINEAR,
                    )
                }
            }

            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("30")
            onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
        }

    @Test
    fun `zero based geometry maps values and keeps equal points horizontal`() {
        val yMax = BigDecimal("112.00")

        assertEquals(200f, YearChartGeometry.y(BigDecimal.ZERO, yMax, plotTop = 10f, plotBottom = 200f))
        assertEquals(10f, YearChartGeometry.y(yMax, yMax, plotTop = 10f, plotBottom = 200f))
        assertEquals(105f, YearChartGeometry.y(BigDecimal("56.00"), yMax, plotTop = 10f, plotBottom = 200f))

        val constantMax = BigDecimal("30.00")
        val equalYs = List(4) {
            YearChartGeometry.y(BigDecimal("30.00"), constantMax, plotTop = 10f, plotBottom = 200f)
        }
        assertTrue(equalYs.all { it == equalYs.first() }, "equal points must form a horizontal line: $equalYs")
        assertEquals(10f, equalYs.first())

        val zeroYs = List(3) {
            YearChartGeometry.y(BigDecimal.ZERO, BigDecimal.ZERO, plotTop = 10f, plotBottom = 200f)
        }
        assertTrue(zeroYs.all { it == 200f }, "zero maximum must stay on the baseline without division by zero: $zeroYs")
    }

    @Test
    fun `registry has a renderer for every chart kind`() {
        assertEquals(
            YearChartKind.entries.toSet(),
            YearChartRenderers.registeredKinds(),
            "every YearChartKind must have a registered renderer",
        )
        val renderers = YearChartKind.entries.map { kind -> YearChartRenderers.rendererFor(kind) }
        assertEquals(
            YearChartKind.entries.size,
            renderers.toSet().size,
            "every chart kind must resolve to its own registered renderer",
        )
    }

    @Test
    fun `chart kinds expose canonical toggle position labels`() {
        assertEquals(YearChartKind.LINEAR, YearChartKind.entries.first())
        YearChartKind.entries.forEach { kind ->
            assertTrue(kind.label.isNotBlank(), "kind $kind must have a canonical toggle label")
        }
    }

    @Test
    fun `histogram geometry yields one baseline anchored bar per non-zero slice index`() {
        val mixed = listOf(
            BigDecimal("100.00"),
            BigDecimal("0.00"),
            BigDecimal("50.00"),
            BigDecimal("200.00"),
        )
        val bars = YearChartGeometry.histogramBars(
            points = mixed,
            yMax = YearChartGeometry.yMax(mixed)!!,
            chartWidth = 400f,
            plotTop = 10f,
            plotBottom = 210f,
            minGap = 0f,
        )

        assertEquals(listOf(0, 2, 3), bars.map { it.index })
        val centers = YearChartGeometry.columnCenters(mixed.size, 400f)
        val columnWidth = 400f / mixed.size
        bars.forEach { bar ->
            assertEquals(210f, bar.top + bar.height, 0.001f, "bar ${bar.index} must end on the zero baseline")
            assertEquals(
                centers[bar.index],
                bar.left + bar.width / 2f,
                0.001f,
                "bar ${bar.index} must be centered on its slice column",
            )
            assertTrue(bar.left >= bar.index * columnWidth, "bar ${bar.index} must stay inside its column")
            assertTrue(bar.left + bar.width <= (bar.index + 1) * columnWidth, "bar ${bar.index} must stay inside its column")
        }
        val byIndex = bars.associateBy { it.index }
        assertEquals(110f, byIndex.getValue(0).top, 0.001f)
        assertEquals(100f, byIndex.getValue(0).height, 0.001f)
        assertEquals(160f, byIndex.getValue(2).top, 0.001f)
        assertEquals(50f, byIndex.getValue(2).height, 0.001f)
        assertEquals(10f, byIndex.getValue(3).top, 0.001f)
        assertEquals(200f, byIndex.getValue(3).height, 0.001f)

        val allZero = List(3) { BigDecimal.ZERO }
        assertTrue(
            YearChartGeometry.histogramBars(allZero, BigDecimal.ZERO, 300f, 10f, 210f, 0f).isEmpty(),
            "zero-height bars must not be drawn",
        )
    }

    @Test
    fun `histogram geometry gives equal bars for a constant series`() {
        val constantPoints = List(4) { BigDecimal("30.00") }
        val bars = YearChartGeometry.histogramBars(
            points = constantPoints,
            yMax = YearChartGeometry.yMax(constantPoints)!!,
            chartWidth = 400f,
            plotTop = 10f,
            plotBottom = 210f,
            minGap = 4f,
        )

        assertEquals(listOf(0, 1, 2, 3), bars.map { it.index })
        assertEquals(
            1,
            bars.map { Triple(it.top, it.height, it.width) }.distinct().size,
            "constant series must produce even bars at the value level",
        )
        assertEquals(10f, bars.first().top, 0.001f)
        assertEquals(200f, bars.first().height, 0.001f)
    }

    @Test
    fun `histogram bars and month labels render with each modern theme accent`() =
        runDesktopComposeUiTest {
            val histogramPoints = listOf(
                BigDecimal("20.00"),
                BigDecimal("80.00"),
                BigDecimal("40.00"),
                BigDecimal("120.00"),
            )
            val theme = mutableStateOf(CommersantThemeKind.MODERN_DARK)
            setContent {
                CommersantTheme(kind = theme.value) {
                    YearPriceChart(
                        points = histogramPoints,
                        kind = YearChartKind.HISTOGRAM,
                        modifier = Modifier.size(640.dp, 320.dp),
                    )
                }
            }

            CommersantThemeKind.entries.forEach { themeKind ->
                runOnIdle { theme.value = themeKind }
                val accent = accentOf(themeKind)
                val image = onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).captureToImage()

                assertHistogramBars(image, histogramPoints, accent)
                onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("120")
                onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
                histogramPoints.indices.forEach { index ->
                    onNodeWithTag(yearChartMonthLabelTag(index + 1), useUnmergedTree = true)
                        .assertTextEquals(ExchangeMessages.monthLabel(index + 1))
                }
            }
        }

    @Test
    fun `histogram constant series renders even bars in gui`() = runDesktopComposeUiTest {
        val constantPoints = List(4) { BigDecimal("30.00") }
        setContent {
            CommersantTheme {
                YearPriceChart(
                    points = constantPoints,
                    kind = YearChartKind.HISTOGRAM,
                    modifier = Modifier.size(640.dp, 320.dp),
                )
            }
        }

        val image = onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).captureToImage()
        val accent = accentOf(CommersantThemeKind.MODERN_DARK)
        val spans = constantPoints.indices.map { index ->
            assertNotNull(
                image.accentRowsAt(index, constantPoints.size, accent),
                "constant series bar $index must be drawn",
            )
        }
        assertEquals(1, spans.map { it.first to it.last }.distinct().size, "equal bars must share top and bottom: $spans")
        val span = spans.first()
        assertTrue(span.first <= 10, "constant series bars must reach the value level at the top: $span")
        assertTrue(span.last >= image.height - 3, "constant series bars must start at the zero baseline: $span")
        onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("30")
        onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
    }

    @Test
    fun `histogram does not draw a degenerate zero bar`() = runDesktopComposeUiTest {
        val pointsWithZero = listOf(BigDecimal.ZERO, BigDecimal("40.00"), BigDecimal("80.00"))
        setContent {
            CommersantTheme {
                YearPriceChart(
                    points = pointsWithZero,
                    kind = YearChartKind.HISTOGRAM,
                    modifier = Modifier.size(640.dp, 320.dp),
                )
            }
        }

        val image = onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).captureToImage()
        val accent = accentOf(CommersantThemeKind.MODERN_DARK)
        assertNull(
            image.accentRowsAt(0, pointsWithZero.size, accent),
            "zero value must not draw a degenerate bar",
        )
        assertNotNull(image.accentRowsAt(1, pointsWithZero.size, accent), "nonzero bar 1 must be drawn")
        assertNotNull(image.accentRowsAt(2, pointsWithZero.size, accent), "nonzero bar 2 must be drawn")
        onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("80")
        onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals(zeroLabel)
    }

    @Test
    fun `linear and histogram renderers draw the same points at the same positions`() =
        runDesktopComposeUiTest {
            val sharedPoints = listOf(
                BigDecimal("20.00"),
                BigDecimal("80.00"),
                BigDecimal("40.00"),
                BigDecimal("120.00"),
                BigDecimal("60.00"),
                BigDecimal("100.00"),
            )
            val kind = mutableStateOf(YearChartKind.LINEAR)
            setContent {
                CommersantTheme {
                    YearPriceChart(
                        points = sharedPoints,
                        kind = kind.value,
                        modifier = Modifier.size(640.dp, 320.dp),
                    )
                }
            }

            val accent = accentOf(CommersantThemeKind.MODERN_DARK)
            val linearImage = onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).captureToImage()
            val linearCenters = sharedPoints.indices.map { index ->
                val span = assertNotNull(
                    linearImage.accentRowsAt(index, sharedPoints.size, accent),
                    "linear renderer must draw point $index",
                )
                (span.first + span.last) / 2f
            }
            sharedPoints.indices.forEach { index ->
                onNodeWithTag(yearChartMonthLabelTag(index + 1), useUnmergedTree = true)
                    .assertTextEquals(ExchangeMessages.monthLabel(index + 1))
            }

            runOnIdle { kind.value = YearChartKind.HISTOGRAM }
            val histogramImage = onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).captureToImage()
            assertHistogramBars(histogramImage, sharedPoints, accent)
            sharedPoints.indices.forEach { index ->
                val histogramTop = assertNotNull(
                    histogramImage.accentRowsAt(index, sharedPoints.size, accent),
                    "histogram renderer must draw bar $index",
                ).first.toFloat()
                assertEquals(
                    linearCenters[index],
                    histogramTop,
                    3f,
                    "bar $index must reach the same point height as the linear chart",
                )
                onNodeWithTag(yearChartMonthLabelTag(index + 1), useUnmergedTree = true)
                    .assertTextEquals(ExchangeMessages.monthLabel(index + 1))
            }
        }

    private fun accentOf(kind: CommersantThemeKind): Color = when (kind) {
        CommersantThemeKind.MODERN_DARK -> CommersantPalettes.ModernDark.accent
        CommersantThemeKind.MODERN_LIGHT -> CommersantPalettes.ModernLight.accent
    }

    private fun ImageBitmap.accentRowsAt(index: Int, count: Int, accent: Color): IntRange? {
        val pixels = toPixelMap()
        val x = (((index + 0.5f) / count) * width).toInt().coerceIn(0, width - 1)
        val rows = (0 until height).filter { y -> pixels[x, y].matchesAccent(accent) }
        return if (rows.isEmpty()) null else rows.first()..rows.last()
    }

    private fun Color.matchesAccent(accent: Color): Boolean =
        alpha > 0.9f &&
            abs(red - accent.red) <= 0.02f &&
            abs(green - accent.green) <= 0.02f &&
            abs(blue - accent.blue) <= 0.02f

    private fun assertHistogramBars(image: ImageBitmap, points: List<BigDecimal>, accent: Color) {
        val spans = points.indices.map { index ->
            index to assertNotNull(
                image.accentRowsAt(index, points.size, accent),
                "histogram bar for slice index $index must be drawn",
            )
        }
        val baseline = spans.maxOf { it.second.last }
        assertTrue(
            baseline >= image.height - 3,
            "bars must start at the zero baseline near the bottom of the canvas, got $baseline of ${image.height}",
        )
        spans.forEach { (_, span) ->
            assertTrue(
                abs(baseline - span.last) <= 1,
                "every bar must end on the shared zero baseline: $baseline vs ${span.last}",
            )
        }
        val highest = spans.minOf { it.second.first }
        val yMax = points.maxOrNull()!!.toDouble()
        spans.forEach { (index, span) ->
            val ratio = points[index].toDouble() / yMax
            val expectedTop = baseline - ratio * (baseline - highest)
            assertEquals(
                expectedTop.toFloat(),
                span.first.toFloat(),
                3f,
                "bar $index top must match value ${points[index]} on the 0..max axis",
            )
        }
    }
}
