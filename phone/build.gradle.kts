import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The optional app for the phone. It only shares the videos that the user chooses with Loopivy on the TV.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

android {
    namespace = "io.github.valeng.loopivy.phone"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        // Permanent. Changing it would end the link with every TV.
        applicationId = "io.github.valeng.loopivy.phone"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("loopivy.versionCode").get().toInt()
        versionName = "0.7.2"
    }

    signingConfigs {
        // The same as in the TV app, and only for the .debug app.
        getByName("debug") {
            storeFile = file("../app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Built like a release, so that a test on a phone runs what users get.
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "../app/proguard-debug.pro")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures.compose = true
    // The colours and the icon of the TV app.
    sourceSets.getByName("main").kotlin.srcDir("../app/src/both/kotlin")
    sourceSets.getByName("main").res.srcDir("../app/src/both/res")
    sourceSets.getByName("test").kotlin.srcDir("../app/src/testBoth/kotlin")
    testOptions.unitTests.isIncludeAndroidResources = true
    // Real video files.
    sourceSets.getByName("test").resources.srcDir("../media/src/test/resources")

    lint {
        warningsAsErrors = true
        checkDependencies = true
        // The same as in the TV app.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":core"))
    // Makes a version that plays of a video that the TV refuses.
    implementation(project(":media"))
    implementation(project(":phonelink"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.test.espresso)
}
