package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.phonelink.SealKey

/** Whether the linked phone app answers the TV. */
enum class PhoneState { NONE, HERE, AWAY, PHONE_TOO_OLD, TV_TOO_OLD }

/** The phone whose app lets the TV play videos from there. */
interface StreamingPhone {
    /** The name that Android knows the phone app by. */
    val id: String

    val state: PhoneState

    /** From now on the TV reads what the app at [host] shares. Another phone that was linked is forgotten. */
    fun link(key: SealKey, host: String)
}
