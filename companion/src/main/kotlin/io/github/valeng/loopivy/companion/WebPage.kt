package io.github.valeng.loopivy.companion

import android.content.res.Resources
import android.text.TextUtils
import org.json.JSONObject

private const val SCRIPT = "text/javascript"
private const val PICTURE = "image/svg+xml"

/** What `page.html` loads, by name: the type and the file. */
private val PARTS = mapOf(
    "page.css" to ("text/css" to R.raw.page_style),
    "page.js" to (SCRIPT to R.raw.page_script),
    "time.js" to (SCRIPT to R.raw.time_script),
    "trim.js" to (SCRIPT to R.raw.trim_script),
    "excerpt.js" to (SCRIPT to R.raw.excerpt_script),
    "cipher.js" to (SCRIPT to R.raw.cipher_script),
    "network.js" to (SCRIPT to R.raw.network_script),
    "lists.js" to (SCRIPT to R.raw.lists_script),
    "playlists.js" to (SCRIPT to R.raw.playlists_script),
    "schedules.js" to (SCRIPT to R.raw.schedules_script),
    "mark.svg" to (PICTURE to R.raw.mark),
    "screen.svg" to (PICTURE to R.raw.screen),
)

/** The page that the phone sees. All of it comes from the TV, in the TV's language. */
internal class WebPage(resources: Resources, target: ClipTarget) {
    /** Made for the first phone that asks, which is never on the main thread. */
    private val files by lazy {
        val html = withTexts(resources, target)
        val parts = PARTS.mapValues { (_, part) -> resources.readRaw(part.second) }
        // Changes with every part. An open page compares it with its own, and loads again after an update of the TV.
        val version = hashOf(parts.values.fold(html.toByteArray(), ByteArray::plus))
        parts.map { (name, bytes) -> "GET /$name" to HttpResponse(OK, PARTS.getValue(name).first, bytes) }.toMap() +
            ("GET /" to HttpResponse(OK, "text/html", html.replace("{{version}}", version).toByteArray())) +
            ("GET /version" to jsonResponse(JSONObject.quote(version)))
    }

    /** Null for anything that is not part of the page itself. */
    fun answer(route: String): HttpResponse? = files[route]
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
    "looking" to R.string.page_looking,
    "notice_title" to R.string.page_notice_title,
    "notice_text" to R.string.page_notice_text,
    "notice_terms" to R.string.page_notice_terms,
    "notice_link" to R.string.page_notice_link,
    "notice_agree" to R.string.page_notice_agree,
    "notice_refuse" to R.string.page_notice_refuse,
    "part_title" to R.string.page_part_title,
    "part_text" to R.string.page_part_text,
    "versions_text" to R.string.page_versions_text,
    "versions_about" to R.string.page_versions_about,
    "excerpt_text" to R.string.page_excerpt_text,
    "excerpt_hint" to R.string.page_excerpt_hint,
    "still" to R.string.page_still,
    "versions_full" to R.string.page_versions_full,
    "versions_none" to R.string.page_versions_none,
    "versions_get" to R.string.page_versions_get,
    "versions_gone" to R.string.page_versions_gone,
    "guide_title" to R.string.page_guide_title,
    "guide_open" to R.string.page_guide_open,
    "guide_save" to R.string.page_guide_save,
    "guide_choose" to R.string.page_guide_choose,
    "guide_others" to R.string.page_guide_others,
    "guide_link" to R.string.page_guide_link,
    "close" to R.string.page_close,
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
    "storage_clips" to R.string.page_storage_clips,
    "storage_other" to R.string.page_storage_other,
    "storage_free" to R.string.page_storage_free,
    "on_tv_empty" to R.string.page_on_tv_empty,
    "wallpaper" to R.string.page_wallpaper,
    "scheduled" to R.string.page_scheduled,
    "unscheduled" to R.string.page_unscheduled,
    "onDrive" to R.string.page_on_drive,
    "driveAway" to R.string.page_drive_away,
    "onComputer" to R.string.page_on_computer,
    "computerAway" to R.string.page_computer_away,
    "onPhone" to R.string.page_on_phone,
    "phoneAway" to R.string.page_phone_away,
    "playlists" to R.string.page_playlists,
    "playlists_hint" to R.string.page_playlists_hint,
    "playlist_new" to R.string.page_playlist_new,
    "playlist_one" to R.string.page_playlist_one,
    "playlist_order" to R.string.page_playlist_order,
    "playlist_random" to R.string.page_playlist_random,
    "edit" to R.string.page_edit,
    "edit_named" to R.string.page_edit_named,
    "playlist_name" to R.string.page_playlist_name,
    "playlist_hint" to R.string.page_playlist_hint,
    "playlist_at_random" to R.string.page_playlist_at_random,
    "playlist_play" to R.string.page_playlist_play,
    "playlist_done" to R.string.page_playlist_done,
    "playlist_delete" to R.string.page_playlist_delete,
    "playlist_delete_question" to R.string.page_playlist_delete_question,
    "playlist_gone" to R.string.page_playlist_gone,
    "not_saved" to R.string.page_not_saved,
    "schedules" to R.string.page_schedules,
    "schedules_hint" to R.string.page_schedules_hint,
    "schedule_new" to R.string.page_schedule_new,
    "schedule" to R.string.page_schedule,
    "schedule_on" to R.string.page_schedule_on,
    "schedule_nothing" to R.string.page_schedule_nothing,
    "schedule_choose" to R.string.page_schedule_choose,
    "schedule_from" to R.string.page_schedule_from,
    "schedule_until" to R.string.page_schedule_until,
    "schedule_occasion" to R.string.page_schedule_occasion,
    "schedule_any" to R.string.page_schedule_any,
    "schedule_idle" to R.string.page_schedule_idle,
    "schedule_playing" to R.string.page_schedule_playing,
    "schedule_occasion_hint" to R.string.page_schedule_occasion_hint,
    "schedule_days" to R.string.page_schedule_days,
    "schedule_months" to R.string.page_schedule_months,
    "schedule_hint" to R.string.page_schedule_hint,
    "schedule_first" to R.string.page_schedule_first,
    "schedule_delete" to R.string.page_schedule_delete,
    "schedule_delete_question" to R.string.page_schedule_delete_question,
    "schedule_gone" to R.string.page_schedule_gone,
    "linked" to R.string.page_linked,
    "trim" to R.string.page_trim,
    "trim_named" to R.string.page_trim_named,
    "trim_length" to R.string.page_trim_length,
    "trimming" to R.string.page_trimming,
    "trim_stay" to R.string.page_trim_stay,
    "deleted" to R.string.page_deleted,
    "no_picture" to R.string.page_no_picture,
    "trim_start" to R.string.page_trim_start,
    "trim_end" to R.string.page_trim_end,
    "trim_start_earlier" to R.string.page_trim_start_earlier,
    "trim_start_later" to R.string.page_trim_start_later,
    "trim_end_earlier" to R.string.page_trim_end_earlier,
    "trim_end_later" to R.string.page_trim_end_later,
    "trim_mark" to R.string.page_trim_mark,
    "minutes" to R.string.page_minutes,
    "seconds" to R.string.page_seconds,
    "trim_save" to R.string.page_trim_save,
    "trim_back" to R.string.page_trim_back,
    "trim_hint" to R.string.page_trim_hint,
    "trim_exact" to R.string.page_trim_exact,
    "trim_exact_hint" to R.string.page_trim_exact_hint,
    "trim_exact_no" to R.string.page_trim_exact_no,
    "network" to R.string.page_network,
    "network_hint" to R.string.page_network_hint,
    "network_choose" to R.string.page_network_choose,
    "network_looking" to R.string.page_network_looking,
    "network_looking_more" to R.string.page_network_looking_more,
    "network_none" to R.string.page_network_none,
    "network_type" to R.string.page_network_type,
    "network_which" to R.string.page_network_which,
    "network_address" to R.string.page_network_address,
    "network_address_hint" to R.string.page_network_address_hint,
    "network_open" to R.string.page_network_open,
    "network_user" to R.string.page_network_user,
    "network_password" to R.string.page_network_password,
    "network_show" to R.string.page_network_show,
    "network_sign_in" to R.string.page_network_sign_in,
    "network_sign_in_hint" to R.string.page_network_sign_in_hint,
    "network_scan" to R.string.page_network_scan,
    "network_opening" to R.string.page_network_opening,
    "network_empty" to R.string.page_network_empty,
    "network_how" to R.string.page_network_how,
    "network_copy" to R.string.page_network_copy,
    "network_play" to R.string.page_network_play,
    "network_plays" to R.string.page_network_plays,
    "again" to R.string.page_again,
    "folders_title" to R.string.page_folders_title,
    "folders_text" to R.string.page_folders_text,
    "folders_share" to R.string.page_folders_share,
    "folders_private" to R.string.page_folders_private,
    "folders_sharing" to R.string.page_folders_sharing,
    "folders_firewall" to R.string.page_folders_firewall,
    "folders_link" to R.string.page_folders_link,
    "folders_vpn" to R.string.page_folders_vpn,
    "folders_password" to R.string.page_folders_password,
    "report" to R.string.page_report,
    "report_text" to R.string.page_report_text,
    "report_write" to R.string.page_report_write,
    "report_story" to R.string.page_report_story,
)

private fun withTexts(resources: Resources, target: ClipTarget): String {
    val bestVideo = target.bestVideo
    val best = if (bestVideo.isEmpty()) "" else resources.getString(R.string.page_best, bestVideo)
    val aboutTv = mapOf("best" to best, "facts" to target.facts)
    val texts = TEXTS.mapValues { (_, text) -> resources.getString(text) } + aboutTv
    return texts.entries.fold(String(resources.readRaw(R.raw.page))) { html, (name, text) ->
        html.replace("{{$name}}", TextUtils.htmlEncode(text))
    }
}

private fun Resources.readRaw(id: Int): ByteArray = openRawResource(id).use { it.readBytes() }
