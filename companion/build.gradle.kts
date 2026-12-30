import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The page that a phone opens to add clips: a small web server, its web page and the QR code.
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
    namespace = "io.github.valeng.loopivy.companion"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    // The tests of the app use the fake website too.
    sourceSets.getByName("test").kotlin.srcDir("src/testShared/kotlin")
    lint.warningsAsErrors = true
}

dependencies {
    implementation(project(":core"))
    implementation(project(":phonelink"))
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
