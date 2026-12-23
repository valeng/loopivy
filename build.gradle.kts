import dev.detekt.gradle.extensions.DetektExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.pitest) apply false
}

val ownModules = subprojects.filter { it.name != "projectivy-api" }

ownModules.forEach { module ->
    module.pluginManager.apply("dev.detekt")
    module.extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    }
}

val cpdTool = configurations.create("cpdTool")

dependencies {
    cpdTool.name(libs.pmd.cli)
    cpdTool.name(libs.pmd.kotlin)
}

tasks.register<JavaExec>("cpd") {
    group = "verification"
    description = "Fails when the same block of Kotlin appears twice in our own code."
    classpath = cpdTool
    mainClass = "net.sourceforge.pmd.cli.PmdCli"
    val sources = ownModules.map { it.file("src") }.filter { it.exists() }
    inputs.files(sources)
    args("cpd", "--language", "kotlin", "--minimum-tokens", "60")
    sources.forEach { args("--dir", it.path) }
}
