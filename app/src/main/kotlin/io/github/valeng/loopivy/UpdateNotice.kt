package io.github.valeng.loopivy

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import io.github.valeng.loopivy.core.Release

private const val NOTICE_ID = 1

/** Android keeps the user's choices about it under this name. */
private const val CHANNEL = "new_versions"
private const val SHOW_UPDATE = "io.github.valeng.loopivy.SHOW_UPDATE"

/** Some TVs show only the first lines. */
private const val FIRST_POINTS = 2

/** Opens Loopivy on the update, and brings it to the front when it is open already. */
internal fun updateIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
    .setAction(SHOW_UPDATE)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal val Intent.opensUpdate: Boolean get() = action == SHOW_UPDATE

/** The notification about a new version. Without a sound, because someone may be watching a film. */
internal class UpdateNotice(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    val isAllowed: Boolean get() = manager.areNotificationsEnabled()

    /** False when Android does not let Loopivy show it. */
    fun show(news: Release): Boolean {
        if (!isAllowed) return false
        val channel = NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.daily_title))
            .setSound(null, null)
        manager.createNotificationChannel(channel.build())

        val points = news.news.take(MOST_POINTS).map { context.getString(R.string.update_news_point, it) }
        val inShort = news.news.take(FIRST_POINTS).joinToString(" ")
        val press = updateIntent(context)
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notice_title, news.version.toString()))
            .setContentText(inShort.ifEmpty { context.getString(R.string.notice_no_news) })
            .setStyle(NotificationCompat.BigTextStyle().bigText(points.joinToString("\n").ifEmpty { null }))
            .setContentIntent(
                PendingIntentCompat.getActivity(context, 0, press, PendingIntent.FLAG_UPDATE_CURRENT, false),
            )
            .setAutoCancel(true)
        context.getSystemService(NotificationManager::class.java).notify(NOTICE_ID, notice.build())
        return true
    }

    fun clear() = manager.cancel(NOTICE_ID)
}
