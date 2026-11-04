package net.averkhoglyad.comersant.gui.view

import javafx.geometry.Pos
import javafx.scene.control.ButtonType
import javafx.stage.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.channels.ticker
import kotlinx.coroutines.javafx.JavaFx
import kotlinx.coroutines.launch
import net.averkhoglyad.chess.manager.core.util.inc
import net.averkhoglyad.comersant.core.data.Accounts
import net.averkhoglyad.comersant.core.data.Rates
import net.averkhoglyad.comersant.core.data.State
import net.averkhoglyad.comersant.core.data.Taxes
import net.averkhoglyad.comersant.gui.data.GameScope
import net.averkhoglyad.comersant.gui.fragment.popup.*
import net.averkhoglyad.comersant.gui.fragment.widget.DateFragment
import net.averkhoglyad.comersant.gui.fragment.widget.RatesFragment
import net.averkhoglyad.comersant.gui.fragment.widget.StateFragment
import net.averkhoglyad.comersant.gui.util.consumeCloseRequest
import net.averkhoglyad.comersant.gui.util.requestClose
import tornadofx.*
import java.time.LocalDate

class GameLayout : View("КоммерсантЪ") {

    override val scope = GameScope().apply {
        date = LocalDate.now()
        rates = Rates(1, 2, 3)
        taxes = Taxes(10, 20, 30)
        state = State(Accounts(1000, 2000, 3000), 200, 300, 400)
    }

    private val dateFragment by fragment<DateFragment>(scope)
    private val ratesFragment by fragment<RatesFragment>(scope)
    private val stateFragment by fragment<StateFragment>(scope)

    override val root = borderpane {

        style {
            backgroundColor += c("336699")
        }

        top {
            toolbar {
                button("Банк") {
                    action {
                        openModal<Bank>()
                    }
                }
                button("Рынок") {
                    action {
                        openModal<Market>()
                    }
                }
                button("Биржа") {
                    action {
                        openModal<Stock>()
                    }
                }
                button("Хозяйство") {
                    action {
                        openModal<Assets>()
                    }
                }
                button("Секретарь") {
                    action {
                        openModal<Secretary>()
                    }
                }
                spacer()
                button("Выход") {
                    action {
                        primaryStage.requestClose()
                    }
                }
            }
        }
        center {
            gridpane {
                row {
                    vbox {
                        gridpaneColumnConstraints {
                            percentWidth = 50.0
                            alignment = Pos.TOP_CENTER
                        }
                        spacing = 25.0
                        paddingAll = 10.0
                        this += dateFragment
                        this += ratesFragment
                    }
                    vbox {
                        gridpaneColumnConstraints {
                            percentWidth = 50.0
                            alignment = Pos.TOP_CENTER
                        }
                        paddingAll = 10.0
                        this += stateFragment
                    }
                }
            }
        }
    }

    init {
        primaryStage.apply {
            minWidth = 900.0
            minHeight = 600.0
            consumeCloseRequest {
                scope.paused = true
                confirmation("Выйти?") {
                    if (it == ButtonType.OK) {
                        primaryStage.close()
                    } else {
                        scope.paused = false
                    }
                }
            }
        }
        GlobalScope.launch(Dispatchers.JavaFx) {
            ticker(2500, 2500).consumeEach {
                if (!scope.paused) {
                    scope.date++
                }
            }
        }
    }

    private inline fun <reified T : Fragment> openModal(vararg params: Pair<*, Any?>, noinline op: T.() -> Unit = {}) {
        openModal(params.toMap(), op)
    }

    private inline fun <reified T : Fragment> openModal(params: Map<*, Any?>? = null, noinline op: T.() -> Unit = {}) {
        scope.paused = true
        val modal: Stage = find(T::class, params, op).openModal()!!
        modal.consumeCloseRequest {
            modal.close()
            scope.paused = false
        }
    }

}
