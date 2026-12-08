package com.boyamakitabim.app.painting

import android.graphics.*
import com.boyamakitabim.app.conversion.selectedPaintLayers
import com.boyamakitabim.app.conversion.coloringPageFile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.BitSet
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

internal const val UNDO_LIMIT = 32

internal fun paintingDirectory(photo: File) = File(photo.parentFile, "${photo.nameWithoutExtension}.painting")

internal sealed interface PaintEdit {
    data class Fill(val x: Int, val y: Int, val color: Int) : PaintEdit
    data class Stroke(val points: List<PenPoint>, val width: Float, val color: Int, val erase: Boolean) : PaintEdit
    data object Clear : PaintEdit
}

internal fun writePng(file: File, bitmap: Bitmap) {
    file.outputStream().buffered().use {
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed")
    }
}

private fun readBitmap(file: File, mutable: Boolean = false): Bitmap =
    file.inputStream().buffered().use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = mutable })
    }?.apply { density = Bitmap.DENSITY_NONE } ?: throw IOException("Unreadable painting")

private fun publish(temp: File, destination: File) {
    Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal class PaintDocument private constructor(
    val directory: File, private val lines: Bitmap, private val ink: BitSet, private val softInk: BitSet, private var colors: Bitmap,
    private var snapshots: List<String>, private var cursor: Int,
    internal val regions:PaintRegions?, private val decoration:Bitmap?,private val lockedMask:Bitmap?,private val lockedBox:Rect,
    locked:Boolean, private val legacy:Boolean,
) {
    @Volatile var whitesLocked=locked
        private set
    val hasWhiteFeatures get()=lockedMask!=null
    @Synchronized fun lockWhites(value:Boolean){
        check(!closed)
        val old=whitesLocked;whitesLocked=value
        try{persist(snapshots,cursor)}catch(e:Exception){whitesLocked=old;throw e}
    }
    fun resolveTap(x:Int,y:Int,minimum:Float,snap:Float):PenPoint?{
        val map=regions?:return PenPoint(x.toFloat(),y.toFloat())
        val id=map.hit(x,y,minimum,snap,whitesLocked)
        if(id<0)return if(legacy && x in 0 until width && y in 0 until height)PenPoint(x.toFloat(),y.toFloat()) else null
        val pixel=y*width+x
        val picked=if(map.labels[pixel]==id && (!legacy || !ink[pixel]))pixel else map.regions[id].anchor
        return PenPoint((picked%width).toFloat(),(picked/width).toFloat())
    }
    val width = lines.width
    val height = lines.height
    val canUndo get() = cursor > 0
    val canRedo get() = cursor + 1 < snapshots.size
    private val bounds = Rect(0, 0, width, height)
    private val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    private var closed = false

    // The viewport uses a software canvas, so it releases each bitmap after this draw call.
    @Synchronized fun draw(canvas: Canvas, preview: ((Canvas) -> Unit)?) {
        if (closed) return
        canvas.drawRect(bounds, WHITE_PAINT)
        canvas.drawBitmap(colors, null, bounds, filter)
        preview?.invoke(canvas)
        if(whitesLocked && lockedMask!=null)canvas.drawBitmap(lockedMask,null,lockedBox,null)
        canvas.drawBitmap(lines, null, bounds, filter)
        decoration?.let{canvas.drawBitmap(it,null,bounds,filter)}
    }

    @Synchronized fun merged(): Bitmap {
        check(!closed)
        return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).apply {
            density=Bitmap.DENSITY_NONE
            setHasAlpha(false)
            draw(Canvas(this),null)
        }
    }

    private fun persist(names: List<String>, index: Int) {
        val temp = File(directory, "history.tmp")
        try {
            temp.writeText(JSONObject().put("snapshots", JSONArray(names)).put("cursor", index).put("whiteFeaturesLocked",whitesLocked).toString())
            publish(temp, File(directory, "history.json"))
        } finally { temp.delete() }
    }

    @Synchronized private fun replace(bitmap: Bitmap, names: List<String>, index: Int) {
        check(!closed)
        persist(names, index)
        val previous = colors
        colors = bitmap
        snapshots = names
        cursor = index
        previous.recycle()
    }

    suspend fun edit(action: PaintEdit) {
        val context = currentCoroutineContext()
        val next = synchronized(this) { check(!closed); colors.copy(Bitmap.Config.ARGB_8888, true) }
        var adopted = false
        var snapshot: File? = null
        try {
            when (action) {
                is PaintEdit.Fill -> {
                    val pixels = IntArray(width * height)
                    next.getPixels(pixels, 0, width, 0, 0, width, height)
                    val changed=if(legacy || regions==null)scanlineFill(pixels,ink,width,height,action.x,action.y,action.color,context::ensureActive,softInk)
                    else regions.fill(pixels,regions.hit(action.x,action.y,0f,0f,whitesLocked),action.color,context::ensureActive)
                    if(!changed)return
                    next.setPixels(pixels, 0, width, 0, 0, width, height)
                }
                is PaintEdit.Stroke -> {
                    val canvas=Canvas(next)
                    drawStroke(canvas,action.points,action.width,action.color,action.erase)
                    if(whitesLocked && lockedMask!=null)canvas.drawBitmap(lockedMask,null,lockedBox,ERASE_MASK)
                }
                PaintEdit.Clear -> next.eraseColor(Color.TRANSPARENT)
            }
            context.ensureActive()
            val name = UUID.randomUUID().toString() + ".png"
            snapshot = File(directory, name)
            writePng(snapshot, next)
            context.ensureActive()
            val old = snapshots
            val kept = (old.take(cursor + 1) + name).takeLast(UNDO_LIMIT + 1)
            replace(next, kept, kept.lastIndex)
            adopted = true
            old.filter { it != EMPTY && it !in kept }.forEach { File(directory, it).delete() }
        } finally {
            if (!adopted) { next.recycle(); snapshot?.delete() }
        }
    }

    suspend fun step(delta: Int) {
        val next = cursor + delta
        if (next !in snapshots.indices) return
        val image = loadColors(directory, snapshots[next], width, height)
        try {
            currentCoroutineContext().ensureActive()
            replace(image, snapshots, next)
        } catch (error: Exception) { image.recycle(); throw error }
    }

    @Synchronized fun close() {
        if (!closed) {
            closed = true
            colors.recycle()
            lines.recycle();decoration?.recycle();lockedMask?.recycle()
        }
    }

    companion object {
        private const val EMPTY = "empty"
        private val ERASE_MASK=Paint().apply{xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)}
        private val WHITE_PAINT = Paint().apply { color = Color.WHITE }

        private fun loadColors(dir: File, name: String, w: Int, h: Int): Bitmap {
            if (name == EMPTY) return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { density = Bitmap.DENSITY_NONE }
            val file = File(dir, name)
            if (file.parentFile != dir) throw IOException("Invalid snapshot path")
            val bitmap = readBitmap(file, true)
            if (bitmap.width != w || bitmap.height != h) { bitmap.recycle(); throw IOException("Snapshot dimensions changed") }
            return bitmap
        }

        fun open(photo: File): PaintDocument {
            val dir = paintingDirectory(photo)
            val selected=selectedPaintLayers(photo)
            val lines = readBitmap(selected?.boundary?:coloringPageFile(photo), true)
            var decor:Bitmap?=null
            var lock:Bitmap?=null
            try {
                if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot open painting directory")
                val w = lines.width
                val h = lines.height
                val topology=selected?.let{PaintRegions.load(it.partition,w,h)}
                decor=selected?.let{readBitmap(it.ornament,true)}
                if(decor!=null && (decor.width!=w || decor.height!=h))throw IOException("Ornament dimensions")
                val lockedBox=Rect()
                if(topology!=null && topology.regions.any{it.white}){
                    var x0=w;var x1=-1;var y0=h;var y1=-1
                    for(i in topology.labels.indices)if(topology.regions[topology.labels[i]].white){
                        val x=i%w;val y=i/w;x0=minOf(x0,x);x1=maxOf(x1,x);y0=minOf(y0,y);y1=maxOf(y1,y)
                    }
                    if(x1>=x0){
                        lockedBox.set(x0,y0,x1+1,y1+1)
                        val pixels=IntArray(lockedBox.width()*lockedBox.height()){i->
                            if(topology.regions[topology.labels[(y0+i/lockedBox.width())*w+x0+i%lockedBox.width()]].white)Color.WHITE else Color.TRANSPARENT
                        }
                        lock=Bitmap.createBitmap(pixels,lockedBox.width(),lockedBox.height(),Bitmap.Config.ARGB_8888).apply{density=Bitmap.DENSITY_NONE}
                    }
                }
                lines.setHasAlpha(true)
                val row = IntArray(w)
                val ink = BitSet(w * h)
                val softInk = BitSet(w * h)
                fun toTransparent(bitmap:Bitmap,barrier:Boolean){
                  bitmap.setHasAlpha(true)
                  for(y in 0 until h){
                    bitmap.getPixels(row, 0, w, 0, y, w, 1)
                    for (x in row.indices) {
                        val alpha = (255 - Color.red(row[x])) * Color.alpha(row[x]) / 255
                        if (barrier && alpha >= 144) {
                            ink.set(y * w + x)
                            if (alpha < 255) softInk.set(y * w + x)
                        }
                        row[x] = Color.argb(alpha, 0, 0, 0)
                    }
                    bitmap.setPixels(row,0,w,0,y,w,1)
                  }
                }
                toTransparent(lines,topology==null)
                decor?.let{toTransparent(it,false)}
                val journal = File(dir, "history.json")
                val history = if (journal.isFile) JSONObject(journal.readText()) else null
                val list = history?.getJSONArray("snapshots")
                val names = if (list == null) listOf(EMPTY) else List(list.length()) { list.getString(it) }
                val cursor = history?.getInt("cursor") ?: 0
                if (cursor !in names.indices) throw IOException("Invalid history position")
                val colors = loadColors(dir, names[cursor], w, h)
                val walls=if(topology==null)sealInkGaps(ink,w,h) else ink
                return PaintDocument(dir,lines,walls,softInk,colors,names,cursor,topology?:PaintRegions.fromInk(walls,w,h),decor,lock,lockedBox,history?.optBoolean("whiteFeaturesLocked",true)?:true,topology==null)
            } catch (error: Exception) { lines.recycle();decor?.recycle();lock?.recycle();throw error }
        }
    }
}
