package io.github.valeng.loopivy

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipTarget
import io.github.valeng.loopivy.companion.HomeComputers
import io.github.valeng.loopivy.companion.PhonePage
import io.github.valeng.loopivy.companion.PhonePageState
import io.github.valeng.loopivy.companion.YouTube
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress

/** The open phone page, in a form that Compose can watch. */
class PhoneSession(
    context: Context,
    address: InetAddress,
    clips: ClipTarget,
    youTube: YouTube,
    computers: HomeComputers,
) : Closeable {
    private var latest by mutableStateOf<PhonePageState?>(null)
    private val page = PhonePage(
        resources = context.resources,
        address = address,
        target = clips,
        memory = LinkedPhone(context),
        youTube = youTube,
        computers = computers,
        app = (context.applicationContext as LoopivyApp).loopPhone,
        onChange = { latest = it },
    )

    val state: PhonePageState get() = latest ?: page.state
    val url: String get() = page.url

    fun urlWith(code: String): String = page.urlWith(code)
    fun renewCode() = page.renewCode()
    fun cancelTransfer() = page.cancelTransfer()
    override fun close() = page.close()
}

/** Null without a home network, or when it goes away at this very moment. */
fun openPhoneSession(
    context: Context,
    address: InetAddress?,
    clips: ClipTarget,
    youTube: YouTube,
    computers: HomeComputers,
): PhoneSession? = try {
    address?.let { PhoneSession(context, it, clips, youTube, computers) }
} catch (_: IOException) {
    null
}
