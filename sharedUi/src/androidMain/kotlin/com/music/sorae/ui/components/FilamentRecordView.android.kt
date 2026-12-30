package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.opengl.Matrix
import android.util.Log
import android.view.Choreographer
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
import com.google.android.filament.SwapChainFlags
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


/**
 * Render into a readable offscreen swap chain. Sorae's Liquid Glass records the
 * page into a Compose GraphicsLayer: a TextureView is not a reliable child of
 * that recorded layer. A completed, validated RGBA frame is therefore the
 * artwork itself, not a native view placed above it.
 *
 * One readback in flight per scene; static cards render only when dirty.
 * Readback resolution is bounded independently of the original texture.
 */
internal class FilamentRecordRenderer(
    private val onFrame: (Bitmap) -> Unit,
    private val onFailure: () -> Unit,
) : Choreographer.FrameCallback {
    private val shared = RecordEnginePool.acquire()
    private val engine = shared.engine
    private val scene = engine.createScene()
    private val renderer = engine.createRenderer()
    private val view = engine.createView()
    private val cameraEntity = shared.entities.create()
    private val camera = engine.createCamera(cameraEntity)
    private val light = shared.entities.create()
    private val loader = ResourceLoader(engine)
    private val handler = Handler(Looper.getMainLooper())
    private var chain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var prepared: PreparedRecord? = null
    private var diskEntity = 0
    private val readyEntities = HashSet<Int>()
    private val pop = IntArray(8)
    private var loaded = false
    private var disposed = false
    private var failed = false
    private var active = true
    private var scheduled = false
    private var dirty = true
    private var width = 0
    private var height = 0
    private var generation = 0
    private var flight = false
    private var flightStart = 0L
    private var loadStart = 0L
    private var frameNanos = 0L
    private var lastRead = 0L
    private var invalidFrames = 0
    private var synchronousRetry = false
    private var accepted = false
    private var pose = 0f
    private var angle = RecordSpec.YAW
    private var angularVelocity = 0f
    private var velocityKick = 0f
    private var lastPoseNanos = 0L
    private var selected = false
    private var extraction = 0f
    private var extractVelocity = 0f
    private val transform = FloatArray(16)
    private val diskTransform = FloatArray(16)
    private var quality = SpatialQuality.ULTRA

    init {
        scene.indirectLight = shared.indirect
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 1f, 1f)
            .direction(-.35f, -.65f, -1f).intensity(34000f).castShadows(false).build(engine, light)
        scene.addEntity(light)
        camera.setExposure(8f, 1f / 125f, 100f)
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
    }

    fun resize(w: Int, h: Int, q: SpatialQuality) {
        if (disposed || failed || w <= 0 || h <= 0) return
        val cap = when (q) {
            SpatialQuality.ULTRA -> 960
            SpatialQuality.BALANCED -> 640
            SpatialQuality.LIGHT -> 384
        }
        val factor = minOf(1f, cap.toFloat() / maxOf(w,h))
        val nw = (w * factor).toInt().coerceAtLeast(1)
        val nh = (h * factor).toInt().coerceAtLeast(1)
        if (nw == width && nh == height && q == quality) return
        try {
            generation++
            engine.flushAndWait()
            flight = false
            chain?.let { engine.destroySwapChain(it) }
            chain = null
            quality = q
            width = nw
            height = nh
            chain = engine.createSwapChain(nw, nh,
                SwapChainFlags.CONFIG_TRANSPARENT or SwapChainFlags.CONFIG_READABLE)
            view.viewport = Viewport(0, 0, nw, nh)
            view.antiAliasing = if (q == SpatialQuality.LIGHT) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
            view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
                enabled = q == SpatialQuality.ULTRA
                sampleCount = 4
            }
            dirty = true
            schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun setRecord(data: PreparedRecord) {
        if (disposed || failed || prepared === data) return
        prepared = data
        synchronousRetry = false
        accepted = false
        invalidFrames = 0
        load(false)
    }

    private fun load(sync: Boolean) {
        try {
            generation++
            engine.flushAndWait()
            flight = false
            clearAsset()
            val data = checkNotNull(prepared)
            val created = checkNotNull(shared.assets.createAsset(data.glb.duplicate().apply { rewind() }))
            asset = created
            diskEntity = created.getFirstEntityByName("VinylDisc")
            check(diskEntity != 0)
            loadStart = System.nanoTime()
            if (sync) {
                loader.loadResources(created)
                scene.addEntities(created.renderableEntities)
                loaded = true
            } else {
                check(loader.asyncBeginLoad(created))
            }
            created.releaseSourceData()
            dirty = true
            schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun setMotion(nextPose: Float, nextSelected: Boolean) {
        val next = nextPose.coerceIn(-1f,1f)
        if (next == pose && nextSelected == selected) return
        val now = System.nanoTime()
        if (next != pose) {
            val seconds = ((now - lastPoseNanos)/1e9f).coerceIn(.016f,.25f)
            velocityKick = ((next-pose)/seconds*2.5f).coerceIn(-RecordSpec.MAX_EXTRA_YAW, RecordSpec.MAX_EXTRA_YAW)
            lastPoseNanos = now
        }
        pose = next
        selected = nextSelected
        dirty = true
        schedule()
    }

    fun setActive(value: Boolean) {
        active = value
        if (value) { dirty = true; schedule() } else stop()
    }

    private fun clearAsset() {
        if (!loaded && asset != null) loader.asyncCancelLoad()
        asset?.let {
            scene.removeEntities(it.entities)
            shared.assets.destroyAsset(it)
        }
        loader.evictResourceData()
        readyEntities.clear()
        asset = null
        loaded = false
        diskEntity = 0
    }

    private fun fail(error: Throwable) {
        if (disposed || failed) return
        failed = true
        generation++
        stop()
        Log.w("SoraeSpatialRecord", "Offscreen Filament failed; retain the real artwork", error)
        onFailure()
    }

    private fun retryOrFail(reason: String) {
        if (synchronousRetry) {
            fail(IllegalStateException(reason))
            return
        }
        synchronousRetry = true
        invalidFrames = 0
        Log.w("SoraeSpatialRecord", "Retry texture upload: " + reason)
        load(true)
    }

    private fun schedule() {
        if (disposed || failed || !active || scheduled || chain == null || asset == null) return
        scheduled = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stop() {
        if (scheduled) Choreographer.getInstance().removeFrameCallback(this)
        scheduled = false
        frameNanos = 0L
    }

    private fun updateTransforms(current: FilamentAsset, now: Long): Boolean {
        val dt = if (frameNanos == 0L) .016f else ((now-frameNanos)/1e9f).coerceIn(.001f,.033f)
        frameNanos = now
        velocityKick *= exp(-dt*10f)
        val desired = recordYaw(pose) + velocityKick
        angularVelocity += (180f*(desired-angle)-2f*RecordSpec.DAMPING*sqrt(180f)*angularVelocity)*dt
        angle += angularVelocity*dt
        val target = if (selected) 1f else 0f
        extractVelocity += (115f*(target-extraction)-2f*.90f*sqrt(115f)*extractVelocity)*dt
        extraction = (extraction+extractVelocity*dt).coerceIn(0f,1f)
        if (abs(extraction-target)<.001f && abs(extractVelocity)<.015f) {
            extraction = target
            extractVelocity = 0f
        }
        Matrix.setIdentityM(transform,0)
        Matrix.rotateM(transform,0,angle,0f,1f,0f)
        Matrix.rotateM(transform,0,RecordSpec.PITCH,1f,0f,0f)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(current.root),transform)
        Matrix.setIdentityM(diskTransform,0)
        Matrix.translateM(diskTransform,0,recordDiscOffset(extraction),0f,0f)
        tm.setTransform(tm.getInstance(diskEntity),diskTransform)

        // Keep the emerging record entirely inside the viewport on narrow phones.
        // Move the camera center gently right and widen framing while it emerges.
        val aspect = width.toDouble()/height
        val cx = .19 * extraction
        val distance = (2.13 + .55 * extraction)/minOf(1.0,aspect)
        camera.setProjection(RecordSpec.FOV,aspect,.1,20.0,Camera.Fov.VERTICAL)
        camera.lookAt(cx,0.0,distance,cx,0.0,0.0,0.0,1.0,0.0)
        return abs(desired-angle)>.025f || abs(angularVelocity)>.025f ||
            abs(velocityKick)>.025f || extraction != target || abs(extractVelocity)>.015f
    }

    override fun doFrame(frameTimeNanos: Long) {
        scheduled = false
        if (disposed || failed || !active) return
        val swap = chain ?: return
        val current = asset ?: return
        try {
            if (!loaded) {
                loader.asyncUpdateLoad()
                var count = current.popRenderables(pop)
                while (count > 0) {
                    for (i in 0 until count) readyEntities.add(pop[i])
                    count = current.popRenderables(pop)
                }
                if (loader.asyncGetLoadProgress() < 1f || readyEntities.size < current.renderableEntities.size) {
                    if (System.nanoTime()-loadStart > 8_000_000_000L) retryOrFail("Texture loading timed out")
                    else schedule()
                    return
                }
                scene.addEntities(current.renderableEntities)
                loaded = true
                dirty = true
            }
            val moving = updateTransforms(current,frameTimeNanos)
            if (moving) dirty = true
            if (flight) {
                if (System.nanoTime()-flightStart > 3_000_000_000L) {
                    retryOrFail("Readback timed out")
                    return
                }
                // Drive the command stream until the asynchronous readback callback arrives.
                if (renderer.beginFrame(swap,frameTimeNanos)) {
                    renderer.render(view)
                    renderer.endFrame()
                    engine.flush()
                }
                schedule()
                return
            }
            val period = if (quality == SpatialQuality.LIGHT) 50_000_000L else 33_000_000L
            if ((dirty || !accepted) && frameTimeNanos-lastRead >= period) {
                if (renderer.beginFrame(swap,frameTimeNanos)) {
                    val w = width
                    val h = height
                    val ticket = generation
                    val bytes = ByteBuffer.allocateDirect(w*h*4).order(ByteOrder.nativeOrder())
                    val descriptor = Texture.PixelBufferDescriptor(bytes,Texture.Format.RGBA,Texture.Type.UBYTE,
                        1,0,0,0,handler,Runnable { finishFrame(ticket,w,h,bytes) })
                    flight = true
                    flightStart = System.nanoTime()
                    dirty = false
                    lastRead = frameTimeNanos
                    renderer.render(view)
                    renderer.readPixels(0,0,w,h,descriptor)
                    renderer.endFrame()
                    engine.flush()
                }
            }
            if (flight || moving || dirty || !accepted) schedule()
        } catch (e: Exception) { fail(e) }
    }

    private fun finishFrame(ticket: Int, w: Int, h: Int, bytes: ByteBuffer) {
        if (disposed || failed || ticket != generation) return
        flight = false
        if (!active) { dirty = true; return }
        try {
            val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            bytes.rewind()
            bitmap.copyPixelsFromBuffer(bytes)
            if (!accepted && !recordSignal(bitmap,frame=true).matchesArt(checkNotNull(prepared).signal)) {
                bitmap.recycle()
                invalidFrames++
                if (invalidFrames >= 3) retryOrFail("Rendered frame has no expected artwork detail")
                else { dirty = true; schedule() }
                return
            }
            accepted = true
            onFrame(bitmap)
            if (dirty) schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun release() {
        if (disposed) return
        disposed = true
        generation++
        stop()
        engine.flushAndWait()
        clearAsset()
        loader.destroy()
        chain?.let { engine.destroySwapChain(it) }
        chain = null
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
