package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.ui.shared.startup.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.startup.BankPanelState
import net.averkhoglyad.commersant.ui.shared.startup.EstateAsset
import net.averkhoglyad.commersant.ui.shared.startup.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.startup.EstateTradeDirection
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import net.averkhoglyad.commersant.ui.shared.startup.PartyMoneyFormat
import net.averkhoglyad.commersant.ui.shared.startup.PayoutReportMessage
import net.averkhoglyad.commersant.ui.shared.startup.YearGreetingBanner

/**
 * Тег модального оверлея сообщений партии: слой поверх доски для начисления месяца и
 * годового поздравления, не новый экран.
 */
internal const val PARTY_MESSAGE_OVERLAY_TAG: String = "party-message-overlay"

/** Тег двухстрочного годового баннера внутри общего оверлея сообщений. */
internal const val YEAR_GREETING_BANNER_TAG: String = "year-greeting-banner"

/** Тег формы отчёта о выплатах внутри общего оверлея сообщений. */
internal const val PAYOUT_REPORT_FORM_TAG: String = "payout-report-form"

/**
 * Основной игровой экран: шапка даты, индикация ручной паузы и панель показателей.
 *
 * Панель — независимые композиты-блоки (финансы, активы, цены, экономика); каждый блок
 * читает свои поля полного снапшота [GameSession], значений на верстке не вычисляется,
 * показателей вне снапшота не рендерится. Подписи — контент ядра дословно
 * ([StatusPanel], корпус `docs/original/9` §13). Названия дней недели — слой
 * рендеринга по локали (`DateTimeFormatter`). Space — intent паузы, обработчик
 * клавиатуры единый на экран.
 *
 * Сообщение партии — модальный оверлей поверх доски: отчёт о выплатах месяца, годовое
 * поздравление или результат банковской операции. Отчёт — форма из готовых строк
 * [PartyMessage.payoutReport]: заголовок, строки статей и итог; верстка их только
 * размещает и не вычисляет суммы. Для начисления прежней формы — заголовок (если
 * канонический заголовок есть) и готовая строка из [PartyMessage]; верстка не собирает
 * игровые тексты и не форматирует сумму. Годовое поздравление — то же окно с баннером
 * из двух строк сообщения (`yearGreeting`), без денежных строк и числа года. Enter
 * подтверждает текущее сообщение (`design add-month-events-ui` §«Границы»,
 * `design add-year-events-ui` §«Отрисовка в GUI»); новых экранов оверлей не создаёт.
 *
 * Банковская панель — вторая модальная сцена того же экрана: кнопка «Банк» и F1
 * открывают её, Esc и «Закрыть» закрывают, Enter подтверждает операцию при активном
 * подтверждении. Панель рисуется до оверлея сообщений, поэтому сообщение остаётся сверху
 * и имеет приоритет ввода: при открытом сообщении Enter подтверждает сообщение, а Esc и
 * F1 панель не трогают. Пока открыта панель без сообщения, Space и символы принадлежат
 * полю суммы и не ставят паузу (design `add-bank-mechanics-ui` §6).
 *
 * Панель имущества — вторая панель того же механизма: кнопка «Имущество» и F4
 * открывают её, Esc и «Закрыть» закрывают, Enter подтверждает операцию при активном
 * подтверждении. Одновременно открыта не более одной панели: при открытом сообщении,
 * банковской панели или самой панели имущества вход не срабатывает, F1 при панели
 * имущества и F4 при банковской панели без действия. При открытом сообщении панель не
 * принимает ввод, Space остаётся intent паузы, а Enter подтверждает сообщение; вне
 * сообщения Space не ставит паузу и попадает в поле количества запасного актива
 * (design `add-estate-trade-ui` §6).
 */
@Composable
fun PartyScreen(
    session: GameSession,
    paused: Boolean,
    onTogglePause: () -> Unit,
    message: PartyMessage? = null,
    onConfirmMessage: () -> Unit = {},
    bankPanel: BankPanelState? = null,
    onOpenBankPanel: () -> Unit = {},
    onCloseBankPanel: () -> Unit = {},
    onSelectBankOperation: (BankOperationKind) -> Unit = {},
    onUpdateBankAmount: (String) -> Unit = {},
    onConfirmBankOperation: () -> Unit = {},
    estatePanel: EstatePanelState? = null,
    onOpenEstatePanel: () -> Unit = {},
    onCloseEstatePanel: () -> Unit = {},
    onSelectEstateAsset: (EstateAsset) -> Unit = {},
    onSelectEstateDirection: (EstateTradeDirection) -> Unit = {},
    onUpdateEstateAmount: (String) -> Unit = {},
    onConfirmEstateOperation: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val bank = bankPanel
    val estate = estatePanel
    val entriesEnabled = message == null && bank == null && estate == null

        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            message != null -> when (event.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    onConfirmMessage()
                                    true
                                }
                                Key.Spacebar -> {
                                    onTogglePause()
                                    true
                                }
                                else -> false
                            }
                            estate != null -> when (event.key) {
                                Key.Escape -> {
                                    onCloseEstatePanel()
                                    true
                                }
                                Key.Enter, Key.NumPadEnter -> {
                                    if (estate.canConfirm) {
                                        onConfirmEstateOperation()
                                    }
                                    true
                                }
                                // Уровневый актив поля не имеет: Space поглощается, пауза не ставится.
                                Key.Spacebar -> !estate.isStock
                                else -> false
                            }
                            bank != null -> when (event.key) {
                                Key.Escape -> {
                                    onCloseBankPanel()
                                    true
                                }
                                Key.Enter, Key.NumPadEnter -> {
                                    if (bank.canConfirm) {
                                        onConfirmBankOperation()
                                    }
                                    true
                                }
                                else -> false
                            }
                            event.key == Key.F1 -> {
                                onOpenBankPanel()
                                true
                            }
                            event.key == Key.F4 -> {
                                onOpenEstatePanel()
                                true
                            }
                            event.key == Key.Spacebar -> {
                                onTogglePause()
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    PartyHeader(
                        session = session,
                        onOpenBankPanel = onOpenBankPanel,
                        onOpenEstatePanel = onOpenEstatePanel,
                        entriesEnabled = entriesEnabled,
                    )
                    PauseIndicator(paused)
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        FinanceBlock(player = session.player, bank = session.bank)
                        AssetsBlock(estate = session.estate)
                        PricesBlock(world = session.world)
                        EconomyBlock(world = session.world, notability = session.player.notability)
                    }
                }
                if (bank != null) {
                    BankPanelOverlay(
                        session = session,
                        panel = bank,
                        onSelectOperation = onSelectBankOperation,
                        onAmountChange = onUpdateBankAmount,
                        onConfirm = onConfirmBankOperation,
                        onClose = onCloseBankPanel,
                    )
                }
                if (estate != null) {
                    EstatePanelOverlay(
                        session = session,
                        panel = estate,
                        onSelectAsset = onSelectEstateAsset,
                        onSelectDirection = onSelectEstateDirection,
                        onAmountChange = onUpdateEstateAmount,
                        onConfirm = onConfirmEstateOperation,
                        onClose = onCloseEstatePanel,
                    )
                }
                if (message != null) {
                    PartyMessageOverlay(message = message, onConfirm = onConfirmMessage)
                }
            }
        }

    LaunchedEffect(estate == null, estate?.isStock, bank == null) {
        if (estate == null && bank == null) {
            focus.requestFocus()
        } else if (estate != null && !estate.isStock) {
            // Уровневый актив: поле количества отсутствует, ввод возвращается на экран.
            focus.requestFocus()
        }
    }
}

/**
 * Модальный оверлей сообщения поверх доски.
 *
 * Отчёт о выплатах: форма из готовых строк [PartyMessage.payoutReport] — заголовок,
 * строки статей и отдельная строка итога; одно подтверждение закрывает весь отчёт.
 * Месячное начисление прежней формы: строки берутся из [PartyMessage] как есть — заголовок
 * показывается только при наличии канонического заголовка, строка начисления — только
 * при непустом значении (у отказа без канонического объяснения строка механически
 * пустая и не рисуется). Результат банковской или имущественной операции — та же форма:
 * строка успеха или отказа. Годовое поздравление: вместо денежных строк — баннер из двух
 * частей сообщения ([YearGreetingBanner]) дословно, без склейки и числа года. Модальность
 * — слой поверх доски, не новый экран; подтверждение дублируется кликом по оверлею.
 */
@Composable
private fun PartyMessageOverlay(message: PartyMessage, onConfirm: () -> Unit) {
    val banner = message.yearGreeting
    val report = message.payoutReport
    val title = message.title
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
            .clickable(onClick = onConfirm)
            .testTag(PARTY_MESSAGE_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.padding(24.dp),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                when {
                    report != null -> PayoutReportForm(report)
                    banner != null -> YearGreetingBannerLines(banner)
                    else -> {
                        if (title != null) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (message.line.isNotEmpty()) {
                            Text(
                                text = message.line,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Форма отчёта о выплатах: заголовок, строки «статья — сумма» и отдельная строка итога.
 *
 * Строки приходят готовыми из [PartyMessage.payoutReport]: подписи — контент ядра,
 * суммы — целые гробли со знаком направления. Вёрстка их только размещает: игровые
 * тексты не хранит, суммы и итог не вычисляет (ADR 0004 §3.4). Каждая строка — отдельный
 * текстовый узел; подтверждение одно на всю форму — его обрабатывает общий оверлей.
 */
@Composable
private fun PayoutReportForm(report: PayoutReportMessage) {
    Column(modifier = Modifier.testTag(PAYOUT_REPORT_FORM_TAG)) {
        Text(
            text = report.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        report.items.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Text(
            text = report.total,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * Годовой баннер: две строки контента ядра как есть — ведущая и завершающая части
 * сообщения. Вёрстка их только размещает: не склеивает, не добавляет число года
 * и не рисует денежных строк.
 */
@Composable
private fun YearGreetingBannerLines(banner: YearGreetingBanner) {
    Column(modifier = Modifier.testTag(YEAR_GREETING_BANNER_TAG)) {
        Text(
            text = banner.prefix,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = banner.suffix,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Шапка: дата партии и день недели, кнопки входа в банк и имущество; смена дня обновляет дату. */
@Composable
private fun PartyHeader(
    session: GameSession,
    onOpenBankPanel: () -> Unit,
    onOpenEstatePanel: () -> Unit,
    entriesEnabled: Boolean,
) {
    val weekday = remember(session.date) {
        weekdayName(session.date)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
        TextButton(
            onClick = onOpenBankPanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(BANK_ENTRY_BUTTON_TAG),
        ) {
            Text(BANK_ENTRY_LABEL)
        }
        TextButton(
            onClick = onOpenEstatePanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(ESTATE_ENTRY_BUTTON_TAG),
        ) {
            Text(ESTATE_ENTRY_LABEL)
        }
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

/**
 * Финансы: баланс — поле паспорта игрока, суммы вкладов и кредитов — банковское
 * состояние снапшота ([BankState]) — подписи и формат прежние.
 */
@Composable
private fun FinanceBlock(player: Player, bank: BankState) {
    PanelBlock {
        PanelRow(label = StatusPanel.ON_ACCOUNT, value = formatAmount(player.balance))
        PanelRow(label = StatusPanel.OWED_TO_YOU, value = formatAmount(bank.depositsTotal))
        PanelRow(label = StatusPanel.YOU_OWE, value = formatAmount(bank.loansTotal))
    }
}

/** Активы: машина, дом, нефть, земля и стоимости — отдельное поле снапшота [Estate]. */
@Composable
private fun AssetsBlock(estate: Estate) {
    PanelBlock {
        PanelRow(label = StatusPanel.CAR, value = "уровень ${estate.carLevel}, стоимость ${formatAmount(estate.carValue)}")
        PanelRow(label = StatusPanel.HOUSE, value = "уровень ${estate.houseLevel}, стоимость ${formatAmount(estate.houseValue)}")
        PanelRow(label = StatusPanel.OIL, value = formatAmount(estate.oil))
        PanelRow(label = StatusPanel.LAND, value = formatAmount(estate.land))
    }
}

/**
 * Цены активов: цена земли и мировая цена нефти — поля снапшота [World]; значений
 * верстка не вычисляет, обновления цен события месяца не читаются — единственный
 * источник значений снапшот.
 */
@Composable
private fun PricesBlock(world: World) {
    PanelBlock {
        PanelRow(label = StatusPanel.LAND_PRICE, value = formatAmount(world.landPrice))
        PanelRow(label = StatusPanel.OIL_PRICE, value = formatAmount(world.globalOilPrice))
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
 * Отображение денежных сумм ядра ([BigDecimal], scale 2): целые гробли через общий
 * формат UI-слоя ([PartyMoneyFormat.formatGrobels]) — округление только представления,
 * без бизнес-вычислений над значением.
 */
private fun formatAmount(value: BigDecimal): String = PartyMoneyFormat.formatGrobels(value)

/** Отображение процентов: значения — конвертация выполнена в ядре, вёрстка только подписывает. */
private fun formatPercent(value: Int): String = "$value %"
