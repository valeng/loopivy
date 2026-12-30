package io.github.valeng.loopivy.phone

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import androidx.core.content.getSystemService
import io.github.valeng.loopivy.phonelink.PHONE_SERVICE
import java.io.Closeable

/** Tells the home network where the [phone] with this id listens, for a TV that does not find it where it was. */
class Announcement(context: Context, phone: String, port: Int) : Closeable {
    private val network = checkNotNull(context.getSystemService<NsdManager>())

    /** Android throws when the app takes back what it has refused. */
    @Volatile
    private var isRefused = false

    private val listener = object : NsdManager.RegistrationListener {
        /** The TV still finds the phone where it was, as long as the router gives it the same address. */
        override fun onRegistrationFailed(service: NsdServiceInfo, error: Int) {
            isRefused = true
            Log.w("Loopivy", "The phone is not announced: $error")
        }

        override fun onServiceRegistered(service: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(service: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(service: NsdServiceInfo, error: Int) = Unit
    }

    init {
        val service = NsdServiceInfo().apply {
            serviceName = phone
            serviceType = PHONE_SERVICE
            setPort(port)
        }
        network.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    override fun close() {
        if (!isRefused) network.unregisterService(listener)
    }
}
