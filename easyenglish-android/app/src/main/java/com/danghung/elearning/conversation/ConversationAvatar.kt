package com.danghung.elearning.conversation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.danghung.elearning.R
import kotlin.math.sin

/** One small shared texture; face and gestures are drawn locally at the current canvas scale. */
class ConversationAvatar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    companion object {
        @Volatile private var texture: Bitmap? = null
        private fun body(context: Context): Bitmap = texture ?: synchronized(this) {
            texture ?: BitmapFactory.decodeResource(context.resources, R.drawable.conversation_robot,
                BitmapFactory.Options().apply { inSampleSize = 4; inScaled = false }).also { texture = it }
        }
    }
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 232, 185); strokeWidth = 1.8f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val bitmap = body(context)
    private var phase = 0f
    var reaction = "NEUTRAL"
        set(value) { if (field == value) return; field = value; invalidate() }
    var mode = "READY"
        set(value) { if (field == value) return; field = value; updateAnimation(); invalidate() }
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    private fun updateAnimation() {
        if (isAttachedToWindow && isShown && windowVisibility == VISIBLE) {
            if (!animator.isStarted) animator.start()
        } else animator.cancel()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); updateAnimation() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); post { updateAnimation() } }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); post { updateAnimation() } }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        canvas.save(); canvas.translate((width-side)/2f,(height-side)/2f); canvas.scale(side/100f,side/100f)
        val wave = sin(phase * Math.PI.toFloat() * 2)
        val celebrating = mode == "READY" && reaction == "CELEBRATE"
        val tilt = when { mode == "LISTENING" -> -6f; mode == "THINKING" -> 5f + wave * 2; celebrating -> wave * 5; reaction == "ENCOURAGE" -> -3f; else -> 0f }
        val floatY = if (celebrating) wave * 2.5f else wave * 1.2f
        brush.color = Color.rgb(229, 223, 237); canvas.drawOval(RectF(34f,86f,66f,90f),brush)
        canvas.save(); canvas.translate(0f,floatY); canvas.rotate(tilt,50f,53f)
        canvas.drawBitmap(bitmap,null,RectF(0f,0f,100f,100f),brush)
        // The generated front face is blank. All expression geometry shares its coordinates.
        canvas.save()
        canvas.rotate(-4f, 49f, 42f)
        val blink = phase > .90f && phase < .94f
        val happy = mode == "READY" && reaction in setOf("CELEBRATE","PLEASED")
        face.style = Paint.Style.STROKE
        for (x in listOf(40f,58f)) {
            if (blink || happy) canvas.drawArc(RectF(x-3.5f,38f,x+3.5f,44f),if(happy) 195f else 15f,150f,false,face)
            else {
                face.style = Paint.Style.FILL
                val look = if(mode=="THINKING") 1.2f else 0f
                canvas.drawOval(RectF(x-1.8f+look,38f,x+1.8f+look,44f),face)
                face.style = Paint.Style.STROKE
            }
        }
        if (mode == "SPEAKING") {
            face.style = Paint.Style.FILL
            val opening = 1.5f + kotlin.math.abs(sin(phase*45f))*3f
            canvas.drawOval(RectF(46f,47f,52f,47f+opening),face)
        } else if (mode == "THINKING") canvas.drawCircle(49f,48f,1.8f,face)
        else canvas.drawArc(RectF(45f,44f,53f,51f),10f,160f,false,face)
        brush.color = Color.argb(150, 248, 143, 122)
        canvas.drawOval(RectF(33f,46f,37f,48f), brush)
        canvas.drawOval(RectF(61f,46f,65f,48f), brush)
        canvas.restore()
        if (mode == "LISTENING") {
            brush.color = Color.rgb(220,102,126)
            for (i in 0..2) {
                val h = 2f + kotlin.math.abs(sin(phase*18f+i))*4f
                canvas.drawRoundRect(RectF(82f+i*3f,40f-h,83.5f+i*3f,40f+h),1f,1f,brush)
            }
        }
        if (celebrating) {
            brush.color = Color.rgb(245,172,60)
            for ((x,y) in listOf(20f to 23f,82f to 20f)) {
                val r = 2f + kotlin.math.abs(wave)
                val star = Path().apply { moveTo(x,y-r);lineTo(x+1,y-1);lineTo(x+r,y);lineTo(x+1,y+1);lineTo(x,y+r);lineTo(x-1,y+1);lineTo(x-r,y);lineTo(x-1,y-1);close() }
                canvas.drawPath(star,brush)
            }
        }
        if (mode == "READY" && reaction == "ENCOURAGE") {
            brush.color = Color.rgb(224,106,132)
            canvas.drawCircle(78f,70f,4f,brush)
            face.color=Color.WHITE;canvas.drawLine(76f,70f,78f,72f,face);canvas.drawLine(78f,72f,81f,67f,face);face.color=Color.rgb(255,232,185)
        }
        canvas.restore(); canvas.restore()
    }
}
