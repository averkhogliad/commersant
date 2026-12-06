package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.GameSession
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
private const val BANK_AMOUNT_HINT_LABEL: String = "Введите сумму"

/**
 * Модальный оверлей банковской панели поверх доски экрана партии.
 *
 * Заголовок, строка режима и вопрос суммы — константы контент-слоя общего UI-модуля
 * ([BankMessages], корпус §14.3); подписи кнопок и подсказка — хром UI-адаптера.
 * Баланс, суммы вкладов и кредитов читаются из снапшота [session] и показываются
 * целыми гроблями через общий формат UI-слоя ([PartyMoneyFormat.formatGrobels]);
 * вычислений над суммами на верстке нет.
 *
 * Раскладка — выбор операции и отдельная область шага (design
 * `polish-estate-bank-panels` §4). Строка режима и кнопки «Взять»/«Дать» видны всегда:
 * «Взять» выбирает заём, «Дать» — вклад, повторный выбор заменяет открытый шаг. Вопрос
 * суммы, поле, подсказка и кнопки «Подтвердить»/«Отмена» существуют только при открытом
 * шаге ([BankPanelState.operation] не `null`); «Закрыть» доступна в любом состоянии.
 * Поле показывает текст как его ввёл игрок, подтверждение доступно только при
 * `canConfirm`; разбор и бизнес-правила суммы остаются в состоянии и движке. Панель —
 * слой, не экран: оверлей сообщений рисуется после неё и остаётся сверху (design
 * `add-bank-mechanics-ui` §1, §2, §5, §6).
 *
 * @param session полный снапшот партии: источник баланса и банковских сумм
 * @param panel состояние панели: выбранная операция и текст суммы
 * @param onSelectOperation выбор операции «Взять»/«Дать» (открытие или замена шага)
 * @param onAmountChange ввод текста суммы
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
    onConfirm: () -> Unit,
    onCancelStep: () -> Unit,
    onClose: () -> Unit,
) {
    val amountFocus = remember { FocusRequester() }
    val operation = panel.operation

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
            .testTag(BANK_PANEL_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.padding(24.dp),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = BankMessages.BANK_TITLE,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    BankValueRow(
                        label = StatusPanel.ON_ACCOUNT,
                        value = PartyMoneyFormat.formatGrobels(session.player.balance),
                        valueTag = BANK_BALANCE_VALUE_TAG,
                    )
                    BankValueRow(
                        label = StatusPanel.OWED_TO_YOU,
                        value = PartyMoneyFormat.formatGrobels(session.bank.depositsTotal),
                        valueTag = BANK_DEPOSITS_VALUE_TAG,
                    )
                    BankValueRow(
                        label = StatusPanel.YOU_OWE,
                        value = PartyMoneyFormat.formatGrobels(session.bank.loansTotal),
                        valueTag = BANK_LOANS_VALUE_TAG,
                    )
                }
                Text(
                    text = BankMessages.MODE_PROMPT,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .testTag(BANK_MODE_PROMPT_TAG),
                )
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    BankOperationButton(
                        label = BANK_TAKE_LABEL,
                        selected = operation == BankOperationKind.LOAN,
                        tag = BANK_LOAN_OPTION_TAG,
                        onClick = { onSelectOperation(BankOperationKind.LOAN) },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BankOperationButton(
                        label = BANK_GIVE_LABEL,
                        selected = operation == BankOperationKind.DEPOSIT,
                        tag = BANK_DEPOSIT_OPTION_TAG,
                        onClick = { onSelectOperation(BankOperationKind.DEPOSIT) },
                    )
                }
                if (operation != null) {
                    Column(
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .testTag(BANK_AMOUNT_STEP_TAG),
                    ) {
                        Text(
                            text = amountQuestion(operation),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag(BANK_QUESTION_TAG),
                        )
                        OutlinedTextField(
                            value = panel.amount,
                            onValueChange = onAmountChange,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .focusRequester(amountFocus)
                                .testTag(BANK_AMOUNT_FIELD_TAG),
                        )
                        Text(
                            text = BANK_AMOUNT_HINT_LABEL,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag(BANK_AMOUNT_HINT_TAG),
                        )
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            Button(
                                onClick = onConfirm,
                                enabled = panel.canConfirm,
                                modifier = Modifier.testTag(BANK_CONFIRM_BUTTON_TAG),
                            ) {
                                Text(BANK_CONFIRM_LABEL)
                            }
                            TextButton(
                                onClick = onCancelStep,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .testTag(BANK_CANCEL_BUTTON_TAG),
                            ) {
                                Text(BANK_CANCEL_LABEL)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.testTag(BANK_CLOSE_BUTTON_TAG),
                    ) {
                        Text(BANK_CLOSE_LABEL)
                    }
                }
            }
        }
    }

    LaunchedEffect(operation) {
        if (operation != null) {
            amountFocus.requestFocus()
        }
    }
}

/** Вопрос суммы — канонический текст контент-слоя общего UI-модуля для выбранной операции. */
private fun amountQuestion(operation: BankOperationKind): String =
    when (operation) {
        BankOperationKind.DEPOSIT -> BankMessages.ASK_DEPOSIT_AMOUNT
        BankOperationKind.LOAN -> BankMessages.ASK_LOAN_AMOUNT
    }

/** Строка значения панели: подпись контент-слоя общего UI-модуля и сумма снапшота как есть. */
@Composable
private fun BankValueRow(label: String, value: String, valueTag: String) {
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
            modifier = Modifier
                .padding(start = 16.dp)
                .testTag(valueTag),
        )
    }
}

/** Переключатель операции: выбранная — заливка, вторая — контур. */
@Composable
private fun BankOperationButton(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    if (selected) {
        Button(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label) }
    }
}
