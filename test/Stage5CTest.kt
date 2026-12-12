package com.memelab.editor.tools
import android.graphics.Bitmap

fun main() {
    val w = 7; val h = 7
    val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
    val px = IntArray(w*h) { white }
    for (i in 1..5) { px[1*w+i] = black; px[5*w+i] = black; px[i*w+1] = black; px[i*w+5] = black }
    val base = BucketFill.findRegion(px,w,h,3,3,0,0)!!
    check(base.pixelCount == 9)
    check(BucketFill.findRegion(px,w,h,3,3,0,1)!!.pixelCount > base.pixelCount)
    check(BucketFill.findRegion(px,w,h,3,3,0,-1)!!.pixelCount < base.pixelCount)

    // A one-pixel break in the outline leaks without gap recognition and is closed with it.
    val gapPx = IntArray(w*h) { white }
    for (i in 1..5) { gapPx[1*w+i] = black; gapPx[5*w+i] = black; gapPx[i*w+1] = black; gapPx[i*w+5] = black }
    gapPx[1*w+3] = white
    val leaked = BucketFill.findRegion(gapPx,w,h,3,3,0,0,"Color",0,false)!!
    val bridged = BucketFill.findRegion(gapPx,w,h,3,3,0,0,"Color",1,false)!!
    check(bridged.pixelCount < leaked.pixelCount) { "Gap recognition did not close the outline break" }

    val opacityPx = IntArray(9) { if (it == 4) 0x80000000.toInt() else 0x80FFFFFF.toInt() }
    check(BucketFill.findRegion(opacityPx,3,3,0,0,0,0,"Opacity")!!.pixelCount == 9)
    val transparent = IntArray(9) { 0x00000000 }
    transparent[4] = 0x00FFFFFF
    check(BucketFill.findRegion(transparent,3,3,0,0,0,0,"Color",0,true)!!.pixelCount == 9)

    // Alpha Lock recolors existing pixels but retains the exact original alpha.
    val dest = Bitmap(1,1)
    dest.setPixels(intArrayOf(0x40808080),0,1,0,0,1,1)
    val one = BucketFill.Region(byteArrayOf(1),1,1,0,0,0,0,1)
    BucketFill.paint(dest,one,0xFFFF0000.toInt(),255,preserveAlpha=true)
    val after = IntArray(1); dest.getPixels(after,0,1,0,0,1,1)
    check((after[0] ushr 24) == 0x40) { "Alpha Lock changed alpha: ${after[0].toUInt().toString(16)}" }
    check(((after[0] shr 16) and 255) == 255)

    // Eraser Bucket cannot punch transparency through an Alpha-Locked layer.
    BucketFill.paint(dest,one,0,255,erase=true,preserveAlpha=true)
    val afterErase = IntArray(1); dest.getPixels(afterErase,0,1,0,0,1,1)
    check(afterErase[0] == after[0])

    // Fill-under preserves the existing opaque foreground pixel above the fill.
    val under = Bitmap(1,1)
    under.setPixels(intArrayOf(0xFFFF0000.toInt()),0,1,0,0,1,1)
    BucketFill.paint(under,one,0xFF0000FF.toInt(),255,underExistingPixels=true)
    val underPx = IntArray(1); under.getPixels(underPx,0,1,0,0,1,1)
    check(underPx[0] == 0xFFFF0000.toInt()) { "Fill-under overwrote foreground: ${underPx[0].toUInt().toString(16)}" }

    println("Stage 5C Bucket Fill integration tests passed")
}
