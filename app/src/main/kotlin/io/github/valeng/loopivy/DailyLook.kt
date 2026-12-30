package io.github.valeng.loopivy

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.openWebsite
import io.github.valeng.loopivy.core.AppVersion
import io.github.valeng.loopivy.core.Release
import io.github.valeng.loopivy.core.versionOf
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val JOB_ID = 1
private const val HOUR_MILLIS = 60 * 60 * 1000L
private const val DAY_MILLIS = 24 * HOUR_MILLIS

/** Less than a day, so a TV that starts at about the same time every evening looks each time, but only once. */
private const val REST_MILLIS = 20 * HOUR_MILLIS

/** After a TV starts, its Wi-Fi can take a while. Android waits longer after each try. */
private const val RETRY_MILLIS = 10 * 60 * 1000L

private const val ANSWER = "daily"
private const val LOOKED_AT = "looked_at"
private const val WAITING = "waiting"
private const val TOLD = "told"

/**
 * Looks for a new version on GitHub once a day, and tells the user about each one once. Only after a yes: without it,
 * Loopivy asks GitHub for nothing by itself. For the main thread.
 */
class DailyLook(
    private val context: Context,
    private val open: (String) -> HttpURLConnection = ::openWebsite,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val memory = context.getSharedPreferences("daily_look", Context.MODE_PRIVATE)
    private val notice = UpdateNotice(context)

    /** Null until the user has answered. */
    var isOn: Boolean? by mutableStateOf(if (ANSWER in memory) memory.getBoolean(ANSWER, false) else null)
        private set

    /** The version that the user can update to, as far as Loopivy knows. */
    var waiting: AppVersion? by mutableStateOf(rememberedVersion())
        private set

    /** The user pressed the notification, and the screens have not gone to the update yet. */
    var isPressed: Boolean by mutableStateOf(false)

    /** Asked each time, because the user can change it in the settings of the TV. */
    val mayTell: Boolean get() = notice.isAllowed

    private fun rememberedVersion() =
        memory.getString(WAITING, null)?.let { versionOf(it) }?.takeIf(context::isNews)

    fun turn(on: Boolean) {
        memory.edit { putBoolean(ANSWER, on) }
        isOn = on
        plan()
    }

    /**
     * For each start of Loopivy. Android forgets the plan when the TV restarts, and Projectivy then starts Loopivy for
     * its wallpaper. A plan that is still there stays, because a new one would start the day over.
     */
    fun plan() {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (isOn != true) {
            jobs.cancel(JOB_ID)
        } else if (jobs.allPendingJobs.none { it.id == JOB_ID }) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, DailyLookJob::class.java))
                .setPeriodic(DAY_MILLIS)
                .setBackoffCriteria(RETRY_MILLIS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            jobs.schedule(job.build())
        }
    }

    /** Whether to try again soon, because GitHub gave no answer. */
    suspend fun look(): Boolean = isDue() && !getsAnswer()

    /** A clock that was wrong may have left a time that is still to come. Then it is due too. */
    private fun isDue() = isOn == true && now() - memory.getLong(LOOKED_AT, -DAY_MILLIS) !in 0..<REST_MILLIS

    private suspend fun getsAnswer(): Boolean {
        val newest = try {
            withContext(Dispatchers.IO) { ReleaseSite(open).latest() }
        } catch (_: UpdateException) {
            return false
        }
        val news = newest.takeIf { context.isNews(it.version) }
        remember(news)
        if (news != null && !wasTold(news) && notice.show(news)) rememberTold(news)
        return true
    }

    /** The user has looked in Loopivy, and [news] is what was there, or null for nothing. */
    fun userSaw(news: Release?) {
        remember(news)
        notice.clear()
        if (news != null) rememberTold(news)
    }

    private fun remember(news: Release?) {
        memory.edit {
            putLong(LOOKED_AT, now())
            putString(WAITING, news?.version?.toString())
        }
        waiting = news?.version
    }

    private fun wasTold(news: Release) = memory.getString(TOLD, null) == news.version.toString()

    private fun rememberTold(news: Release) = memory.edit { putString(TOLD, news.version.toString()) }
}

/** Android starts it once a day, when it suits the TV. */
class DailyLookJob : JobService() {
    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch { jobFinished(params, (application as LoopivyApp).dailyLook.look()) }
        return true
    }

    /** Android ends it early, and should start it again. */
    override fun onStopJob(params: JobParameters): Boolean = true

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
