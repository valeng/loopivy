package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.ComputerException
import io.github.valeng.loopivy.companion.ComputerFolder
import io.github.valeng.loopivy.companion.ComputerProblem
import io.github.valeng.loopivy.companion.HomeComputers
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** The computers that the TV knows, for the phone page. Each stays open between two looks. [close] it with the page. */
class PhoneComputers(private val computers: Computers) : HomeComputers, Closeable {
    private val opened = ConcurrentHashMap<String, KnownComputer>()

    override val known: List<String> get() = computers.known

    override fun look(computer: String, folder: File): ComputerFolder = at(computer).look(folder)

    override fun open(computer: String, video: File): InputStream = at(computer).open.source.open(video)

    override fun stop(computer: String) {
        opened[computer]?.open?.stop()
    }

    override fun close() = opened.keys.forEach(::stop)

    private fun at(address: String) = opened.getOrPut(address) { KnownComputer(OpenComputer(address, null, computers)) }
}

private class KnownComputer(val open: OpenComputer) {
    /** Some computers lock the user out after a few wrong tries, and each look from the phone would be one. */
    private var refusesSignIn = false

    /** One at a time, so that a look that waits for a slow computer does not become many. */
    @Synchronized
    fun look(folder: File): ComputerFolder {
        if (refusesSignIn) throw ComputerException(ComputerProblem.SIGN_IN)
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
    ShareProblem.SIGN_IN_NEEDED, ShareProblem.WRONG_SIGN_IN -> ComputerProblem.SIGN_IN
    ShareProblem.NOT_ALLOWED -> ComputerProblem.NOT_ALLOWED
    ShareProblem.GONE -> ComputerProblem.GONE
}
