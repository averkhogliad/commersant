package net.averkhoglyad.comersant.gui

import net.averkhoglyad.chess.manager.gui.util.PicoDIContainer
import net.averkhoglyad.comersant.gui.fragment.Widgets
import net.averkhoglyad.comersant.gui.view.GameLayout
import org.picocontainer.DefaultPicoContainer
import tornadofx.*
import java.awt.SplashScreen

class CommersantApp : App(GameLayout::class, Widgets::class) {

//    private val workDir = Paths.get(System.getProperty("user.home"), ".commersant").also {
//        Files.createDirectories(it)
//    }

    init {
//        SLF4JBridgeHandler.removeHandlersForRootLogger()
//        SLF4JBridgeHandler.install()
//        addStageIcon(Image(resources.stream("/images/icon.png")))
//        GlyphFontRegistry.register(FontAwesome(resources.stream("/org/controlsfx/glyphfont/fontawesome-webfont.ttf")))
        FX.dicontainer = createDIContainer()
        SplashScreen.getSplashScreen()?.close()
    }

    private fun createDIContainer(): DIContainer {
        val pico = DefaultPicoContainer()
//        pico.addComponent(LichessIntegrationServiceImpl())
//        pico.addComponent(ProfilesRepositoryImpl(workDir.resolve("profiles")))
        return PicoDIContainer(pico)
    }

}
