package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.World

/**
 * Основной игровой экран: шапка даты, индикация ручной паузы и панель показателей.
 *
 * Панель — независимые композиты-блоки (финансы, активы, экономика); каждый блок
 * читает свои поля полного снапшота [GameSession], значений на верстке не вычисляется,
 * показателей вне снапшота не рендерится. Подписи — контент ядра дословно
 * ([StatusPanel], корпус `docs/original/9` §13). Названия дней недели — слой
 * рендеринга по локали (`DateTimeFormatter`). Space — intent паузы, обработчик
 * клавиатуры единый на экран.
 */
@Composable
fun PartyScreen(
    session: GameSession,
    paused: Boolean,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }

        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Spacebar -> {
                                onTogglePause()
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    PartyHeader(session)
                    PauseIndicator(paused)
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        FinanceBlock(player = session.player)
                        AssetsBlock(player = session.player)
                        EconomyBlock(world = session.world, notability = session.player.notability)
                    }
                }
            }
        }

    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** Шапка: дата партии и день недели; смена дня обновляет оба — чтение полей снапшота. */
@Composable
private fun PartyHeader(session: GameSession) {
    val weekday = remember(session.date) {
        weekdayName(session.date)
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = StatusPanel.TODAY,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "${formatDate(session.date)}, $weekday",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Индикация ручной паузы: строка под шапкой, появляется и исчезает вместе с состоянием. */
@Composable
private fun PauseIndicator(paused: Boolean) {
    if (paused) {
        Text(
            text = "Пауза",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
}

/** Финансы: баланс, обязательства банка и обязательства игрока — поля снапшота. */
@Composable
private fun FinanceBlock(player: Player) {
    PanelBlock {
        PanelRow(label = StatusPanel.ON_ACCOUNT, value = formatAmount(player.balance))
        PanelRow(label = StatusPanel.OWED_TO_YOU, value = formatAmount(player.depositsTotal))
        PanelRow(label = StatusPanel.YOU_OWE, value = formatAmount(player.loansTotal))
    }
}

/** Активы: машина, дом, нефть, земля и стоимости — поля снапшота. */
@Composable
private fun AssetsBlock(player: Player) {
    PanelBlock {
        PanelRow(label = StatusPanel.CAR, value = "уровень ${player.carLevel}, стоимость ${formatAmount(player.carValue)}")
        PanelRow(label = StatusPanel.HOUSE, value = "уровень ${player.houseLevel}, стоимость ${formatAmount(player.houseValue)}")
        PanelRow(label = StatusPanel.OIL, value = formatAmount(player.oil))
        PanelRow(label = StatusPanel.LAND, value = formatAmount(player.land))
    }
}

/** Экономика: налоговые и процентные параметры, заметность — поля снапшота. */
@Composable
private fun EconomyBlock(world: World, notability: Double) {
    PanelBlock {
        PanelRow(label = StatusPanel.HOUSE_PAYMENT, value = formatPercent(StatusPanel.fractionPercent(world.houseTaxMultiplier)))
        PanelRow(label = StatusPanel.LAND_PAYMENT, value = formatPercent(StatusPanel.fractionPercent(world.landTaxMultiplier)))
        PanelRow(label = StatusPanel.INCOME_TAX, value = formatPercent(StatusPanel.percentPoints(world.incomeTaxRate)))
        PanelRow(label = StatusPanel.CREDIT_INTEREST, value = formatPercent(StatusPanel.percentPoints(world.creditInterest.toDouble())))
        PanelRow(label = StatusPanel.DEBT_INTEREST, value = formatPercent(StatusPanel.percentPoints(world.debtInterest.toDouble())))
        PanelRow(label = StatusPanel.NOTABILITY, value = formatAmount(notability))
    }
}

@Composable
private fun PanelBlock(content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 12.dp)) { content() }
}

@Composable
private fun PanelRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

/** Формат даты «1.1.1999» — слой рендеринга, без вычислений над значениями. */
private fun formatDate(date: LocalDate): String =
    "${date.dayOfMonth}.${date.monthValue}.${date.year}"

/** Название дня недели по локали окружения; тесты фиксируют локаль явно. */
private fun weekdayName(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("EEEE").withLocale(Locale.getDefault()))
        .replaceFirstChar { char -> char.uppercaseChar() }

/** Отображение сумм: без бизнес-вычислений, только округление представления. */
private fun formatAmount(value: Double): String = value.roundToLong().toString()

/**
 * Отображение денежных сумм ядра ([BigDecimal], scale 2): целый вид сохраняется —
 * округление только представления, без бизнес-вычислений над значением.
 */
private fun formatAmount(value: BigDecimal): String =
    value.setScale(0, RoundingMode.HALF_UP).toPlainString()

/** Отображение процентов: значения — конвертация выполнена в ядре, вёрстка только подписывает. */
private fun formatPercent(value: Int): String = "$value %"
