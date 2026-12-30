package io.github.valeng.loopivy.shares

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileBasicInformation
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as OpenFile
import io.github.valeng.loopivy.core.FolderEntry
import io.github.valeng.loopivy.core.isNearby
import java.io.Closeable
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

internal const val SMB_PORT = 445
private const val SILENCE_SECONDS = 20L
private val THIS_AND_PARENT = setOf(".", "..")

private val GONE = setOf(
    NtStatus.STATUS_BAD_NETWORK_NAME,
    NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
    NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
    NtStatus.STATUS_NO_SUCH_FILE,
)

/** Shared folders that are open to be read, until [close]. Every call is slow, and throws a [ShareException]. */
public interface SharedFolders : Closeable {
    /** The folders and files in [folder], in any order. In an empty path, what the computer shares. */
    public fun entriesIn(folder: File): List<FolderEntry>

    public fun open(file: File): InputStream

    /** For a few parts of [file], such as a picture from the middle of a video. */
    public fun openAnywhere(file: File): SharedFile

    /** Also ends a call or a stream that is still waiting for an answer. Talks to the network. */
    override fun close()
}

/** A file that can be read from any place in it. Every call is slow, and throws a [ShareException]. */
public interface SharedFile : Closeable {
    /** As it was when the file was opened. */
    public val sizeBytes: Long

    /** When somebody last changed it. Another one means that it is another video now. */
    public val changedAtMillis: Long

    /** Returns how many bytes arrived, which can be fewer than [length], or -1 at the end of the file. */
    public fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
}

/** Not a data class, so that the password cannot end up in a log. [user] can start with a domain: `HOME\anna`. */
public class SignIn(public val user: String, public val password: String)

/**
 * A computer on the home network that shares folders over SMB 2 or 3. It is only read, and every call is slow.
 * [address] is its name or its number. A path starts with the name of the shared folder.
 * Without [signIn], Loopivy comes as a guest.
 */
public class FileServer(private val address: String, signIn: SignIn?, private val port: Int = SMB_PORT) :
    SharedFolders {
    private val isGuest = signIn == null
    private val who = signIn?.run {
        AuthenticationContext(user.substringAfter('\\'), password.toCharArray(), user.substringBefore('\\', ""))
    } ?: AuthenticationContext.guest()
    private var encrypts = false
    private var client = clientFor(encrypts)
    private var session: Session? = null

    override fun entriesIn(folder: File): List<FolderEntry> = explained {
        if (folder.path.isEmpty()) {
            sharedFolderNames(signedIn()).map { FolderEntry(File(it), isFolder = true, sizeBytes = 0) }
        } else {
            shareOf(folder).list(folder.pathInShare).filterNot { it.fileName in THIS_AND_PARENT }
                .map { FolderEntry(File(folder, it.fileName), it.isFolder, it.endOfFile) }
        }
    }

    override fun open(file: File): InputStream = explained {
        val remote = remoteOf(file)
        RemoteStream(remote.inputStream, remote)
    }

    override fun openAnywhere(file: File): SharedFile = explained { RemoteFile(remoteOf(file)) }

    private fun remoteOf(file: File) = shareOf(file).openFile(
        file.pathInShare,
        setOf(AccessMask.GENERIC_READ),
        null,
        SMB2ShareAccess.ALL,
        SMB2CreateDisposition.FILE_OPEN,
        null,
    )

    override fun close(): Unit = client.close()

    private fun shareOf(path: File): DiskShare =
        signedIn().connectShare(path.steps.first()) as? DiskShare ?: throw ShareException(ShareProblem.GONE)

    /** One session for everything, until it breaks. */
    @Synchronized
    private fun signedIn(): Session = session?.takeIf { it.connection.isConnected } ?: signIn().also { session = it }

    private fun signIn(): Session = try {
        client.connect(numberOf(address), port).authenticate(who)
    } catch (e: SMBApiException) {
        client.close()
        if (encrypts || e.status != NtStatus.STATUS_ACCESS_DENIED) {
            throw ShareException(if (isGuest) ShareProblem.SIGN_IN_NEEDED else ShareProblem.WRONG_SIGN_IN, e)
        }
        // This server only talks to those who encrypt everything. That is slow, so it is not the first try.
        encrypts = true
        client = clientFor(encrypts)
        signIn()
    }

    private inline fun <T> explained(action: () -> T): T = try {
        action()
    } catch (e: ShareException) {
        throw e
    } catch (e: SMBApiException) {
        throw ShareException(problemOf(e.status), e)
    } catch (e: SMBRuntimeException) {
        throw noAnswer(e)
    } catch (e: IOException) {
        throw noAnswer(e)
    }

    private fun problemOf(status: NtStatus) = when {
        status in GONE -> ShareProblem.GONE
        status != NtStatus.STATUS_ACCESS_DENIED -> noAnswer(null).problem
        isGuest -> ShareProblem.SIGN_IN_NEEDED
        else -> ShareProblem.NOT_ALLOWED
    }

    /** The next call starts from the beginning. */
    @Synchronized
    private fun noAnswer(cause: Exception?): ShareException {
        client.close()
        session = null
        return ShareException(ShareProblem.NO_ANSWER, cause)
    }

    /** Closes [remote] as well, and explains what goes wrong halfway. */
    private inner class RemoteStream(input: InputStream, private val remote: Closeable) : FilterInputStream(input) {
        override fun read(): Int = explained { super.read() }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            explained { super.read(buffer, offset, length) }

        override fun close() = explained {
            super.close()
            remote.close()
        }
    }

    private inner class RemoteFile(private val remote: OpenFile) : SharedFile {
        override val sizeBytes = remote.getFileInformation(FileStandardInformation::class.java).endOfFile
        override val changedAtMillis =
            remote.getFileInformation(FileBasicInformation::class.java).lastWriteTime.toEpochMillis()

        override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
            explained { remote.read(buffer, position, offset, length) }

        override fun close() = explained { remote.close() }
    }
}

/** Looked up only once, so that nothing can change between this check and the connection. */
private fun numberOf(address: String): String =
    InetAddress.getAllByName(address).filter(::isNearby).minByOrNull { it !is Inet4Address }?.hostAddress
        ?: throw ShareException(ShareProblem.NOT_AT_HOME)

private fun clientFor(encrypts: Boolean) = SMBClient(
    SmbConfig.builder().withTimeout(SILENCE_SECONDS, TimeUnit.SECONDS).withEncryptData(encrypts)
        // Remembering folders between two looks needs Android 7.
        .withDirectoryLeasingEnabled(false).build(),
)

private val File.steps get() = invariantSeparatorsPath.split('/')

private val File.pathInShare get() = steps.drop(1).joinToString("\\")

private val FileIdBothDirectoryInformation.isFolder
    get() = fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L
