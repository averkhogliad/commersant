plugins {
    id("commersant.kotlin-jvm")
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.compose)
}

// Имя каталога (`tui`) совпало бы с архивным именем приложения `:app:tui` в дистрибуции;
// задание явного имени снимает дубликат `tui/lib/tui.jar` (ADR 0006 §5).
base {
    archivesName = "commersant-ui-tui"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.mosaic.runtime)
    implementation(libs.compose.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.decompose)
}
