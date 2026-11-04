package net.averkhoglyad.comersant.gui.fragment.widget

import javafx.beans.property.SimpleObjectProperty
import javafx.geometry.Pos
import net.averkhoglyad.comersant.core.data.Rates
import net.averkhoglyad.comersant.core.data.Taxes
import net.averkhoglyad.comersant.gui.data.GameScope
import net.averkhoglyad.comersant.gui.fragment.Widgets
import net.averkhoglyad.comersant.gui.util.selectInteger
import tornadofx.*


class RatesFragment : Fragment() {

    private val taxesProperty: SimpleObjectProperty<Taxes>
        get() = (scope as GameScope).taxesProperty

    private val ratesProperty: SimpleObjectProperty<Rates>
        get() = (scope as GameScope).ratesProperty

    override val root = vbox {
        addClass(Widgets.widgetPane)
        style {
            alignment = Pos.BASELINE_CENTER
        }

        hbox {
            label("Процент по кредиту")
            spacer()
            label(ratesProperty.selectInteger("credit").asString())
        }
        hbox {
            label("Процент по депозиту")
            spacer()
            label(ratesProperty.selectInteger("deposit").asString())
        }
        hbox {
            label("Подоходный налог")
            spacer()
            label(taxesProperty.selectInteger("profitTax").asString())
        }
        hbox {
            label("ВС")
            spacer()
            label(ratesProperty.selectInteger("other").asString())
        }
    }

}