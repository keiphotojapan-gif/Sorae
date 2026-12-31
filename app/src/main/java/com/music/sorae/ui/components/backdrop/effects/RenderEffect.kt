/* Backdrop 2.0.2 / Kyant0 / Apache-2.0 / 28df770f7a7b4e5aec58b3a27e4e242c72739625 */
package com.music.sorae.ui.components.backdrop.effects

import androidx.compose.ui.graphics.RenderEffect
import com.music.sorae.ui.components.backdrop.BackdropEffectScope
import com.music.sorae.ui.components.backdrop.RuntimeShader
import com.music.sorae.ui.components.backdrop.internal.RuntimeShaderEffect
import com.music.sorae.ui.components.backdrop.internal.chain
import com.music.sorae.ui.components.backdrop.isRenderEffectSupported
import com.music.sorae.ui.components.backdrop.isRuntimeShaderSupported
import org.intellij.lang.annotations.Language
import kotlin.contracts.ExperimentalContracts

fun BackdropEffectScope.effect(effect: RenderEffect) {
    if (!isRenderEffectSupported()) return

    renderEffect = renderEffect.chain(effect)
}

@OptIn(ExperimentalContracts::class)
fun BackdropEffectScope.runtimeShaderEffect(
    key: String,
    @Language("AGSL") shaderString: String,
    uniformShaderName: String,
    block: RuntimeShader.() -> Unit
) {
    if (!isRuntimeShaderSupported()) return

    val effect =
        RuntimeShaderEffect(
            runtimeShader = obtainRuntimeShader(key, shaderString).apply(block),
            uniformShaderName = uniformShaderName
        )
    renderEffect = renderEffect.chain(effect)
}
