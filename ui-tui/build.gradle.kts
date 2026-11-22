plugins {
    id("commersant.kotlin-jvm")
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.mosaic.runtime)
    implementation(libs.compose.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.decompose)
    implementation(libs.decompose.compose)
}
