package com.boyamakitabim.app.painting

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.boyamakitabim.app.R
import kotlin.math.hypot

internal class PaintViewport(context: Context) : View(context) {
    var document: PaintDocument? = null
        set(value) {
            if (field === value) return
            field = value
            resetViewport()
        }
    var tool = PaintTool.FILL
    var color = Color.RED
    var thickness = 1
    var busy = false
    var commit: (PaintEdit) -> Unit = {}
    private var zoom = 1f
    private var left = 0f
    private var top = 0f
    private var focusX = 0f
    private var focusY = 0f
    private var span = 1f
    private var multi = false
    private var painting = false
    private var lens=false
    private var fingerX=0f;private var fingerY=0f
    private val lensZoom=4f
    private val density get()=resources.displayMetrics.density
    private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
    private val showLens=Runnable{
        if(painting && !multi && tap && tool==PaintTool.FILL && !busy){
            lens=true;performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);invalidate()
        }
    }
    private fun target()=if(lens)point(startX+(fingerX-startX)/lensZoom,startY+(fingerY-startY)/lensZoom)
        else point(fingerX,fingerY)
    private var tap = true
    private var startX = 0f
    private var startY = 0f
    private val points = ArrayList<PenPoint>()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scale: Float get() = document?.let {
        minOf(width.toFloat() / it.width, height.toFloat() / it.height) * zoom
    } ?: 1f
    private val penWidth: Float get() = (document?.let { minOf(it.width, it.height) } ?: 1000) *
        when (thickness) { 0 -> 0.008f; 2 -> 0.047f; else -> 0.022f }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = context.getString(R.string.paint_area)
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = resetViewport()

    private fun resetViewport() {
        endGesture()
        zoom = 1f
        left = 0f
        top = 0f
        constrain()
        points.clear()
        invalidate()
    }

    private fun constrain() {
        val doc = document ?: return
        fun origin(value: Float, available: Int, extent: Float) =
            if (extent <= available) (available - extent) / 2f else value.coerceIn(available - extent, 0f)
        left = origin(left, width, doc.width * scale)
        top = origin(top, height, doc.height * scale)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(231, 235, 227))
        val doc = document ?: return
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        canvas.clipRect(0, 0, doc.width, doc.height)
        doc.draw(canvas) { layer ->
            if (points.isNotEmpty() && !multi && tool != PaintTool.FILL) {
                drawStroke(layer, points, penWidth, if (tool == PaintTool.ERASER) Color.WHITE else color, false)
            }
        }
        canvas.restore()
        if(lens){
            val radius=minOf(59*density,width*.24f,height*.24f)
            if(radius>0){
                val at=target()
                val cx=fingerX.coerceIn(radius,width-radius)
                val cy=(if(fingerY>radius*2.8f)fingerY-radius*1.65f else fingerY+radius*1.65f).coerceIn(radius,height-radius)
                val clip=Path().apply{addCircle(cx,cy,radius,Path.Direction.CW)}
                canvas.save();canvas.clipPath(clip);canvas.drawColor(Color.WHITE);canvas.translate(cx,cy)
                canvas.scale(scale*lensZoom,scale*lensZoom);canvas.translate(-at.x,-at.y);doc.draw(canvas,null);canvas.restore()
                rim.strokeWidth=3*density;rim.color=Color.WHITE;canvas.drawCircle(cx,cy,radius-2*density,rim)
                rim.strokeWidth=1.5f*density;rim.color=Color.DKGRAY;canvas.drawCircle(cx,cy,radius,rim)
                canvas.drawCircle(cx,cy,3*density,rim)
            }
        }
    }
    override fun onDetachedFromWindow(){endGesture();super.onDetachedFromWindow()}

    private fun point(x: Float, y: Float) = PenPoint((x - left) / scale, (y - top) / scale)

    private fun addPoint(x: Float, y: Float) {
        val p = point(x, y)
        val last = points.lastOrNull()
        if (last == null || hypot(p.x - last.x, p.y - last.y) >= 0.65f) points.add(p)
    }

    private fun transform(event: MotionEvent, start: Boolean) {
        val x = (event.getX(0) + event.getX(1)) / 2f
        val y = (event.getY(0) + event.getY(1)) / 2f
        val distance = hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1)).coerceAtLeast(1f)
        if (!start) {
            val anchor = point(focusX, focusY)
            zoom = (zoom * distance / span).coerceIn(1f, 8f)
            left = x - anchor.x * scale
            top = y - anchor.y * scale
            constrain()
        }
        focusX = x
        focusY = y
        span = distance
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val doc = document ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                multi = false
                tap = true
                startX = event.x
                startY = event.y;fingerX=startX;fingerY=startY
                val p = point(startX, startY)
                painting = !busy && p.x >= 0 && p.y >= 0 && p.x < doc.width && p.y < doc.height
                points.clear()
                if(painting && tool==PaintTool.FILL)postDelayed(showLens,ViewConfiguration.getLongPressTimeout().toLong())
                if (painting && tool != PaintTool.FILL) addPoint(startX, startY)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(showLens);lens=false
                multi = true
                painting = false
                points.clear()
                transform(event, start = true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) transform(event, start = false)
                else if (painting && !multi) {
                    fingerX=event.x;fingerY=event.y
                    if(!lens && hypot(event.x-startX,event.y-startY)>slop){tap=false;removeCallbacks(showLens)}
                    if (tool != PaintTool.FILL) {
                        for (i in 0 until event.historySize) addPoint(event.getHistoricalX(i), event.getHistoricalY(i))
                        addPoint(event.x, event.y)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (painting && !multi && !busy) {
                    if(tool==PaintTool.FILL && (tap || lens)){
                        fingerX=event.x;fingerY=event.y
                        val p=target()
                        if(p.x>=0 && p.y>=0)doc.resolveTap(p.x.toInt(),p.y.toInt(),48*density/scale,if(lens)0f else 14*density/scale)?.let{
                            commit(PaintEdit.Fill(it.x.toInt(),it.y.toInt(),color))
                        }
                    } else if (tool != PaintTool.FILL) {
                        addPoint(event.x, event.y)
                        commit(PaintEdit.Stroke(points.toList(), penWidth, color, tool == PaintTool.ERASER))
                    }
                    performClick()
                }
                endGesture()
            }
            MotionEvent.ACTION_CANCEL -> endGesture()
        }
        invalidate()
        return true
    }

    private fun endGesture() {
        removeCallbacks(showLens);lens=false
        points.clear()
        painting = false
        multi = false
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
