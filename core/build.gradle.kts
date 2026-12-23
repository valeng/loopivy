import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin: this module must never see an Android class.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.pitest)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

pitest {
    pitestVersion = libs.versions.pitest
    targetClasses = setOf("io.github.valeng.loopivy.core.*")
    avoidCallsTo = setOf("kotlin.jvm.internal")
    outputFormats = setOf("XML", "HTML")
    timestampedReports = false
    // An explained survivor needs a code change or an exclusion with its reason, not a lower bar.
    mutationThreshold = 100
}
