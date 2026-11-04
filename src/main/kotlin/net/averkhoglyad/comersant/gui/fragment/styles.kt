package net.averkhoglyad.comersant.gui.fragment

import tornadofx.*

class Widgets: Stylesheet() {

    companion object {
        val widgetPane: CssRule by cssclass()
    }

    init {
        widgetPane {
            fontSize = 16.px
            padding = box(15.px)
            backgroundColor = multi(c("DAE6F3"))
            backgroundRadius = multi(box(10.px))
        }
    }

}