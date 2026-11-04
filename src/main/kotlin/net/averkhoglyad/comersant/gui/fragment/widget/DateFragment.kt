package net.averkhoglyad.comersant.gui.fragment.widget

import javafx.beans.property.SimpleObjectProperty
import javafx.geometry.Pos
import javafx.scene.paint.Color.DARKBLUE
import javafx.scene.paint.Color.RED
import net.averkhoglyad.comersant.gui.data.GameScope
import net.averkhoglyad.comersant.gui.fragment.Widgets
import net.averkhoglyad.comersant.gui.util.bind
import net.averkhoglyad.comersant.gui.util.convert
import tornadofx.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.*

private val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)

class DateFragment : Fragment() {

    private val dateProperty: SimpleObjectProperty<LocalDate>
        get() = (scope as GameScope).dateProperty

    override val root = vbox {
        addClass(Widgets.widgetPane)
        style {
            alignment = Pos.TOP_CENTER
        }

        label {
            textProperty().bind {
                dateProperty.convert { it.format(formatter) }
            }
        }
        label {
            textProperty().bind {
                dateProperty.convert {
                    it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).capitalize()
                }
            }
            textFillProperty().bind {
                dateProperty.convert {
                    if (it.dayOfWeek.isHoliday) RED else DARKBLUE
                }
            }
        }
    }
}

private val DayOfWeek.isHoliday
    get() = this == DayOfWeek.SUNDAY || this == DayOfWeek.SATURDAY
