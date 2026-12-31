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
import com.google.android.filament.TextureSampler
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

/** All native calls are serialized on one dedicated GL looper. One engine and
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
        val side = 64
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
            val nx=p[0]/length;val ny=p[1]/length;val nz=p[2]/length
            // Narrow rectangular studio softboxes, dark negative fill and a
            // broad overhead source. HDR radiance, not an ambient grey wash.
            val strip=4.2f*exp(-180f*(nx+.58f)*(nx+.58f)-3f*(ny-.35f)*(ny-.35f))*nz.coerceAtLeast(0f)
            val rim=3.0f*exp(-150f*(nx-.72f)*(nx-.72f)-5f*(ny-.15f)*(ny-.15f))*nz.coerceAtLeast(0f)
            val l=.065f+1.8f*exp(-18f*(1f-dot))+strip+rim
            repeat(3) { data.putFloat(l) }
        }
        data.flip()
        return Texture.Builder().width(side).height(side).levels(7)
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
    private var onFrame: (Bitmap) -> Unit,
    private var onFailure: () -> Unit,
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
    private val handler = Handler(checkNotNull(Looper.myLooper()))
    private var chain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var prepared: PreparedRecord? = null
    private var diskEntity = 0
    private val readyEntities = HashSet<Int>()
    private val pop = IntArray(8)
    private var loaded = false
    private var disposed = false
    private var failed = false
    private var active = false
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
    private var extractionTarget = 0f
    private val transform = FloatArray(16)
    private val diskTransform = FloatArray(16)
    private val lidTransform = FloatArray(16)
    private var lidEntities = IntArray(0)
    private var format = SpatialMediaFormat.VINYL
    private var discTexture: Texture? = null
    private var discTextureSide = 0
    private var readBuffer: ByteBuffer? = null
    // Source buffers are only needed until validation/readback completes.
    fun discardCompletedPreparation() { if(!flight) prepared=null }

    fun callbacks(frame: (Bitmap)->Unit, failure: ()->Unit) { onFrame=frame;onFailure=failure }
    fun usable(): Boolean = !disposed && !failed

    init {
        scene.indirectLight = shared.indirect
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 1f, 1f)
            .direction(-.35f, -.65f, -1f).intensity(34000f).castShadows(true).shadowOptions(LightManager.ShadowOptions().apply { screenSpaceContactShadows = true }).build(engine, light)
        scene.addEntity(light)
        camera.setExposure(8f, 1f / 125f, 100f)
        view.scene = scene
        view.camera = camera
        view.setShadowingEnabled(true)
        view.setScreenSpaceRefractionEnabled(true)
        view.setAmbientOcclusionOptions(View.AmbientOcclusionOptions().apply { enabled = true })
        view.blendMode = View.BlendMode.TRANSLUCENT
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
    }

    fun resize(w: Int, h: Int, q: SpatialQuality) {
        if (disposed || failed || w <= 0 || h <= 0) return
        val factor = minOf(1f, CrystalSpec.MAX_TEXTURE.toFloat() / maxOf(w,h))
        val nw = (w * factor).toInt().coerceAtLeast(1)
        val nh = (h * factor).toInt().coerceAtLeast(1)
        if (nw == width && nh == height) return
        try {
            generation++
            engine.flushAndWait()
            flight = false
            chain?.let { engine.destroySwapChain(it) }
            chain = null
            readBuffer = null
            width = nw
            height = nh
            chain = engine.createSwapChain(nw, nh,
                SwapChainFlags.CONFIG_TRANSPARENT or SwapChainFlags.CONFIG_READABLE)
            view.viewport = Viewport(0, 0, nw, nh)
            view.antiAliasing = View.AntiAliasing.FXAA
            view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
                enabled = true
                sampleCount = 4
            }
            dirty = true
            schedule()
        } catch (e: Exception) { fail(e) }
    }

    fun setRecord(data: PreparedRecord) {
        if (disposed || failed || prepared === data) return
        val reusable=asset!=null && loaded && format==data.format
        prepared=data
        synchronousRetry=false;accepted=false;invalidFrames=0
        if (reusable) {
            try {
                generation++
                if(flight) {engine.flushAndWait();flight=false}
                uploadDisc(data)
                dirty=true;schedule()
            } catch(e: Exception){fail(e)}
        } else {
            format=data.format
            load(true)
        }
    }

    /** Same GLB asset for each subsequent artwork of the same format.
     * Upload RGBA directly, no PNG encode, no gLTF parsing for track changes. */
    private fun uploadDisc(data: PreparedRecord) {
        val manager=engine.renderableManager
        val instance=manager.getInstance(diskEntity)
        check(instance!=0)
        val material=manager.getMaterialInstanceAt(instance,0)
        check(material.material.hasParameter("baseColorMap"))
        val old=discTexture
        val texture=if(old!=null && discTextureSide==data.side)old else
            Texture.Builder().width(data.side).height(data.side).levels(0xff)
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.SRGB8_A8).build(engine)
        discTexture=texture;discTextureSide=data.side
        try {
            texture.setImage(engine,0,Texture.PixelBufferDescriptor(data.pixels.duplicate().apply{rewind()},
                Texture.Format.RGBA,Texture.Type.UBYTE))
            texture.generateMipmaps(engine)
            material.setParameter("baseColorMap",texture,TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
                TextureSampler.MagFilter.LINEAR,TextureSampler.WrapMode.CLAMP_TO_EDGE))
        } finally {
            if(old!=null && old!==texture)engine.destroyTexture(old)
        }
    }

    private fun load(sync: Boolean) {
        try {
            generation++
            // Native teardown/reload is serialized with any queued upload.
            engine.flushAndWait()
            flight=false
            clearAsset()
            val data=checkNotNull(prepared)
            val created=checkNotNull(shared.assets.createAsset(data.glb.duplicate().apply{rewind()}))
            asset=created
            diskEntity=created.getFirstEntityByName("VinylDisc")
            check(diskEntity!=0)
            lidEntities=listOf("CrystalLid","LidEdge","LidBack","LidMoldings").map{created.getFirstEntityByName(it)}.toIntArray()
            check(lidEntities.all{it!=0})
            // Only two small static material images. Synchronous resource load
            // avoids publishing an incomplete or grey native frame.
            loader.loadResources(created)
            scene.addEntities(created.renderableEntities)
            for(entity in created.renderableEntities) {
                val manager=engine.renderableManager
                val instance=manager.getInstance(entity)
                if(instance!=0) {
                    manager.setCastShadows(instance,entity==diskEntity || entity==created.getFirstEntityByName("BlackTray") || entity==created.getFirstEntityByName("TrayMoldings"))
                    manager.setReceiveShadows(instance,true)
                    manager.setScreenSpaceContactShadows(instance,true)
                }
            }
            loaded=true
            uploadDisc(data)
            created.releaseSourceData()
            dirty=true;schedule()
        } catch(e: Exception){fail(e)}
    }

    /** Requested snapshot uses the exact same pose as projected artwork. */
    fun setMotionImmediate(nextPose: Float,nextSelected: Boolean, progress: Float = if(nextSelected)1f else 0f) {
        pose=nextPose.coerceIn(-1f,1f);selected=nextSelected
        angle=recordYaw(pose);angularVelocity=0f;velocityKick=0f
        extraction=progress.coerceIn(0f,1f);extractionTarget=extraction;extractVelocity=0f
        dirty=true;frameNanos=0L;schedule()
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
        extractionTarget = if(selected)1f else 0f
        dirty = true
        schedule()
    }

    fun setActive(value: Boolean) {
        active = value
        if (value) { dirty = true; schedule() } else {
            stop()
            generation++
            if(flight) {engine.flushAndWait();flight=false}
        }
    }

    private fun clearAsset() {
        if (!loaded && asset != null) loader.asyncCancelLoad()
        asset?.let {
            scene.removeEntities(it.entities)
            shared.assets.destroyAsset(it)
        }
        discTexture?.let { engine.destroyTexture(it) }
        discTexture=null;discTextureSide=0
        loader.evictResourceData()
        readyEntities.clear()
        asset = null
        loaded = false
        diskEntity = 0
        lidEntities = IntArray(0)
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
        val target = extractionTarget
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
        val disc=CrystalDiscPose(format,extraction)
        Matrix.translateM(diskTransform,0,disc.center.x,disc.center.y,disc.center.z)
        Matrix.rotateM(diskTransform,0,disc.tiltY,0f,1f,0f)
        Matrix.rotateM(diskTransform,0,disc.tiltX,1f,0f,0f)
        tm.setTransform(tm.getInstance(diskEntity),diskTransform)
        val joint=CrystalHinge(format,extraction)
        Matrix.setIdentityM(lidTransform,0)
        Matrix.translateM(lidTransform,0,joint.pivot.x,joint.pivot.y,joint.pivot.z)
        Matrix.rotateM(lidTransform,0,joint.angle,0f,1f,0f)
        Matrix.translateM(lidTransform,0,-joint.pivot.x,-joint.pivot.y,-joint.pivot.z)
        for(entity in lidEntities)tm.setTransform(tm.getInstance(entity),lidTransform)

        // Exactly the same asymmetric perspective as the Compose/PNG scene.
        val p=RecordProjection.fit(width.toFloat(),height.toFloat(),angle,RecordSpec.PITCH,0f,format,hinged=true)
        val near=.1
        val unit=near/(p.scale*p.camera)
        camera.setProjection(Camera.Projection.PERSPECTIVE,
            -p.centerX*unit,(width-p.centerX)*unit,-(height-p.centerY)*unit,p.centerY*unit,near,20.0)
        camera.lookAt(0.0,0.0,p.camera.toDouble(),0.0,0.0,0.0,0.0,1.0,0.0)
        return abs(desired-angle)>.025f || abs(angularVelocity)>.025f ||
            abs(velocityKick)>.025f || extraction != target || abs(extractVelocity)>.015f
    }

    override fun doFrame(frameTimeNanos: Long) {
        scheduled = false
        if (disposed || failed || !active) return
        val swap = chain ?: return
        val current = asset ?: return
        try {
            if (!loaded) return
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
            val period = CrystalSpec.READBACK_PERIOD_NS
            if ((dirty || !accepted) && frameTimeNanos-lastRead >= period) {
                if (renderer.beginFrame(swap,frameTimeNanos)) {
                    val w = width
                    val h = height
                    val ticket = generation
                    val bytes = (readBuffer?.takeIf { it.capacity()==w*h*4 }
                        ?: ByteBuffer.allocateDirect(w*h*4).order(ByteOrder.nativeOrder()).also { readBuffer=it }).apply { clear() }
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
        readBuffer=null;prepared=null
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
