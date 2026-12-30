import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// What the TV and the optional phone app say to each other. Without Android classes, so that the tests can let them talk.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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

// The tests of the TV app talk to the same phone.
sourceSets.test { kotlin.srcDir("src/testShared/kotlin") }

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
