package io.github.valeng.loopivy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import io.github.valeng.loopivy.companion.openWebsite
import io.github.valeng.loopivy.core.Release
import io.github.valeng.loopivy.core.versionOf
import java.io.File
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the update is. Nothing moves on from [Idle], [Found] or [Failed] without the user. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState

    /** There is something to install. */
    sealed interface Ready : UpdateState {
        val release: Release
    }

    data class Found(override val release: Release) : Ready

    /** Android does not let Loopivy install apps. */
    data class NotAllowed(override val release: Release) : Ready
    data class Downloading(override val release: Release, val percent: Int) : Ready

    /** Android asks the user, or is about to. */
    data class Installing(override val release: Release, val session: Int) : Ready

    /** Only seen when Loopivy did not replace itself. */
    data class Installed(val release: Release) : UpdateState
    data class Failed(val problem: UpdateProblem) : UpdateState
}

/** The update inside the app: look, download, check, and let Android ask. For the main thread. */
class Updates(private val context: Context, private val open: (String) -> HttpURLConnection = ::openWebsite) {
    private val scope = MainScope()
    private val installer = ApkInstaller(context)
    private val file = File(context.cacheDir, "update.apk")
    private var job: Job? = null
    private var site: ReleaseSite? = null

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    val installedVersion: String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    fun check() = start(UpdateState.Checking) { gitHub ->
        val release = withContext(Dispatchers.IO) { gitHub.latest() }
        if (isNews(release)) UpdateState.Found(release) else UpdateState.UpToDate
    }

    fun install(release: Release) {
        if (!context.mayInstallApps()) {
            state = UpdateState.NotAllowed(release)
            return
        }
        start(UpdateState.Downloading(release, 0)) { gitHub ->
            val session = withContext(Dispatchers.IO) {
                fetch(gitHub, release) { launch(Dispatchers.Main) { state = UpdateState.Downloading(release, it) } }
            }
            UpdateState.Installing(release, session)
        }
    }

    /** Nothing was changed, so the update can be started again. */
    fun cancel() {
        val release = (state as? UpdateState.Ready)?.release
        stop()
        installer.forget()
        state = if (release == null) UpdateState.Idle else UpdateState.Found(release)
    }

    /** The user may come back from the settings. */
    fun onReturn() {
        val waiting = state as? UpdateState.NotAllowed ?: return
        if (context.mayInstallApps()) state = UpdateState.Found(waiting.release)
    }

    /** Answers about an update that was cancelled in the meantime are ignored. */
    fun onAnswer(answer: Intent) {
        val running = state as? UpdateState.Installing ?: return
        if (answer.session != running.session) return
        state = when (answer.installStatus) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> if (showsQuestion(answer)) running else NotInstalled
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Installed(running.release)
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Found(running.release)
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed(UpdateProblem.NO_ROOM)
            else -> NotInstalled
        }
    }

    private fun isNews(release: Release): Boolean {
        val installed = versionOf(installedVersion)
        return installed == null || release.version > installed ||
            context.resources.getBoolean(R.bool.update_offers_same_version)
    }

    private fun start(first: UpdateState, action: suspend CoroutineScope.(ReleaseSite) -> UpdateState) {
        val previous = job
        stop()
        state = first
        val gitHub = ReleaseSite(open)
        site = gitHub
        job = scope.launch {
            // It still uses the file until it has ended.
            previous?.join()
            val next = try {
                action(gitHub).also(::askAndroid)
            } catch (e: UpdateException) {
                UpdateState.Failed(e.problem)
            } finally {
                if (!isActive) installer.forget()
            }
            // Ending a download breaks it off with an error of its own, which is no news to the user.
            ensureActive()
            state = next
        }
    }

    private fun stop() {
        job?.cancel()
        site?.close()
    }

    private fun askAndroid(next: UpdateState) {
        if (next !is UpdateState.Installing) return
        // First, because the answer can come at once.
        state = next
        explainedByAndroid { installer.ask(next.session) }
    }

    /** Leaves nothing of ours behind: Android has its own copy when all is well. */
    private fun fetch(gitHub: ReleaseSite, release: Release, onProgress: (Int) -> Unit): Int = try {
        installer.forget()
        gitHub.download(release, file, onProgress)
        if (!context.packageManager.isRelease(file, release.version)) throw UpdateException(UpdateProblem.NOT_OURS)
        explainedByAndroid { installer.prepare(file) }
    } finally {
        file.delete()
    }

    /** The question is Android's own, made by the system for this one install. */
    private fun showsQuestion(answer: Intent): Boolean = try {
        val question = IntentCompat.getParcelableExtra(answer, Intent.EXTRA_INTENT, Intent::class.java)
        question?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } != null
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private val NotInstalled = UpdateState.Failed(UpdateProblem.NOT_INSTALLED)
