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
    // Written by the serialization compiler plugin, not by us. The format samples test what it reads and writes.
    excludedClasses = setOf("*${'$'}${'$'}serializer")
    avoidCallsTo = setOf(
        "kotlin.jvm.internal",
        // Forcing data to the disk shows only when the power fails, which no test can do.
        "java.io.FileDescriptor",
        // The close in `use`. Without it a file handle leaks, and Java offers no way to see that.
        "kotlin.io.CloseableKt",
    )
    outputFormats = setOf("XML", "HTML")
    timestampedReports = false
    // An explained survivor needs a code change or an exclusion with its reason, not a lower bar.
    mutationThreshold = 100
}
