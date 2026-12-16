package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstateAsset
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.ExchangePanelState
import net.averkhoglyad.commersant.ui.shared.party.MarketPanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import net.averkhoglyad.commersant.ui.shared.party.PayoutReportLine
import net.averkhoglyad.commersant.ui.shared.party.PayoutReportMessage
import net.averkhoglyad.commersant.ui.shared.party.SecretaryPanelState
import net.averkhoglyad.commersant.ui.shared.party.YearGreetingBanner

/**
 * Тег корня экрана партии: владелец клавиатуры и фокуса доски и модальных сцен.
 * Позволяет проверять возврат фокуса корню после закрытия шага панели.
 */
internal const val PARTY_SCREEN_ROOT_TAG: String = "party-screen-root"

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
 * показателей вне снапшота не рендерится. Подписи — строки контент-слоя общего UI-модуля дословно
 * ([StatusPanel], корпус `docs/original/9` §13). Названия дней недели — слой
 * рендеринга по локали (`DateTimeFormatter`). Space — intent паузы, обработчик
 * клавиатуры единый на экран.
 *
 * Сообщение партии — модальный оверлей поверх доски: отчёт о расходах месяца, годовое
 * поздравление или результат банковской операции. Отчёт — форма из готовых строк
 * [PartyMessage.payoutReport]: заголовок, двухколоночные строки статей (подписи слева,
 * суммы справа) и итог с тем же выравниванием; верстка их только размещает и не
 * вычисляет суммы. Для начисления прежней формы — заголовок (если
 * канонический заголовок есть) и готовая строка из [PartyMessage]; верстка не собирает
 * игровые тексты и не форматирует сумму. Годовое поздравление — то же окно с баннером
 * из двух строк сообщения (`yearGreeting`), без денежных строк и числа года. Enter
 * подтверждает текущее сообщение (`design add-month-events-ui` §«Границы»,
 * `design add-year-events-ui` §«Отрисовка в GUI»); новых экранов оверлей не создаёт.
 *
 * Банковская панель — вторая модальная сцена того же экрана: кнопка «Банк» и F1
 * открывают её, Esc и «Закрыть» закрывают, Enter подтверждает операцию при активном
 * подтверждении. Выбор операции открывает шаг суммы, «Отмена» закрывает только шаг,
 * панель остаётся открытой (design `polish-estate-bank-panels` §4). Панель рисуется до
 * оверлея сообщений, поэтому сообщение остаётся сверху и имеет приоритет ввода: при
 * открытом сообщении Enter подтверждает сообщение, а Esc и F1 панель не трогают. Пока
 * открыта панель без сообщения, Space и символы принадлежат полю суммы и не ставят паузу
 * (design `add-bank-mechanics-ui` §6).
 *
 * Панель имущества — вторая панель того же механизма: кнопка «Имущество» и F4
 * открывают её, Esc и «Закрыть» закрывают, Enter подтверждает операцию при активном
 * подтверждении. Строки имущества несут действие «Продать»; шаг продажи рисуется
 * отдельной областью, его «Отмена» закрывает только шаг, а «Закрыть» — панель в любом
 * состоянии (design `polish-estate-bank-panels` §4). Одновременно открыта не более
 * одной панели: при открытом сообщении, банковской панели или самой панели имущества
 * вход не срабатывает, F1 при панели имущества и F4 при банковской панели без действия.
 * При открытом сообщении панель не принимает ввод, Space остаётся intent паузы, а Enter
 * подтверждает сообщение; вне сообщения Space не ставит паузу и попадает в поле
 * количества запасного актива (design `add-estate-trade-ui` §6).
 *
 * Окно Секретаря — третья модальная поверхность того же механизма: кнопка «Секретарь»
 * и F9 открывают её, Esc и «Закрыть» закрывают. Окно информационное — шагов и операций
 * нет; содержимое приходит готовым из [SecretaryPanelState] (сводка снимка и журнал
 * ядра), вёрстка только размещает значения, игровых текстов не содержит. Окно рисуется
 * после панелей и до оверлея сообщений: сообщение остаётся выше и перехватывает ввод,
 * поэтому при открытом сообщении Enter подтверждает сообщение, а Esc, F9 и F1/F4 окно
 * и панели не трогают. При открытом окне банк и имущество не открываются (эксклюзивность
 * окон), Space переключает намерение паузы, Esc закрывает окно (design
 * `add-secretary-ui` §«Компонент и GUI-хром», `game/gui-layout` R11–R13).
 *
 * Окно биржи — четвёртая модальная поверхность того же механизма: кнопка «Биржа»
 * (подпись — заголовок контент-слоя) и F3 открывают его, Esc и «Закрыть» закрывают,
 * Esc с открытым шагом покупки отменяет только шаг, Enter подтверждает покупку при
 * `canConfirm`, а «Отмена» закрывает шаг и оставляет окно открытым. Содержимое приходит
 * готовым из [ExchangePanelState] (таблица истории и текущие цены — проекция снимка,
 * вопрос количества — контент-слой); вёрстка только размещает значения, игровых текстов
 * не содержит. Окно рисуется после панелей и окна Секретаря и до оверлея сообщений:
 * сообщение остаётся выше и перехватывает ввод, поэтому при открытом сообщении Enter
 * подтверждает сообщение, а Esc, Space и F-клавиши окно не трогают. Одновременно
 * открыта не более одной панели/окна: при открытом окне биржи банк, имущество,
 * Секретарь и повторный F3 не открываются, а при открытой другой поверхности окно
 * биржи не открывается и она остаётся открытой (`game/gui-layout`, добавленные
 * требования «Клавиша и кнопка биржи», «Модал биржи и оверлей сообщения»,
 * «Эксклюзивность окон на основном экране»).
 *
 * Окно рынка — пятая модальная поверхность того же механизма: кнопка «Рынок»
 * (подпись — заголовок контент-слоя) и F2 открывают его, Esc и «Закрыть» закрывают,
 * Esc на открытом шаге отменяет только шаг, Enter подтверждает открытый шаг, «1» в
 * страховочном шаге отвечает «да». Содержимое приходит готовым из [MarketPanelState]
 * ([MarketWindow] — только хром), вёрстка игровых текстов рынка не содержит и значений
 * не вычисляет. Окно рисуется после панелей, окна Секретаря и окна биржи и до оверлея
 * сообщений: сообщение остаётся выше и перехватывает ввод, поэтому при открытом
 * сообщении Enter подтверждает сообщение, а Esc, «1», Space и F-клавиши шаг и окно
 * рынка не трогают. Одновременно открыта не более одной панели/окна: F1/F2/F3/F4/F9 и
 * кнопки входа не открывают другую поверхность при открытом окне рынка, а окно рынка
 * не открывается при другой поверхности или сообщении (`game/market-ui`,
 * `game/gui-layout`, добавленное требование «Окно рынка на основном экране»).
 *
 * Клавиатура модальных сцен (design `polish-estate-bank-panels` §5). Сообщение сохраняет
 * приоритет: Enter подтверждает сообщение, Space ставит паузу, Esc панель не трогает.
 * Панель имущества без шага: `A`/`D`/`Z`/`N` открывают шаг авто/дома/земли/нефти, Esc
 * закрывает панель, Enter ничего не делает, Space поглощается. С открытым шагом: Enter
 * подтверждает при `canConfirm`, Esc отменяет только шаг, буквы актив не переключают,
 * Space и буквы уходят в поле запасного актива, а для авто/дома Space поглощается.
 * Банковская панель без шага: `1` выбирает заём, `0` — вклад, Esc закрывает панель, Enter
 * ничего не делает, Space поглощается. С открытым шагом: Enter подтверждает при
 * `canConfirm`, Esc отменяет только шаг, цифры и Space уходят в поле суммы и операцию не
 * переключают. Окно Секретаря: Esc закрывает, Enter и символы не действуют, F1/F4 панели
 * не открывают, Space переключает намерение паузы. Окно биржи: без шага Esc закрывает
 * окно, Enter ничего не делает, Space поглощается; с открытым шагом Esc отменяет шаг,
 * Enter подтверждает при `canConfirm`, цифры и Space уходят в поле количества. Фокус:
 * шаг с полем забирает фокус в поле, после отмены, подтверждения и закрытия шага или
 * окна корень экрана снова получает фокус, поэтому повторные нажатия работают.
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
    onCancelBankStep: () -> Unit = {},
    estatePanel: EstatePanelState? = null,
    onOpenEstatePanel: () -> Unit = {},
    onCloseEstatePanel: () -> Unit = {},
    onSelectEstateAsset: (EstateAsset) -> Unit = {},
    onUpdateEstateAmount: (String) -> Unit = {},
    onConfirmEstateOperation: () -> Unit = {},
    onCancelEstateStep: () -> Unit = {},
    secretaryPanel: SecretaryPanelState? = null,
    onOpenSecretaryPanel: () -> Unit = {},
    onCloseSecretaryPanel: () -> Unit = {},
    exchangePanel: ExchangePanelState? = null,
    onOpenExchangePanel: () -> Unit = {},
    onCloseExchangePanel: () -> Unit = {},
    onSelectExchangeAsset: (StockAsset) -> Unit = {},
    onUpdateExchangeAmount: (String) -> Unit = {},
    onConfirmExchangeOperation: () -> Unit = {},
    onCancelExchangeStep: () -> Unit = {},
    marketPanel: MarketPanelState? = null,
    onOpenMarketPanel: () -> Unit = {},
    onCloseMarketPanel: () -> Unit = {},
    onSelectMarketLevel: (LevelAsset, Int) -> Unit = { _, _ -> },
    onConfirmMarketStep: () -> Unit = {},
    onAnswerMarketInsurance: (Boolean) -> Unit = {},
    onCancelMarketStep: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val bank = bankPanel
    val estate = estatePanel
    val secretary = secretaryPanel
    val exchange = exchangePanel
    val market = marketPanel
    val entriesEnabled =
        message == null && bank == null && estate == null && secretary == null &&
            exchange == null && market == null

        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .focusable()
                    .testTag(PARTY_SCREEN_ROOT_TAG)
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
                            estate != null -> when {
                                event.key == Key.Escape -> {
                                    if (estate.asset != null) {
                                        onCancelEstateStep()
                                    } else {
                                        onCloseEstatePanel()
                                    }
                                    true
                                }
                                event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                    if (estate.canConfirm) {
                                        onConfirmEstateOperation()
                                    }
                                    true
                                }
                                // Уровневый актив поля не имеет: Space поглощается, пауза не ставится.
                                // Запасной: Space уходит в поле количества.
                                event.key == Key.Spacebar -> !estate.isStock
                                else -> {
                                    val asset = estateAssetKey(event.key)
                                    when {
                                        asset == null -> false
                                        // Клавиши выбора актива действуют только без открытого
                                        // шага: при открытом шаге (буквы — ввод поля) актив не меняется.
                                        estate.asset == null -> {
                                            onSelectEstateAsset(asset)
                                            true
                                        }
                                        else -> !estate.isStock
                                    }
                                }
                            }
                            bank != null -> when {
                                event.key == Key.Escape -> {
                                    if (bank.operation != null) {
                                        onCancelBankStep()
                                    } else {
                                        onCloseBankPanel()
                                    }
                                    true
                                }
                                event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                    if (bank.canConfirm) {
                                        onConfirmBankOperation()
                                    }
                                    true
                                }
                                // Без шага поля нет: Space поглощается. С шагом — уходит в поле.
                                event.key == Key.Spacebar -> bank.operation == null
                                else -> {
                                    val operation = bankOperationKey(event.key)
                                    when {
                                        operation == null -> false
                                        // Открытый шаг: цифры — ввод поля суммы, операция не меняется.
                                        bank.operation == null -> {
                                            onSelectBankOperation(operation)
                                            true
                                        }
                                        else -> false
                                    }
                                }
                            }
                            secretary != null -> when (event.key) {
                                Key.Escape -> {
                                    onCloseSecretaryPanel()
                                    true
                                }
                                Key.Enter, Key.NumPadEnter -> true
                                Key.Spacebar -> {
                                    onTogglePause()
                                    true
                                }
                                // Символы и F1/F4 в окне не действуют: панели не открываются.
                                else -> false
                            }
                            exchange != null -> when {
                                event.key == Key.Escape -> {
                                    if (exchange.purchaseAsset != null) {
                                        onCancelExchangeStep()
                                    } else {
                                        onCloseExchangePanel()
                                    }
                                    true
                                }
                                event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                    if (exchange.canConfirm) {
                                        onConfirmExchangeOperation()
                                    }
                                    true
                                }
                                // Без шага поля нет: Space поглощается. С шагом — уходит в поле количества.
                                event.key == Key.Spacebar -> exchange.purchaseAsset == null
                                // Символы, F1/F2/F4/F9 и повторный F3 окно не трогают:
                                // другие поверхности при открытом окне не открываются.
                                else -> false
                            }
                            market != null -> when {
                                event.key == Key.Escape -> {
                                    if (market.hasOpenStep) {
                                        onCancelMarketStep()
                                    } else {
                                        onCloseMarketPanel()
                                    }
                                    true
                                }
                                event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                    if (market.hasOpenStep) {
                                        onConfirmMarketStep()
                                        true
                                    } else {
                                        // Без открытого шага Enter — no-op; событие не
                                        // поглощается, чтобы сфокусированная строка
                                        // раздела могла активироваться клавиатурой.
                                        false
                                    }
                                }
                                event.key == Key.One || event.key == Key.NumPad1 -> {
                                    if (market.insurance != null) {
                                        onAnswerMarketInsurance(true)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                // Без поля ввода: Space поглощается, пауза не ставится.
                                // Символы и F1/F2/F3/F4/F9 окно не трогают: другие
                                // поверхности при открытом окне рынка не открываются.
                                event.key == Key.Spacebar -> true
                                else -> false
                            }
                            event.key == Key.F1 -> {
                                onOpenBankPanel()
                                true
                            }
                            event.key == Key.F2 -> {
                                onOpenMarketPanel()
                                true
                            }
                            event.key == Key.F3 -> {
                                onOpenExchangePanel()
                                true
                            }
                            event.key == Key.F4 -> {
                                onOpenEstatePanel()
                                true
                            }
                            event.key == Key.F9 -> {
                                onOpenSecretaryPanel()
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
                        onOpenMarketPanel = onOpenMarketPanel,
                        onOpenExchangePanel = onOpenExchangePanel,
                        onOpenEstatePanel = onOpenEstatePanel,
                        onOpenSecretaryPanel = onOpenSecretaryPanel,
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
                        onCancelStep = onCancelBankStep,
                        onClose = onCloseBankPanel,
                    )
                }
                if (estate != null) {
                    EstatePanelOverlay(
                        session = session,
                        panel = estate,
                        onSelectAsset = onSelectEstateAsset,
                        onAmountChange = onUpdateEstateAmount,
                        onConfirm = onConfirmEstateOperation,
                        onCancelStep = onCancelEstateStep,
                        onClose = onCloseEstatePanel,
                    )
                }
                if (secretary != null) {
                    SecretaryWindow(panel = secretary, onClose = onCloseSecretaryPanel)
                }
                if (exchange != null) {
                    ExchangeWindow(
                        panel = exchange,
                        onSelectAsset = onSelectExchangeAsset,
                        onAmountChange = onUpdateExchangeAmount,
                        onConfirm = onConfirmExchangeOperation,
                        onCancelStep = onCancelExchangeStep,
                        onClose = onCloseExchangePanel,
                    )
                }
                if (market != null) {
                    MarketWindow(
                        panel = market,
                        onSelectLevel = onSelectMarketLevel,
                        onConfirmStep = onConfirmMarketStep,
                        onAnswerInsurance = onAnswerMarketInsurance,
                        onCancelStep = onCancelMarketStep,
                        onClose = onCloseMarketPanel,
                    )
                }
                if (message != null) {
                    PartyMessageOverlay(message = message, onConfirm = onConfirmMessage)
                }
            }
        }

    // Фокус: шаг с полем забирает фокус в поле (эффект панели), после отмены, подтверждения
    // и закрытия шага или окна корень снова получает фокус — повторные нажатия клавиш работают.
    LaunchedEffect(
        estate == null,
        estate?.asset,
        bank == null,
        bank?.operation,
        secretary == null,
        exchange == null,
        exchange?.purchaseAsset,
        market == null,
        market?.step,
    ) {
        val fieldOpen =
            estate?.isStock == true || bank?.operation != null || exchange?.purchaseAsset != null
        if (!fieldOpen) {
            focus.requestFocus()
        }
    }
}

/** Клавиша выбора актива имущества; `null` — клавиша актив не выбирает (design §5). */
private fun estateAssetKey(key: Key): EstateAsset? =
    when (key) {
        Key.A -> EstateAsset.CAR
        Key.D -> EstateAsset.HOUSE
        Key.Z -> EstateAsset.LAND
        Key.N -> EstateAsset.OIL
        else -> null
    }

/** Клавиша выбора банковской операции; `null` — клавиша операцию не выбирает (design §5). */
private fun bankOperationKey(key: Key): BankOperationKind? =
    when (key) {
        Key.One, Key.NumPad1 -> BankOperationKind.LOAN
        Key.Zero, Key.NumPad0 -> BankOperationKind.DEPOSIT
        else -> null
    }

/**
 * Модальный оверлей сообщения поверх доски.
 *
 * Отчёт о расходах: форма из готовых строк [PartyMessage.payoutReport] — заголовок,
 * двухколоночные строки статей и отдельная строка итога с тем же выравниванием; одно
 * подтверждение закрывает весь отчёт.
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
 * Форма отчёта о расходах: заголовок, двухколоночные строки «статья — сумма» и отдельная
 * строка итога с тем же выравниванием.
 *
 * Строки приходят готовыми из [PartyMessage.payoutReport]: подписи — строки
 * контент-слоя общего UI-модуля, суммы — положительные целые гробли с разделителем
 * тысяч. Вёрстка их только размещает: подпись прижата влево, сумма — вправо, правые
 * края сумм строк и итога совпадают; игровые тексты не хранятся, суммы и итог не
 * вычисляются (ADR 0004 §3.4; spec `game/gui-layout`, ADDED «Форма отчёта о расходах
 * в модальном окне»). Подтверждение одно на всю форму — его обрабатывает общий
 * оверлей.
 */
@Composable
private fun PayoutReportForm(report: PayoutReportMessage) {
    // Общая ширина по самой широкой строке: колонки сумм всех строк и итога совпадают.
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .testTag(PAYOUT_REPORT_FORM_TAG),
    ) {
        Text(
            text = report.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        report.items.forEach { line ->
            PayoutReportRow(line = line, modifier = Modifier.padding(top = 8.dp))
        }
        PayoutReportRow(
            line = report.total,
            modifier = Modifier.padding(top = 8.dp),
            emphasized = true,
        )
    }
}

/**
 * Двухколоночная строка отчёта: подпись у левого края, сумма у правого.
 *
 * Строка занимает ширину формы, поэтому правые края сумм всех строк и итога совпадают
 * независимо от размеров шрифта; игровые тексты и суммы приходят готовыми.
 */
@Composable
private fun PayoutReportRow(
    line: PayoutReportLine,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = line.label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = line.amount,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (emphasized) FontWeight.Medium else null,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

/**
 * Годовой баннер: две строки контент-слоя общего UI-модуля как есть — ведущая и завершающая части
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

/** Шапка: дата партии и день недели, кнопки входа в банк, рынок, биржу, имущество и окно Секретаря; смена дня обновляет дату. */
@Composable
private fun PartyHeader(
    session: GameSession,
    onOpenBankPanel: () -> Unit,
    onOpenMarketPanel: () -> Unit,
    onOpenExchangePanel: () -> Unit,
    onOpenEstatePanel: () -> Unit,
    onOpenSecretaryPanel: () -> Unit,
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
            onClick = onOpenMarketPanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(MARKET_ENTRY_BUTTON_TAG),
        ) {
            Text(MARKET_ENTRY_LABEL)
        }
        TextButton(
            onClick = onOpenExchangePanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(EXCHANGE_ENTRY_BUTTON_TAG),
        ) {
            Text(EXCHANGE_ENTRY_LABEL)
        }
        TextButton(
            onClick = onOpenEstatePanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(ESTATE_ENTRY_BUTTON_TAG),
        ) {
            Text(ESTATE_ENTRY_LABEL)
        }
        TextButton(
            onClick = onOpenSecretaryPanel,
            enabled = entriesEnabled,
            modifier = Modifier.testTag(SECRETARY_ENTRY_BUTTON_TAG),
        ) {
            Text(SECRETARY_ENTRY_LABEL)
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

/** Формат даты «1.1.2000» — слой рендеринга, без вычислений над значениями. */
internal fun formatDate(date: LocalDate): String =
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
