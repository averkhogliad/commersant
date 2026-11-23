import commersant.buildlogic.DependencyCoordinate
import commersant.buildlogic.forbiddenCoordinates
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    id("commersant.kotlin-jvm")
    application
}

/**
 * Терминальное приложение не должно получать графический стек.
 *
 * Задача резолвит `runtimeClasspath` в lenient-режиме (несобираемые варианты не должны
 * ломать проверку) и падает, если в графе есть Compose UI или Skiko. Причина и способ
 * починки описаны в ADR 0005 (решение об изоляции терминального адаптера от графики).
 */
val verifyNoGraphicsClasspath by tasks.registering {
    group = "verification"
    description = "Проверяет отсутствие графического стека (Compose UI, Skiko) в runtimeClasspath."

    val runtimeClasspath = configurations.named("runtimeClasspath")
    dependsOn(runtimeClasspath)
    inputs.files(runtimeClasspath)

    doLast {
        val artifacts = runtimeClasspath.get()
            .incoming
            .artifactView { isLenient = true }
            .artifacts

        val coordinates = artifacts.artifacts.mapNotNull { artifact ->
            val id = artifact.id.componentIdentifier
            if (id is ModuleComponentIdentifier) {
                DependencyCoordinate(group = id.group, name = id.module, version = id.version)
            } else {
                null
            }
        }

        val forbidden = forbiddenCoordinates(coordinates)
        if (forbidden.isNotEmpty()) {
            throw GradleException(
                buildString {
                    append("Терминальное приложение получило графический стек: ")
                    append(forbidden.joinToString(separator = ", ") { it.toString() })
                    append(". Терминальный адаптер не должен зависеть от Compose UI и Skiko: ")
                    append("уберите графическую зависимость из `ui/tui`/`app/tui` ")
                    append("или согласуйте изменение ADR 0005 (решение 3).")
                },
            )
        }
    }
}

tasks.named("check") {
    dependsOn(verifyNoGraphicsClasspath)
}
