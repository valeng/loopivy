package io.github.valeng.loopivy.phone

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.valeng.loopivy.Look

/** The sizes of the phone page. Those in [Look] are for a sofa at three metres. */
internal object Letters {
    val Title = Look.Title.copy(fontSize = 24.sp, lineHeight = 30.sp)
    val Header = Look.Question.copy(fontSize = 20.sp, lineHeight = 26.sp)
    val Body = Look.Body.copy(fontSize = 17.sp, lineHeight = 25.sp)
    val Name = Body.copy(fontWeight = FontWeight.Medium)
    val Hint = Look.Hint.copy(fontSize = 15.sp, lineHeight = 22.sp)
}
