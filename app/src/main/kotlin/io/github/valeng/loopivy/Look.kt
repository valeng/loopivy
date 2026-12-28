package io.github.valeng.loopivy

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The colours, sizes and shapes of Loopivy, taken from its icon. `page_style.css` has the same colours for the phone.
 *
 * White marks what the remote is on, and nothing else is as bright. Mint means "your wallpaper" or "done".
 */
object Look {
    /** The window has this colour too, in `themes.xml`, before Compose draws. */
    val Night = Color(0xFF0B1020)
    val Panel = Color(0xFF171F36)
    val Raised = Color(0xFF26304A)
    val Text = Color(0xFFF4F6FC)
    val Quiet = Color(0xFFC3CCE0)
    val Blue = Color(0xFF4C7BE0)
    val Teal = Color(0xFF51BDCD)
    val Mint = Color(0xFF8EEEC1)

    /** What is there, but is not yours, such as other apps in the storage bar. Also the line in the title. */
    val Dim = Quiet.copy(alpha = 0.4f)

    /** A thin line around something dark on the dark screen. */
    val Edge = Color.White.copy(alpha = 0.22f)

    val Title = TextStyle(color = Text, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
    val Header = TextStyle(color = Text, fontSize = 26.sp, lineHeight = 34.sp)
    val ClipName = TextStyle(color = Text, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
    val Question = TextStyle(color = Text, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val Body = TextStyle(color = Text, fontSize = 22.sp, lineHeight = 31.sp)
    val Hint = TextStyle(color = Quiet, fontSize = 18.sp, lineHeight = 26.sp)
    val Item = TextStyle(color = Text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val Label = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)

    val PictureShape = RoundedCornerShape(8.dp)
    val ButtonShape = RoundedCornerShape(12.dp)
    val PanelShape = RoundedCornerShape(16.dp)
}

/** From blue to mint, like the icon. [part] goes from 0 to 1. */
private fun loopColor(part: Float): Color {
    val place = part * 2
    return if (place < 1) lerp(Look.Blue, Look.Teal, place) else lerp(Look.Teal, Look.Mint, place - 1)
}

/** A row of small TV screens, as in the icon. The first [lit] of them are on. */
internal fun DrawScope.drawScreens(count: Int, lit: Int, gap: Float) {
    val screen = Size((size.width - gap * (count - 1)) / count, size.height)
    val corner = CornerRadius(size.height / 4)
    for (index in 0 until count) {
        val color = if (index < lit) loopColor(index / (count - 1f)) else Look.Raised
        drawRoundRect(color, Offset(index * (screen.width + gap), 0f), screen, corner)
    }
}
