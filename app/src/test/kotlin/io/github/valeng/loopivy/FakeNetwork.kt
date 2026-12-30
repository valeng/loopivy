package io.github.valeng.loopivy

import androidx.test.core.app.ApplicationProvider
import io.github.valeng.loopivy.core.FolderEntry
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.shares.FoundComputer
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SharedFolders
import io.github.valeng.loopivy.shares.SignIn
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import org.junit.rules.TemporaryFolder

internal const val NAS = "nas.local"

/** One computer, at [NAS], that shares the folders in [disk]. "Family" needs a sign-in, and "Locked" stays shut. */
internal class FakeNetwork(private val disk: TemporaryFolder) {
    /** Who came, as "address user password". */
    val visits = CopyOnWriteArrayList<String>()

    /** What is wrong at an address. */
    var trouble: (String, SignIn?) -> ShareProblem? = { address, _ -> ShareProblem.NO_ANSWER.takeIf { address != NAS } }

    var beforeLook: () -> Unit = {}

    /** Before each part of a video that is read for its picture. */
    @Volatile var beforePart: (File) -> Unit = {}

    /** Who answers when the TV looks for computers. */
    @Volatile var neighbours: () -> List<FoundComputer> = { emptyList() }

    private val memory = ApplicationProvider.getApplicationContext<LoopivyApp>().getSharedPreferences("test", 0)
    val computers = Computers(memory, Vault { testKey(1) }, { neighbours() }) { address, signIn ->
        visits += listOfNotNull(address, signIn?.user, signIn?.password).joinToString(" ")
        FakeComputer(address, signIn)
    }

    /** How many computers have been closed. */
    @Volatile var closed = 0

    fun video(path: String) = File(disk.root, path).run {
        parentFile!!.mkdirs()
        writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(200_000))
    }

    private inner class FakeComputer(private val address: String, private val signIn: SignIn?) : SharedFolders {
        private val end = CountDownLatch(1)

        override fun entriesIn(folder: File): List<FolderEntry> {
            beforeLook()
            val problem = trouble(address, signIn) ?: when {
                folder.path == "Family" && signIn == null -> ShareProblem.SIGN_IN_NEEDED
                folder.path == "Locked" -> ShareProblem.NOT_ALLOWED
                else -> null
            }
            if (problem != null) throw ShareException(problem)
            val files = File(disk.root, folder.path).listFiles() ?: throw ShareException(ShareProblem.GONE)
            return files.map { FolderEntry(it.relativeTo(disk.root), it.isDirectory, it.length()) }
        }

        /** A video called "Stuck" waits until the computer is closed, and "Broken" breaks off. */
        override fun open(file: File): InputStream {
            val video = File(disk.root, file.path)
            if (video.name == "Stuck.mp4") end.await() else if (video.name != "Broken.mp4") return video.inputStream()
            throw ShareException(ShareProblem.NO_ANSWER)
        }

        override fun openAnywhere(file: File): SharedFile = object : SharedFile {
            private val video = trouble(address, signIn)?.let { throw ShareException(it) }
                ?: try {
                    RandomAccessFile(File(disk.root, file.path), "r")
                } catch (e: FileNotFoundException) {
                    throw ShareException(ShareProblem.GONE, e)
                }

            override val sizeBytes = video.length()
            override val changedAtMillis = File(disk.root, file.path).lastModified()

            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
                beforePart(file)
                video.seek(position)
                return video.read(buffer, offset, length)
            }

            override fun close() = video.close()
        }

        override fun close() {
            closed++
            end.countDown()
        }
    }
}

/** What a new start of Loopivy knows, on a TV without USB drives whose other videos come from [far]. */
internal fun clipsWith(app: LoopivyApp, far: FarVideos, onChange: () -> Unit = {}) = Clips(
    app,
    LibraryStore.open(File(app.filesDir, "library")),
    verify = {},
    withoutDolby = { null },
    elsewhere = Elsewhere(findDrives = { Drives(emptyList()) }, own = OwnFolders(app), far = far) {},
    onChange = onChange,
)
