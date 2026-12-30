package io.github.valeng.loopivy

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import io.github.valeng.loopivy.core.Release
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE

private const val NOTICE_ID = 1

/** Android keeps the user's choices about it under this name. */
private const val CHANNEL = "new_versions"
private const val SHOW_UPDATE = "io.github.valeng.loopivy.SHOW_UPDATE"

/** Projectivy shows four lines of about 36 letters. */
private const val SHORT_LETTERS = 140

/** Whether the user gets to see the notification, and what to do about it. */
enum class Reach(@StringRes val text: Int) {
    SEEN(R.string.daily_on_detail),

    /** Android does not let Loopivy show any. */
    BLOCKED(R.string.daily_blocked),

    /** Projectivy may not read them. The home screen of Google TV leaves out those of most apps anyway. */
    UNREAD(R.string.daily_unread),
}

/** Opens Loopivy on the update, and brings it to the front when it is open already. */
internal fun updateIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    .setAction(SHOW_UPDATE)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal val Intent.opensUpdate: Boolean get() = action == SHOW_UPDATE

/** As many whole points as fit, and at least one. */
private fun inShort(points: List<String>): String? {
    val more = points.runningReduce { all, point -> "$all $point" }
    return more.lastOrNull { it.length <= SHORT_LETTERS } ?: points.firstOrNull()
}

/** The notification about a new version. Without a sound, because someone may be watching a film. */
internal class UpdateNotice(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    /** Asked each time, because the user can change it in the settings of the TV. */
    val reach: Reach
        get() = when {
            !manager.areNotificationsEnabled() -> Reach.BLOCKED
            PROJECTIVY_PACKAGE !in NotificationManagerCompat.getEnabledListenerPackages(context) -> Reach.UNREAD
            else -> Reach.SEEN
        }

    /** False when Android does not let Loopivy show it. */
    fun show(news: Release): Boolean {
        if (reach == Reach.BLOCKED) return false
        val channel = NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.daily_title))
            .setSound(null, null)
        manager.createNotificationChannel(channel.build())

        val points = news.news.take(MOST_POINTS).map { context.getString(R.string.update_news_point, it) }
        val press = updateIntent(context)
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notice_title, news.version.toString()))
            .setContentText(inShort(news.news) ?: context.getString(R.string.notice_no_news))
            .setStyle(NotificationCompat.BigTextStyle().bigText(points.joinToString("\n").ifEmpty { null }))
            .setContentIntent(
                PendingIntentCompat.getActivity(context, 0, press, PendingIntent.FLAG_UPDATE_CURRENT, false),
            )
            .setAutoCancel(true)
            // Android's sign for what belongs on a TV. Google TV leaves it out of its own list all the same.
            .extend(NotificationCompat.TvExtender())
        context.getSystemService(NotificationManager::class.java).notify(NOTICE_ID, notice.build())
        return true
    }

    fun clear() = manager.cancel(NOTICE_ID)
}
