package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat

/** Тег холста графика: полилиния, точки и оси рисуются Compose Canvas. */
internal const val YEAR_CHART_CANVAS_TAG: String = "year-chart-canvas"

/** Тег оси X: подписи месяцев — индексы записей среза 1..k. */
internal const val YEAR_CHART_X_AXIS_TAG: String = "year-chart-x-axis"

/** Тег оси Y: границы авто-масштаба по значениям точек. */
internal const val YEAR_CHART_Y_AXIS_TAG: String = "year-chart-y-axis"

/** Тег верхней границы оси Y — максимальное значение точек. */
internal const val YEAR_CHART_Y_MAX_TAG: String = "year-chart-y-max"

/** Тег нижней границы оси Y — минимальное значение точек. */
internal const val YEAR_CHART_Y_MIN_TAG: String = "year-chart-y-min"

/** Тег подписи месяца с индексом [index] в срезе (1..k). */
internal fun yearChartMonthLabelTag(index: Int): String = "year-chart-month-$index"

/** Число горизонтальных интервалов сетки графика. */
private const val YEAR_CHART_GRID_INTERVALS: Int = 4

/**
 * Линейный график цен закрывающегося года по готовым точкам сцены
 * (`game/gui-layout`, ADDED «Окно годового графика на основном экране»; design
 * `add-year-price-charts` §«Вёрстка GUI: большое окно с Compose Canvas-графиком»).
 *
 * Точки приходят из состояния сцены
 * ([net.averkhoglyad.commersant.ui.shared.party.YearChartMessage.points]) как есть:
 * вёрстка не пересчитывает значения снимка и не хранит историю. Ось X — индексы
 * месяцев среза 1..k (подпись — [ExchangeMessages.monthLabel] по индексу записи),
 * ось Y — авто-масштаб по минимальному и максимальному значению точек (подписи
 * границ — целое представление [PartyMoneyFormat.formatGrobels]). Линия, точки,
 * сетка и оси рисуются Compose [Canvas] токенами текущей темы Modern Dark/Light
 * ([commersantPalette]), без внешних графических библиотек.
 *
 * @param points точки среза истории цен из состояния сцены (от старой записи к текущей)
 * @param modifier модификатор области графика
 */
@Composable
internal fun YearPriceChart(
    points: List<BigDecimal>,
    modifier: Modifier = Modifier,
) {
    val p = commersantPalette()
    val yMax = points.maxOrNull()
    val yMin = points.minOrNull()
    Row(modifier = modifier) {
        if (yMax != null && yMin != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(end = 8.dp)
                    .testTag(YEAR_CHART_Y_AXIS_TAG),
            ) {
                Text(
                    text = PartyMoneyFormat.formatGrobels(yMax),
                    style = CommersantNumber.small,
                    color = p.fgMuted,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag(YEAR_CHART_Y_MAX_TAG),
                )
                if (yMin.compareTo(yMax) != 0) {
                    Text(
                        text = PartyMoneyFormat.formatGrobels(yMin),
                        style = CommersantNumber.small,
                        color = p.fgMuted,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .testTag(YEAR_CHART_Y_MIN_TAG),
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(YEAR_CHART_CANVAS_TAG),
            ) {
                drawYearChart(
                    points = points,
                    gridColor = p.border,
                    axisColor = p.borderStrong,
                    lineColor = p.accent,
                )
            }
            if (points.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .testTag(YEAR_CHART_X_AXIS_TAG),
                ) {
                    points.indices.forEach { index ->
                        Text(
                            text = ExchangeMessages.monthLabel(index + 1),
                            style = CommersantNumber.small,
                            color = p.fgMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(yearChartMonthLabelTag(index + 1)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Рисует линейный график по точкам состояния: сетку, оси, полилинию и точки.
 *
 * Авто-масштаб оси Y — от минимального до максимального значения точек; при
 * равных значениях линия идёт по середине области (деления на ноль нет). Точка с
 * индексом `i` среза стоит в центре `i`-й колонки, над одноимённой подписью месяца.
 */
private fun DrawScope.drawYearChart(
    points: List<BigDecimal>,
    gridColor: Color,
    axisColor: Color,
    lineColor: Color,
) {
    val axisStroke = 1.dp.toPx()
    val gridStroke = 1.dp.toPx()
    val lineStroke = 2.dp.toPx()
    val dotRadius = 3.dp.toPx()
    val verticalInset = dotRadius + lineStroke
    val axisX = axisStroke / 2f
    val plotTop = verticalInset
    val plotBottom = size.height - axisStroke
    val plotHeight = (plotBottom - plotTop).coerceAtLeast(0f)

    val count = points.size
    val xs = FloatArray(count) { index -> (index + 0.5f) / count * size.width }

    for (step in 0..YEAR_CHART_GRID_INTERVALS) {
        val y = plotTop + plotHeight * step / YEAR_CHART_GRID_INTERVALS
        drawLine(
            color = gridColor,
            start = Offset(axisX, y),
            end = Offset(size.width, y),
            strokeWidth = gridStroke,
        )
    }
    xs.forEach { x ->
        drawLine(
            color = gridColor,
            start = Offset(x, plotTop),
            end = Offset(x, plotBottom),
            strokeWidth = gridStroke,
        )
    }
    drawLine(
        color = axisColor,
        start = Offset(axisX, plotTop),
        end = Offset(axisX, plotBottom),
        strokeWidth = axisStroke,
    )
    drawLine(
        color = axisColor,
        start = Offset(axisX, plotBottom),
        end = Offset(size.width, plotBottom),
        strokeWidth = axisStroke,
    )

    if (count == 0) return

    val minValue = points.minOrNull()?.toDouble() ?: 0.0
    val maxValue = points.maxOrNull()?.toDouble() ?: 0.0
    val range = maxValue - minValue
    val ys = FloatArray(count) { index ->
        val ratio = if (range == 0.0) 0.5 else (points[index].toDouble() - minValue) / range
        (plotBottom - ratio * plotHeight).toFloat()
    }

    if (count > 1) {
        val path = Path().apply {
            moveTo(xs[0], ys[0])
            for (index in 1 until count) {
                lineTo(xs[index], ys[index])
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = lineStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    for (index in 0 until count) {
        drawCircle(
            color = lineColor,
            radius = dotRadius,
            center = Offset(xs[index], ys[index]),
        )
    }
}
