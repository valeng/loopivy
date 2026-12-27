import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

// The optional part of Loopivy that reads YouTube links: yt-dlp, and the Python and QuickJS it runs on. It is a split
// APK of the same app, one for each kind of processor. Loopivy builds and works without it.
plugins {
    alias(libs.plugins.android.application)
}

/** Sorts the programs by processor, and puts yt-dlp next to them as one zip that Python can read. */
abstract class CollectPrograms : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val packages: ConfigurableFileCollection

    @get:Input
    abstract val abis: ListProperty<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun collect() {
        val (python, wheels) = packages.files.partition { it.extension == "aar" }
        val folders = abis.get().map { output.dir(it).get().asFile.apply { mkdirs() } }
        ZipFile(python.single()).use { aar -> folders.forEach { copyPrograms(aar, it) } }
        // Android only unpacks files with such a name.
        val ytDlp = folders.first().resolve("libytdlp.zip.so")
        merge(wheels.sortedBy { it.name }, ytDlp)
        folders.drop(1).forEach { ytDlp.copyTo(it.resolve(ytDlp.name), overwrite = true) }
    }

    private fun copyPrograms(aar: ZipFile, folder: File) {
        for (name in listOf("libpython.so", "libpython.zip.so", "libqjs.so")) {
            val entry = checkNotNull(aar.getEntry("jni/${folder.name}/$name")) { "No $name for ${folder.name}" }
            aar.getInputStream(entry).use { input -> folder.resolve(name).outputStream().use(input::copyTo) }
        }
    }

    /** Always the same bytes for the same wheels. */
    private fun merge(wheels: List<File>, target: File) = ZipOutputStream(target.outputStream().buffered()).use { out ->
        for (wheel in wheels) {
            ZipFile(wheel).use { zip ->
                for (entry in zip.entries().asSequence().filter { !it.isDirectory && ".data/" !in it.name }) {
                    out.putNextEntry(ZipEntry(entry.name).apply { time = 0 })
                    zip.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
    }
}

val packages = configurations.create("packages") { isTransitive = false }

val programs = tasks.register<CollectPrograms>("collectPrograms") {
    packages.from(configurations.named("packages"))
    abis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
}

androidComponents.onVariants { it.sources.jniLibs?.addGeneratedSourceDirectory(programs, CollectPrograms::output) }

android {
    namespace = "io.github.valeng.loopivy.youtube"
    compileSdk = libs.versions.compileSdk.get().toInt()
    enableKotlin = false

    defaultConfig {
        // The same as in app: Android only joins parts with the same id, version code and key.
        applicationId = "io.github.valeng.loopivy"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("loopivy.versionCode").get().toInt()
    }

    signingConfigs {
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
            isDebuggable = false
        }
    }

    splits.abi {
        isEnable = true
        reset()
        include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        isUniversalApk = false
    }

    packaging.jniLibs {
        // Android runs programs only from the folder where it unpacks them.
        useLegacyPackaging = true
        // Built and stripped by others. The zips are no libraries at all.
        keepDebugSymbols += "**/*.so"
    }

    lint {
        warningsAsErrors = true
        // As in app.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    "packages"(variantOf(libs.youtubedl.android) { artifactType("aar") })
    "packages"(variantOf(libs.yt.dlp) { classifier("yt_dlp"); artifactType("whl") })
    "packages"(variantOf(libs.yt.dlp.ejs) { classifier("yt_dlp_ejs"); artifactType("whl") })
}
