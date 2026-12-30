package com.music.sorae.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private fun array(vararg values: Any): JSONArray = JSONArray().apply { values.forEach { put(it) } }
private fun obj(vararg values: Pair<String, Any>): JSONObject =
    JSONObject().apply { values.forEach { (key, value) -> put(key, value) } }

private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { out ->
    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
    out.toByteArray()
}

private fun square(bitmap: Bitmap, limit: Int): Bitmap {
    val side = minOf(bitmap.width, bitmap.height)
    require(side > 0)
    val cropped = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    val sized = Bitmap.createScaledBitmap(cropped, minOf(side, limit), minOf(side, limit), true)
    if (cropped !== bitmap && cropped !== sized) cropped.recycle()
    return sized
}

/** Build a wrap from the real pixels along the rounded perimeter, not a
 * grey material swatch. Preserve the long edges' length in UV space. */
private fun wrap(front: Bitmap, title: String, artist: String, limit: Int): Bitmap {
    val w = minOf(limit, 2048).coerceAtLeast(256)
    val h = (w / 8).coerceAtLeast(32)
    val contour = recordContour()
    val distances = recordPerimeter(contour)
    val pixels = IntArray(w * h)
    var segment = 0
    for (x in 0 until w) {
        val u = (x + .5f) / w
        while (segment + 1 < contour.size && distances[segment + 1] < u) segment++
        val a = contour[segment]
        val b = contour[(segment + 1) % contour.size]
        val t = ((u - distances[segment]) / (distances[segment + 1] - distances[segment])).coerceIn(0f, 1f)
        val px = a.x + (b.x - a.x) * t
        val py = a.y + (b.y - a.y) * t
        val nx = a.nx + (b.nx - a.nx) * t
        val ny = a.ny + (b.ny - a.ny) * t
        for (y in 0 until h) {
            val inward = .02f + .035f * y / h
            val ix = ((px - nx * inward + .5f) * (front.width - 1)).toInt().coerceIn(0, front.width - 1)
            val iy = ((.5f - py + ny * inward) * (front.height - 1)).toInt().coerceIn(0, front.height - 1)
            pixels[y * w + x] = front.getPixel(ix, iy) or (0xff shl 24)
        }
    }
    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    image.setPixels(pixels, 0, w, 0, 0, w, h)
    // The left straight edge lies between the top-left and bottom-left arcs.
    val start = distances[25] * w
    val end = distances[26] * w
    val text = listOf(title, artist).filter { it.isNotBlank() }.joinToString("  /  ")
    if (text.isNotEmpty() && end - start > 10) {
        val x = ((start + end) / 2).toInt().coerceIn(0, w - 1)
        val c = image.getPixel(x, h / 2)
        val luminance = .2126f * Color.red(c) + .7152f * Color.green(c) + .0722f * Color.blue(c)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (luminance > 150) Color.BLACK else Color.WHITE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = h * .33f
            setShadowLayer(1f, 0f, 0f, if (color == Color.WHITE) Color.BLACK else Color.WHITE)
        }
        val label = text.take(120)
        val width = paint.measureText(label)
        if (width > (end - start) * .88f) paint.textSize *= (end - start) * .88f / width
        if (paint.textSize >= 5f) Canvas(image).drawText(label, (start + end) / 2,
            h / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    }
    return image
}

private fun back(front: Bitmap, title: String, artist: String): Bitmap {
    // We do not have the official back cover. Use the real edge color and
    // actual metadata, without presenting invented track lists as official art.
    val color = front.getPixel(front.width / 2, front.height - 1)
    val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(color or (0xff shl 24))
    val light = .2126f * Color.red(color) + .7152f * Color.green(color) + .0722f * Color.blue(color)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = if (light > 150) Color.BLACK else Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = 30f
    }
    fun line(value: String, y: Float) {
        val label = value.take(120)
        val width = paint.measureText(label)
        if (width > 440f) paint.textSize *= 440f / width
        canvas.drawText(label, 256f, y, paint)
    }
    line(title, 245f)
    paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    paint.textSize = 20f
    line(artist, 280f)
    return bitmap
}

/** Runtime GLB, so the installed APK needs no external model, texture server,
 * Blender project or native material-compiler binary. glTF's PBR material
 * maps to Filament's precompiled ubershader. */
internal fun buildRecordGlb(source: Bitmap, title: String, artist: String, limit: Int): ByteBuffer {
    val front = square(source, limit)
    val band = wrap(front, title, artist, limit)
    val back = back(front, title, artist)
    val mesh = recordMesh()
    val binary = ByteArrayOutputStream()
    val views = JSONArray()
    val accessors = JSONArray()
    fun align() { while (binary.size() % 4 != 0) binary.write(0) }
    fun buffer(bytes: ByteArray, target: Int? = null): Int {
        align()
        val entry = obj("buffer" to 0, "byteOffset" to binary.size(), "byteLength" to bytes.size)
        if (target != null) entry.put("target", target)
        val index = views.length()
        views.put(entry)
        binary.write(bytes)
        return index
    }
    fun floats(data: FloatArray, components: Int, type: String, bounds: Boolean = false): Int {
        val bytes = ByteBuffer.allocate(data.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach { bytes.putFloat(it) }
        val view = buffer(bytes.array(), 34962)
        val a = obj("bufferView" to view, "componentType" to 5126,
            "count" to data.size / components, "type" to type)
        if (bounds) {
            val low = FloatArray(components) { Float.POSITIVE_INFINITY }
            val high = FloatArray(components) { Float.NEGATIVE_INFINITY }
            data.forEachIndexed { i, f ->
                low[i % components] = minOf(low[i % components], f)
                high[i % components] = maxOf(high[i % components], f)
            }
            a.put("min", JSONArray().apply { low.forEach { put(it.toDouble()) } })
            a.put("max", JSONArray().apply { high.forEach { put(it.toDouble()) } })
        }
        return accessors.length().also { accessors.put(a) }
    }
    val primitives = JSONArray()
    mesh.forEachIndexed { index, primitive ->
        val p = FloatArray(primitive.vertices.size * 3)
        val n = FloatArray(p.size)
        val uv = FloatArray(primitive.vertices.size * 2)
        primitive.vertices.forEachIndexed { i, v ->
            p[i * 3] = v.x; p[i * 3 + 1] = v.y; p[i * 3 + 2] = v.z
            n[i * 3] = v.nx; n[i * 3 + 1] = v.ny; n[i * 3 + 2] = v.nz
            uv[i * 2] = v.u; uv[i * 2 + 1] = v.v
        }
        val indices = ByteBuffer.allocate(primitive.indices.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        primitive.indices.forEach { indices.putShort(it.toShort()) }
        val position = floats(p, 3, "VEC3", true)
        val normal = floats(n, 3, "VEC3")
        val texcoord = floats(uv, 2, "VEC2")
        val indexView = buffer(indices.array(), 34963)
        val indexAccessor = accessors.length()
        accessors.put(obj("bufferView" to indexView, "componentType" to 5123,
            "count" to primitive.indices.size, "type" to "SCALAR"))
        primitives.put(obj("attributes" to obj("POSITION" to position, "NORMAL" to normal, "TEXCOORD_0" to texcoord),
            "indices" to indexAccessor, "material" to index))
    }
    val images = JSONArray()
    val textures = JSONArray()
    val materials = JSONArray()
    try {
        listOf(front, band, back).forEachIndexed { index, bitmap ->
            images.put(obj("bufferView" to buffer(png(bitmap)), "mimeType" to "image/png"))
            textures.put(obj("sampler" to 0, "source" to index))
            materials.put(obj("pbrMetallicRoughness" to obj(
                "baseColorTexture" to obj("index" to index),
                "metallicFactor" to RecordSpec.METALLIC.toDouble(),
                "roughnessFactor" to RecordSpec.ROUGHNESS.toDouble())))
        }
    } finally {
        if (front !== source) front.recycle()
        band.recycle()
        back.recycle()
    }
    align()
    val bin = binary.toByteArray()
    val document = obj("asset" to obj("version" to "2.0"),
        "scene" to 0, "scenes" to array(obj("nodes" to array(0))),
        "nodes" to array(obj("mesh" to 0)), "meshes" to array(obj("primitives" to primitives)),
        "buffers" to array(obj("byteLength" to bin.size)), "bufferViews" to views,
        "accessors" to accessors, "images" to images, "textures" to textures, "materials" to materials,
        "samplers" to array(obj("magFilter" to 9729, "minFilter" to 9987, "wrapS" to 33071, "wrapT" to 33071)))
    val json = document.toString().toByteArray(Charsets.UTF_8)
    val jsonSize = (json.size + 3) and -4
    val result = ByteBuffer.allocateDirect(12 + 8 + jsonSize + 8 + bin.size).order(ByteOrder.LITTLE_ENDIAN)
    result.putInt(0x46546c67).putInt(2).putInt(result.capacity())
    result.putInt(jsonSize).putInt(0x4e4f534a).put(json)
    repeat(jsonSize - json.size) { result.put(0x20.toByte()) }
    result.putInt(bin.size).putInt(0x004e4942).put(bin)
    result.flip()
    return result
}
