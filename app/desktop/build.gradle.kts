import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("commersant.kotlin-jvm")
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui:gui"))
    implementation(project(":ui:shared"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.decompose)
    implementation(libs.decompose.compose)
}

compose.desktop {
    application {
        mainClass = "net.averkhoglyad.commersant.app.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "commersant"
            packageVersion = "0.1.0"
        }
    }
}
