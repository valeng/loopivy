package io.github.valeng.loopivy

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.net.HttpURLConnection
import java.net.URL

/** The address of the phone page, as the TV shows it. */
internal fun ComposeTestRule.pageAddress(): String = shown(Regex("""http://\S+/"""))

internal fun ComposeTestRule.codeToType(): String =
    shown(Regex("""^[A-Z2-9]{4} [A-Z2-9]{4}$""")).replace(" ", "")

/** Opens the page with the code that the TV shows. Returns the session, which later requests need. */
internal fun ComposeTestRule.connectPhone(): String {
    val connection = URL(pageAddress() + "session").openConnection() as HttpURLConnection
    connection.requestMethod = "POST"
    connection.setRequestProperty("X-Loopivy-Code", codeToType())
    val session = connection.inputStream.use { String(it.readBytes()) }
    waitForText(R.string.phone_connected)
    return session
}

private fun ComposeTestRule.shown(pattern: Regex): String {
    val matcher = SemanticsMatcher("shows $pattern") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { pattern.containsMatchIn(it.text) }
    }
    val text = onNode(matcher).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    return pattern.find(text)!!.value
}
