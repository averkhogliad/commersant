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
import androidx.compose.ui.geometry.Size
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

/** Тег холста графика: фигуры, сетка и оси рисуются Compose Canvas. */
internal const val YEAR_CHART_CANVAS_TAG: String = "year-chart-canvas"

/** Тег оси X: подписи месяцев — индексы записей среза 1..k. */
internal const val YEAR_CHART_X_AXIS_TAG: String = "year-chart-x-axis"

/** Тег оси Y: границы масштаба от нуля до максимума точек. */
internal const val YEAR_CHART_Y_AXIS_TAG: String = "year-chart-y-axis"

/** Тег верхней границы оси Y — максимальное значение точек. */
internal const val YEAR_CHART_Y_MAX_TAG: String = "year-chart-y-max"

/** Тег нижней границы оси Y — ноль в формате сумм хрома. */
internal const val YEAR_CHART_Y_MIN_TAG: String = "year-chart-y-min"

/** Тег подписи месяца с индексом [index] в срезе (1..k). */
internal fun yearChartMonthLabelTag(index: Int): String = "year-chart-month-$index"

/** Число горизонтальных интервалов сетки графика. */
private const val YEAR_CHART_GRID_INTERVALS: Int = 4

/** Доля ширины колонки среза, которую занимает столбец гистограммы. */
private const val YEAR_CHART_BAR_WIDTH_FRACTION: Float = 0.6f

/** Фиксированный боковой отступ столбца гистограммы внутри колонки среза. */
private val YEAR_CHART_BAR_MIN_GAP = 2.dp

/** Толщина линий осей графика. */
private val YEAR_CHART_AXIS_STROKE = 1.dp

/** Толщина линий сетки графика. */
private val YEAR_CHART_GRID_STROKE = 1.dp

/** Толщина полилинии линейного графика. */
private val YEAR_CHART_LINE_STROKE = 2.dp

/** Радиус точки линейного графика. */
private val YEAR_CHART_DOT_RADIUS = 3.dp

/**
 * Способ отрисовки годового графика цен (`game/year-review`, ADDED «Сменные отрисовки
 * годового графика»; design `rework-year-chart-view` §«Контракт отрисовки: интерфейс +
 * реестр реализаций»).
 *
 * @property label каноническая подпись позиции переключателя — хром UI-адаптера
 */
internal enum class YearChartKind(val label: String) {
    LINEAR("Линейный"),
    HISTOGRAM("Гистограмма"),
}

/**
 * Контракт отрисовки годового графика: одна фигура способа поверх общей сетки и осей.
 * Реализации регистрируются в [YearChartRenderers]; точка входа [YearPriceChart]
 * диспетчеризует выбранный способ через реестр, не зная конкретных реализаций.
 */
internal interface YearChartRenderer {
    /**
     * Рисует фигуру способа по готовым точкам среза.
     *
     * @param points точки среза истории цен из состояния сцены
     * @param modifier модификатор области отрисовки
     */
    @Composable
    fun render(points: List<BigDecimal>, modifier: Modifier = Modifier)
}

/**
 * Реестр реализаций отрисовки годового графика — аналог DI-контейнера GUI-слоя:
 * способ отрисовки ([YearChartKind]) → реализация ([YearChartRenderer]). Новый способ
 * добавляется записью в реестр без правки окна.
 */
internal object YearChartRenderers {

    private val registry: Map<YearChartKind, YearChartRenderer> = mapOf(
        YearChartKind.LINEAR to LinearYearChartRenderer,
        YearChartKind.HISTOGRAM to HistogramYearChartRenderer,
    )

    /** Способы, для которых зарегистрирована реализация отрисовки. */
    fun registeredKinds(): Set<YearChartKind> = registry.keys

    /** Реализация отрисовки для способа [kind]; способ без регистрации — ошибка программы. */
    fun rendererFor(kind: YearChartKind): YearChartRenderer =
        requireNotNull(registry[kind]) { "No year chart renderer registered for $kind" }
}

/**
 * Общий расчёт геометрии обоих рендеров годового графика: ось Y — от нуля до максимума
 * точек, ось X — равные колонки среза (`game/year-review`, ADDED «База оси Y годового
 * графика от нуля»; design `rework-year-chart-view` §«Ось Y от нуля — общий масштаб
 * обоих рендеров»).
 */
internal object YearChartGeometry {

    /** Верхняя граница оси Y — максимум точек среза; `null` для пустого среза. */
    fun yMax(points: List<BigDecimal>): BigDecimal? = points.maxOrNull()

    /**
     * Координата Y значения [value] на оси `0..[yMax]`: базовая линия (ноль) — [plotBottom],
     * верхняя граница — [plotTop] (координата = базовая линия − value / max × высота).
     * При `yMax <= 0` деления на ноль нет — значения остаются на базовой линии.
     */
    fun y(value: BigDecimal, yMax: BigDecimal, plotTop: Float, plotBottom: Float): Float {
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(0f)
        if (yMax.signum() <= 0) return plotBottom
        val ratio = value.toDouble() / yMax.toDouble()
        return (plotBottom - ratio * plotHeight).toFloat()
    }

    /** Центры колонок среза: точка с индексом `i` — центр `i`-й равной колонки. */
    fun columnCenters(count: Int, width: Float): FloatArray =
        FloatArray(count) { index -> (index + 0.5f) / count * width }

    /**
     * Столбцы гистограммы по индексам среза: один столбец от базовой линии ([plotBottom])
     * до значения точки на общей оси Y `0..[yMax]`. Геометрия X — центры колонок
     * [columnCenters], ширина — доля колонки с боковым отступом [minGap]; вырожденные
     * столбцы нулевой (и отрицательной) высоты не создаются.
     */
    fun histogramBars(
        points: List<BigDecimal>,
        yMax: BigDecimal,
        chartWidth: Float,
        plotTop: Float,
        plotBottom: Float,
        minGap: Float,
    ): List<HistogramBar> {
        if (points.isEmpty()) return emptyList()
        val columnWidth = chartWidth / points.size
        val barWidth = (columnWidth * YEAR_CHART_BAR_WIDTH_FRACTION)
            .coerceAtMost(columnWidth - minGap * 2f)
            .coerceAtLeast(0f)
        if (barWidth <= 0f) return emptyList()
        val centers = columnCenters(points.size, chartWidth)
        return buildList {
            for (index in points.indices) {
                val top = y(
                    value = points[index],
                    yMax = yMax,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                )
                val height = plotBottom - top
                if (height <= 0f) continue
                add(
                    HistogramBar(
                        index = index,
                        left = centers[index] - barWidth / 2f,
                        top = top,
                        width = barWidth,
                        height = height,
                    ),
                )
            }
        }
    }
}

/** Столбец гистограммы в координатах холста: индекс записи среза и прямоугольник. */
internal data class HistogramBar(
    val index: Int,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/**
 * График цен закрывающегося года по готовым точкам сцены (`game/year-review`, ADDED
 * «Сменные отрисовки годового графика», ADDED «База оси Y годового графика от нуля»;
 * `game/gui-layout`, окно годового графика; design `rework-year-chart-view` §«Контракт
 * отрисовки: интерфейс + реестр реализаций»).
 *
 * Точки приходят из состояния сцены
 * ([net.averkhoglyad.commersant.ui.shared.party.YearChartMessage.points]) как есть:
 * вёрстка не пересчитывает значения снимка и не хранит историю. Ось X — индексы
 * месяцев среза 1..k (подпись — [ExchangeMessages.monthLabel] по индексу записи),
 * ось Y — общий для всех способов масштаб от нуля до максимума точек: нижняя подпись —
 * форматированный ноль, верхняя — максимум ([PartyMoneyFormat.formatGrobels]). Фигура
 * способа берётся из реестра [YearChartRenderers] по [kind]; новый способ добавляется
 * регистрацией в реестре без правки окна. Сетка, оси и фигуры рисуются Compose [Canvas]
 * токенами текущей темы Modern Dark/Light ([commersantPalette]), без внешних
 * графических библиотек.
 *
 * @param points точки среза истории цен из состояния сцены (от старой записи к текущей)
 * @param kind способ отрисовки; по умолчанию — линейный график
 * @param modifier модификатор области графика
 */
@Composable
internal fun YearPriceChart(
    points: List<BigDecimal>,
    kind: YearChartKind = YearChartKind.LINEAR,
    modifier: Modifier = Modifier,
) {
    val p = commersantPalette()
    val yMax = YearChartGeometry.yMax(points)
    Row(modifier = modifier) {
        if (yMax != null) {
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
                Text(
                    text = PartyMoneyFormat.formatGrobels(BigDecimal.ZERO),
                    style = CommersantNumber.small,
                    color = p.fgMuted,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .testTag(YEAR_CHART_Y_MIN_TAG),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            val renderer = YearChartRenderers.rendererFor(kind)
            renderer.render(
                points = points,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(YEAR_CHART_CANVAS_TAG),
            )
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
 * Линейный рендер годового графика: полилиния и точки по значениям на общей оси Y
 * `0..максимум` (design `rework-year-chart-view` §«Ось Y от нуля — общий масштаб обоих
 * рендеров»). При равных точках линия — горизонталь на уровне значения (деления на
 * ноль нет). Точка с индексом `i` среза стоит в центре `i`-й колонки, над одноимённой
 * подписью месяца.
 */
internal object LinearYearChartRenderer : YearChartRenderer {

    @Composable
    override fun render(points: List<BigDecimal>, modifier: Modifier) {
        val p = commersantPalette()
        Canvas(modifier = modifier) {
            val frame = drawYearChartFrame(
                points = points,
                gridColor = p.border,
                axisColor = p.borderStrong,
            )
            if (points.isEmpty()) return@Canvas
            val yMax = YearChartGeometry.yMax(points) ?: return@Canvas
            val ys = FloatArray(points.size) { index ->
                YearChartGeometry.y(
                    value = points[index],
                    yMax = yMax,
                    plotTop = frame.plotTop,
                    plotBottom = frame.plotBottom,
                )
            }
            if (points.size > 1) {
                val path = Path().apply {
                    moveTo(frame.columnCenters[0], ys[0])
                    for (index in 1 until points.size) {
                        lineTo(frame.columnCenters[index], ys[index])
                    }
                }
                drawPath(
                    path = path,
                    color = p.accent,
                    style = Stroke(
                        width = YEAR_CHART_LINE_STROKE.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            for (index in points.indices) {
                drawCircle(
                    color = p.accent,
                    radius = YEAR_CHART_DOT_RADIUS.toPx(),
                    center = Offset(frame.columnCenters[index], ys[index]),
                )
            }
        }
    }
}

/**
 * Рендер гистограммы годового графика: по одному столбцу на запись среза от базовой
 * линии (ноль) до значения на общей оси Y `0..максимум` (design `rework-year-chart-view`
 * §«Гистограмма: Canvas-столбцы от базовой линии»). Геометрия X, сетка и оси — общие с
 * линейным рендером; вырожденный столбец нулевой высоты не рисуется.
 */
internal object HistogramYearChartRenderer : YearChartRenderer {

    @Composable
    override fun render(points: List<BigDecimal>, modifier: Modifier) {
        val p = commersantPalette()
        Canvas(modifier = modifier) {
            val frame = drawYearChartFrame(
                points = points,
                gridColor = p.border,
                axisColor = p.borderStrong,
            )
            if (points.isEmpty()) return@Canvas
            val yMax = YearChartGeometry.yMax(points) ?: return@Canvas
            val bars = YearChartGeometry.histogramBars(
                points = points,
                yMax = yMax,
                chartWidth = size.width,
                plotTop = frame.plotTop,
                plotBottom = frame.plotBottom,
                minGap = YEAR_CHART_BAR_MIN_GAP.toPx(),
            )
            for (bar in bars) {
                drawRect(
                    color = p.accent,
                    topLeft = Offset(bar.left, bar.top),
                    size = Size(bar.width, bar.height),
                )
            }
        }
    }
}

/** Геометрия области отрисовки: границы графика и центры колонок среза. */
private class YearChartFrame(
    val plotTop: Float,
    val plotBottom: Float,
    val columnCenters: FloatArray,
)

/**
 * Общая основа обоих рендеров: горизонтальная и вертикальная сетка, оси X и Y.
 * Геометрия едина для всех способов — переключение меняет только фигуру.
 */
private fun DrawScope.drawYearChartFrame(
    points: List<BigDecimal>,
    gridColor: Color,
    axisColor: Color,
): YearChartFrame {
    val axisStroke = YEAR_CHART_AXIS_STROKE.toPx()
    val gridStroke = YEAR_CHART_GRID_STROKE.toPx()
    val axisX = axisStroke / 2f
    val plotTop = (YEAR_CHART_DOT_RADIUS + YEAR_CHART_LINE_STROKE).toPx()
    val plotBottom = size.height - axisStroke
    val plotHeight = (plotBottom - plotTop).coerceAtLeast(0f)
    val columnCenters = YearChartGeometry.columnCenters(points.size, size.width)

    for (step in 0..YEAR_CHART_GRID_INTERVALS) {
        val y = plotTop + plotHeight * step / YEAR_CHART_GRID_INTERVALS
        drawLine(
            color = gridColor,
            start = Offset(axisX, y),
            end = Offset(size.width, y),
            strokeWidth = gridStroke,
        )
    }
    columnCenters.forEach { x ->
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
    return YearChartFrame(
        plotTop = plotTop,
        plotBottom = plotBottom,
        columnCenters = columnCenters,
    )
}
