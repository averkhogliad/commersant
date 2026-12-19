package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppHint
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppStat
import net.averkhoglyad.commersant.ui.gui.widgets.AppStepper
import net.averkhoglyad.commersant.ui.gui.widgets.AppTone
import net.averkhoglyad.commersant.ui.gui.widgets.AppValueRow
import net.averkhoglyad.commersant.ui.gui.widgets.ModalFrame
import net.averkhoglyad.commersant.ui.gui.widgets.digitsOnly
import net.averkhoglyad.commersant.ui.shared.content.BankMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat

/** Тег модального оверлея банковской панели поверх доски экрана партии. */
internal const val BANK_PANEL_OVERLAY_TAG: String = "bank-panel-overlay"

/** Тег кнопки входа в банковскую панель на доске партии. */
internal const val BANK_ENTRY_BUTTON_TAG: String = "bank-entry-button"

/** Тег кнопки операции «Дать» (вклад). */
internal const val BANK_DEPOSIT_OPTION_TAG: String = "bank-deposit-option"

/** Тег кнопки операции «Взять» (заём). */
internal const val BANK_LOAN_OPTION_TAG: String = "bank-loan-option"

/** Тег канонической строки режима банка. */
internal const val BANK_MODE_PROMPT_TAG: String = "bank-mode-prompt"

/** Тег области открытого шага суммы. */
internal const val BANK_AMOUNT_STEP_TAG: String = "bank-amount-step"

/** Тег канонического вопроса срока операции. */
internal const val BANK_TERM_QUESTION_TAG: String = "bank-term-question"

/** Тег кнопки уменьшения срока шагового контрола. */
internal const val BANK_TERM_STEP_DOWN_TAG: String = "bank-term-step-down"

/** Тег плашки выбранного срока шагового контрола. */
internal const val BANK_TERM_VALUE_TAG: String = "bank-term-value"

/** Тег кнопки увеличения срока шагового контрола. */
internal const val BANK_TERM_STEP_UP_TAG: String = "bank-term-step-up"

/** Тег канонического вопроса суммы. */
internal const val BANK_QUESTION_TAG: String = "bank-question"

/** Тег поля ввода суммы банковской операции. */
internal const val BANK_AMOUNT_FIELD_TAG: String = "bank-amount-field"

/** Тег подсказки «Введите сумму». */
internal const val BANK_AMOUNT_HINT_TAG: String = "bank-amount-hint"

/** Тег кнопки подтверждения банковской операции. */
internal const val BANK_CONFIRM_BUTTON_TAG: String = "bank-confirm-button"

/** Тег кнопки отмены открытого шага суммы. */
internal const val BANK_CANCEL_BUTTON_TAG: String = "bank-cancel-button"

/** Тег кнопки закрытия банковской панели. */
internal const val BANK_CLOSE_BUTTON_TAG: String = "bank-close-button"

/** Тег значения баланса на банковской панели. */
internal const val BANK_BALANCE_VALUE_TAG: String = "bank-balance-value"

/** Тег значения суммы вкладов на банковской панели. */
internal const val BANK_DEPOSITS_VALUE_TAG: String = "bank-deposits-value"

/** Тег значения суммы кредитов на банковской панели. */
internal const val BANK_LOANS_VALUE_TAG: String = "bank-loans-value"

/** Тег значения кредитной ставки в условиях сделки. */
internal const val BANK_CREDIT_RATE_VALUE_TAG: String = "bank-credit-rate-value"

/** Тег значения долговой ставки в условиях сделки. */
internal const val BANK_DEBT_RATE_VALUE_TAG: String = "bank-debt-rate-value"

/** Хром адаптера: подпись кнопки входа в банк. */
internal const val BANK_ENTRY_LABEL: String = "Банк"

/** Хром адаптера: подпись кнопки операции «Взять» (заём). */
private const val BANK_TAKE_LABEL: String = "Взять"

/** Хром адаптера: подпись кнопки операции «Дать» (вклад). */
private const val BANK_GIVE_LABEL: String = "Дать"

/** Хром адаптера: подпись кнопки подтверждения операции. */
private const val BANK_CONFIRM_LABEL: String = "Подтвердить"

/** Хром адаптера: подпись кнопки отмены шага. */
private const val BANK_CANCEL_LABEL: String = "Отмена"

/** Хром адаптера: подпись кнопки закрытия панели. */
private const val BANK_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подсказка поля суммы. */
private const val BANK_AMOUNT_HINT_LABEL: String = "Введите целое число"

/** Хром адаптера: подсказка клавиш в футере окна банка. */
private const val BANK_FOOTER_HINT: String = "Enter — подтвердить · Esc — закрыть"

/** Хром адаптера: заголовок карточки условий сделки. */
private const val BANK_TERMS_CARD_TITLE: String = "Условия"

/**
 * Модальный оверлей банковской панели поверх доски экрана партии.
 *
 * Окно собрано на общей рамке модального окна: шапка с меткой клавиши `F1` и «×»,
 * тело, футер с подсказкой клавиш и кнопкой «Закрыть». Заголовок, строка режима,
 * канонические вопросы срока и суммы — константы контент-слоя общего UI-модуля
 * ([BankMessages], корпус §14.3); подписи кнопок и подсказки полей — хром
 * UI-адаптера. Баланс, суммы вкладов и кредитов читаются из снапшота [session] и
 * показываются целыми гроблями через общий формат UI-слоя
 * ([PartyMoneyFormat.formatGrobels]); вычислений над суммами на верстке нет.
 * Карточка «Условия» показывает мировые ставки ядра из снапшота: слот-ставка
 * операции фиксируется из них на момент операции (RE §15, `game/bank-operations`);
 * подписи канонические ([StatusPanel]), значения — процентные пункты мира.
 *
 * Поле суммы принимает целые гробли: фильтр ввода [digitsOnly] отсекает всё, кроме
 * десятичных цифр; гейт целой суммы — в состоянии общего UI-слоя ([BankPanelState]).
 * Срок выбирается шаговым контролом [AppStepper] (1..11): начальное значение не
 * выбрано («—»), «+» выбирает минимальный срок, у границ кнопки отключены; клавиши
 * ↑/↓ шагают тем же intent, что кнопки контрола.
 *
 * Раскладка — stat-карточки, условия сделки, выбор операции и отдельная область
 * шага (design `polish-estate-bank-panels` §4; design `add-bank-term` §1–§3).
 * Строка режима и кнопки «Взять»/«Дать» видны всегда: «Взять» выбирает заём,
 * «Дать» — вклад, повторный выбор заменяет открытый шаг. Шаг ([BankPanelState.operation]
 * не `null`) спрашивает срок прежде суммы — как диалоги оригинала (§14.3):
 * канонический вопрос срока и степпер, затем канонический вопрос суммы и поле
 * суммы; подсказка поля — хром. Кнопки «Подтвердить»/«Отмена» существуют только
 * при открытом шаге, «Закрыть» доступна в любом состоянии. Подтверждение доступно
 * только при `canConfirm` — выбранном сроке и разобранной положительной целой
 * сумме; разбор полей и бизнес-правила движения остаются в состоянии и движке.
 * Панель — слой, не экран: оверлей сообщений рисуется после неё и остаётся сверху
 * (design `add-bank-mechanics-ui` §1, §2, §5, §6).
 *
 * @param session полный снапшот партии: источник баланса, банковских сумм и мировых ставок
 * @param panel состояние панели: выбранная операция, текст суммы и выбранный срок
 * @param onSelectOperation выбор операции «Взять»/«Дать» (открытие или замена шага)
 * @param onAmountChange ввод текста суммы (текст уже отфильтрован до целых цифр)
 * @param onTermStep шаг контрола срока: `±1` — семантика границ в состоянии панели
 * @param onConfirm подтверждение операции (колбэк вызывается только при активной кнопке)
 * @param onCancelStep отмена шага суммы (панель остаётся открытой)
 * @param onClose закрытие панели
 */
@Composable
internal fun BankPanelOverlay(
    session: GameSession,
    panel: BankPanelState,
    onSelectOperation: (BankOperationKind) -> Unit,
    onAmountChange: (String) -> Unit,
    onTermStep: (Int) -> Unit,
    onConfirm: () -> Unit,
    onCancelStep: () -> Unit,
    onClose: () -> Unit,
) {
    val termFocus = remember { FocusRequester() }
    val operation = panel.operation
    val p = commersantPalette()

    ModalFrame(
        overlayTag = BANK_PANEL_OVERLAY_TAG,
        title = BankMessages.BANK_TITLE,
        onClose = onClose,
        keyHint = "F1",
        footerHint = BANK_FOOTER_HINT,
        widthMin = 660.dp,
        widthMax = 880.dp,
        footer = {
            AppGhostButton(
                label = BANK_CLOSE_LABEL,
                onClick = onClose,
                tag = BANK_CLOSE_BUTTON_TAG,
                compact = true,
            )
        },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppStat(
                label = StatusPanel.ON_ACCOUNT,
                value = PartyMoneyFormat.formatGrobels(session.player.balance),
                valueTag = BANK_BALANCE_VALUE_TAG,
                tone = AppTone.ACCENT,
                modifier = Modifier.weight(1f),
            )
            AppStat(
                label = StatusPanel.OWED_TO_YOU,
                value = PartyMoneyFormat.formatGrobels(session.bank.depositsTotal),
                valueTag = BANK_DEPOSITS_VALUE_TAG,
                modifier = Modifier.weight(1f),
            )
            AppStat(
                label = StatusPanel.YOU_OWE,
                value = PartyMoneyFormat.formatGrobels(session.bank.loansTotal),
                valueTag = BANK_LOANS_VALUE_TAG,
                modifier = Modifier.weight(1f),
            )
        }
        AppCard(
            modifier = Modifier.padding(top = 12.dp),
            title = BANK_TERMS_CARD_TITLE.uppercase(),
        ) {
            AppValueRow(
                label = StatusPanel.CREDIT_INTEREST,
                value = formatPoints(session.world.creditInterest),
                valueTag = BANK_CREDIT_RATE_VALUE_TAG,
            )
            AppValueRow(
                label = StatusPanel.DEBT_INTEREST,
                value = formatPoints(session.world.debtInterest),
                valueTag = BANK_DEBT_RATE_VALUE_TAG,
            )
        }
        Text(
            text = BankMessages.MODE_PROMPT,
            style = MaterialTheme.typography.bodyMedium,
            color = p.fgMuted,
            modifier = Modifier
                .padding(top = 16.dp)
                .testTag(BANK_MODE_PROMPT_TAG),
        )
        Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BankOperationButton(
                label = BANK_TAKE_LABEL,
                selected = operation == BankOperationKind.LOAN,
                tag = BANK_LOAN_OPTION_TAG,
                onClick = { onSelectOperation(BankOperationKind.LOAN) },
            )
            BankOperationButton(
                label = BANK_GIVE_LABEL,
                selected = operation == BankOperationKind.DEPOSIT,
                tag = BANK_DEPOSIT_OPTION_TAG,
                onClick = { onSelectOperation(BankOperationKind.DEPOSIT) },
            )
        }
        if (operation != null) {
            AppCard(modifier = Modifier.padding(top = 16.dp).testTag(BANK_AMOUNT_STEP_TAG)) {
                Text(
                    text = BankMessages.ASK_TERM,
                    style = MaterialTheme.typography.bodyLarge,
                    color = p.fg,
                    modifier = Modifier.testTag(BANK_TERM_QUESTION_TAG),
                )
                AppStepper(
                    value = panel.term,
                    min = BankTermBounds.MIN,
                    max = BankTermBounds.MAX,
                    onStep = onTermStep,
                    modifier = Modifier.padding(top = 10.dp),
                    downTag = BANK_TERM_STEP_DOWN_TAG,
                    valueTag = BANK_TERM_VALUE_TAG,
                    upTag = BANK_TERM_STEP_UP_TAG,
                    focusRequester = termFocus,
                )
                Text(
                    text = amountQuestion(operation),
                    style = MaterialTheme.typography.bodyLarge,
                    color = p.fg,
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .testTag(BANK_QUESTION_TAG),
                )
                OutlinedTextField(
                    value = panel.amount,
                    onValueChange = { onAmountChange(digitsOnly(it)) },
                    singleLine = true,
                    textStyle = CommersantNumber.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = p.bg0,
                        unfocusedContainerColor = p.bg0,
                        focusedTextColor = p.fg,
                        unfocusedTextColor = p.fg,
                        cursorColor = p.accent,
                        focusedBorderColor = p.accent,
                        unfocusedBorderColor = p.borderStrong,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .testTag(BANK_AMOUNT_FIELD_TAG),
                )
                AppHint(
                    text = BANK_AMOUNT_HINT_LABEL,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .testTag(BANK_AMOUNT_HINT_TAG),
                )
                Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPrimaryButton(
                        label = BANK_CONFIRM_LABEL,
                        onClick = onConfirm,
                        enabled = panel.canConfirm,
                        tag = BANK_CONFIRM_BUTTON_TAG,
                    )
                    AppGhostButton(
                        label = BANK_CANCEL_LABEL,
                        onClick = onCancelStep,
                        tag = BANK_CANCEL_BUTTON_TAG,
                        compact = true,
                    )
                }
            }
        }
    }

    LaunchedEffect(operation) {
        if (operation != null) {
            termFocus.requestFocus()
        }
    }
}

/** Диапазон контрола срока — константы контракта операции ядра ([BankOperation]). */
private object BankTermBounds {
    val MIN: Int = BankOperation.MIN_TERM_MONTHS
    val MAX: Int = BankOperation.MAX_TERM_MONTHS
}

/** Вопрос суммы — канонический текст контент-слоя общего UI-модуля для выбранной операции. */
private fun amountQuestion(operation: BankOperationKind): String =
    when (operation) {
        BankOperationKind.DEPOSIT -> BankMessages.ASK_DEPOSIT_AMOUNT
        BankOperationKind.LOAN -> BankMessages.ASK_LOAN_AMOUNT
    }

/**
 * Отображение процентных пунктов мира: значение — поле снапшота,
 * вёрстка только подписывает единицу процента, без вычислений.
 */
private fun formatPoints(points: Int): String = "$points %"

/** Переключатель операции: выбранная — заливка акцентом, вторая — контур. */
@Composable
private fun BankOperationButton(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    if (selected) {
        AppPrimaryButton(label = label, onClick = onClick, tag = tag, compact = true)
    } else {
        AppGhostButton(label = label, onClick = onClick, tag = tag, compact = true)
    }
}
