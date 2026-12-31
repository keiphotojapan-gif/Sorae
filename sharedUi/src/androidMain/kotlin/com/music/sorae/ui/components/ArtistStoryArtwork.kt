package com.music.sorae.ui.components

import android.graphics.*
import android.text.TextUtils
import android.text.TextPaint
import kotlin.math.min

/** Leather pocket / paper export, no native GL or dependence on the live UI. */
class ArtistStoryArtwork(private val image:Bitmap?,private val title:String,private val subtitle:String) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{typeface=Typeface.create("sans-serif",Typeface.BOLD)}
    private val grain=List(1200){i->Pair(CrystalOptics.grain(i,13)*1000f,CrystalOptics.grain(i,29)*420f)}
    fun draw(canvas:Canvas,bounds:RectF,yaw:Float,progress:Float) {
        val p=RecordProjection.fit(bounds.width(),bounds.height(),yaw,RecordSpec.PITCH,0f,SpatialMediaFormat.CD)
        val m=p.plane(RecordVec(-.5f,.46f,0f),RecordVec(.001f,0f,0f),RecordVec(0f,-.001f,0f))
        val matrix=Matrix().apply{setValues(floatArrayOf(m[0],m[4],m[12],m[1],m[5],m[13],m[3],m[7],m[15]))}
        canvas.save()
        try {
            canvas.translate(bounds.left,bounds.top)
            canvas.concat(matrix)
            paint.alpha=255
            paint.shader=RadialGradient(500f,900f,430f,intArrayOf(0x50000000,0x00000000),null,Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(50f,827f,950f,950f),paint);paint.shader=null
            leather(canvas,RectF(0f,335f,1000f,890f))
            val top=335f-310f*progress.coerceIn(0f,1f)
            val paper=RectF(45f,top,955f,top+550f)
            paint.color=0x50000000;canvas.drawRoundRect(RectF(paper.left+8,paper.top+11,paper.right+8,paper.bottom+11),20f,20f,paint)
            paint.alpha=255
            paint.shader=LinearGradient(paper.left,paper.top,paper.right,paper.bottom,0xFFFFFCF5.toInt(),0xFFECE4D5.toInt(),Shader.TileMode.CLAMP)
            canvas.drawRoundRect(paper,17f,17f,paint);paint.shader=null
            paint.alpha=255
            image?.let { b ->
                val dst=RectF(85f,top+44f,392f,top+440f)
                val srcRatio=dst.width()/dst.height()
                val sw=min(b.width,(b.height*srcRatio).toInt().coerceAtLeast(1))
                val sh=min(b.height,(b.width/srcRatio).toInt().coerceAtLeast(1))
                canvas.drawBitmap(b,Rect((b.width-sw)/2,(b.height-sh)/2,(b.width+sw)/2,(b.height+sh)/2),dst,paint)
            }
            text.textSize=51f;text.color=0xFF24201C.toInt()
            canvas.drawText(TextUtils.ellipsize(title,text,470f,TextUtils.TruncateAt.END).toString(),425f,top+174f,text)
            text.textSize=33f;text.color=0xFF6B6057.toInt()
            canvas.drawText(TextUtils.ellipsize(subtitle,text,470f,TextUtils.TruncateAt.END).toString(),425f,top+235f,text)
            leather(canvas,RectF(0f,595f,1000f,900f))
        }finally{canvas.restore()}
    }
    private fun leather(canvas:Canvas,rect:RectF) {
        paint.style=Paint.Style.FILL
        paint.alpha=255
        paint.shader=LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
            intArrayOf(0xFF685044.toInt(),0xFF30221B.toInt(),0xFF17110E.toInt()),null,Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect,38f,38f,paint);paint.shader=null
        canvas.save()
        canvas.clipPath(Path().apply{addRoundRect(rect,38f,38f,Path.Direction.CW)})
        for((x,y) in grain){
            val py=rect.top+y/420f*rect.height()
            paint.color=0x45000000;canvas.drawOval(RectF(x,py,x+4f,py+2.4f),paint)
            paint.color=0x18FFFFFF;canvas.drawLine(x,py+3f,x+4f,py+3.2f,paint)
        }
        canvas.restore()
        paint.style=Paint.Style.STROKE;paint.strokeWidth=2f;paint.color=0xFF826C5D.toInt()
        canvas.drawRoundRect(RectF(rect.left+16,rect.top+16,rect.right-16,rect.bottom-16),30f,30f,paint)
        paint.strokeWidth=3f;paint.color=0xFFA99583.toInt()
        for(i in 0..64){val x=24f+i*14.6f;canvas.drawLine(x,rect.bottom-18,x+7f,rect.bottom-18,paint)}
        paint.style=Paint.Style.FILL
    }
}
