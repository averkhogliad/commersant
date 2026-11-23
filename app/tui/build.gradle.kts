plugins {
    id("commersant.tui-application")
}

dependencies {
    implementation(project(":ui:tui"))
}

application {
    mainClass = "net.averkhoglyad.commersant.app.tui.MainKt"
}
