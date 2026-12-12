package com.memelab.editor.tools

import android.graphics.Bitmap
import kotlin.math.sqrt

/** Pixel-space healing and clone dabs. Source is frozen for a stroke to prevent feedback loops. */
object HealingCloneEngine {
    fun dab(target: Bitmap, source: Bitmap, cx: Float, cy: Float, sourceX: Float, sourceY: Float,
            radius: Float, strength: Int, feather: Int, healing: Boolean) {
        if (target.isRecycled || source.isRecycled) return
        val r = radius.coerceIn(1f, 300f)
        val left = (cx-r).toInt().coerceAtLeast(0); val top = (cy-r).toInt().coerceAtLeast(0)
        val right = (cx+r).toInt().coerceAtMost(target.width-1); val bottom = (cy+r).toInt().coerceAtMost(target.height-1)
        if (left > right || top > bottom) return
        val srcL=(sourceX-(cx-left)).toInt(); val srcT=(sourceY-(cy-top)).toInt()
        val srcR=(srcL+(right-left)).coerceAtMost(source.width-1); val srcB=(srcT+(bottom-top)).coerceAtMost(source.height-1)
        val sx0=srcL.coerceAtLeast(0); val sy0=srcT.coerceAtLeast(0)
        if (sx0>srcR || sy0>srcB) return
        val sw=srcR-sx0+1; val sh=srcB-sy0+1
        val src=IntArray(sw*sh); source.getPixels(src,0,sw,sx0,sy0,sw,sh)
        val dstW=right-left+1; val dst=IntArray(dstW*(bottom-top+1)); target.getPixels(dst,0,dstW,left,top,dstW,bottom-top+1)
        val amount=strength.coerceIn(1,100)/100f; val featherStart=1f-feather.coerceIn(0,100)/100f
        for (y in top..bottom) for (x in left..right) {
            val dx=(x-cx)/r; val dy=(y-cy)/r; val d=sqrt(dx*dx+dy*dy)
            if (d>1f) continue
            val sx=x-(cx-sourceX); val sy=y-(cy-sourceY)
            if (sx !in 0f..(source.width-1).toFloat() || sy !in 0f..(source.height-1).toFloat()) continue
            val ix=sx.toInt()-sx0; val iy=sy.toInt()-sy0
            if (ix !in 0 until sw || iy !in 0 until sh) continue
            val index=(y-top)*dstW+(x-left); val sample=src[iy*sw+ix]; val original=dst[index]
            val edge=if (d<=featherStart) 1f else ((1f-d)/(1f-featherStart).coerceAtLeast(.001f)).coerceIn(0f,1f)
            val a=(amount*edge*255).toInt().coerceIn(0,255)
            fun mix(c1:Int,c2:Int,shift:Int)=(((c1 shr shift and 255)*(255-a)+(c2 shr shift and 255)*a)/255)
            var result=android.graphics.Color.argb(mix(original,sample,24),mix(original,sample,16),mix(original,sample,8),mix(original,sample,0))
            if (healing) {
                // Preserve destination luminance/color variation while transferring source texture.
                val sr=((sample shr 16)and 255)*.299f+((sample shr 8)and 255)*.587f+(sample and 255)*.114f
                val dr=((original shr 16)and 255)*.299f+((original shr 8)and 255)*.587f+(original and 255)*.114f
                val delta=(dr-sr).coerceIn(-45f,45f)*.35f
                val rr=(((result shr 16)and 255)+delta).toInt().coerceIn(0,255)
                val gg=(((result shr 8)and 255)+delta).toInt().coerceIn(0,255)
                val bb=((result and 255)+delta).toInt().coerceIn(0,255)
                result=android.graphics.Color.argb(result ushr 24,rr,gg,bb)
            }
            dst[index]=result
        }
        target.setPixels(dst,0,dstW,left,top,dstW,bottom-top+1)
    }
}
