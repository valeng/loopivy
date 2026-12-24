package io.github.valeng.loopivy.companion

import android.content.res.Resources
import android.text.TextUtils

/** The page that the phone sees. All of it comes from the TV, in the TV's language. */
internal class WebPage(resources: Resources) {
    val html = HttpResponse(OK, "text/html", withTexts(resources).toByteArray())
    val style = HttpResponse(OK, "text/css", resources.readRaw(R.raw.page_style))
    val script = HttpResponse(OK, "text/javascript", resources.readRaw(R.raw.page_script))
}

/** The names used as `{{name}}` in `page.html`. */
private val TEXTS = mapOf(
    "language" to R.string.page_language,
    "title" to R.string.page_title,
    "code_label" to R.string.page_code_label,
    "code_button" to R.string.page_code_button,
    "code_wrong" to R.string.page_code_wrong,
    "pick" to R.string.page_pick,
    "pick_hint" to R.string.page_pick_hint,
    "link_label" to R.string.page_link_label,
    "link_button" to R.string.page_link_button,
    "link_hint" to R.string.page_link_hint,
    "link_stay" to R.string.page_link_stay,
    "getting" to R.string.page_getting,
    "stay" to R.string.page_stay,
    "cancel" to R.string.page_cancel,
    "waiting" to R.string.page_waiting,
    "sending" to R.string.page_sending,
    "checking" to R.string.page_checking,
    "added" to R.string.page_added,
    "cancelled" to R.string.page_cancelled,
    "busy" to R.string.page_busy,
    "gone" to R.string.page_gone,
    "unlinked" to R.string.page_unlinked,
    "on_tv" to R.string.page_on_tv,
    "on_tv_empty" to R.string.page_on_tv_empty,
    "wallpaper" to R.string.page_wallpaper,
    "linked" to R.string.page_linked,
)

private fun withTexts(resources: Resources): String =
    TEXTS.entries.fold(String(resources.readRaw(R.raw.page))) { html, (name, text) ->
        html.replace("{{$name}}", TextUtils.htmlEncode(resources.getString(text)))
    }

private fun Resources.readRaw(id: Int): ByteArray = openRawResource(id).use { it.readBytes() }
