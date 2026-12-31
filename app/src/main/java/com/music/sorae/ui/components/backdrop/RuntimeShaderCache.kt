/*
 * AndroidLiquidGlass (Backdrop) 2.0.2, Kyant0, Apache-2.0.
 * Source snapshot: 28df770f7a7b4e5aec58b3a27e4e242c72739625 (uploaded AndroidLiquidGlass-kmp archive).
 * Package relocated for the existing Sorae integration.
 */
package com.music.sorae.ui.components.backdrop

import org.intellij.lang.annotations.Language

sealed interface RuntimeShaderCache {

    fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private val runtimeShaders = mutableMapOf<String, RuntimeShader>()

    override fun obtainRuntimeShader(key: String, string: String): RuntimeShader {
        return runtimeShaders.getOrPut(key) { RuntimeShader(string) }
    }

    fun clear() {
        runtimeShaders.clear()
    }
}
