package com.music.sorae.ui.components

import android.content.Context
import android.opengl.Matrix
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** All native calls are serialized on the Android UI thread. One engine and
 * precompiled glTF material provider are shared by the visible scenes. */
private object RecordEnginePool {
    class Resources {
        val engine = Engine.create(Engine.Backend.OPENGL)
        val entities = EntityManager.get()
        val materials = UbershaderProvider(engine)
        val assets = AssetLoader(engine, materials, entities)
        val environment = neutralEnvironment(engine)
        val indirect = IndirectLight.Builder().reflections(environment)
            .irradiance(1, floatArrayOf(.65f, .65f, .65f))
            .intensity(26000f).build(engine)
        fun destroy() {
            assets.destroy()
            materials.destroyMaterials()
            materials.destroy()
            engine.destroyIndirectLight(indirect)
            engine.destroyTexture(environment)
            engine.destroy()
        }
    }
    private var resources: Resources? = null
    private var references = 0
    fun acquire(): Resources {
        val result = resources ?: run {
            Gltfio.init()
            Resources().also { resources = it }
        }
        references++
        return result
    }
    fun release() {
        references--
        if (references == 0) {
            resources?.destroy()
            resources = null
        }
    }

    /** A small, neutral procedural studio IBL, prefiltered by Filament.
     * It has no third-party image, network or license dependency. */
    private fun neutralEnvironment(engine: Engine): Texture {
        val side = 16
        val bytesPerFace = side * side * 3 * 4
        val data = ByteBuffer.allocateDirect(bytesPerFace * 6).order(ByteOrder.nativeOrder())
        for (face in 0..5) for (y in 0 until side) for (x in 0 until side) {
            val u = 2f * (x + .5f) / side - 1f
            val v = 2f * (y + .5f) / side - 1f
            val p = when (face) {
                0 -> floatArrayOf(1f, -v, -u)
                1 -> floatArrayOf(-1f, -v, u)
                2 -> floatArrayOf(u, 1f, v)
                3 -> floatArrayOf(u, -1f, -v)
                4 -> floatArrayOf(u, -v, 1f)
                else -> floatArrayOf(-u, -v, -1f)
            }
            val length = sqrt(p.sumOf { (it * it).toDouble() }).toFloat()
            val dot = (-.35f * p[0] + .75f * p[1] + .56f * p[2]) / length
            val l = .24f + .60f * exp(-7f * (1f - dot))
            repeat(3) { data.putFloat(l) }
        }
        data.flip()
        return Texture.Builder().width(side).height(side).levels(5)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.RGB16F)
            .build(engine).also {
                it.generatePrefilterMipmap(engine,
                    Texture.PixelBufferDescriptor(data, Texture.Format.RGB, Texture.Type.FLOAT),
                    IntArray(6) { index -> index * bytesPerFace }, Texture.PrefilterOptions())
            }
    }
}

internal class FilamentRecordView(
    context: Context,
    private val ready: (Boolean) -> Unit,
) : TextureView(context), Choreographer.FrameCallback {
    private val shared = RecordEnginePool.acquire()
    private val engine = shared.engine
    private val scene = engine.createScene()
    private val renderer = engine.createRenderer()
    private val view = engine.createView()
    private val cameraEntity = shared.entities.create()
    private val camera = engine.createCamera(cameraEntity)
    private val light = shared.entities.create()
    private val loader = ResourceLoader(engine)
    private val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var chain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var pending: ByteBuffer? = null
    private var loaded = false
    private var disposed = false
    private var failed = false
    private var scheduled = false
    private var presented = false
    private var frameNanos = 0L
    private var targetPose = 0f
    private var angle = RecordSpec.YAW
    private var angularVelocity = 0f
    private var velocityKick = 0f
    private var lastPoseNanos = 0L
    private var dirty = true
    private val transform = FloatArray(16)
    private var quality = SpatialQuality.ULTRA

    init {
        isOpaque = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        scene.indirectLight = shared.indirect
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 1f, 1f)
            .direction(-.35f, -.65f, -1f).intensity(24000f).castShadows(false).build(engine, light)
        scene.addEntity(light)
        camera.setExposure(10f, 1f / 125f, 100f)
        camera.lookAt(0.0, 0.0, 2.05, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
        helper.setOpaque(false)
        helper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                chain?.let { engine.destroySwapChain(it) }
                chain = engine.createSwapChain(surface, helper.swapChainFlags)
                dirty = true
                schedule()
            }
            override fun onDetachedFromSurface() {
                stop()
                chain?.let { engine.destroySwapChain(it) }
                engine.flushAndWait()
                chain = null
                presented = false
                if (!disposed) ready(false)
            }
            override fun onResized(width: Int, height: Int) {
                if (width <= 0 || height <= 0) return
                val aspect = width.toDouble() / height
                view.viewport = Viewport(0, 0, width, height)
                camera.setProjection(RecordSpec.FOV, aspect, .1, 20.0, Camera.Fov.VERTICAL)
                camera.lookAt(0.0, 0.0, 2.05 / minOf(1.0, aspect), 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
                dirty = true
                schedule()
            }
        }
        helper.attachTo(this)
    }

    fun setRecord(buffer: ByteBuffer, nextQuality: SpatialQuality) {
        if (disposed || failed) return
        if (pending === buffer) return
        pending = buffer
        quality = nextQuality
        presented = false
        ready(false)
        try {
            clearAsset()
            view.antiAliasing = if (quality == SpatialQuality.LIGHT) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
            view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
                enabled = quality == SpatialQuality.ULTRA
                sampleCount = 4
            }
            asset = shared.assets.createAsset(buffer.duplicate().apply { rewind() })
            val created = checkNotNull(asset)
            check(loader.asyncBeginLoad(created))
            created.releaseSourceData()
            dirty = true
            schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun setPose(pose: Float) {
        val next = pose.coerceIn(-1f, 1f)
        if (next == targetPose) return
        val now = System.nanoTime()
        val seconds = ((now - lastPoseNanos) / 1e9f).coerceIn(.016f, .25f)
        velocityKick = ((next - targetPose) / seconds * 2.5f)
            .coerceIn(-RecordSpec.MAX_EXTRA_YAW, RecordSpec.MAX_EXTRA_YAW)
        targetPose = next
        lastPoseNanos = now
        dirty = true
        schedule()
    }

    private fun clearAsset() {
        if (!loaded && asset != null) loader.asyncCancelLoad()
        asset?.let {
            scene.removeEntities(it.entities)
            shared.assets.destroyAsset(it)
        }
        loader.evictResourceData()
        asset = null
        loaded = false
    }

    private fun fail(error: Throwable) {
        failed = true
        stop()
        ready(false)
        Log.w("SoraeSpatialRecord", "Native artwork unavailable; using original cover", error)
    }

    private fun schedule() {
        if (disposed || failed || scheduled || !isAttachedToWindow || windowVisibility != VISIBLE ||
            visibility != VISIBLE || chain == null || asset == null) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stop() {
        if (scheduled) Choreographer.getInstance().removeFrameCallback(this)
        scheduled = false
        frameNanos = 0L
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        schedule()
    }
    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) schedule() else stop()
    }
    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) schedule() else stop()
    }

    override fun doFrame(frameTimeNanos: Long) {
        scheduled = false
        if (disposed || failed || windowVisibility != VISIBLE || !isAttachedToWindow) return
        val swap = chain ?: return
        val current = asset ?: return
        try {
            if (!loaded) {
                loader.asyncUpdateLoad()
                if (loader.asyncGetLoadProgress() < 1f) { schedule(); return }
                scene.addEntities(current.entities)
                loaded = true
                dirty = true
            }
            val dt = if (frameNanos == 0L) .016f else ((frameTimeNanos - frameNanos) / 1e9f).coerceIn(.001f, .033f)
            frameNanos = frameTimeNanos
            velocityKick *= exp(-dt * 10f)
            val desired = recordYaw(targetPose) + velocityKick
            val delta = desired - angle
            angularVelocity += (180f * delta - 2f * RecordSpec.DAMPING * sqrt(180f) * angularVelocity) * dt
            angle += angularVelocity * dt
            val moving = abs(delta) > .025f || abs(angularVelocity) > .025f || abs(velocityKick) > .025f
            if (moving || dirty || !presented) {
                Matrix.setIdentityM(transform, 0)
                Matrix.rotateM(transform, 0, angle, 0f, 1f, 0f)
                Matrix.rotateM(transform, 0, RecordSpec.PITCH, 1f, 0f, 0f)
                val tm = engine.transformManager
                tm.setTransform(tm.getInstance(current.root), transform)
                if (renderer.beginFrame(swap, frameTimeNanos)) {
                    renderer.render(view)
                    renderer.endFrame()
                    dirty = false
                    if (!presented) {
                        presented = true
                        ready(true)
                    }
                }
            }
            if (moving || dirty || !presented) schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun release() {
        if (disposed) return
        disposed = true
        stop()
        helper.detach()
        clearAsset()
        loader.destroy()
        scene.removeEntity(light)
        engine.destroyEntity(light)
        shared.entities.destroy(light)
        engine.destroyView(view)
        engine.destroyRenderer(renderer)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        shared.entities.destroy(cameraEntity)
        RecordEnginePool.release()
    }
}
