package io.github.valeng.loopivy

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import androidx.core.app.PendingIntentCompat
import java.io.File
import java.io.IOException

/** Hands an APK to Android's own installer, which asks the user before it changes anything. */
internal class ApkInstaller(private val context: Context) {
    private val installer = context.packageManager.packageInstaller

    /** Gives Android its own copy of [apk]. Nothing shows until [ask]. */
    fun prepare(apk: File): Int {
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(RELEASE_ID)
        params.setSize(apk.length())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Never silent, although Android would allow it for an app that updates itself.
            params.setRequireUserAction(SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("loopivy.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
        }
        return id
    }

    /** Lets Android go on with the session [id]. Its answers come to [InstallAnswer]. */
    fun ask(id: Int) {
        val answer = Intent(context, InstallAnswer::class.java)
        // Android writes its answer into the intent. Naming the class keeps anyone else from receiving it.
        val receiver = PendingIntentCompat.getBroadcast(context, id, answer, PendingIntent.FLAG_UPDATE_CURRENT, true)
        installer.openSession(id).use { it.commit(checkNotNull(receiver).intentSender) }
    }

    /** Drops every copy that was not installed, also from an earlier start of the app. */
    fun forget() {
        for (session in installer.mySessions) {
            try {
                installer.abandonSession(session.sessionId)
            } catch (_: SecurityException) {
                // Android was done with it in the meantime.
            }
        }
    }
}

/** Android's answers about the update. Not exported, so no other app can send one. */
class InstallAnswer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        (context.applicationContext as LoopivyApp).updates.onAnswer(intent)
}

internal val Intent.session: Int get() = getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
internal val Intent.installStatus: Int
    get() = getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)

/** A refusal by Android, such as a rule of the TV against new apps, in the words of the updater. */
internal inline fun <T> explainedByAndroid(action: () -> T): T = try {
    action()
} catch (e: SecurityException) {
    throw UpdateException(UpdateProblem.NOT_INSTALLED, e)
} catch (e: UpdateException) {
    throw e
} catch (e: IOException) {
    throw UpdateException(UpdateProblem.NO_ROOM, e)
}
