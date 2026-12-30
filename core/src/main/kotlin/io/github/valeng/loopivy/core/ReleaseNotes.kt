package io.github.valeng.loopivy.core

/** `scripts/release.sh` writes it above the part of the changelog that is about this version. */
private const val NEWS_HEADING = "## What is new"
private const val POINT = "- "

/** Up to the first mark that ends a sentence, and not one inside a number or a name such as 0.5 or x264.c. */
private val FIRST_SENTENCE = Regex("""^.+?[.!?](?=\s|$)""")
private val LINK = Regex("""\[([^\]]*)]\((?:[^()]|\([^()]*\))*\)""")
private val MARKS = Regex("""\*\*|`""")

/** The first sentence of each point about what is new in the [notes] of a release, without Markdown. */
internal fun newsIn(notes: String): List<String> {
    val points = mutableListOf<String>()
    var inPoint = false
    for (line in notes.lineSequence().dropWhile { it != NEWS_HEADING }.drop(1).takeWhile { !it.startsWith("## ") }) {
        if (line.startsWith(POINT)) {
            points += line.removePrefix(POINT)
        } else if (inPoint && line.startsWith(" ")) {
            points[points.lastIndex] += " " + line.trim()
        }
        inPoint = line.startsWith(POINT) || inPoint && line.startsWith(" ")
    }
    return points.map { point ->
        val text = point.replace(LINK, "$1").replace(MARKS, "")
        FIRST_SENTENCE.find(text)?.value ?: text
    }
}
