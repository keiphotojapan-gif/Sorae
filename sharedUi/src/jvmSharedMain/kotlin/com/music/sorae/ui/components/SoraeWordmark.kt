package com.music.sorae.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.unit.sp
import com.music.sorae.sharedui.resources.Res
import com.music.sorae.sharedui.resources.syne_variable
import org.jetbrains.compose.resources.Font

const val SORAE_WORDMARK = "sorae"

/** Official Syne variable font, wght=800. Body text is unchanged. */
@Composable
fun soraeWordmarkStyle(base: TextStyle): TextStyle = base.copy(
    fontFamily=FontFamily(Font(Res.font.syne_variable,FontWeight.ExtraBold)),
    fontWeight=FontWeight.ExtraBold, fontSynthesis=FontSynthesis.None, letterSpacing=0.sp,
)
