package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.core.computerAddressOf
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** For one computer to tell its name, and again for the TV to look it up. */
private const val NAME_MILLIS = 1_000

private const val LINE_END = "\r\n"

/**
 * A computer that says on the home network that it shares folders. [number] is its IP address. [address] is what to
 * remember: a name such as "nas.local" when the TV can look it up, because routers hand out other numbers now and then.
 */
public class FoundComputer(public val name: String, public val address: String, public val number: String)

/**
 * Finds computers on the home network that the TV is in with the address [home], and the phone. The phone, network
 * drives and Macs answer to mDNS, and Windows to WS-Discovery. [onProblem] hears why one of the two could not be asked.
 */
public class ComputerFinder internal constructor(
    private val home: () -> InetAddress?,
    private val onProblem: (IOException) -> Unit,
    private val neighbourhood: Neighbourhood,
) {
    public constructor(home: () -> InetAddress?, onProblem: (IOException) -> Unit) :
        this(home, onProblem, Neighbourhood())

    /** Slow: it waits until everyone had the time to answer. */
    public fun find(): List<FoundComputer> {
        val home = home() ?: return emptyList()
        val helpers = Executors.newCachedThreadPool { Thread(it, "find-computers").apply { isDaemon = true } }
        try {
            val drives = helpers.submit(Callable { drivesFrom(home) })
            val windows = helpers.submit(Callable { windowsFrom(home) })
            // The name of a drive is the one that the user gave it.
            val numbers = drives.get().map(Announced::number)
            val others = windows.get().filterKeys { it !in numbers }
            val found = drives.get().distinctBy(Announced::number).map { Callable { helpers.settle(it) } } +
                others.map { (number, computer) -> Callable { helpers.settle(announcedBy(number, computer)) } }
            return helpers.invokeAll(found).map(Future<FoundComputer>::get)
        } finally {
            helpers.shutdownNow()
        }
    }

    /** Where the phone app that calls itself [phone] listens now. Any phone app when that is null. Slow. */
    public fun findPhone(phone: String?): InetSocketAddress? {
        val home = home() ?: return null
        var found: InetSocketAddress? = null
        neighbourhood.ask(home, neighbourhood.drives, { PHONES_QUESTION }, onProblem) { packet ->
            val wanted = phonesIn(packet.data.copyOf(packet.length), packet.address)
                .find { it.port != null && (phone == null || it.name.equals(phone, ignoreCase = true)) }
            if (wanted?.port != null) found = InetSocketAddress(wanted.number, wanted.port)
        }
        return found
    }

    private fun drivesFrom(home: InetAddress): List<Announced> {
        val found = mutableListOf<Announced>()
        neighbourhood.ask(home, neighbourhood.drives, { DRIVES_QUESTION }, onProblem) { packet ->
            found += drivesIn(packet.data.copyOf(packet.length), packet.address)
        }
        return found
    }

    private fun windowsFrom(home: InetAddress): Map<InetAddress, WindowsComputer> {
        val found = mutableMapOf<InetAddress, WindowsComputer>()
        neighbourhood.ask(home, neighbourhood.windows, { windowsQuestion().toByteArray() }, onProblem) { packet ->
            val computer = windowsIn(String(packet.data, 0, packet.length, Charsets.UTF_8))
            if (computer != null && found[packet.address]?.door == null) {
                if (computer.door == null) say(doorQuestion(computer.id).toByteArray(), neighbourhood.windows)
                found[packet.address] = computer
            }
        }
        return found
    }

    /** A name is only worth remembering when it leads to the same computer. */
    private fun ExecutorService.settle(announced: Announced): FoundComputer {
        val number = announced.number.hostAddress.orEmpty()
        val host = announced.host?.lowercase()?.takeIf { computerAddressOf(it) == it }
        val numbers = submit(Callable { host?.let(neighbourhood.lookUp)?.asList().orEmpty() }).orNone()
        return FoundComputer(announced.name, if (announced.number in numbers) host ?: number else number, number)
    }

    private fun Future<List<InetAddress>>.orNone() = try {
        get(NAME_MILLIS.toLong(), TimeUnit.MILLISECONDS)
    } catch (_: TimeoutException) {
        emptyList()
    } catch (_: ExecutionException) {
        // Nobody knows the name.
        emptyList()
    }
}

/** Without a name, it goes by its number. */
private fun announcedBy(number: InetAddress, computer: WindowsComputer): Announced {
    val name = try {
        computer.door?.let { computerNameIn(nameAt(InetSocketAddress(number, it.port), it.path, computer.id)) }
    } catch (_: IOException) {
        // Its firewall can keep this door shut and still let the TV at the shared folders.
        null
    }
    return Announced(name ?: number.hostAddress.orEmpty(), name?.let { "$it.local" }, number, port = null)
}

/** Asks only the computer that answered, whatever address it gave. Android allows plain `http` only by hand. */
private fun nameAt(door: InetSocketAddress, path: String, id: String): String = Socket().use { socket ->
    socket.connect(door, NAME_MILLIS)
    socket.soTimeout = NAME_MILLIS
    val question = nameQuestion(id).toByteArray()
    val head = listOf(
        "POST $path HTTP/1.1",
        "Host: ${door.address.hostAddress}:${door.port}",
        "Content-Type: application/soap+xml",
        "Content-Length: ${question.size}",
        "Connection: close",
    ).joinToString("") { it + LINE_END }
    socket.getOutputStream().write((head + LINE_END).toByteArray() + question)
    socket.getInputStream().readFor(NAME_MILLIS)
}

/** What comes in time. The name is near the end of an answer of about 2 KB. */
private fun InputStream.readFor(millis: Int): String {
    val end = millisFromNow(millis)
    val answer = ByteArray(LARGEST_ANSWER)
    var size = 0
    while (size < answer.size && millisUntil(end) > 0) {
        val more = read(answer, size, answer.size - size)
        if (more < 0) break
        size += more
    }
    return String(answer, 0, size, Charsets.UTF_8)
}
