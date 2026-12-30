package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.w3c.dom.Element

@RunWith(AndroidJUnit4::class)
class PermissionsTest {
    /** The owner approves each one. A library can bring more along without a word. */
    @Test
    fun `the app asks for nothing that was not approved`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val asked = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
            .filterNot { it.startsWith(app.packageName) } // AndroidX makes one for the app's own use.

        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_LOCAL_NETWORK",
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
                "android.permission.POST_NOTIFICATIONS",
            ),
            asked.toSet(),
        )
    }

    /** Android itself does not list these on a newer version, so the test reads the finished manifest. */
    @Test
    fun `older versions of Android are asked for one more, to read a USB drive`() {
        val build = Properties()
        javaClass.getResourceAsStream("/com/android/tools/test_config.properties")!!.use(build::load)
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(build.getProperty("android_merged_manifest")))
        val asked = manifest.getElementsByTagName("uses-permission").run { List(length) { item(it) as Element } }
        val onlyOlder = asked.filter { it.hasAttribute("android:maxSdkVersion") }

        assertEquals(
            mapOf("android.permission.READ_EXTERNAL_STORAGE" to "32"),
            onlyOlder.associate { it.getAttribute("android:name") to it.getAttribute("android:maxSdkVersion") },
        )
        assertEquals("other ways to ask", 0, manifest.getElementsByTagName("uses-permission-sdk-23").length)
    }
}
