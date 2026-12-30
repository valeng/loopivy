package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.DriveFolder
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.InputStream

/** The computers on the home network. The TV reads their shared folders by itself, for the phone page. */
interface HomeComputers {
    /** Those that it has opened before, then those that it [find]s: the address, and the name or the address again. */
    val listed: Map<String, String>

    /** Asks the home network who shares folders. Slow. */
    fun find()

    /**
     * What is in [folder] on a computer, or in the closest one that is there. An empty path is what the computer
     * shares. A new computer is remembered once it shows something. Slow.
     *
     * @throws ComputerException when the computer does not show it.
     */
    fun look(computer: String, folder: File): ComputerFolder

    /** @throws java.io.IOException also while reading, when the computer breaks off. */
    fun open(computer: String, video: File): InputStream

    /**
     * Adds a clip whose [video] stays on the [computer]. Slow.
     *
     * @throws java.io.IOException when this TV cannot play it as it is, or the computer went away.
     */
    fun play(computer: String, video: DriveVideo)

    /** For the next look. When the computer does not accept it, the one from before counts again. */
    fun signIn(computer: String, user: String, password: String)

    /** Ends a call that still waits, from any thread. It has to return at once. */
    fun stop(computer: String)
}

/** An open [folder]. A path starts with the name of the shared folder. */
class ComputerFolder(val folder: File, val content: DriveFolder)

/** Why a computer shows no folder or video. [text] says what to do, for the user. The TV shows it too. */
enum class ComputerProblem(val text: Int, val signInHelps: Boolean = false) {
    NO_ADDRESS(R.string.computer_problem_no_address),
    NO_ANSWER(R.string.computer_problem_no_answer),
    NOT_AT_HOME(R.string.computer_problem_not_at_home),
    SIGN_IN_NEEDED(R.string.computer_problem_sign_in_needed, signInHelps = true),
    WRONG_SIGN_IN(R.string.computer_problem_wrong_sign_in, signInHelps = true),
    NOT_ALLOWED(R.string.computer_problem_not_allowed, signInHelps = true),
    GONE(R.string.computer_problem_gone),
}

class ComputerException(val problem: ComputerProblem, cause: Throwable? = null) :
    ExplainedException(problem.text, "Computer: $problem", cause)
