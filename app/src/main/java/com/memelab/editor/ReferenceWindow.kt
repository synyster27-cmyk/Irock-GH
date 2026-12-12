package com.memelab.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.widget.*
import android.view.View
import android.view.ViewGroup
import android.os.Handler
import android.os.Looper
import kotlin.math.max

/** Draggable/resizable reference panel. Canvas mode mirrors the document; Reference mode shows picked images. */
class ReferenceWindow(context: Context, private val canvas: MemeCanvasView, private val onClose:()->Unit, private val onPick:()->Unit) : LinearLayout(context), AppUiThemeAwareView {
    private val preview=ImageView(context)
    private val title=TextView(context)
    private val modes=LinearLayout(context)
    private var canvasMode=true
    private val references= mutableListOf<Bitmap>()
    private var index=0
    private val handler = Handler(Looper.getMainLooper())
    private val liveRefresh = object : Runnable {
        override fun run() {
            if (isAttachedToWindow && canvasMode) refreshPreview()
            if (isAttachedToWindow) handler.postDelayed(this, 700L)
        }
    }
    private var downX=0f; private var downY=0f; private var startX=0f; private var startY=0f
    init {
        orientation=VERTICAL; setPadding(8,6,8,8); elevation=14f*resources.displayMetrics.density
        background=GradientDrawable().apply { setColor(0xEE292B30.toInt()); cornerRadius=12f*resources.displayMetrics.density; setStroke(1,0xFF777777.toInt()) }
        val header=LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
        title.text="Reference Window"; title.setTextColor(Color.WHITE); title.textSize=12f
        header.addView(title,LayoutParams(0,36,1f))
        fun headButton(text:String, action:()->Unit)=TextView(context).apply { this.text=text; setTextColor(Color.WHITE); textSize=13f; gravity=Gravity.CENTER; setPadding(8,4,8,4); setOnClickListener{action()} }
        header.addView(headButton("Canvas"){canvasMode=true; refreshPreview()})
        header.addView(headButton("Reference"){canvasMode=false; onPick()})
        header.addView(headButton("X"){onClose()})
        addView(header)
        preview.scaleType=ImageView.ScaleType.FIT_CENTER; preview.setBackgroundColor(0xFF41434A.toInt())
        addView(preview,LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        val nav=LinearLayout(context).apply { gravity=Gravity.CENTER }
        nav.addView(headButton("‹"){if(references.isNotEmpty()){index=(index-1+references.size)%references.size;showReference()}})
        nav.addView(headButton("›"){if(references.isNotEmpty()){index=(index+1)%references.size;showReference()}})
        val resize=TextView(context).apply { text="↘"; setTextColor(Color.LTGRAY); gravity=Gravity.CENTER; setPadding(10,0,10,0) }
        resize.setOnTouchListener { _,e -> when(e.action){ MotionEvent.ACTION_DOWN->{downX=e.rawX;downY=e.rawY;startX=width.toFloat();startY=height.toFloat();true}; MotionEvent.ACTION_MOVE->{layoutParams=layoutParams.apply { width=(startX+e.rawX-downX).toInt().coerceIn(160,520); height=(startY+e.rawY-downY).toInt().coerceIn(130,520) };requestLayout();true};else->false} }
        nav.addView(resize)
        addView(nav,LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,32))
        setOnTouchListener { _,e -> when(e.action){ MotionEvent.ACTION_DOWN->{downX=e.rawX;downY=e.rawY;startX=x;startY=y;true}; MotionEvent.ACTION_MOVE->{x=startX+e.rawX-downX;y=startY+e.rawY-downY;true};else->false} }
        refreshPreview()
        AppUiNativeTheme.apply(this, styleRootBackground = false)
        handler.postDelayed(liveRefresh,700)
    }

    override fun applyAppUiTheme(theme: Int) {
        val matte = theme != AppUiTheme.CLASSIC_IBIS
        val obsidian = theme == AppUiTheme.OBSIDIAN_STUDIO
        val density = resources.displayMetrics.density
        background = GradientDrawable().apply {
            setColor(when { obsidian -> 0xFF242A32.toInt(); matte -> 0xFF34383F.toInt(); else -> 0xEE292B30.toInt() })
            cornerRadius = 12f * density
            setStroke((1f * density).toInt().coerceAtLeast(1), when { obsidian -> 0xFF3D4652.toInt(); matte -> 0xFF626B78.toInt(); else -> 0xFF777777.toInt() })
        }
        preview.setBackgroundColor(if (obsidian) 0xFF20262E.toInt() else if (matte) 0xFF292D33.toInt() else 0xFF41434A.toInt())
        title.setTextColor(if (matte) 0xFFF0F3F7.toInt() else Color.WHITE)
        modes.invalidate()
    }

    override fun onDetachedFromWindow(){ handler.removeCallbacks(liveRefresh); super.onDetachedFromWindow() }
    fun setReference(bitmap:Bitmap){references.add(bitmap);index=references.lastIndex;canvasMode=false;showReference()}
    fun refreshPreview(){if(canvasMode){canvas.renderComposite()?.let{bitmap->val previous=preview.drawable;preview.setImageBitmap(bitmap);title.text="Reference Window · Canvas"; if(previous is android.graphics.drawable.BitmapDrawable){val old=previous.bitmap;if(old!==bitmap&&!old.isRecycled)old.recycle()} }} }
    private fun showReference(){if(references.isNotEmpty()){preview.setImageBitmap(references[index]);title.text="Reference ${index+1}/${references.size}"}}
}
