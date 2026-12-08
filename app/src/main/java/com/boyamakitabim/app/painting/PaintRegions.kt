package com.boyamakitabim.app.painting

import java.io.*
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.*

/** Each pixel belongs to exactly one closed region, including pixels under decorative ink. */
internal data class PaintRegion(val anchor: Int, val radius: Float, val feature: Int) {
    val white
        get() = feature == EYE || feature == TEETH

    companion object {
        const val EYE = 1
        const val TEETH = 2
        const val MOUTH = 3
    }
}

internal class PaintRegions(
    val width: Int,
    val height: Int,
    val labels: IntArray,
    val regions: List<PaintRegion>,
) {
    fun hit(x: Int, y: Int, minimum: Float, snap: Float, lock: Boolean): Int {
        if (x !in 0 until width || y !in 0 until height) return -1
        val direct = labels[y * width + x]
        val field = regions.getOrNull(direct)
        if (field == null && snap <= 0) return -1
        if (lock && field?.white == true) return -1
        if (snap <= 0 || field != null && field.radius * 2 < minimum) return direct
        var best = direct
        var distance = snap * snap
        for ((id, r) in regions.withIndex()) {
            if (r.anchor < 0 || r.radius * 2 >= minimum || lock && r.white) continue
            val dx = (r.anchor % width - x).toFloat()
            val dy = (r.anchor / width - y).toFloat()
            val d = dx * dx + dy * dy
            if (d < distance) {
                distance = d
                best = id
            }
        }
        return best
    }

    fun fill(pixels: IntArray, id: Int, color: Int, check: () -> Unit): Boolean {
        if (id !in regions.indices) return false
        var changed = false
        for (i in labels.indices) {
            if (i % 65536 == 0) check()
            if (labels[i] == id && pixels[i] != color) {
                pixels[i] = color
                changed = true
            }
        }
        return changed
    }

    fun save(file: File) {
        DataOutputStream(BufferedOutputStream(DeflaterOutputStream(file.outputStream()))).use { o ->
            o.writeInt(0x42524731)
            o.writeInt(width)
            o.writeInt(height)
            o.writeInt(regions.size)
            for (r in regions) {
                o.writeInt(r.anchor)
                o.writeFloat(r.radius)
                o.writeByte(r.feature)
            }
            var i = 0
            while (i < labels.size) {
                val start = i
                val id = labels[i++]
                while (i < labels.size && labels[i] == id) i++
                o.writeInt(i - start)
                o.writeInt(id)
            }
        }
    }

    companion object {
        /**
         * Existing templates and pre-upgrade paintings have only raster ink. Keep their walls and
         * compute tap targets without changing stored colours or history.
         */
        fun fromInk(ink: java.util.BitSet, w: Int, h: Int): PaintRegions {
            val ids = IntArray(w * h) { -1 }
            val queue = IntArray(ids.size)
            val radii = ArrayList<Float>()
            val anchors = ArrayList<Int>()
            val room =
                FloatArray(ids.size) { i ->
                    if (ink[i]) 0f else minOf(i % w + 1, w - i % w, i / w + 1, h - i / w).toFloat()
                }
            for (i in ids.indices) {
                val x = i % w
                if (x > 0) room[i] = minOf(room[i], room[i - 1] + 1)
                if (i >= w) room[i] = minOf(room[i], room[i - w] + 1)
                if (i >= w && x > 0) room[i] = minOf(room[i], room[i - w - 1] + 1.4142f)
            }
            for (i in ids.lastIndex downTo 0) {
                val x = i % w
                if (x < w - 1) room[i] = minOf(room[i], room[i + 1] + 1)
                if (i + w < ids.size) room[i] = minOf(room[i], room[i + w] + 1)
                if (i + w < ids.size && x < w - 1)
                    room[i] = minOf(room[i], room[i + w + 1] + 1.4142f)
            }
            for (seed in ids.indices) {
                if (ids[seed] >= 0 || ink[seed]) continue
                val id = anchors.size
                var head = 0
                var tail = 1
                queue[0] = seed
                ids[seed] = id
                var best = seed
                fun push(pos: Int) {
                    if (ids[pos] < 0 && !ink[pos]) {
                        ids[pos] = id
                        queue[tail++] = pos
                    }
                }
                while (head < tail) {
                    val i = queue[head++]
                    if (room[i] > room[best]) best = i
                    if (i % w > 0) push(i - 1)
                    if (i % w < w - 1) push(i + 1)
                    if (i >= w) push(i - w)
                    if (i + w < ids.size) push(i + w)
                }
                anchors += best
                radii += room[best]
            }
            return PaintRegions(
                w,
                h,
                ids,
                anchors.indices.map { PaintRegion(anchors[it], radii[it], 0) },
            )
        }

        fun load(file: File, w: Int, h: Int): PaintRegions =
            DataInputStream(BufferedInputStream(InflaterInputStream(file.inputStream()))).use { s ->
                if (s.readInt() != 0x42524731 || s.readInt() != w || s.readInt() != h)
                    throw IOException("Region dimensions")
                val n = s.readInt()
                if (n !in 1..w * h) throw IOException("Region count")
                val fields =
                    List(n) { PaintRegion(s.readInt(), s.readFloat(), s.readUnsignedByte()) }
                val cells = IntArray(w * h)
                var i = 0
                while (i < cells.size) {
                    val run = s.readInt()
                    val id = s.readInt()
                    if (run !in 1..cells.size - i || id !in fields.indices)
                        throw IOException("Invalid region run")
                    cells.fill(id, i, i + run)
                    i += run
                }
                PaintRegions(w, h, cells, fields)
            }
    }
}
