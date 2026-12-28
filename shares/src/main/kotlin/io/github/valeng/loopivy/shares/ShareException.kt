package io.github.valeng.loopivy.shares

import java.io.IOException

/** Why a shared folder cannot be read. */
public enum class ShareProblem {
    /** Off, not on the home network, or it does not share folders in a way that Loopivy knows. */
    NO_ANSWER,

    /** An address on the internet. Loopivy opens shared folders on the home network only. */
    NOT_AT_HOME,

    /** Guests may not see it. */
    SIGN_IN_NEEDED,

    /** The user name or the password is not right. */
    WRONG_SIGN_IN,

    /** This user may not see it. */
    NOT_ALLOWED,

    /** The folder or the file is not there any more. */
    GONE,
}

public class ShareException(public val problem: ShareProblem, cause: Throwable? = null) :
    IOException("Shared folder: $problem", cause)
