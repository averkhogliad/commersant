package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.shared.content.MarketMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.MarketConfirmationState
import net.averkhoglyad.commersant.ui.shared.party.MarketInsuranceState
import net.averkhoglyad.commersant.ui.shared.party.MarketLevelState
import net.averkhoglyad.commersant.ui.shared.party.MarketPanelState
import net.averkhoglyad.commersant.ui.shared.party.MarketSectionState

/** Тег модального оверлея окна рынка поверх доски экрана партии. */
internal const val MARKET_PANEL_OVERLAY_TAG: String = "market-panel-overlay"

/** Тег кнопки входа в окно рынка на доске партии. */
internal const val MARKET_ENTRY_BUTTON_TAG: String = "market-entry-button"

/** Тег канонического заголовка окна рынка. */
internal const val MARKET_TITLE_TAG: String = "market-title"

/** Тег канонической подсказки окна рынка. */
internal const val MARKET_HINT_TAG: String = "market-hint"

/** Тег канонического меню разделов окна рынка. */
internal const val MARKET_MENU_TAG: String = "market-menu"

/** Тег области разделов окна рынка. */
internal const val MARKET_SECTIONS_TAG: String = "market-sections"

/** Тег области шага подтверждения покупки. */
internal const val MARKET_CONFIRMATION_STEP_TAG: String = "market-confirmation-step"

/** Тег значения актива в шаге подтверждения. */
internal const val MARKET_CONFIRMATION_ASSET_TAG: String = "market-confirmation-asset"

/** Тег значения целевого уровня в шаге подтверждения. */
internal const val MARKET_CONFIRMATION_TARGET_LEVEL_TAG: String = "market-confirmation-target-level"

/** Тег значения цены целевого уровня в шаге подтверждения. */
internal const val MARKET_CONFIRMATION_TARGET_PRICE_TAG: String = "market-confirmation-target-price"

/** Тег значения текущего уровня актива в шаге подтверждения. */
internal const val MARKET_CONFIRMATION_CURRENT_LEVEL_TAG: String = "market-confirmation-current-level"

/** Тег значения текущей стоимости актива в шаге подтверждения. */
internal const val MARKET_CONFIRMATION_CURRENT_VALUE_TAG: String = "market-confirmation-current-value"

/** Тег кнопки подтверждения шага покупки. */
internal const val MARKET_CONFIRM_BUTTON_TAG: String = "market-confirm-button"

/** Тег кнопки отмены открытого шага покупки. */
internal const val MARKET_CANCEL_BUTTON_TAG: String = "market-cancel-button"

/** Тег области страховочного шага покупки. */
internal const val MARKET_INSURANCE_STEP_TAG: String = "market-insurance-step"

/** Тег канонического заголовка страховочного раздела. */
internal const val MARKET_INSURANCE_TITLE_TAG: String = "market-insurance-title"

/** Тег канонического вопроса страхования без суммы. */
internal const val MARKET_INSURANCE_QUESTION_TAG: String = "market-insurance-question"

/** Тег значения актива в страховочном шаге. */
internal const val MARKET_INSURANCE_ASSET_TAG: String = "market-insurance-asset"

/** Тег значения целевого уровня в страховочном шаге. */
internal const val MARKET_INSURANCE_TARGET_LEVEL_TAG: String = "market-insurance-target-level"

/** Тег кнопки согласия на страхование. */
internal const val MARKET_INSURANCE_YES_BUTTON_TAG: String = "market-insurance-yes-button"

/** Тег кнопки отказа от страхования. */
internal const val MARKET_INSURANCE_NO_BUTTON_TAG: String = "market-insurance-no-button"

/** Тег кнопки закрытия окна рынка. */
internal const val MARKET_CLOSE_BUTTON_TAG: String = "market-close-button"

/** Хром адаптера: подпись кнопки входа в окно рынка — заголовок контент-слоя. */
internal const val MARKET_ENTRY_LABEL: String = MarketMessages.TITLE

/** Хром адаптера: подпись кнопки подтверждения шага. */
private const val MARKET_CONFIRM_LABEL: String = "Подтвердить"

/** Хром адаптера: подпись кнопки отмены шага. */
private const val MARKET_CANCEL_LABEL: String = "Отмена"

/** Хром адаптера: подпись кнопки согласия на страхование. */
private const val MARKET_YES_LABEL: String = "Да"

/** Хром адаптера: подпись кнопки отказа от страхования. */
private const val MARKET_NO_LABEL: String = "Нет"

/** Хром адаптера: подпись кнопки закрытия окна. */
private const val MARKET_CLOSE_LABEL: String = "Закрыть"

/** Хром адаптера: подпись текущего уровня актива в разделе. */
private const val MARKET_SECTION_LEVEL_LABEL: String = "Уровень:"

/** Хром адаптера: подпись текущей стоимости актива в разделе. */
private const val MARKET_SECTION_VALUE_LABEL: String = "Стоимость:"

/** Хром адаптера: подпись актива в шагах покупки. */
private const val MARKET_ASSET_LABEL: String = "Актив:"

/** Хром адаптера: подпись целевого уровня в шагах покупки. */
private const val MARKET_TARGET_LEVEL_LABEL: String = "Целевой уровень:"

/** Хром адаптера: подпись цены целевого уровня в шаге подтверждения. */
private const val MARKET_TARGET_PRICE_LABEL: String = "Цена уровня:"

/** Хром адаптера: подпись текущего уровня актива в шаге подтверждения. */
private const val MARKET_CURRENT_LEVEL_LABEL: String = "Текущий уровень:"

/** Хром адаптера: подпись текущей стоимости актива в шаге подтверждения. */
private const val MARKET_CURRENT_VALUE_LABEL: String = "Текущая стоимость:"

/** Тег раздела актива. */
internal fun marketSectionTag(asset: LevelAsset): String =
    "market-${marketAssetCode(asset)}-section"

/** Тег текущего уровня актива в разделе. */
internal fun marketSectionCurrentLevelTag(asset: LevelAsset): String =
    "market-${marketAssetCode(asset)}-current-level"

/** Тег текущей стоимости актива в разделе. */
internal fun marketSectionCurrentValueTag(asset: LevelAsset): String =
    "market-${marketAssetCode(asset)}-current-value"

/** Тег признака страховки текущего актива в разделе. */
internal fun marketSectionInsuranceTag(asset: LevelAsset): String =
    "market-${marketAssetCode(asset)}-insurance"

/** Тег строки уровня раздела. */
internal fun marketLevelRowTag(asset: LevelAsset, level: Int): String =
    "market-${marketAssetCode(asset)}-level-$level"

/** Тег числовой подписи уровня. */
internal fun marketLevelLabelTag(asset: LevelAsset, level: Int): String =
    "market-${marketAssetCode(asset)}-level-$level-label"

/** Тег цены строки уровня. */
internal fun marketLevelPriceTag(asset: LevelAsset, level: Int): String =
    "market-${marketAssetCode(asset)}-level-$level-price"

/** Тег канонической метки сломанной модели в строке уровня. */
internal fun marketLevelBrokenTag(asset: LevelAsset, level: Int): String =
    "market-${marketAssetCode(asset)}-level-$level-broken"

/** Код актива в тегах: стабильная строка без игровых текстов. */
private fun marketAssetCode(asset: LevelAsset): String =
    when (asset) {
        LevelAsset.CAR -> "car"
        LevelAsset.HOUSE -> "house"
    }

/** Подпись актива — подписи панели показателей ([StatusPanel]) дословно. */
private fun marketAssetLabel(asset: LevelAsset): String =
    when (asset) {
        LevelAsset.CAR -> StatusPanel.CAR
        LevelAsset.HOUSE -> StatusPanel.HOUSE
    }

/**
 * Модальное окно рынка (F2) поверх доски экрана партии — только хром адаптера
 * (`game/market-ui`, требования «Тексты окна рынка», «Клавиши окна рынка»,
 * «Область применения: только GUI»; `game/gui-layout`, требование «Окно рынка на
 * основном экране»; design `add-market-purchase-ui` §«Состав и сборка окна»,
 * §«Шаг-машина покупки и страховки», §«Детерминированный показ на доме и в шагах»).
 *
 * Все игровые тексты приходят готовыми: заголовок и подсказка — канонические строки
 * контент-слоя общего UI-модуля ([MarketMessages.TITLE], [MarketMessages.HINT]), меню
 * разделов — готовое поле состояния ([MarketPanelState.menu]), метка сломанной модели —
 * строка строки уровня ([MarketLevelState.brokenLabel]), подпись и значение признака
 * страховки текущего актива — поля [MarketSectionState] (строки контент-слоя), заголовок,
 * вопрос без суммы и завершение страховочного шага — поля [MarketInsuranceState]. Подписи
 * разделов и активов — канонические подписи панели показателей ([StatusPanel.CAR],
 * [StatusPanel.HOUSE]); подписи кнопок и прочих фактов — хром UI-адаптера. Вёрстка только
 * размещает готовые значения состояния: цены, уровни, стоимости, признак страховки, факты
 * подтверждения и страховой вопрос не вычисляются и не пересчитываются; суммы премии и
 * процента покрытия в окне нет.
 *
 * Разделы автомобилей и домов показываются одновременно; строка уровня с нулевой
 * ценой приглушена и не открывает шаг ([MarketLevelState.selectable] = false), строка
 * сломанной модели помечена канонической строкой и остаётся выбираемой. Выбор строки
 * передаётся наружу ([onSelectLevel]) и действует только при отсутствии открытого шага
 * (`!MarketPanelState.hasOpenStep`); при открытом шаге строки разделов отключены. Шаг
 * подтверждения показывает факты снимка отдельными строками (актив, целевой уровень,
 * цена уровня, текущий уровень и текущая стоимость) без итогов, зачёта и премии.
 * Страховочный шаг показывает вопрос без суммы и кнопки «Да»/«Нет»; «Отмена» закрывает
 * только шаг, «Закрыть» доступна в любом состоянии и закрывает окно.
 *
 * Окно рисуется до оверлея сообщений, поэтому сообщение всегда остаётся выше и
 * перехватывает ввод (порядок задаёт экран партии). Фокус окно не забирает: после его
 * закрытия корень экрана остаётся владельцем клавиатуры (эффект экрана партии).
 *
 * @param panel готовое состояние окна рынка из компонента партии
 * @param onSelectLevel выбор целевого уровня раздела (открытие шага подтверждения)
 * @param onConfirmStep подтверждение текущего шага (шаг подтверждения → страховка; на
 * страховочном шаге — отказ от страховки)
 * @param onAnswerInsurance ответ страховочного шага: `true` — «да», `false` — отказ
 * @param onCancelStep отмена открытого шага (окно остаётся открытым на разделах)
 * @param onClose закрытие окна в любом состоянии
 */
@Composable
internal fun MarketWindow(
    panel: MarketPanelState,
    onSelectLevel: (LevelAsset, Int) -> Unit,
    onConfirmStep: () -> Unit,
    onAnswerInsurance: (Boolean) -> Unit,
    onCancelStep: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
            .testTag(MARKET_PANEL_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.padding(24.dp),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 640.dp, max = 860.dp)
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = MarketMessages.TITLE,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag(MARKET_TITLE_TAG),
                )
                Text(
                    text = MarketMessages.HINT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .testTag(MARKET_HINT_TAG),
                )
                Text(
                    text = panel.menu,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .testTag(MARKET_MENU_TAG),
                )
                MarketSections(
                    panel = panel,
                    onSelectLevel = onSelectLevel,
                )
                val confirmation = panel.confirmation
                if (confirmation != null) {
                    MarketConfirmationStep(
                        confirmation = confirmation,
                        onConfirm = onConfirmStep,
                        onCancel = onCancelStep,
                    )
                }
                val insurance = panel.insurance
                if (insurance != null) {
                    MarketInsuranceStep(
                        insurance = insurance,
                        onAnswerInsurance = onAnswerInsurance,
                        onCancel = onCancelStep,
                    )
                }
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.testTag(MARKET_CLOSE_BUTTON_TAG),
                    ) {
                        Text(MARKET_CLOSE_LABEL)
                    }
                }
            }
        }
    }
}

/** Разделы автомобилей и домов, показываемые одновременно в порядке меню. */
@Composable
private fun MarketSections(
    panel: MarketPanelState,
    onSelectLevel: (LevelAsset, Int) -> Unit,
) {
    val selectionEnabled = !panel.hasOpenStep
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .testTag(MARKET_SECTIONS_TAG),
    ) {
        MarketSection(
            section = panel.sections.car,
            selectionEnabled = selectionEnabled,
            onSelectLevel = onSelectLevel,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(16.dp))
        MarketSection(
            section = panel.sections.house,
            selectionEnabled = selectionEnabled,
            onSelectLevel = onSelectLevel,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Раздел актива: подпись актива из контент-слоя, текущие уровень, стоимость и признак
 * страховки из снимка отдельными значениями и строки уровней 1..11 из состояния.
 */
@Composable
private fun MarketSection(
    section: MarketSectionState,
    selectionEnabled: Boolean,
    onSelectLevel: (LevelAsset, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.testTag(marketSectionTag(section.asset))) {
        Text(
            text = marketAssetLabel(section.asset),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        MarketInfoRow(
            label = MARKET_SECTION_LEVEL_LABEL,
            value = section.currentLevel.toString(),
            valueTag = marketSectionCurrentLevelTag(section.asset),
        )
        MarketInfoRow(
            label = MARKET_SECTION_VALUE_LABEL,
            value = section.currentValue,
            valueTag = marketSectionCurrentValueTag(section.asset),
        )
        MarketInfoRow(
            label = section.insuranceLabel,
            value = section.insuranceStatus,
            valueTag = marketSectionInsuranceTag(section.asset),
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        section.levels.forEach { level ->
            MarketLevelRow(
                asset = section.asset,
                level = level,
                selectionEnabled = selectionEnabled,
                onSelectLevel = onSelectLevel,
            )
        }
    }
}

/**
 * Строка уровня раздела: числовая подпись, готовая цена или прочерк и каноническая
 * метка сломанной модели. Нулевая цена ([MarketLevelState.selectable] = false) и
 * открытый шаг отключают выбор строки; приглушённая строка визуально отличается от
 * доступной.
 */
@Composable
private fun MarketLevelRow(
    asset: LevelAsset,
    level: MarketLevelState,
    selectionEnabled: Boolean,
    onSelectLevel: (LevelAsset, Int) -> Unit,
) {
    val enabled = level.selectable && selectionEnabled
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag(marketLevelRowTag(asset, level.level))
            .clickable(enabled = enabled) { onSelectLevel(asset, level.level) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = level.label,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            modifier = Modifier
                .width(28.dp)
                .testTag(marketLevelLabelTag(asset, level.level)),
        )
        Text(
            text = level.price,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            modifier = Modifier
                .weight(1f)
                .testTag(marketLevelPriceTag(asset, level.level)),
        )
        val brokenLabel = level.brokenLabel
        if (brokenLabel != null) {
            Text(
                text = brokenLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(marketLevelBrokenTag(asset, level.level)),
            )
        }
    }
}

/**
 * Шаг подтверждения покупки: факты снимка отдельными строками. Итогового баланса,
 * суммы зачёта и премии нет; действия «Подтвердить» и «Отмена» принадлежат шагу.
 */
@Composable
private fun MarketConfirmationStep(
    confirmation: MarketConfirmationState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(top = 16.dp)
            .testTag(MARKET_CONFIRMATION_STEP_TAG),
    ) {
        MarketFactRow(
            label = MARKET_ASSET_LABEL,
            value = marketAssetLabel(confirmation.asset),
            valueTag = MARKET_CONFIRMATION_ASSET_TAG,
        )
        MarketFactRow(
            label = MARKET_TARGET_LEVEL_LABEL,
            value = confirmation.targetLevelLabel,
            valueTag = MARKET_CONFIRMATION_TARGET_LEVEL_TAG,
        )
        MarketFactRow(
            label = MARKET_TARGET_PRICE_LABEL,
            value = confirmation.targetPrice,
            valueTag = MARKET_CONFIRMATION_TARGET_PRICE_TAG,
        )
        MarketFactRow(
            label = MARKET_CURRENT_LEVEL_LABEL,
            value = confirmation.currentLevel.toString(),
            valueTag = MARKET_CONFIRMATION_CURRENT_LEVEL_TAG,
        )
        MarketFactRow(
            label = MARKET_CURRENT_VALUE_LABEL,
            value = confirmation.currentValue,
            valueTag = MARKET_CONFIRMATION_CURRENT_VALUE_TAG,
        )
        Row(modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag(MARKET_CONFIRM_BUTTON_TAG),
            ) {
                Text(MARKET_CONFIRM_LABEL)
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .testTag(MARKET_CANCEL_BUTTON_TAG),
            ) {
                Text(MARKET_CANCEL_LABEL)
            }
        }
    }
}

/**
 * Страховочный шаг покупки: канонический заголовок «Страховое агенство» и вопрос без
 * суммы с завершением « [1- да]» из состояния; кнопки ответа и отмены шага. Сумма
 * премии и итоговый баланс не показываются.
 */
@Composable
private fun MarketInsuranceStep(
    insurance: MarketInsuranceState,
    onAnswerInsurance: (Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(top = 16.dp)
            .testTag(MARKET_INSURANCE_STEP_TAG),
    ) {
        Text(
            text = insurance.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag(MARKET_INSURANCE_TITLE_TAG),
        )
        MarketFactRow(
            label = MARKET_ASSET_LABEL,
            value = marketAssetLabel(insurance.asset),
            valueTag = MARKET_INSURANCE_ASSET_TAG,
        )
        MarketFactRow(
            label = MARKET_TARGET_LEVEL_LABEL,
            value = insurance.targetLevelLabel,
            valueTag = MARKET_INSURANCE_TARGET_LEVEL_TAG,
        )
        Text(
            text = insurance.prompt,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag(MARKET_INSURANCE_QUESTION_TAG),
        )
        Row(modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = { onAnswerInsurance(true) },
                modifier = Modifier.testTag(MARKET_INSURANCE_YES_BUTTON_TAG),
            ) {
                Text(MARKET_YES_LABEL)
            }
            TextButton(
                onClick = { onAnswerInsurance(false) },
                modifier = Modifier
                    .padding(start = 8.dp)
                    .testTag(MARKET_INSURANCE_NO_BUTTON_TAG),
            ) {
                Text(MARKET_NO_LABEL)
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .testTag(MARKET_CANCEL_BUTTON_TAG),
            ) {
                Text(MARKET_CANCEL_LABEL)
            }
        }
    }
}

/** Строка факта шага: подпись — хром адаптера, значение — готовое поле состояния. */
@Composable
private fun MarketFactRow(label: String, value: String, valueTag: String) {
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

/** Строка информационного значения раздела: подпись — хром, значение — факт состояния. */
@Composable
private fun MarketInfoRow(label: String, value: String, valueTag: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 8.dp)
                .testTag(valueTag),
        )
    }
}
