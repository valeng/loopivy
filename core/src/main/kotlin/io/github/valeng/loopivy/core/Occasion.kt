package io.github.valeng.loopivy.core

import java.util.Calendar
import kotlinx.serialization.Serializable

/** What has to happen on the TV for a schedule, besides its times. */
@Serializable
public enum class Occasion {
    ANY,

    /** Nobody has used the remote for a while. */
    IDLE,

    /** Music or a video plays. */
    PLAYING,

    /** The remote is on one of the apps of the schedule. */
    APP,
}

/** What the launcher has told us so far. Nothing happens until it says so. */
public data class Launcher(
    val isIdle: Boolean = false,
    val isPlaying: Boolean = false,
    /** The package name of the app that the remote is on. */
    val focusedApp: String? = null,
)

/** Everything that decides which schedule is on. */
public data class Moment(val time: Calendar, val launcher: Launcher = Launcher())

/** For anything but [Occasion.APP], which comes with [toggleApp]. */
public fun Schedule.on(occasion: Occasion): Schedule = copy(occasion = occasion, apps = emptySet())

/** Puts the app in, or takes it out. Without any app left, the schedule is for any occasion again. */
public fun Schedule.toggleApp(appId: String): Schedule {
    val chosen = apps.toggle(appId)
    return copy(occasion = if (chosen.isEmpty()) Occasion.ANY else Occasion.APP, apps = chosen)
}
