import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// TV screens and the wiring between modules.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

android {
    namespace = "io.github.valeng.loopivy"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        // Permanent. Changing it would orphan every installed library.
        applicationId = "io.github.valeng.loopivy"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("loopivy.versionCode").get().toInt()
        versionName = "0.7.2"
    }

    signingConfigs {
        // Shared on purpose, so a build from any session can update the last one on the TV.
        // It signs only the .debug app. The release key is never in this repository.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Built like a release, so TV tests run what users get, at the speed they get it.
            // Names stay readable for crash reports.
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-debug.pro")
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

    // Android then unpacks the programs in Loopivy, also those in its optional part for YouTube links, which cannot run
    // from inside an APK.
    packaging.jniLibs.useLegacyPackaging = true

    // Tables for signatures that shared folders never use. They would make the APK a quarter larger.
    packaging.resources.excludes += "org/bouncycastle/**.properties"

    buildFeatures.compose = true
    // What the phone app has too.
    sourceSets.getByName("main").kotlin.srcDir("src/both/kotlin")
    sourceSets.getByName("main").res.srcDir("src/both/res")
    sourceSets.getByName("test").kotlin.srcDir("src/testBoth/kotlin")
    testOptions.unitTests.isIncludeAndroidResources = true
    // Real video files.
    sourceSets.getByName("test").resources.srcDir("../media/src/test/resources")
    // The fake website.
    sourceSets.getByName("test").kotlin.srcDir("../companion/src/testShared/kotlin")
    // The fake phone.
    sourceSets.getByName("test").kotlin.srcDir("../phonelink/src/testShared/kotlin")
    sourceSets.getByName("test").resources.srcDir("../media/src/test/resources")

    lint {
        warningsAsErrors = true
        checkDependencies = true
        // These fail a build when someone else publishes a release, not when our code changes.
        // Pins are reviewed by hand, in their own commit.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":companion"))
    implementation(project(":core"))
    implementation(project(":media"))
    implementation(project(":phonelink"))
    implementation(project(":provider"))
    implementation(project(":shares"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.test.espresso)
}
