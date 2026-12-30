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
        val install: Install
    }

    data class Found(override val install: Install) : Ready

    /** Android does not let Loopivy install apps. */
    data class NotAllowed(override val install: Install) : Ready
    data class Downloading(override val install: Install, val percent: Int) : Ready

    /** Android asks the user, or is about to. */
    data class Installing(override val install: Install, val session: Int) : Ready

    /** Only seen when Loopivy did not replace itself. */
    data class Installed(val install: Install) : UpdateState
    data class Failed(val problem: UpdateProblem) : UpdateState
}

/**
 * The update inside the app: look, download, check, and let Android ask. The part for YouTube links goes the same way.
 * For the main thread.
 */
class Updates(
    private val context: Context,
    private val open: (String) -> HttpURLConnection = ::openWebsite,
    private val programs: () -> File? = context::youTubePrograms,
    private val freeBytes: () -> Long = context.filesDir::getUsableSpace,
    private val onLooked: (Release?) -> Unit = {},
) {
    private val scope = MainScope()
    private val installer = ApkInstaller(context)
    private val installs = Installs(context, installer, programs, freeBytes)
    private var job: Job? = null
    private var site: ReleaseSite? = null

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** It is about the part for YouTube links, not about an update. */
    var offersPart by mutableStateOf(false)
        private set

    val installedVersion: String = context.versionOf(context.packageName).orEmpty()

    fun check() = look(forPart = false)

    /** For the version that is installed: Android takes no other part. */
    fun offerPart() {
        if (!offersPart) look(forPart = true)
    }

    /** After a problem. */
    fun again() = look(offersPart)

    private fun look(forPart: Boolean) {
        offersPart = forPart
        start(UpdateState.Checking) { gitHub ->
            val found = withContext(Dispatchers.IO) {
                if (forPart) installs.partFor(installedVersion, gitHub) else installs.newer(gitHub)
            }
            if (!forPart) onLooked(found?.release)
            if (found == null) UpdateState.UpToDate else UpdateState.Found(found)
        }
    }

    /** The user is done with it. */
    fun leave() {
        cancel()
        offersPart = false
        state = UpdateState.Idle
    }

    fun install(install: Install) {
        if (!context.mayInstallApps()) {
            state = UpdateState.NotAllowed(install)
            return
        }
        start(UpdateState.Downloading(install, 0)) { gitHub ->
            val session = withContext(Dispatchers.IO) {
                installs.fetch(install, gitHub) { percent ->
                    launch(Dispatchers.Main) { state = UpdateState.Downloading(install, percent) }
                }
            }
            // First, because the answer can come at once.
            state = UpdateState.Installing(install, session)
            explainedByAndroid { installer.ask(session) }
            UpdateState.Installing(install, session)
        }
    }

    /** Nothing was changed, so the update can be started again. */
    fun cancel() {
        val install = (state as? UpdateState.Ready)?.install
        stop()
        installer.forget()
        state = if (install == null) UpdateState.Idle else UpdateState.Found(install)
    }

    /** The user may come back from the settings. */
    fun onReturn() {
        val waiting = state as? UpdateState.NotAllowed ?: return
        if (context.mayInstallApps()) state = UpdateState.Found(waiting.install)
    }

    /** Answers about an update that was cancelled in the meantime are ignored. */
    fun onAnswer(answer: Intent) {
        val running = state as? UpdateState.Installing ?: return
        if (answer.session != running.session) return
        state = when (answer.installStatus) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> if (context.showsQuestion(answer)) running else NotInstalled
            PackageInstaller.STATUS_SUCCESS -> UpdateState.Installed(running.install)
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Found(running.install)
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed(UpdateProblem.NO_ROOM)
            else -> NotInstalled
        }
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
                action(gitHub)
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
}

/** The question is Android's own, made by the system for this one install. */
private fun Context.showsQuestion(answer: Intent): Boolean = try {
    val question = IntentCompat.getParcelableExtra(answer, Intent.EXTRA_INTENT, Intent::class.java)
    question?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } != null
} catch (_: ActivityNotFoundException) {
    false
}

private val NotInstalled = UpdateState.Failed(UpdateProblem.NOT_INSTALLED)
