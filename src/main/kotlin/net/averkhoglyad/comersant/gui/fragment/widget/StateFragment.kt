package net.averkhoglyad.comersant.gui.fragment.widget

import javafx.beans.property.SimpleObjectProperty
import javafx.geometry.Pos
import net.averkhoglyad.comersant.core.data.State
import net.averkhoglyad.comersant.gui.data.GameScope
import net.averkhoglyad.comersant.gui.fragment.Widgets
import net.averkhoglyad.comersant.gui.util.selectLong
import tornadofx.*

class StateFragment : Fragment() {

    private val stateProperty: SimpleObjectProperty<State>
        get() = (scope as GameScope).stateProperty

    override val root = vbox {
        addClass(Widgets.widgetPane)
        style {
            alignment = Pos.BASELINE_CENTER
        }

        hbox {
            label("Текущий счёт")
            spacer()
            label(stateProperty.selectLong("accounts", "current"))
        }
        hbox {
            label("Кредиты")
            spacer()
            label(stateProperty.selectLong("accounts", "credit"))
        }
        hbox {
            label("Депозиты")
            spacer()
            label(stateProperty.selectLong("accounts", "deposit"))
        }

        hbox {
            label("Текущая прибыль")
            spacer()
            label(stateProperty.selectLong("profit"))
        }
        hbox {
            label("Налог на недвижимость")
            spacer()
            label(stateProperty.selectLong("estateTaxAmount"))
        }
        hbox {
            label("Налог на землю")
            spacer()
            label(stateProperty.selectLong("landTaxAmount"))
        }
    }

}