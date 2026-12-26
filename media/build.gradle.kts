import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// What this TV can play, and cutting clips: copied, or made anew with x264.
plugins {
    alias(libs.plugins.android.library)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

/** Builds x264 from `vendor/x264`, with the bridge to it. */
abstract class BuildX264 @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val script: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    /** The Android NDK, or a JDK for the tests. Its version stands for all that is in it. */
    @get:Internal
    abstract val kit: DirectoryProperty

    @get:Input
    abstract val kitVersion: Property<String>

    @get:Input
    abstract val abis: ListProperty<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        exec.exec {
            commandLine(listOf(script.get().asFile.path, output.get().asFile.path, kit.get().asFile.path) + abis.get())
        }
    }
}

tasks.withType<BuildX264>().configureEach {
    script = rootProject.file("scripts/build_x264.sh")
    sources.from(rootProject.file("vendor/x264"), "src/main/cpp")
}

val x264 = tasks.register<BuildX264>("buildX264") {
    kit = androidComponents.sdkComponents.ndkDirectory
    kitVersion = libs.versions.ndk
    abis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
}

val x264ForTests = tasks.register<BuildX264>("buildX264ForTests") {
    kit = file(System.getProperty("java.home"))
    kitVersion = System.getProperty("java.version")
    abis = listOf("host")
    output = layout.buildDirectory.dir("x264ForTests")
}

androidComponents.onVariants { it.sources.jniLibs?.addGeneratedSourceDirectory(x264, BuildX264::output) }

android {
    namespace = "io.github.valeng.loopivy.media"
    compileSdk = libs.versions.compileSdk.get().toInt()
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    // The tests run the real encoder.
    testOptions.unitTests.all { test ->
        test.inputs.dir(x264ForTests.flatMap { it.output })
        test.systemProperty("java.library.path", layout.buildDirectory.dir("x264ForTests/host").get().asFile.path)
    }
    lint.warningsAsErrors = true
}

dependencies {
    implementation(libs.media3.container)
    implementation(libs.media3.inspector)
    implementation(libs.media3.muxer)

    testImplementation(project(":core"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
