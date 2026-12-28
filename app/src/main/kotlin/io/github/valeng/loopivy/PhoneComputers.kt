package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.ComputerException
import io.github.valeng.loopivy.companion.ComputerFolder
import io.github.valeng.loopivy.companion.ComputerProblem
import io.github.valeng.loopivy.companion.HomeComputers
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SignIn
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** The computers at home, for the phone page. Each stays open between two looks. [close] it with the page. */
class PhoneComputers(private val computers: Computers) : HomeComputers, Closeable {
    private val opened = ConcurrentHashMap<String, OpenedComputer>()

    override val listed: Map<String, String> get() = computers.listed

    override fun find() = computers.look()

    override fun look(computer: String, folder: File): ComputerFolder {
        val opened = at(computer)
        return try {
            opened.look(folder)
        } catch (e: ComputerException) {
            if (e.problem == ComputerProblem.WRONG_SIGN_IN) goBack(computer, opened)
            throw e
        }
    }

    override fun signIn(computer: String, user: String, password: String) {
        val before = opened[computer]
        before?.open?.stop()
        val asTyped = OpenComputer(computer, SignIn(user, password), computers)
        opened[computer] = OpenedComputer(asTyped, isTyped = true, before)
    }

    /** What the user typed was wrong. What the TV remembers can still be right. */
    private fun goBack(computer: String, refused: OpenedComputer) = when {
        !refused.isTyped -> Unit
        refused.before == null -> opened.remove(computer, refused)
        else -> opened.replace(computer, refused, refused.before)
    }

    override fun open(computer: String, video: File): InputStream = at(computer).open.source.open(video)

    override fun stop(computer: String) {
        opened[computer]?.open?.stop()
    }

    override fun close() = opened.keys.forEach(::stop)

    private fun at(address: String) =
        opened.getOrPut(address) { OpenedComputer(OpenComputer(address, typed = null, computers)) }
}

/** [isTyped] when the user signed in on the phone, and [before] is how it was open until then. */
private class OpenedComputer(
    val open: OpenComputer,
    val isTyped: Boolean = false,
    val before: OpenedComputer? = null,
) {
    /** Some computers lock the user out after a few wrong tries, and each look from the phone would be one. */
    private var refusesSignIn = false

    /** One at a time, so that a look that waits for a slow computer does not become many. */
    @Synchronized
    fun look(folder: File): ComputerFolder {
        if (refusesSignIn) throw ComputerException(ComputerProblem.WRONG_SIGN_IN)
        return try {
            open.enter(folder).run { ComputerFolder(this.folder, content) }
        } catch (e: ShareException) {
            refusesSignIn = e.problem == ShareProblem.WRONG_SIGN_IN
            throw ComputerException(problemFor(e.problem), e)
        }
    }
}

private fun problemFor(problem: ShareProblem) = when (problem) {
    ShareProblem.NO_ANSWER -> ComputerProblem.NO_ANSWER
    ShareProblem.NOT_AT_HOME -> ComputerProblem.NOT_AT_HOME
    ShareProblem.SIGN_IN_NEEDED -> ComputerProblem.SIGN_IN_NEEDED
    ShareProblem.WRONG_SIGN_IN -> ComputerProblem.WRONG_SIGN_IN
    ShareProblem.NOT_ALLOWED -> ComputerProblem.NOT_ALLOWED
    ShareProblem.GONE -> ComputerProblem.GONE
}
