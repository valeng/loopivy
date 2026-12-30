package io.github.valeng.loopivy

import android.content.Context
import android.os.Build
import io.github.valeng.loopivy.core.AppVersion
import io.github.valeng.loopivy.core.Release
import io.github.valeng.loopivy.core.ReleaseFile
import io.github.valeng.loopivy.core.versionOf as appVersionOf
import java.io.File

private const val ALL = 100

/** The part takes 35 MB and unpacks 70 MB, and the download and Android's copy of it need room for a while. */
private const val PART_NEEDS_BYTES = 140_000_000L

/** The [files] of a release to install. Without Loopivy itself, they are added to the one that is there. */
data class Install(val release: Release, val files: List<ReleaseFile>) {
    val sizeBytes: Long get() = files.sumOf { it.sizeBytes }

    /** Only the part for YouTube links. */
    val isPart: Boolean get() = release.app !in files
}

/** Finds and fetches what can be installed. Not for the main thread. */
internal class Installs(
    private val context: Context,
    private val installer: ApkInstaller,
    private val programs: () -> File?,
    private val freeBytes: () -> Long,
) {
    private val appFile = File(context.cacheDir, "update.apk")
    private val partFile = File(context.cacheDir, "youtube.apk")

    /** Null when the newest version is here. */
    fun newer(gitHub: ReleaseSite): Install? {
        val release = gitHub.latest()
        // Android removes the part when Loopivy comes without it.
        val part = if (programs() == null) null else release.part
        return if (context.isNews(release.version)) Install(release, listOfNotNull(release.app, part)) else null
    }

    fun partFor(installed: String, gitHub: ReleaseSite): Install {
        val release = appVersionOf(installed)?.let(gitHub::release)
        val part = release?.part ?: throw UpdateException(UpdateProblem.NO_PART)
        if (freeBytes() < PART_NEEDS_BYTES) throw UpdateException(UpdateProblem.NO_ROOM_FOR_PART)
        return Install(release, listOf(part))
    }

    /** Leaves nothing of ours behind: Android has its own copies when all is well. Returns its session. */
    fun fetch(install: Install, gitHub: ReleaseSite, onProgress: (Int) -> Unit): Int {
        val apks = install.files.associateWith { if (it == install.release.app) appFile else partFile }
        return try {
            installer.forget()
            download(apks, install.sizeBytes, gitHub, onProgress)
            handOver(install, apks.values.toList())
        } finally {
            apks.values.forEach(File::delete)
        }
    }

    private fun download(
        apks: Map<ReleaseFile, File>,
        size: Long,
        gitHub: ReleaseSite,
        onProgress: (Int) -> Unit,
    ) {
        var doneBytes = 0L
        for ((published, apk) in apks) {
            gitHub.download(published, apk) { percent ->
                onProgress(((doneBytes * ALL + published.sizeBytes * percent) / size).toInt())
            }
            doneBytes += published.sizeBytes
        }
    }

    /** Android itself compares the key of a part with that of the app it joins. It cannot be read here. */
    private fun handOver(install: Install, apks: List<File>): Int {
        if (install.isPart) return explainedByAndroid { installer.prepareToAdd(partFile) }
        if (!context.packageManager.isRelease(appFile, install.release.version)) {
            throw UpdateException(UpdateProblem.NOT_OURS)
        }
        return explainedByAndroid { installer.prepare(apks) }
    }
}

/** Whether [version] is newer than the one that is here. */
internal fun Context.isNews(version: AppVersion): Boolean {
    val installed = appVersionOf(versionOf(packageName).orEmpty())
    return installed == null || version > installed || resources.getBoolean(R.bool.update_offers_same_version)
}

/** The one for this TV's processor. */
private val Release.part: ReleaseFile? get() = youTubePart(Build.SUPPORTED_ABIS.first())
