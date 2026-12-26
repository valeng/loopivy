package io.github.valeng.loopivy

import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.RemakeException
import java.io.FileOutputStream
import java.util.concurrent.Semaphore

private const val MB = 1_000_000
internal const val STEPS = 10

/** Goes one step for each permit in [steps], and makes 1 MB. */
internal class FakeCut(override val sizeBytes: Long = 2L * MB) : Cut {
    val steps = Semaphore(0)
    var problem: RemakeException? = null

    @Volatile
    var ended = false

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = try {
        for (step in 1..STEPS) {
            steps.acquire()
            problem?.let { throw it }
            onProgress(sizeBytes * step / STEPS)
        }
        output.write(ByteArray(MB))
    } finally {
        ended = true
    }
}
