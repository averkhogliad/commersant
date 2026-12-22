package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppBadge
import net.averkhoglyad.commersant.ui.gui.widgets.AppCard
import net.averkhoglyad.commersant.ui.gui.widgets.AppEntryButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppGhostButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppPauseIconButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppThemeIconButton
import net.averkhoglyad.commersant.ui.gui.widgets.AppValueRow
import net.averkhoglyad.commersant.ui.gui.widgets.AppVerticalDivider
import net.averkhoglyad.commersant.ui.gui.widgets.MessageCard
import net.averkhoglyad.commersant.ui.gui.widgets.YearChartKind
import net.averkhoglyad.commersant.ui.gui.widgets.YearPriceChart
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.BankOperationKind
import net.averkhoglyad.commersant.ui.shared.party.BankPanelState
import net.averkhoglyad.commersant.ui.shared.party.EstateAsset
import net.averkhoglyad.commersant.ui.shared.party.EstateAssetRowState
import net.averkhoglyad.commersant.ui.shared.party.EstatePanelState
import net.averkhoglyad.commersant.ui.shared.party.ExchangePanelState
import net.averkhoglyad.commersant.ui.shared.party.MarketPanelState
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.PartyMoneyFormat
import net.averkhoglyad.commersant.ui.shared.party.PayoutReportLine
import net.averkhoglyad.commersant.ui.shared.party.PayoutReportMessage
import net.averkhoglyad.commersant.ui.shared.party.SecretaryPanelState
import net.averkhoglyad.commersant.ui.shared.party.YearChartMessage
import net.averkhoglyad.commersant.ui.shared.party.YearGreetingBanner
import net.averkhoglyad.commersant.ui.shared.party.estateAssetRow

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

/** Тег оверлея сцены годового графика: большое модальное окно поверх основного экрана. */
internal const val YEAR_CHART_OVERLAY_TAG: String = "year-chart-overlay"

/** Тег большого модального окна годового графика (почти на весь экран). */
internal const val YEAR_CHART_WINDOW_TAG: String = "year-chart-window"

/** Тег канонического заголовка сцены годового графика. */
internal const val YEAR_CHART_TITLE_TAG: String = "year-chart-title"

/** Тег кнопки подтверждения сцены годового графика. */
internal const val YEAR_CHART_ACCEPT_BUTTON_TAG: String = "year-chart-accept-button"

/** Тег компактного переключателя способа отрисовки в шапке окна годового графика. */
internal const val YEAR_CHART_KIND_TOGGLE_TAG: String = "year-chart-kind-toggle"

/** Тег позиции переключателя способа отрисовки для способа [kind]. */
internal fun yearChartKindPositionTag(kind: YearChartKind): String =
    "year-chart-kind-${kind.name.lowercase()}"

/**
 * Хранитель выбранного способа отрисовки для `rememberSaveable`: сессионное состояние
 * экранного уровня GUI сохраняется именем способа (строкой) в памяти композиции и не
 * пишется на диск; неизвестное значение сбрасывается к линейному графику по умолчанию.
 */
private val YEAR_CHART_KIND_SAVER: Saver<YearChartKind, String> = Saver(
    save = { kind -> kind.name },
    restore = { name -> YearChartKind.entries.firstOrNull { it.name == name } ?: YearChartKind.LINEAR },
)

/** Тег формы отчёта о выплатах внутри общего оверлея сообщений. */
internal const val PAYOUT_REPORT_FORM_TAG: String = "payout-report-form"

/** Тег кнопки подтверждения сообщения («Принять») в общем оверлее сообщений. */
internal const val PARTY_MESSAGE_ACCEPT_BUTTON_TAG: String = "party-message-accept-button"

/** Тег кнопки паузы в шапке: intent тот же, что у клавиши Space. */
internal const val PARTY_PAUSE_BUTTON_TAG: String = "party-pause-button"

/** Тег кнопки переключения темы в шапке: Modern Dark и Modern Light. */
internal const val PARTY_THEME_BUTTON_TAG: String = "party-theme-button"

/** Хром адаптера: подпись кнопки подтверждения сообщения. */
private const val MESSAGE_ACCEPT_LABEL: String = "Принять"

/** Хром адаптера: доли экрана, которые занимает большое окно годового графика. */
private const val YEAR_CHART_WINDOW_WIDTH_FRACTION: Float = 0.92f
private const val YEAR_CHART_WINDOW_HEIGHT_FRACTION: Float = 0.90f

/** Хром адаптера: метка события в окне сообщения. */
private const val MESSAGE_EVENT_TAG_LABEL: String = "Событие"

/** Хром адаптера: индикация ручной паузы в шапке. */
private const val PAUSED_BADGE_LABEL: String = "Пауза"

/** Хром адаптера: заголовок панели счёта. */
private const val BOARD_PANEL_ACCOUNT_TITLE: String = "Счёт"

/** Хром адаптера: заголовок панели активов. */
private const val BOARD_PANEL_ASSETS_TITLE: String = "Активы"

/** Хром адаптера: заголовок панели цен. */
private const val BOARD_PANEL_PRICES_TITLE: String = "Цены"

/** Хром адаптера: заголовок панели ставок и налогов. */
private const val BOARD_PANEL_RATES_TITLE: String = "Ставки и налоги"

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
 * Сцена годового графика (`yearChart`) рендерится своей формой — большим модальным окном
 * ([YearChartOverlay]) с заголовком сцены, Canvas-графиком со сменными отрисовками по
 * готовым точкам состояния, компактным переключателем способа в шапке и кнопкой
 * подтверждения; формы отчёта и обычного сообщения для неё не используются
 * (`game/gui-layout`, «Окно годового графика на основном экране»). Выбранный способ живёт
 * на уровне экрана партии (hoisted `rememberSaveable`): по умолчанию линейный график,
 * выбор переживает смену сцен очереди «нефть → земля» до конца запуска и на диск не
 * пишется; смена способа применяется на лету без закрытия окна. Enter, клик по площади
 * и кнопка подтверждают сцену и открывают следующую сцену очереди, выбранный способ не
 * меняя.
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
 * `canConfirm`, а «Отмена» закрывает шаг и оставляет окно открытым. Без открытого
 * шага клавиши `Z` и `N` выбирают покупку земли и нефти — тот же intent, что кнопки
 * «Купить» (подсказка оригинала «ESC - выход без покупки; Z, N - покупка», §14.2);
 * с открытым шагом буквы идут в поле количества. Содержимое приходит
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
 * Оформление — токены мока `docs/ui-ux/mock.html` (тема `theme/CommersantTheme`,
 * вид — параметр [themeKind]). Шапка собрана по образцу: дата слева (одним текстовым
 * узлом), бейдж «Пауза», кнопка паузы ([net.averkhoglyad.commersant.ui.gui.widgets.AppPauseIconButton]
 * — intent `onTogglePause`, как клавиша Space), кнопка смены темы и кнопки разделов
 * с метками клавиш. Метки клавиш и кнопка «Принять» окна сообщения — хром адаптера
 * (спецификации изменения `polish-gui-visual-style`): внутри кнопки раздела ровно один
 * текстовый узел, метка клавиши исключена из семантики. Доска — четыре панели сеткой
 * («счёт», «активы», «цены», «ставки и налоги»); нижняя часть рабочей области несёт
 * едва заметную координатную сетку.
 *
 * Клавиатура модальных сцен (design `polish-estate-bank-panels` §5). Сообщение сохраняет
 * приоритет: Enter подтверждает сообщение, Space ставит паузу, Esc панель не трогает.
 * Панель имущества без шага: `A`/`D`/`Z`/`N` открывают шаг авто/дома/земли/нефти, Esc
 * закрывает панель, Enter ничего не делает, Space поглощается. С открытым шагом: Enter
 * подтверждает при `canConfirm`, Esc отменяет только шаг, буквы актив не переключают,
 * Space и буквы уходят в поле запасного актива, а для авто/дома Space поглощается.
 * Банковская панель без шага: `1` выбирает заём, `0` — вклад, Esc закрывает панель, Enter
 * ничего не делает, Space поглощается. С открытым шагом: Enter подтверждает при
 * `canConfirm`, Esc отменяет только шаг, стрелки ↑/↓ шагают контрол срока (тот же intent,
 * что кнопки степпера), цифры и Space уходят в поле суммы и операцию не переключают. Окно Секретаря: Esc закрывает, Enter и символы не действуют, F1/F4 панели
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
    themeKind: CommersantThemeKind = CommersantThemeKind.MODERN_DARK,
    onToggleTheme: () -> Unit = {},
    message: PartyMessage? = null,
    onConfirmMessage: () -> Unit = {},
    bankPanel: BankPanelState? = null,
    onOpenBankPanel: () -> Unit = {},
    onCloseBankPanel: () -> Unit = {},
    onSelectBankOperation: (BankOperationKind) -> Unit = {},
    onUpdateBankAmount: (String) -> Unit = {},
    onStepBankTerm: (Int) -> Unit = {},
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
    onSelectMarketOffer: (String) -> Unit = {},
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
    // Выбор способа отрисовки годового графика — сессионное состояние экрана партии:
    // hoisted rememberSaveable, дефолт линейный, переживает сцены очереди, на диск не пишется.
    var yearChartKind by rememberSaveable(stateSaver = YEAR_CHART_KIND_SAVER) {
        mutableStateOf(YearChartKind.LINEAR)
    }
    val entriesEnabled =
        message == null && bank == null && estate == null && secretary == null &&
                exchange == null && market == null

    Surface(modifier = modifier.fillMaxSize(), color = commersantPalette().bg1) {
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

                            // Стрелки ↑/↓ шагают контрол срока открытого шага — тот же intent,
                            // что кнопки контрола. Без выбранного срока ↑ выбирает минимальный,
                            // ↓ не действует; без открытого шага стрелки не поглощаются.
                            Key.DirectionUp == event.key && bank.operation != null -> {
                                onStepBankTerm(+1)
                                true
                            }

                            Key.DirectionDown == event.key &&
                                bank.operation != null &&
                                bank.term != null
                            -> {
                                onStepBankTerm(-1)
                                true
                            }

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

                            // Подсказка оригинала «Z, N - покупка» (§14.2): без открытого шага
                            // буквы выбирают землю и нефть — тот же intent, что кнопки «Купить».
                            // С открытым шагом буквы идут в поле количества (не поглощаются).
                            event.key == Key.Z && exchange.purchaseAsset == null -> {
                                onSelectExchangeAsset(StockAsset.LAND)
                                true
                            }

                            event.key == Key.N && exchange.purchaseAsset == null -> {
                                onSelectExchangeAsset(StockAsset.OIL)
                                true
                            }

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
                    paused = paused,
                    themeKind = themeKind,
                    onTogglePause = onTogglePause,
                    onToggleTheme = onToggleTheme,
                    onOpenBankPanel = onOpenBankPanel,
                    onOpenMarketPanel = onOpenMarketPanel,
                    onOpenExchangePanel = onOpenExchangePanel,
                    onOpenEstatePanel = onOpenEstatePanel,
                    onOpenSecretaryPanel = onOpenSecretaryPanel,
                    entriesEnabled = entriesEnabled,
                )
                HorizontalDivider(color = commersantPalette().border)
                BoardPanels(session = session)
            }
            if (bank != null) {
                BankPanelOverlay(
                    session = session,
                    panel = bank,
                    onSelectOperation = onSelectBankOperation,
                    onAmountChange = onUpdateBankAmount,
                    onTermStep = onStepBankTerm,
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
                    onSelectOffer = onSelectMarketOffer,
                    onConfirmStep = onConfirmMarketStep,
                    onAnswerInsurance = onAnswerMarketInsurance,
                    onCancelStep = onCancelMarketStep,
                    onClose = onCloseMarketPanel,
                )
            }
            if (message != null) {
                val chart = message.yearChart
                if (chart != null) {
                    YearChartOverlay(
                        chart = chart,
                        kind = yearChartKind,
                        onKindChange = { yearChartKind = it },
                        onConfirm = onConfirmMessage,
                    )
                } else {
                    PartyMessageOverlay(message = message, onConfirm = onConfirmMessage)
                }
            }
        }
    }

    // Фокус: шаг с полем забирает фокус в поле (эффект панели), после отмены, подтверждения
    // и закрытия шага или окна корень снова получает фокус — повторные нажатия клавиш работают.
    // Смена способа отрисовки графика пересоздаёт кнопки переключателя, поэтому фокус
    // возвращается корню: Enter по-прежнему подтверждает открытую сцену.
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
        yearChartKind,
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
 * Окно сообщения — карточка «Событие» образца. Отчёт о расходах: форма из готовых строк
 * [PartyMessage.payoutReport] — заголовок, двухколоночные строки статей и отдельная
 * строка итога с тем же выравниванием; одно подтверждение закрывает весь отчёт.
 * Месячное начисление прежней формы: строки берутся из [PartyMessage] как есть — заголовок
 * показывается только при наличии канонического заголовка, строка начисления — только
 * при непустом значении (у отказа без канонического объяснения строка механически
 * пустая и не рисуется). Результат банковской или имущественной операции — та же форма:
 * строка успеха или отказа. Годовое поздравление: вместо денежных строк — баннер из двух
 * частей сообщения ([YearGreetingBanner]) дословно, без склейки и числа года. Модальность
 * — слой поверх доски, не новый экран; подтверждение — клик по оверлею (как прежде) или
 * по видимой кнопке «Принять».
 */
@Composable
private fun PartyMessageOverlay(message: PartyMessage, onConfirm: () -> Unit) {
    val banner = message.yearGreeting
    val report = message.payoutReport
    val title = message.title
    val p = commersantPalette()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.overlay)
            .clickable(onClick = onConfirm)
            .testTag(PARTY_MESSAGE_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        MessageCard {
            when {
                report != null -> {
                    PayoutReportForm(report)
                    MessageAcceptRow(alignEnd = true, onConfirm = onConfirm)
                }

                banner != null -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        YearGreetingBannerLines(banner)
                    }
                    MessageAcceptRow(alignEnd = false, onConfirm = onConfirm)
                }

                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppBadge(text = MESSAGE_EVENT_TAG_LABEL)
                        if (title != null) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = p.fg,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                        if (message.line.isNotEmpty()) {
                            Text(
                                text = message.line,
                                style = MaterialTheme.typography.bodyLarge,
                                color = p.fgMuted,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    MessageAcceptRow(alignEnd = false, onConfirm = onConfirm)
                }
            }
        }
    }
}

/**
 * Сцена годового графика — большое модальное окно почти на весь экран поверх основного
 * экрана (`game/gui-layout`, ADDED «Окно годового графика на основном экране»; design
 * `add-year-price-charts` §«Вёрстка GUI: большое окно с Compose Canvas-графиком»).
 *
 * Окно занимает фиксированные доли экрана ([YEAR_CHART_WINDOW_WIDTH_FRACTION],
 * [YEAR_CHART_WINDOW_HEIGHT_FRACTION]) и рисуется поверх панелей и окон в том же слое
 * очереди сообщений, что и прежние формы. Своя форма: заголовок сцены
 * ([YearChartMessage.label] дословно, из контент-слоя общего UI-модуля), компактный
 * переключатель способа отрисовки в шапке справа от заголовка ([YearChartKindToggle]),
 * график ([YearPriceChart]) по готовым точкам состояния ([YearChartMessage.points])
 * выбранным способом [kind] и кнопка подтверждения. Формы отчёта о расходах и обычного
 * сообщения не используются. Переключатель применяет способ на лету без закрытия окна
 * и не подтверждает сцену: клик по кнопке перехватывается кнопкой, а Enter и клик по
 * площади окна по-прежнему подтверждают сцену. Подтверждение — кнопка, Enter (обработчик
 * экрана) и клик по площади оверлея или окна: окно закрывается целиком, очередь открывает
 * следующую сцену. Значения точек вёрстка не вычисляет и не хранит; цвета, сетка и
 * подписи — токены текущей темы Modern Dark/Light ([commersantPalette]).
 *
 * @param chart форма сцены годового графика из [PartyMessage.yearChart]
 * @param kind выбранный способ отрисовки (hoisted-состояние экрана партии)
 * @param onKindChange выбор способа отрисовки переключателем (применяется на лету)
 * @param onConfirm подтверждение сцены — переход к следующей сцене очереди
 */
@Composable
private fun YearChartOverlay(
    chart: YearChartMessage,
    kind: YearChartKind,
    onKindChange: (YearChartKind) -> Unit,
    onConfirm: () -> Unit,
) {
    val p = commersantPalette()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.overlay)
            .clickable(onClick = onConfirm)
            .testTag(YEAR_CHART_OVERLAY_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(YEAR_CHART_WINDOW_WIDTH_FRACTION)
                .fillMaxHeight(YEAR_CHART_WINDOW_HEIGHT_FRACTION)
                .testTag(YEAR_CHART_WINDOW_TAG),
            shape = MaterialTheme.shapes.large,
            color = p.bg1,
            border = BorderStroke(1.dp, p.borderStrong),
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.bg2)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = chart.label,
                        style = MaterialTheme.typography.titleLarge,
                        color = p.fg,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(YEAR_CHART_TITLE_TAG),
                    )
                    YearChartKindToggle(
                        selectedKind = kind,
                        onSelect = onKindChange,
                    )
                }
                HorizontalDivider(color = p.border)
                YearPriceChart(
                    points = chart.points,
                    kind = kind,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                )
                HorizontalDivider(color = p.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.bg2)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppPrimaryButton(
                        label = MESSAGE_ACCEPT_LABEL,
                        onClick = onConfirm,
                        tag = YEAR_CHART_ACCEPT_BUTTON_TAG,
                        compact = true,
                    )
                }
            }
        }
    }
}

/**
 * Компактный переключатель способа отрисовки годового графика в шапке окна: две
 * позиционные кнопки хрома — по одной на каждый [YearChartKind] — с каноническими
 * подписями способов ([YearChartKind.label]). Выбранная позиция залита акцентом
 * ([AppPrimaryButton]), остальные — контурные ([AppGhostButton]); выбор применяется
 * на лету и не подтверждает сцену. Теги: узел переключателя — [YEAR_CHART_KIND_TOGGLE_TAG],
 * позиции — [yearChartKindPositionTag]; выбранная позиция помечена семантикой `selected`.
 */
@Composable
private fun YearChartKindToggle(
    selectedKind: YearChartKind,
    onSelect: (YearChartKind) -> Unit,
) {
    Row(
        modifier = Modifier.testTag(YEAR_CHART_KIND_TOGGLE_TAG),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YearChartKind.entries.forEach { kind ->
            val isSelected = kind == selectedKind
            val optionModifier = Modifier.semantics { selected = isSelected }
            val tag = yearChartKindPositionTag(kind)
            val onClick = { onSelect(kind) }
            if (isSelected) {
                AppPrimaryButton(
                    label = kind.label,
                    onClick = onClick,
                    modifier = optionModifier,
                    tag = tag,
                    compact = true,
                )
            } else {
                AppGhostButton(
                    label = kind.label,
                    onClick = onClick,
                    modifier = optionModifier,
                    tag = tag,
                    compact = true,
                )
            }
        }
    }
}

/** Видимая кнопка подтверждения: отчёт — по правому краю сумм, событие и баннер — по центру. */
@Composable
private fun MessageAcceptRow(alignEnd: Boolean, onConfirm: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Center,
    ) {
        AppPrimaryButton(
            label = MESSAGE_ACCEPT_LABEL,
            onClick = onConfirm,
            tag = PARTY_MESSAGE_ACCEPT_BUTTON_TAG,
            compact = true,
        )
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
 * в модальном окне»). Форма занимает ширину карточки сообщения. Подтверждение одно
 * на всю форму — его обрабатывает общий оверлей.
 */
@Composable
private fun PayoutReportForm(report: PayoutReportMessage) {
    val p = commersantPalette()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PAYOUT_REPORT_FORM_TAG),
    ) {
        Text(
            text = report.title,
            style = MaterialTheme.typography.titleMedium,
            color = p.accent,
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
    val p = commersantPalette()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = line.label,
            style = MaterialTheme.typography.bodyLarge,
            color = p.fg,
        )
        Text(
            text = line.amount,
            style = CommersantNumber.medium,
            fontWeight = if (emphasized) FontWeight.SemiBold else null,
            color = if (emphasized) p.accent else p.fg,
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
    val p = commersantPalette()
    Column(modifier = Modifier.testTag(YEAR_GREETING_BANNER_TAG)) {
        Text(
            text = banner.prefix,
            style = MaterialTheme.typography.headlineSmall,
            color = p.accent,
        )
        Text(
            text = banner.suffix,
            style = MaterialTheme.typography.headlineSmall,
            color = p.accent,
        )
    }
}

/** Шапка по образцу: дата слева, справа — бейдж паузы, кнопки паузы и темы, кнопки разделов с метками клавиш. */
@Composable
private fun PartyHeader(
    session: GameSession,
    paused: Boolean,
    themeKind: CommersantThemeKind,
    onTogglePause: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenBankPanel: () -> Unit,
    onOpenMarketPanel: () -> Unit,
    onOpenExchangePanel: () -> Unit,
    onOpenEstatePanel: () -> Unit,
    onOpenSecretaryPanel: () -> Unit,
    entriesEnabled: Boolean,
) {
    val p = commersantPalette()
    val weekday = remember(session.date) {
        weekdayName(session.date)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bg2)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = StatusPanel.TODAY,
                style = MaterialTheme.typography.labelSmall,
                color = p.fgMuted,
            )
            Text(
                text = partyDateText(
                    date = session.date,
                    weekday = weekday,
                    accentColor = p.accent,
                    weekendColor = p.amber,
                ),
                style = CommersantNumber.large,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (paused) {
            AppBadge(text = PAUSED_BADGE_LABEL, verticalPadding = 4.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }
        AppPauseIconButton(paused = paused, onClick = onTogglePause, tag = PARTY_PAUSE_BUTTON_TAG)
        AppThemeIconButton(kind = themeKind, onClick = onToggleTheme, tag = PARTY_THEME_BUTTON_TAG)
        AppVerticalDivider(modifier = Modifier.padding(start = 4.dp))
        AppEntryButton(
            label = BANK_ENTRY_LABEL,
            keyHint = "F1",
            onClick = onOpenBankPanel,
            enabled = entriesEnabled,
            tag = BANK_ENTRY_BUTTON_TAG,
        )
        AppEntryButton(
            label = MARKET_ENTRY_LABEL,
            keyHint = "F2",
            onClick = onOpenMarketPanel,
            enabled = entriesEnabled,
            tag = MARKET_ENTRY_BUTTON_TAG,
        )
        AppEntryButton(
            label = EXCHANGE_ENTRY_LABEL,
            keyHint = "F3",
            onClick = onOpenExchangePanel,
            enabled = entriesEnabled,
            tag = EXCHANGE_ENTRY_BUTTON_TAG,
        )
        AppEntryButton(
            label = ESTATE_ENTRY_LABEL,
            keyHint = "F4",
            onClick = onOpenEstatePanel,
            enabled = entriesEnabled,
            tag = ESTATE_ENTRY_BUTTON_TAG,
        )
        AppEntryButton(
            label = SECRETARY_ENTRY_LABEL,
            keyHint = "F9",
            onClick = onOpenSecretaryPanel,
            enabled = entriesEnabled,
            tag = SECRETARY_ENTRY_BUTTON_TAG,
        )
    }
}

/**
 * Дата и день недели: один текстовый узел со строкой «1.1.2000, Суббота», как прежде;
 * дата рисуется моноширинным шрифтом общей темы, день недели — цветом акцента в будни
 * и янтарным цветом выходного в субботу и воскресенье: в оригинале день недели выходного
 * печатается цветом выходных (`docs/original/6_technical_constraints.md` §2.4.13).
 */
private fun partyDateText(date: LocalDate, weekday: String, accentColor: Color, weekendColor: Color) =
    buildAnnotatedString {
        append(formatDate(date))
        append(", ")
        withStyle(SpanStyle(color = if (isWeekend(date)) weekendColor else accentColor)) {
            append(weekday)
        }
    }

/** Суббота или воскресенье — цвет выходных. */
private fun isWeekend(date: LocalDate): Boolean =
    date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY

/** Доска: четыре панели сеткой; рабочая область с едва заметной координатной сеткой. */
@Composable
private fun BoardPanels(session: GameSession) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize().workspaceGrid()) {
        if (maxWidth >= 1000.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    FinanceBlock(player = session.player, bank = session.bank, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(16.dp))
                    AssetsBlock(estate = session.estate, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    PricesBlock(world = session.world, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(16.dp))
                    EconomyBlock(
                        world = session.world,
                        notability = session.player.notability,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FinanceBlock(player = session.player, bank = session.bank)
                AssetsBlock(estate = session.estate)
                PricesBlock(world = session.world)
                EconomyBlock(world = session.world, notability = session.player.notability)
            }
        }
    }
}

/** Едва заметная координатная сетка рабочей области, как эффект «Координатная сетка» образца. */
private fun Modifier.workspaceGrid(): Modifier = drawBehind {
    val gridColor = Color(0.5f, 0.5f, 0.5f, alpha = 0.05f)
    val step = 24.dp.toPx()
    var y = 0f
    while (y <= size.height) {
        drawLine(color = gridColor, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
    var x = 0f
    while (x <= size.width) {
        drawLine(color = gridColor, start = Offset(x, 0f), end = Offset(x, size.height), strokeWidth = 1f)
        x += step
    }
}

/**
 * Финансы: баланс — поле паспорта игрока, суммы вкладов и кредитов — банковское
 * состояние снапшота ([BankState]) — подписи и формат прежние.
 */
@Composable
private fun FinanceBlock(player: Player, bank: BankState, modifier: Modifier = Modifier) {
    AppCard(
        modifier = modifier,
        title = BOARD_PANEL_ACCOUNT_TITLE.uppercase(),
        accentBar = true,
    ) {
        AppValueRow(StatusPanel.ON_ACCOUNT, formatAmount(player.balance), valueColor = commersantPalette().accent)
        AppValueRow(StatusPanel.OWED_TO_YOU, formatAmount(bank.depositsTotal))
        AppValueRow(StatusPanel.YOU_OWE, formatAmount(bank.loansTotal))
    }
}

/**
 * Активы: машина, дом, нефть, земля и стоимости — отдельное поле снапшота [Estate].
 * Наименования авто и дома берутся из контент-слоя по ключам актива; при отсутствии
 * ключа имени нет, стоимость равна 0.
 */
@Composable
private fun AssetsBlock(estate: Estate, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier, title = BOARD_PANEL_ASSETS_TITLE.uppercase(), accentBar = true) {
        AppValueRow(StatusPanel.CAR, assetRowValue(estateAssetRow(estate.car)))
        AppValueRow(StatusPanel.HOUSE, assetRowValue(estateAssetRow(estate.house)))
        AppValueRow(StatusPanel.OIL, formatAmount(estate.oil))
        AppValueRow(StatusPanel.LAND, formatAmount(estate.land))
    }
}

/** Наименование по ключу и стоимость актива; при отсутствии ключа только стоимость 0. */
private fun assetRowValue(row: EstateAssetRowState): String {
    val name = row.name ?: return row.value
    return "$name / ${row.value}"
}

/**
 * Цены активов: цена земли и мировая цена нефти — поля снапшота [World]; значений
 * верстка не вычисляет, обновления цен события месяца не читаются — единственный
 * источник значений снапшот.
 */
@Composable
private fun PricesBlock(world: World, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier, title = BOARD_PANEL_PRICES_TITLE.uppercase(), accentBar = true) {
        AppValueRow(StatusPanel.LAND_PRICE, formatAmount(world.landPrice))
        AppValueRow(StatusPanel.OIL_PRICE, formatAmount(world.globalOilPrice))
    }
}

/** Экономика: налоговые и процентные параметры, заметность — поля снапшота. */
@Composable
private fun EconomyBlock(world: World, notability: Double, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier, title = BOARD_PANEL_RATES_TITLE.uppercase(), accentBar = true) {
        AppValueRow(StatusPanel.HOUSE_PAYMENT, formatPercent(StatusPanel.fractionPercent(world.houseTaxMultiplier)))
        AppValueRow(StatusPanel.LAND_PAYMENT, formatPercent(StatusPanel.fractionPercent(world.landTaxMultiplier)))
        AppValueRow(StatusPanel.INCOME_TAX, formatPercent(StatusPanel.percentPoints(world.incomeTaxRate)))
        AppValueRow(
            StatusPanel.CREDIT_INTEREST,
            formatPercent(StatusPanel.percentPoints(world.creditInterest.toDouble()))
        )
        AppValueRow(StatusPanel.DEBT_INTEREST, formatPercent(StatusPanel.percentPoints(world.debtInterest.toDouble())))
        AppValueRow(StatusPanel.NOTABILITY, formatAmount(notability))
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
