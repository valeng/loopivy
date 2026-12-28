package io.github.valeng.loopivy.shares

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import org.junit.rules.ExternalResource

private const val START_MILLIS = 15_000L
private const val LOOK_AGAIN_MILLIS = 50L

/**
 * A real file server on this computer: Samba, as most network drives and routers have it.
 * It shares "Films" with everyone and "Family" with [signIn] only. It has to be installed: the tests fail without it.
 */
class TestServer(private val settings: String = "", private val moreShares: String = "") : ExternalResource() {
    // Samba only knows people who have an account on the computer.
    val signIn = SignIn(System.getProperty("user.name"), "Sommar-26!ä")
    val port = ServerSocket(0).use { it.localPort }
    private val home: File = Files.createTempDirectory("samba").toFile()
    val films = File(home, "films").apply { mkdir() }
    val family = File(home, "family").apply { mkdir() }
    private val config = File(home, "smb.conf")
    private var running: Process? = null

    fun server(signIn: SignIn? = null) = FileServer(InetAddress.getLoopbackAddress().hostAddress, signIn, port)

    fun start() {
        running = ProcessBuilder("smbd", "--foreground", "--no-process-group", "--configfile=$config")
            .redirectErrorStream(true).redirectOutput(File(home, "output")).start()
        val end = System.currentTimeMillis() + START_MILLIS
        while (!answers()) {
            check(System.currentTimeMillis() < end) { "Samba did not start: ${File(home, "output").readText()}" }
            Thread.sleep(LOOK_AGAIN_MILLIS)
        }
    }

    fun stop() {
        val process = running ?: return
        (process.descendants().toList() + process.toHandle()).forEach(ProcessHandle::destroyForcibly)
        process.waitFor()
    }

    private fun answers() = try {
        Socket(InetAddress.getLoopbackAddress(), port).close()
        true
    } catch (_: IOException) {
        false
    }

    override fun before() {
        config.writeText(configText())
        check(File(home, "private").mkdir())
        // Guests are someone else on this computer.
        check(listOf(home, films, family).all { it.setReadable(true, false) && it.setExecutable(true, false) })
        val password = ProcessBuilder("smbpasswd", "-c", config.path, "-a", "-s", signIn.user).start()
        password.outputStream.bufferedWriter().use { it.write("${signIn.password}\n${signIn.password}\n") }
        check(password.waitFor() == 0) { password.errorStream.bufferedReader().readText() }
        start()
    }

    override fun after() {
        stop()
        home.deleteRecursively()
    }

    private fun configText() = """
        [global]
        smb ports = $port
        interfaces = lo
        bind interfaces only = yes
        map to guest = Bad User
        private dir = $home/private
        lock directory = $home/lock
        state directory = $home/state
        cache directory = $home/cache
        pid directory = $home/pid
        ncalrpc dir = $home/rpc
        log file = $home/log
        load printers = no
        disable spoolss = yes
        $settings
        [Films]
        path = $films
        guest ok = yes
        [Family]
        path = $family
        valid users = ${signIn.user}
        [Secret$]
        path = $films
        guest ok = yes
        $moreShares
    """.trimIndent()
}
