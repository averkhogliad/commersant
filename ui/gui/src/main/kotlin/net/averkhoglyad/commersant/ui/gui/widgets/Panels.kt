package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.CommersantPalette
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/** Тонировка значений: нейтральное значение и цвета статусов. */
internal enum class AppTone { NEUTRAL, ACCENT, POSITIVE, WARNING, DANGER }

/** Цвет тона по палитре образца. */
@Composable
internal fun AppTone.commersantColor(): Color =
    commersantPalette().let { p ->
        when (this) {
            AppTone.NEUTRAL -> p.fg
            AppTone.ACCENT -> p.accent
            AppTone.POSITIVE -> p.green
            AppTone.WARNING -> p.amber
            AppTone.DANGER -> p.red
        }
    }

/**
 * Карточка: рамка 1 dp, фон панелей, необязательная полоса акцента слева, необязательная
 * шапка с заголовком и меткой.
 *
 * Заголовок выводится как передан; верхний регистр применяет вызывающий код
 * и только для хрома адаптера — подписи контент-слоя выводятся дословно.
 */
@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    meta: String? = null,
    accentBar: Boolean = false,
    accentColor: Color? = null,
    bodyPadding: PaddingValues = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val p: CommersantPalette = commersantPalette()
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = p.panelBg,
        border = BorderStroke(1.dp, p.border),
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            if (accentBar) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(accentColor ?: p.accent),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                if (title != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            color = p.fgMuted,
                        )
                        if (meta != null) {
                            Text(
                                text = meta,
                                style = CommersantNumber.small,
                                color = p.fgDim,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    HorizontalDivider(color = p.border)
                }
                Column(modifier = Modifier.fillMaxWidth().padding(bodyPadding), content = content)
            }
        }
    }
}

/**
 * Строка «подпись — значение»: подпись прижата влево, значение вправо моноширинным
 * шрифтом. Необязательный тег остаётся на текстовом узле значения; необязательное
 * действие выводится справа от значения.
 */
@Composable
internal fun AppValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueTag: String? = null,
    valueColor: Color? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    val p = commersantPalette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = p.fgMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = CommersantNumber.medium,
            color = valueColor ?: p.fg,
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        )
        if (action != null) {
            Row(
                modifier = Modifier.padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = action,
            )
        }
    }
}

/** Stat-карточка: полоса акцента, метка и значение цвета тона; тег — на узле значения. */
@Composable
internal fun AppStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueTag: String? = null,
    tone: AppTone = AppTone.NEUTRAL,
) {
    AppCard(
        modifier = modifier,
        accentBar = true,
        accentColor = when (tone) {
            AppTone.NEUTRAL -> commersantPalette().border
            else -> tone.commersantColor()
        },
        bodyPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = commersantPalette().fgMuted,
        )
        Text(
            text = value,
            style = CommersantNumber.large,
            color = tone.commersantColor(),
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier,
        )
    }
}

/**
 * Подсказка в теле окна: второстепенный текст без игровых смыслов; по умолчанию
 * стиль `bodySmall`, параметр [style] переопределяет стиль, сохраняя цвет.
 */
@Composable
internal fun AppHint(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle? = null,
) {
    Text(
        text = text,
        style = style ?: MaterialTheme.typography.bodySmall,
        color = commersantPalette().fgMuted,
        modifier = modifier,
    )
}

/** Ячейка таблицы: одна строка без вычислений; ширина задаётся весом колонки вызывающего. */
@Composable
internal fun AppTableCell(
    text: String,
    modifier: Modifier,
    color: Color,
    textAlign: TextAlign = TextAlign.Start,
    style: TextStyle? = null,
) {
    Text(
        text = text,
        style = style ?: MaterialTheme.typography.bodyMedium,
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** Вертикальный разделитель шапки, как в образце. */
@Composable
internal fun AppVerticalDivider(modifier: Modifier = Modifier, height: Dp = 20.dp) {
    Box(
        modifier = modifier
            .width(1.dp)
            .height(height)
            .background(commersantPalette().border),
    )
}
