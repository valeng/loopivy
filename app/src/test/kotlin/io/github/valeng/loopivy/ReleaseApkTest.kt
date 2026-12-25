package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.versionOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseApkTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val apk = File(app.cacheDir, "any.apk")

    @Test
    fun `Loopivy with the release key is accepted`() = assertTrue(accepts(releaseInfo("0.2.0")))

    @Test
    fun `another app, version or signer is refused`() {
        val stranger = Signature(byteArrayOf(1, 2, 3))
        assertFalse(accepts(releaseInfo("0.2.0").apply { packageName = "$RELEASE_ID.debug" }))
        assertFalse(accepts(releaseInfo("0.1.0")))
        assertFalse(accepts(releaseInfo("0.2.0").signedBy(stranger)))
        assertFalse(accepts(releaseInfo("0.2.0").signedBy(releaseCertificate, stranger)))
        assertFalse(accepts(releaseInfo("0.2.0").signedBy()))
        assertFalse(accepts(releaseInfo("0.2.0").signedBy(null)))
    }

    @Test
    fun `a file that Android cannot read is refused`() =
        assertFalse(app.packageManager.isRelease(apk, versionOf("0.2.0")!!))

    @Test
    fun `the app and the release script know the same key`() {
        val script = File("../scripts/release.sh").readText()
        val certificate = Regex("""(?m)^CERTIFICATE=(\S+)$""").find(script)!!.groupValues[1]

        assertEquals(RELEASE_CERTIFICATE, certificate.replace(":", "").lowercase())
        assertTrue(script.contains("\nAPPLICATION_ID=$RELEASE_ID\n"))
    }

    private fun accepts(info: PackageInfo): Boolean {
        app.answerAbout(apk, info)
        return app.packageManager.isRelease(apk, versionOf("0.2.0")!!)
    }
}
