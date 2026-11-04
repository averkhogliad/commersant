package net.averkhoglyad.comersant.gui.data

import javafx.beans.property.SimpleBooleanProperty
import javafx.beans.property.SimpleObjectProperty
import net.averkhoglyad.comersant.core.data.Rates
import net.averkhoglyad.comersant.core.data.State
import net.averkhoglyad.comersant.core.data.Taxes
import tornadofx.*
import java.time.LocalDate

class GameScope : Scope() {

    val pausedProperty = SimpleBooleanProperty(false)
    var paused by pausedProperty

    val dateProperty = SimpleObjectProperty<LocalDate>(LocalDate.MIN)
    var date: LocalDate by dateProperty

    val ratesProperty: SimpleObjectProperty<Rates> = SimpleObjectProperty(Rates())
    var rates: Rates by ratesProperty

    val taxesProperty: SimpleObjectProperty<Taxes> = SimpleObjectProperty(Taxes())
    var taxes: Taxes by taxesProperty

    val stateProperty: SimpleObjectProperty<State> = SimpleObjectProperty(State())
    var state: State by stateProperty

}