package net.averkhoglyad.commersant.ui.gui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/**
 * Рамка модального окна по образцу: затемнение, поверхность с рамкой и тенью, шапка
 * (метка клавиши, заголовок, необязательный подзаголовок, «×»), тело и футер
 * с подсказкой клавиш и действиями.
 *
 * Тело по умолчанию прокручивается целиком; параметр [bodyScroll] равный `false`
 * оставляет тело без прокрутки — так окно биржи закрепляет шаг покупки и «Закрыть»,
 * прокручивая только таблицу истории.
 *
 * @param overlayTag тег оверлея поверх доски
 * @param title заголовок — контент-слой или хром, выводится как передан
 * @param onClose закрытие окна (шапка «×»; кнопка футера — с тегом вызывающего кода)
 * @param keyHint метка клавиши входа, например `F1`
 * @param titleTag тег заголовка, если он есть у поверхности
 * @param subtitle подзаголовок окна
 * @param subtitleTag тег подзаголовка
 * @param footerHint подсказка действующих клавиш окна
 * @param widthMin минимальная ширина окна
 * @param widthMax максимальная ширина окна
 * @param bodyScroll прокручивать ли тело окна целиком
 * @param footer действия футера — кнопка «Закрыть» с тегом поверхности
 * @param body содержимое тела окна
 */
@Composable
internal fun ModalFrame(
    overlayTag: String,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    keyHint: String? = null,
    titleTag: String? = null,
    subtitle: String? = null,
    subtitleTag: String? = null,
    footerHint: String? = null,
    widthMin: Dp = 520.dp,
    widthMax: Dp = 920.dp,
    bodyScroll: Boolean = true,
    footer: @Composable RowScope.() -> Unit = {},
    body: @Composable ColumnScope.() -> Unit,
) {
    val p = commersantPalette()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.overlay)
            .testTag(overlayTag),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(min = widthMin, max = widthMax),
            shape = MaterialTheme.shapes.large,
            color = p.bg1,
            border = BorderStroke(1.dp, p.borderStrong),
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier) {
                ModalHead(
                    title = title,
                    keyHint = keyHint,
                    titleTag = titleTag,
                    subtitle = subtitle,
                    subtitleTag = subtitleTag,
                    onClose = onClose,
                )
                if (bodyScroll) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        content = body,
                    )
                } else {
                    Column(modifier = Modifier.weight(1f, fill = false).padding(vertical = 14.dp), content = body)
                }
                HorizontalDivider(color = p.border)
                ModalFoot(
                    footerHint = footerHint,
                    footer = footer,
                )
            }
        }
    }
}

@Composable
private fun ModalHead(
    title: String,
    keyHint: String?,
    titleTag: String?,
    subtitle: String?,
    subtitleTag: String?,
    onClose: () -> Unit,
) {
    val p = commersantPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bg2)
            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (keyHint != null) {
            AppKeyBadge(key = keyHint, decorative = true)
            Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = p.fg,
                modifier = if (titleTag != null) Modifier.testTag(titleTag) else Modifier,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = p.fgMuted,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .then(if (subtitleTag != null) Modifier.testTag(subtitleTag) else Modifier),
                )
            }
        }
        AppCloseIconButton(onClick = onClose)
    }
}

@Composable
private fun ModalFoot(
    footerHint: String?,
    footer: @Composable RowScope.() -> Unit,
) {
    val p = commersantPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bg2)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (footerHint != null) {
            Text(
                text = footerHint,
                style = CommersantNumber.small,
                color = p.fgMuted,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = footer,
        )
    }
}

/**
 * Карточка сообщения в стиле блока «Событие» образца: заливка градиентом, рамка
 * с синим оттенком, тень. Подтверждение — видимая кнопка в содержимом; клик по
 * остальной площади оверлея остаётся за вызывающим кодом.
 */
@Composable
internal fun MessageCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = commersantPalette()
    Box(
        modifier = modifier
            .padding(24.dp)
            .widthIn(min = 420.dp, max = 640.dp)
            .shadow(elevation = 24.dp, shape = MaterialTheme.shapes.large, clip = false)
            .background(
                brush = Brush.verticalGradient(listOf(p.eventTop, p.eventBottom)),
                shape = MaterialTheme.shapes.large,
            )
            .border(1.dp, p.eventBorder, MaterialTheme.shapes.large),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 22.dp),
            content = content,
        )
    }
}
