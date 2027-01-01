package com.music.sorae.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.jetbrains.compose.resources.painterResource
import com.music.sorae.sharedui.resources.Res
import com.music.sorae.sharedui.resources.sorae_wordmark

@Composable
fun SoraeBrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(Res.drawable.sorae_wordmark),
        contentDescription = "sorae",
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

/** Reference content reserves the old typography/layout without displaying it. */
@Composable
fun SoraeBrandLogoInSlot(
    modifier: Modifier = Modifier,
    reference: @Composable () -> Unit,
) {
    Box(modifier) {
        Box(Modifier.alpha(0f).clearAndSetSemantics { }) { reference() }
        SoraeBrandLogo(Modifier.matchParentSize())
    }
}
