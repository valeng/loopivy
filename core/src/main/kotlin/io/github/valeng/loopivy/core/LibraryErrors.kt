package io.github.valeng.loopivy.core

import java.io.IOException

/** The library file cannot be used. It is left exactly as it was, so no clip is lost. */
public class LibraryUnreadableException(public val reason: Reason, cause: Throwable? = null) :
    IOException("The library cannot be read: $reason", cause) {
    public enum class Reason {
        /** Written by a later Loopivy. Updating the app solves it. */
        NEWER_FORMAT,

        /** Not valid, or missing although there are clips. */
        DAMAGED,
    }
}

/** The clip does not fit. Nothing was removed to make room: that is the user's choice. */
public class NotEnoughSpaceException(public val neededBytes: Long, public val freeBytes: Long) :
    IOException("The clip needs $neededBytes bytes and $freeBytes are free")

/** The same for a USB drive. */
public class DriveFullException(public val neededBytes: Long, public val freeBytes: Long) :
    IOException("The video needs $neededBytes bytes and the drive has $freeBytes free")

/** The transfer was cut off, or sent something other than it announced. */
public class WrongSizeException(public val expectedBytes: Long, public val receivedBytes: Long) :
    IOException("Expected $expectedBytes bytes and received $receivedBytes")
