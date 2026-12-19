package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.gui.widgets.ModalFrame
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

/** Тег канонического подсказки окна рынка. */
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

/** Хром адаптера: подсказка клавиш в футере окна рынка. */
private const val MARKET_FOOTER_HINT: String = "Enter — подтвердить · Esc — закрыть"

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
 * Окно собрано на общей рамке модального окна: шапка с меткой клавиши `F2` и «×»,
 * прокручиваемое тело, футер с подсказкой клавиш и кнопкой «Закрыть». Строки и шаги
 * окна компактны: окно с открытым шагом обязано оставаться видимым без прокрутки
 * при 1024×768, как до правки.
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
    ModalFrame(
        overlayTag = MARKET_PANEL_OVERLAY_TAG,
        title = MarketMessages.TITLE,
        titleTag = MARKET_TITLE_TAG,
        onClose = onClose,
        keyHint = "F2",
        footerHint = MARKET_FOOTER_HINT,
        widthMin = 640.dp,
        widthMax = 860.dp,
        footer = {
            AppGhostButton(
                label = MARKET_CLOSE_LABEL,
                onClick = onClose,
                tag = MARKET_CLOSE_BUTTON_TAG,
                compact = true,
            )
        },
    ) {
        HintText(text = MarketMessages.HINT, modifier = Modifier.testTag(MARKET_HINT_TAG))
        HintText(text = panel.menu, modifier = Modifier.padding(top = 4.dp).testTag(MARKET_MENU_TAG))
        MarketSections(
            panel = panel,
            onSelectLevel = onSelectLevel,
            modifier = Modifier.padding(top = 12.dp),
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
    }
}

/** Разделы автомобилей и домов, показываемые одновременно в порядке меню. */
@Composable
private fun MarketSections(
    panel: MarketPanelState,
    onSelectLevel: (LevelAsset, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectionEnabled = !panel.hasOpenStep
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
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
    val p = commersantPalette()
    Column(modifier = modifier.testTag(marketSectionTag(section.asset))) {
        Text(
            text = marketAssetLabel(section.asset),
            style = MaterialTheme.typography.titleMedium,
            color = p.accent,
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
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = p.border)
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
 * открытый шаг отключают выбор строки; при наведении на доступную строку фон
 * подсвечивается. Приглушённая строка визуально отличается от доступной.
 */
@Composable
private fun MarketLevelRow(
    asset: LevelAsset,
    level: MarketLevelState,
    selectionEnabled: Boolean,
    onSelectLevel: (LevelAsset, Int) -> Unit,
) {
    val p = commersantPalette()
    val enabled = level.selectable && selectionEnabled
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val contentColor = when {
        !enabled -> p.fgMuted.copy(alpha = 0.5f)
        hovered -> p.fg
        else -> p.fg
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(marketLevelRowTag(asset, level.level))
            .background(
                color = if (enabled && hovered) p.bg3 else Color.Transparent,
                shape = MaterialTheme.shapes.extraSmall,
            )
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                onClick = { onSelectLevel(asset, level.level) },
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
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
                color = p.red,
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
    AppCard(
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
        MarketStepButtons(
            confirmLabel = MARKET_CONFIRM_LABEL,
            onConfirm = onConfirm,
            onCancel = onCancel,
        )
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
    val p = commersantPalette()
    AppCard(
        modifier = Modifier
            .padding(top = 16.dp)
            .testTag(MARKET_INSURANCE_STEP_TAG),
    ) {
        Text(
            text = insurance.title,
            style = MaterialTheme.typography.titleMedium,
            color = p.accent,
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
            color = p.fg,
            modifier = Modifier
                .padding(top = 8.dp)
                .testTag(MARKET_INSURANCE_QUESTION_TAG),
        )
        Row(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppPrimaryButton(
                label = MARKET_YES_LABEL,
                onClick = { onAnswerInsurance(true) },
                tag = MARKET_INSURANCE_YES_BUTTON_TAG,
                compact = true,
            )
            AppGhostButton(
                label = MARKET_NO_LABEL,
                onClick = { onAnswerInsurance(false) },
                tag = MARKET_INSURANCE_NO_BUTTON_TAG,
                compact = true,
            )
            AppGhostButton(
                label = MARKET_CANCEL_LABEL,
                onClick = onCancel,
                tag = MARKET_CANCEL_BUTTON_TAG,
                compact = true,
            )
        }
    }
}

/** Подсказка тела окна: каноническая строка контент-слоя приглушённым цветом. */
@Composable
private fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = commersantPalette().fgMuted,
        modifier = modifier,
    )
}

/** Строка факта шага: подпись — хром адаптера, значение — готовое поле состояния. */
@Composable
private fun MarketFactRow(label: String, value: String, valueTag: String) {
    val p = commersantPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = p.fgMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = p.fg,
            modifier = Modifier
                .padding(start = 16.dp)
                .testTag(valueTag),
        )
    }
}

/** Строка информационного значения раздела: подпись — хром, значение — факт состояния. */
@Composable
private fun MarketInfoRow(label: String, value: String, valueTag: String) {
    val p = commersantPalette()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = p.fgMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = p.fg,
            modifier = Modifier
                .padding(start = 8.dp)
                .testTag(valueTag),
        )
    }
}

/** Кнопки шага с активным подтверждением: общая строка шагов рынка. */
@Composable
private fun MarketStepButtons(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppPrimaryButton(label = confirmLabel, onClick = onConfirm, tag = MARKET_CONFIRM_BUTTON_TAG)
        AppGhostButton(label = MARKET_CANCEL_LABEL, onClick = onCancel, tag = MARKET_CANCEL_BUTTON_TAG, compact = true)
    }
}
