package io.github.valeng.loopivy

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.R as PhonePageFiles
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LookTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()

    @Test
    fun `the TV and the phone page have the same colours`() {
        val style = app.resources.openRawResource(PhonePageFiles.raw.page_style).use { String(it.readBytes()) }
        val onPhone = Regex("""--(\w+): (#\w{6});""").findAll(style).map { it.destructured }
            .associate { (name, color) -> name to color }

        val onTv = mapOf(
            "night" to Look.Night,
            "panel" to Look.Panel,
            "raised" to Look.Raised,
            "text" to Look.Text,
            "quiet" to Look.Quiet,
            "blue" to Look.Blue,
            "teal" to Look.Teal,
            "mint" to Look.Mint,
        )
        assertEquals(onTv.mapValues { (_, color) -> color.toHex() }, onPhone)
    }

    @Test
    fun `the window has the colour of the screens before they are drawn`() {
        assertEquals(Look.Night.toArgb(), app.getColor(R.color.background))
    }

    private fun Color.toHex() = "#%06x".format(toArgb() and 0xFFFFFF)
}
