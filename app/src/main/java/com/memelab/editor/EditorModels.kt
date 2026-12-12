package com.memelab.editor

import android.content.ContentValues
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class EditorTool { MOVE, BRUSH, ERASER, EYEDROPPER, SMUDGE, FILL, MAGIC_WAND }
enum class BrushStyle {
    PRO_PEN, PEN, MARKER, AIRBRUSH, PENCIL, SOFT_PENCIL, COLORED_PENCIL, CHARCOAL, NEON, CHALK, CALLIGRAPHY, SOFT,
    GRAIN, DOTS, PARTICLES, TRIANGLE_STAMP, ROUGH,
    DIP_PEN, G_PEN, MAPPING_PEN, SOFT_MAPPING_PEN_BLEED, TECHNICAL_PEN, FELT_TIP, BRUSH_PEN, REALISTIC_INK, MONOLINE,
    WATERCOLOR, OIL_PAINT, ACRYLIC, GOUACHE, FLAT_BRUSH, DRY_BRUSH, SPLATTER, PIXEL_BRUSH, SLICED_LINE, SKETCH_PENCIL, COARSE_PENCIL, VINTAGE_TILT_MESH, BLURRING_MARKER
}

data class LayerCardInfo(
    val index: Int,
    val title: String,
    val visible: Boolean,
    val opacity: Float,
    val thumbnail: Bitmap,
    val locked: Boolean = false,
    val kind: String = "Layer"
)
