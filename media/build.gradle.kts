import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// What this TV can play, and cutting clips.
plugins {
    alias(libs.plugins.android.library)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

android {
    namespace = "io.github.valeng.loopivy.media"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    lint.warningsAsErrors = true
}

dependencies {
    implementation(libs.media3.container)
    implementation(libs.media3.inspector)
    implementation(libs.media3.muxer)
    implementation(libs.media3.transformer)

    testImplementation(project(":core"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
