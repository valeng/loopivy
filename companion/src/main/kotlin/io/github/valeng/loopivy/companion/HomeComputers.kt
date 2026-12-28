package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.DriveFolder
import java.io.File
import java.io.InputStream

/** The computers on the home network that the TV knows. It reads their shared folders by itself, for the phone page. */
interface HomeComputers {
    /** Their addresses. */
    val known: List<String>

    /**
     * What is in [folder] on a [known] computer, or in the closest one that is there. An empty path is what the
     * computer shares. Slow.
     *
     * @throws ComputerException when the computer does not show it.
     */
    fun look(computer: String, folder: File): ComputerFolder

    /** @throws java.io.IOException also while reading, when the computer breaks off. */
    fun open(computer: String, video: File): InputStream

    /** Ends a call that still waits, from any thread. It has to return at once. */
    fun stop(computer: String)
}

/** An open [folder]. A path starts with the name of the shared folder. */
class ComputerFolder(val folder: File, val content: DriveFolder)

/** Why a computer shows no folder or video. [text] says what to do, for the user. The TV shows it too. */
enum class ComputerProblem(val text: Int) {
    NO_ANSWER(R.string.computer_problem_no_answer),
    NOT_AT_HOME(R.string.computer_problem_not_at_home),

    /** Only the TV can ask for the user name and the password. */
    SIGN_IN(R.string.computer_problem_sign_in),
    NOT_ALLOWED(R.string.computer_problem_not_allowed),
    GONE(R.string.computer_problem_gone),
}

class ComputerException(val problem: ComputerProblem, cause: Throwable? = null) :
    ExplainedException(problem.text, "Computer: $problem", cause)
