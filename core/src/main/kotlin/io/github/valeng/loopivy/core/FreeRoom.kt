package io.github.valeng.loopivy.core

/** Kept free, because a full TV misbehaves and Projectivy needs room too. */
private const val RESERVED_BYTES = 100L * 1024 * 1024

/** Files that leave as soon as a clip needs their room, so for the user they are free storage. */
public interface SpaceOnLoan {
    public val sizeBytes: Long

    /** Until so many [bytes] are really free. */
    public fun makeFree(bytes: Long)

    public companion object {
        public val NONE: SpaceOnLoan = object : SpaceOnLoan {
            override val sizeBytes get() = 0L

            override fun makeFree(bytes: Long) = Unit
        }
    }
}

/** The storage that clips can still take. Measured each time, because other apps fill the TV too. */
public class FreeRoom internal constructor(
    private val waiting: WaitingRoom,
    private val onLoan: SpaceOnLoan,
    usable: () -> Long,
) {
    private val freeBytes = { usable() + onLoan.sizeBytes }

    /** The largest clip that [make] has room for now. */
    public val bytes: Long get() = freeBytes() + waiting.sizeBytes - RESERVED_BYTES

    /**
     * Refused videos that wait go, the oldest first, until a clip of [bytes] fits.
     *
     * @throws NotEnoughSpaceException when it does not fit without them either. None go then.
     */
    public fun make(bytes: Long) {
        waiting.makeRoom(bytes + RESERVED_BYTES, freeBytes)
        check(bytes)
    }

    /** The same, but all that wait stay. */
    internal fun check(bytes: Long) {
        val needed = bytes + RESERVED_BYTES
        val free = freeBytes()
        if (needed > free) throw NotEnoughSpaceException(needed, free)
        onLoan.makeFree(needed)
    }
}
