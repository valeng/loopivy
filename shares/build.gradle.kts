import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared folders on the home network. Without Android classes, so that the tests can use a real file server.
plugins {
    alias(libs.plugins.kotlin.jvm)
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
    implementation(project(":core"))
    implementation(project(":phonelink"))
    implementation(libs.smbj)

    testImplementation(libs.junit)
}

tasks.test {
    // Without it, Java cannot give a test file a name with an umlaut.
    environment("LC_ALL", "C.UTF-8")
}
