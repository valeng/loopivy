package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.core.computerAddressOf
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

internal const val UNREADABLE = 422

/** Like [UNREADABLE], when signing in as someone else can help. */
private const val SIGN_IN = 401

/**
 * Lets the phone choose a video on a computer at home, and copies it or lets it play from there. The phone names a
 * place as the computer and then the way there, such as `nas.local/Films/Alps.mp4`. [receive] adds a copy to the
 * library.
 */
internal class ComputerDesk(
    private val computers: HomeComputers,
    private val running: RunningTransfer,
    private val explain: (IOException) -> String,
    private val receive: (ClipSource) -> String?,
) {
    fun list(): HttpResponse = jsonResponse(
        JSONArray(computers.listed.map { (address, name) -> JSONObject().put("address", address).put("name", name) }),
    )

    /** The phone waits for it, and can go on in the meantime. */
    fun find(): HttpResponse {
        computers.find()
        return list()
    }

    /** The address in what the user [typed], as the start of a place. */
    fun address(typed: String): HttpResponse = explained {
        val address = computerAddressOf(typed) ?: throw ComputerException(ComputerProblem.NO_ADDRESS)
        HttpResponse(OK, body = address.toByteArray())
    }

    fun open(place: String): HttpResponse = explained {
        val computer = computerIn(place)
        val shown = look(computer, fileIn(place))
        jsonResponse(shown.toJson().put("path", listOf(computer, shown.folder.path).joinToString("/").trimEnd('/')))
    }

    private fun explained(answer: () -> HttpResponse): HttpResponse = try {
        answer()
    } catch (e: ComputerException) {
        HttpResponse(if (e.problem.signInHelps) SIGN_IN else UNREADABLE, body = explain(e).toByteArray())
    }

    /** Answers at once with an HTTP status. */
    fun copy(place: String): Int = take(place) { computer, video ->
        val change = computers.open(computer, video.file).use {
            receive(ClipSource(video.name, video.sizeBytes, checkedVideo(it, ::NotAVideoException)))
        }
        Transfer.Added(video.name, change)
    }

    /** The same, without a copy. */
    fun play(place: String): Int = take(place) { computer, video ->
        // Nothing has to arrive, so what is left is the check.
        running.show(Transfer.Receiving(video.name, ALL))
        computers.play(computer, video)
        Transfer.Linked(video.name, ClipSpot.COMPUTER)
    }

    private fun take(place: String, add: (computer: String, DriveVideo) -> Transfer): Int = running.start {
        val computer = computerIn(place)
        val file = fileIn(place)
        running.begin(Transfer.Receiving(clipNameOf(file.name), 0)) { computers.stop(computer) }
        thread(name = "computer-video", isDaemon = true) { running.end { add(computer, find(computer, file)) } }
    }

    /** The phone only gets what it can see too, and the size comes from the computer. */
    private fun find(computer: String, file: File): DriveVideo =
        look(computer, file.parentFile ?: File("")).content.videos.find { it.file == file }
            ?: throw ComputerException(ComputerProblem.GONE)

    /** The TV opens a computer that it does not know as a guest, or as the user who signs in on the phone. */
    private fun look(computer: String, folder: File): ComputerFolder {
        if (computerAddressOf(computer) != computer) throw ComputerException(ComputerProblem.GONE)
        return computers.look(computer, folder)
    }
}

private fun computerIn(place: String) = place.substringBefore('/')

private fun fileIn(place: String) = File(place.substringAfter('/', ""))

private fun ComputerFolder.toJson(): JSONObject {
    val videos = content.videos.map {
        JSONObject().put("file", it.file.name).put("name", it.name).put("bytes", it.sizeBytes)
    }
    return JSONObject().put("folders", JSONArray(content.folders.map(File::getName))).put("videos", JSONArray(videos))
}
