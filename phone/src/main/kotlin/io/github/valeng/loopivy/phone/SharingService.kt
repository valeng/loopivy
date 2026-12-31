package io.github.valeng.loopivy.phone

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.valeng.loopivy.phonelink.PhoneServer
import io.github.valeng.loopivy.phonelink.SealKey
import java.io.IOException

private const val NOTICE_ID = 1

/** Android keeps the user's choices about it under this name. */
internal const val SHARING_CHANNEL = "sharing"
private const val STOP = "io.github.valeng.loopivy.phone.STOP"

/** Older versions of Android know no kinds. */
private val KIND =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE

/** Longer than a player waits between two parts, so that the phone does not fall asleep in between. */
private const val AWAKE_MILLIS = 20_000L

/** Lets the linked TV read the videos, also when the app is closed, until the user stops it. */
class SharingService : Service() {
    private val app get() = application as PhoneApp
    private val awake by lazy {
        checkNotNull(getSystemService<PowerManager>())
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "loopivy:sharing")
            .apply { setReferenceCounted(false) }
    }
    private var server: PhoneServer? = null
    private var announcement: Announcement? = null
    private var key: String? = null

    /** Null while nothing is shared. */
    internal val port: Int? get() = server?.port

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) app.choices.share(false)
        // Android wants this within seconds, also from a service that ends right away.
        ServiceCompat.startForeground(this, NOTICE_ID, sharingNotice(), KIND)

        val memory = app.choices.memory
        // Android throws at who announces himself without the permission. The screen asks, and then comes back here.
        val wanted = memory.key?.takeIf { memory.isOn && mayUseNetwork() }?.let(SealKey::of)
        if (wanted?.letters != key) {
            close()
            wanted?.let(::open)
        }
        if (server == null) stopSelf()
        return START_STICKY
    }

    private fun open(wanted: SealKey) = try {
        val opened = PhoneServer(wanted, app.shelf, ::onQuestion)
        server = opened
        announcement = Announcement(this, app.choices.memory.phone, opened.port)
        key = wanted.letters
    } catch (e: IOException) {
        // The switch on the screen has to tell the truth.
        Log.w("Loopivy", e)
        app.choices.share(false)
    }

    private fun onQuestion() {
        awake.acquire(AWAKE_MILLIS)
        app.askedAt = SystemClock.elapsedRealtime()
    }

    private fun close() {
        announcement?.close()
        announcement = null
        server?.close()
        server = null
        key = null
    }

    override fun onDestroy() {
        close()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }
}

/** Starts, changes or ends the sharing, as the app remembers it. Only while its screen shows, or after a restart. */
fun Context.updateSharing() = ContextCompat.startForegroundService(this, Intent(this, SharingService::class.java))

private fun Context.sharingNotice(): Notification {
    val channel = NotificationChannelCompat.Builder(SHARING_CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
        .setName(getString(R.string.sharing_channel))
    NotificationManagerCompat.from(this).createNotificationChannel(channel.build())

    val stop = Intent(this, SharingService::class.java).setAction(STOP)
    val onStop = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE)
    val open = Intent(this, MainActivity::class.java)
    val onPress = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)
    return NotificationCompat.Builder(this, SHARING_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(getString(R.string.sharing_on))
        .setContentText(getString(R.string.sharing_text))
        .addAction(0, getString(R.string.sharing_stop), onStop)
        .setContentIntent(onPress)
        .setOngoing(true)
        .build()
}

/** After a restart of the phone or an update of the app, sharing goes on when it was on. */
class SharesAgain : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val isNews = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (isNews && (context.applicationContext as PhoneApp).choices.memory.isOn) context.updateSharing()
    }
}
