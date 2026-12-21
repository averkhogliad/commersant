package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.shared.party.RootChild
import net.averkhoglyad.commersant.ui.shared.party.RootComponent

/**
 * Вёрстка корневого стека состояний запуска (ChildStack): экран меню, экран
 * «Новая игра», основной игровой экран.
 *
 * Вёрстка рендерит state компонентов и транслирует ввод в intents; стек ведёт
 * root-компонент («Меню → Ввод имени → Партия», design `add-gui-layout` §Контекст).
 */
@Composable
fun RootView(
    root: RootComponent,
    themeKind: CommersantThemeKind = CommersantThemeKind.MODERN_DARK,
    onToggleTheme: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val childStack by root.childStack.subscribeAsState()

    when (val child = childStack.active.instance) {
        RootChild.Menu -> MenuScreen(
            onNewParty = root::newParty,
            onExit = root::exitApp,
            modifier = modifier,
        )

        is RootChild.NameInput -> NameInputScreen(
            component = child.component,
            onBack = root::backToMenu,
            modifier = modifier,
        )

        is RootChild.Party -> PartyScreen(
            session = child.component.state.collectAsState().value,
            paused = child.component.paused.collectAsState().value,
            onTogglePause = child.component::togglePause,
            themeKind = themeKind,
            onToggleTheme = onToggleTheme,
            message = child.component.message.collectAsState().value,
            onConfirmMessage = child.component::confirmCurrentMessage,
            bankPanel = child.component.bankPanel.collectAsState().value,
            onOpenBankPanel = child.component::openBankPanel,
            onCloseBankPanel = child.component::closeBankPanel,
            onSelectBankOperation = child.component::selectBankOperation,
            onUpdateBankAmount = child.component::updateBankAmount,
            onStepBankTerm = child.component::stepBankTerm,
            onConfirmBankOperation = child.component::confirmBankOperation,
            onCancelBankStep = child.component::cancelBankStep,
            estatePanel = child.component.estatePanel.collectAsState().value,
            onOpenEstatePanel = child.component::openEstatePanel,
            onCloseEstatePanel = child.component::closeEstatePanel,
            onSelectEstateAsset = child.component::selectEstateAsset,
            onUpdateEstateAmount = child.component::updateEstateAmount,
            onConfirmEstateOperation = child.component::confirmEstateOperation,
            onCancelEstateStep = child.component::cancelEstateStep,
            secretaryPanel = child.component.secretaryPanel.collectAsState().value,
            onOpenSecretaryPanel = child.component::openSecretaryPanel,
            onCloseSecretaryPanel = child.component::closeSecretaryPanel,
            exchangePanel = child.component.exchangePanel.collectAsState().value,
            onOpenExchangePanel = child.component::openExchangePanel,
            onCloseExchangePanel = child.component::closeExchangePanel,
            onSelectExchangeAsset = child.component::selectExchangeAsset,
            onUpdateExchangeAmount = child.component::updateExchangeAmount,
            onConfirmExchangeOperation = child.component::confirmExchangeOperation,
            onCancelExchangeStep = child.component::cancelExchangeStep,
            marketPanel = child.component.marketPanel.collectAsState().value,
            onOpenMarketPanel = child.component::openMarketPanel,
            onCloseMarketPanel = child.component::closeMarketPanel,
            onSelectMarketOffer = child.component::selectMarketOffer,
            onConfirmMarketStep = child.component::confirmMarketStep,
            onAnswerMarketInsurance = child.component::answerMarketInsurance,
            onCancelMarketStep = child.component::cancelMarketStep,
            modifier = modifier,
        )
    }
}
