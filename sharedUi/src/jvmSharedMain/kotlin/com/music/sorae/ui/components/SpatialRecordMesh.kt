package com.music.sorae.ui.components

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot

/** Q1-Q25: unit-width, rounded collector's sleeve. All geometry is in object space. */
internal object RecordSpec {
    const val DEPTH = .12f
    const val RADIUS = .12f
    const val BEVEL = .02f
    const val YAW = 15f
    const val PITCH = -12f
    const val FOV = 35.0
    const val ROUGHNESS = .58f
    const val METALLIC = 0f
    const val HOME_WIDTH = .76f
    const val NEIGHBOR_EXPOSURE = .20f
    const val NEIGHBOR_DEPTH = .30f
    const val DAMPING = .85f
    const val MAX_EXTRA_YAW = 20f
}

internal data class RecordPoint(val x: Float, val y: Float, val nx: Float, val ny: Float)
internal data class RecordVertex(
    val x: Float, val y: Float, val z: Float,
    val nx: Float, val ny: Float, val nz: Float,
    val u: Float, val v: Float,
)
internal data class RecordPrimitive(val vertices: List<RecordVertex>, val indices: IntArray)

/** Counter-clockwise rounded rectangle. At an inset, the corner centers stay fixed. */
internal fun recordContour(inset: Float = 0f, segments: Int = 12): List<RecordPoint> {
    require(segments >= 2)
    require(inset in 0f..RecordSpec.BEVEL)
    val radius = RecordSpec.RADIUS - inset
    val c = .5f - RecordSpec.RADIUS
    return buildList {
        for (corner in 0..3) {
            val cx = if (corner == 0 || corner == 3) c else -c
            val cy = if (corner < 2) c else -c
            for (i in 0..segments) {
                val angle = (corner + i.toDouble() / segments) * PI / 2
                val x = cos(angle).toFloat()
                val y = sin(angle).toFloat()
                add(RecordPoint(cx + radius * x, cy + radius * y, x, y))
            }
        }
    }
}

/** UV distance follows physical perimeter, including the long straight edges. */
internal fun recordPerimeter(points: List<RecordPoint>): FloatArray {
    val distances = FloatArray(points.size + 1)
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        distances[i + 1] = distances[i] + hypot(b.x - a.x, b.y - a.y)
    }
    val total = distances.last()
    return FloatArray(distances.size) { distances[it] / total }
}

/** One closed solid. The three primitives only split UV/material islands;
 * their positions meet exactly, and normals at both bevel boundaries agree. */
internal fun recordMesh(segments: Int = 12): List<RecordPrimitive> {
    val outer = recordContour(segments = segments)
    val inner = recordContour(RecordSpec.BEVEL, segments)
    val u = recordPerimeter(outer)
    val n = outer.size
    val half = RecordSpec.DEPTH / 2
    fun face(sign: Float): RecordPrimitive {
        val vertices = buildList {
            add(RecordVertex(0f, 0f, sign * half, 0f, 0f, sign, .5f, .5f))
            inner.forEach { p ->
                add(RecordVertex(p.x, p.y, sign * half, 0f, 0f, sign,
                    if (sign > 0f) p.x + .5f else .5f - p.x, .5f - p.y))
            }
        }
        val indices = ArrayList<Int>()
        for (i in 0 until n) {
            val a = i + 1
            val b = (i + 1) % n + 1
            indices.add(0)
            indices.add(if (sign > 0f) a else b)
            indices.add(if (sign > 0f) b else a)
        }
        return RecordPrimitive(vertices, indices.toIntArray())
    }
    data class Ring(val inset: Float, val z: Float, val radial: Float, val axial: Float)
    val rings = buildList {
        for (i in 0..4) {
            val angle = i * PI / 8
            val radial = sin(angle).toFloat()
            val axial = cos(angle).toFloat()
            add(Ring(RecordSpec.BEVEL * (1 - radial),
                half - RecordSpec.BEVEL + RecordSpec.BEVEL * axial, radial, axial))
        }
        for (i in 4 downTo 0) {
            val angle = i * PI / 8
            val radial = sin(angle).toFloat()
            val axial = cos(angle).toFloat()
            add(Ring(RecordSpec.BEVEL * (1 - radial),
                -half + RecordSpec.BEVEL - RecordSpec.BEVEL * axial, radial, -axial))
        }
    }
    val band = buildList {
        for (ring in rings) {
            val points = recordContour(ring.inset, segments)
            for (i in 0..n) {
                val p = points[i % n]
                add(RecordVertex(p.x, p.y, ring.z, p.nx * ring.radial,
                    p.ny * ring.radial, ring.axial, u[i], (half - ring.z) / RecordSpec.DEPTH))
            }
        }
    }
    val indices = ArrayList<Int>()
    val stride = n + 1
    for (r in 0 until rings.lastIndex) for (i in 0 until n) {
        val a = r * stride + i
        val b = a + stride
        indices.addAll(listOf(a, b, a + 1, a + 1, b, b + 1))
    }
    return listOf(face(1f), RecordPrimitive(band, indices.toIntArray()), face(-1f))
}

internal fun recordYaw(pose: Float, velocity: Float = 0f): Float =
    RecordSpec.YAW - pose.coerceIn(-1f, 1f) * 12f +
        (velocity * 2.5f).coerceIn(-RecordSpec.MAX_EXTRA_YAW, RecordSpec.MAX_EXTRA_YAW)
