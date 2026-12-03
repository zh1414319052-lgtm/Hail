package com.aistra.hail.ui.clay

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.aistra.hail.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Style C (Warm Tactile Clay) 2.5D procedural material engine & motion utilities.
 * Font: Noto Sans SC (SIL OFL 1.1, commercial use allowed).
 */
object ClayStyle {
    const val MOTION_QUICK_MS = 140L
    const val MOTION_NORMAL_MS = 240L
    const val MOTION_DIALOG_MS = 280L

    private val typefaceCache = ConcurrentHashMap<Int, Typeface>()
    @Volatile
    private var cachedFontFile: java.io.File? = null

    fun dp(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun isReducedMotion(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    private fun ensureFontFile(context: Context): java.io.File? {
        cachedFontFile?.takeIf { it.exists() && it.length() > 1024L }?.let { return it }
        return runCatching {
            val out = java.io.File(context.applicationContext.cacheDir, "noto_sans_sc_vf_v1.ttf")
            if (!out.exists() || out.length() < 1024L) {
                context.resources.openRawResource(R.font.noto_sans_sc_vf).use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
            cachedFontFile = out
            out
        }.getOrNull()
    }

    fun typeface(context: Context, weight: Int = 500): Typeface {
        val mapped = when {
            weight >= 700 -> 740
            weight >= 600 -> 640
            weight >= 500 -> 540
            else -> 450
        }
        return typefaceCache.getOrPut(mapped) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val file = ensureFontFile(context)
                if (file != null) {
                    runCatching {
                        Typeface.Builder(file)
                            .setFontVariationSettings("'wght' $mapped")
                            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setWeight(mapped) }
                            .build()
                    }.getOrNull()
                } else null
            } else {
                null
            } ?: ResourcesCompat.getFont(context, R.font.noto_sans_sc) ?: Typeface.DEFAULT
        }
    }

    fun raisedDrawable(
        context: Context,
        cornerDp: Float = 20f,
        fillColor: Int = ContextCompat.getColor(context, R.color.clay_surface_raised),
        borderColor: Int = ContextCompat.getColor(context, R.color.clay_border),
        selectedStrokeColor: Int? = null,
        elevationDp: Float = 3.5f
    ): Drawable = ClayRaisedDrawable(
        density = context.resources.displayMetrics.density,
        cornerDp = cornerDp,
        fillColor = fillColor,
        highlightColor = ContextCompat.getColor(context, R.color.clay_highlight),
        shadowColor = ContextCompat.getColor(context, R.color.clay_shadow_soft),
        borderColor = borderColor,
        selectedStrokeColor = selectedStrokeColor,
        elevationDp = elevationDp
    )

    fun recessedDrawable(
        context: Context,
        cornerDp: Float = 18f,
        fillColor: Int = ContextCompat.getColor(context, R.color.clay_surface_recessed),
        borderColor: Int = ContextCompat.getColor(context, R.color.clay_border),
        selectedStrokeColor: Int? = null
    ): Drawable = ClayRecessedDrawable(
        density = context.resources.displayMetrics.density,
        cornerDp = cornerDp,
        fillColor = fillColor,
        innerShadowColor = ContextCompat.getColor(context, R.color.clay_inner_shadow),
        innerHighlightColor = ContextCompat.getColor(context, R.color.clay_inner_highlight),
        borderColor = borderColor,
        selectedStrokeColor = selectedStrokeColor
    )

    fun primaryPillDrawable(context: Context, cornerDp: Float = 16f): Drawable = ClayPrimaryPillDrawable(
        density = context.resources.displayMetrics.density,
        cornerDp = cornerDp,
        topColor = ContextCompat.getColor(context, R.color.clay_primary_dark),
        midColor = ContextCompat.getColor(context, R.color.clay_primary),
        bottomColor = ContextCompat.getColor(context, R.color.clay_primary_light),
        borderColor = ContextCompat.getColor(context, R.color.clay_primary_dark)
    )

    fun sphereFreezeDrawable(context: Context): Drawable = ClaySphereDrawable(
        density = context.resources.displayMetrics.density,
        lightColor = ContextCompat.getColor(context, R.color.clay_primary_light),
        baseColor = ContextCompat.getColor(context, R.color.clay_primary),
        darkColor = ContextCompat.getColor(context, R.color.clay_primary_dark),
        shadowColor = ContextCompat.getColor(context, R.color.clay_shadow_soft)
    )

    fun attachTactilePress(view: View, pressedScale: Float = 0.95f) {
        view.setOnTouchListener { v, event ->
            if (isReducedMotion(v.context)) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(pressedScale)
                        .scaleY(pressedScale)
                        .setDuration(90L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(MOTION_QUICK_MS)
                        .setInterpolator(OvershootInterpolator(1.2f))
                        .start()
                }
            }
            false
        }
    }
}

class ClayRaisedDrawable(
    private val density: Float,
    private val cornerDp: Float,
    private val fillColor: Int,
    private val highlightColor: Int,
    private val shadowColor: Int,
    private val borderColor: Int,
    private val selectedStrokeColor: Int? = null,
    private val elevationDp: Float = 3.5f
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val shadowRect = RectF()
    private val highlightRect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val r = cornerDp * density
        val insetH = 1.5f * density
        val elev = elevationDp * density

        // Soft warm drop shadow beneath bottom/right edge
        shadowRect.set(
            b.left + insetH,
            b.top + elev * 0.85f,
            b.right - insetH,
            b.bottom - 0.5f * density
        )
        shadowPaint.color = Color.argb(120, Color.red(shadowColor), Color.green(shadowColor), Color.blue(shadowColor))
        canvas.drawRoundRect(shadowRect, r, r, shadowPaint)

        // Secondary ambient shadow for tactile lift
        shadowRect.set(
            b.left + insetH * 0.6f,
            b.top + elev * 0.45f,
            b.right - insetH * 0.6f,
            b.bottom - elev * 0.35f
        )
        shadowPaint.color = Color.argb(72, Color.red(shadowColor), Color.green(shadowColor), Color.blue(shadowColor))
        canvas.drawRoundRect(shadowRect, r, r, shadowPaint)

        // Main ceramic face with gentle top-to-bottom light gradient
        rect.set(
            b.left + insetH,
            b.top + 1f * density,
            b.right - insetH,
            b.bottom - elev
        )
        val topTint = blend(fillColor, highlightColor, 0.32f)
        fillPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            topTint, fillColor, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Inner top-left bevel highlight
        val bevelInset = 1.0f * density
        highlightRect.set(
            rect.left + bevelInset,
            rect.top + bevelInset,
            rect.right - bevelInset,
            rect.bottom - bevelInset
        )
        highlightPaint.strokeWidth = 1.15f * density
        highlightPaint.shader = LinearGradient(
            highlightRect.left, highlightRect.top,
            highlightRect.left, highlightRect.bottom,
            Color.argb(200, Color.red(highlightColor), Color.green(highlightColor), Color.blue(highlightColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(highlightRect, (r - bevelInset).coerceAtLeast(0f), (r - bevelInset).coerceAtLeast(0f), highlightPaint)

        // Crisp subtle rim border (or active selection accent rim)
        borderPaint.color = selectedStrokeColor ?: borderColor
        borderPaint.strokeWidth = (if (selectedStrokeColor != null) 2.2f else 0.9f) * density
        canvas.drawRoundRect(rect, r, r, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class ClayRecessedDrawable(
    private val density: Float,
    private val cornerDp: Float,
    private val fillColor: Int,
    private val innerShadowColor: Int,
    private val innerHighlightColor: Int,
    private val borderColor: Int,
    private val selectedStrokeColor: Int? = null
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bottomHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val clipPath = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val r = cornerDp * density
        val inset = 1.2f * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)

        // Slightly darker top-to-lighter bottom recessed fill
        val deeper = blend(fillColor, innerShadowColor, 0.25f)
        fillPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            deeper, fillColor, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, fillPaint)

        // Clipped top/left inner shadow bands to give sunken clay cavity depth
        val save = canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val shadowBand = 7.5f * density
        innerShadowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + shadowBand,
            Color.argb(115, Color.red(innerShadowColor), Color.green(innerShadowColor), Color.blue(innerShadowColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + shadowBand, innerShadowPaint)

        innerShadowPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left + shadowBand * 0.7f, rect.top,
            Color.argb(72, Color.red(innerShadowColor), Color.green(innerShadowColor), Color.blue(innerShadowColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect.left, rect.top, rect.left + shadowBand * 0.7f, rect.bottom, innerShadowPaint)

        // Soft bottom-edge bounce highlight inside cavity
        bottomHighlightPaint.strokeWidth = 1.2f * density
        bottomHighlightPaint.shader = LinearGradient(
            rect.left, rect.bottom - 6f * density, rect.left, rect.bottom,
            Color.TRANSPARENT,
            Color.argb(180, Color.red(innerHighlightColor), Color.green(innerHighlightColor), Color.blue(innerHighlightColor)),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            rect.left + density, rect.top + density, rect.right - density, rect.bottom - density,
            (r - density).coerceAtLeast(0f), (r - density).coerceAtLeast(0f), bottomHighlightPaint
        )
        canvas.restoreToCount(save)

        borderPaint.color = selectedStrokeColor ?: borderColor
        borderPaint.strokeWidth = (if (selectedStrokeColor != null) 2.2f else 1.0f) * density
        canvas.drawRoundRect(rect, r, r, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class ClayPrimaryPillDrawable(
    private val density: Float,
    private val cornerDp: Float,
    private val topColor: Int,
    private val midColor: Int,
    private val bottomColor: Int,
    private val borderColor: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val r = cornerDp * density
        val inset = 1.2f * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset * 1.5f)
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(topColor, midColor, bottomColor),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, r, r, paint)

        borderPaint.color = borderColor
        borderPaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, r, r, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class ClaySphereDrawable(
    private val density: Float,
    private val lightColor: Int,
    private val baseColor: Int,
    private val darkColor: Int,
    private val shadowColor: Int
) : Drawable() {
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val maxR = minOf(b.width(), b.height()) / 2f
        val r = (maxR - 3f * density).coerceAtLeast(4f)

        // Soft warm contact shadow
        shadowPaint.shader = RadialGradient(
            cx, cy + 3f * density, r * 1.08f,
            intArrayOf(
                Color.argb(120, Color.red(darkColor), Color.green(darkColor), Color.blue(darkColor)),
                Color.argb(55, Color.red(shadowColor), Color.green(shadowColor), Color.blue(shadowColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.55f, 0.82f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy + 2.5f * density, r * 1.05f, shadowPaint)

        // Ceramic dome radial lighting
        bodyPaint.shader = RadialGradient(
            cx - r * 0.28f, cy - r * 0.30f, r * 1.35f,
            intArrayOf(lightColor, baseColor, darkColor),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy - 0.5f * density, r, bodyPaint)

        // Tactile ceramic bevel ring
        rimPaint.strokeWidth = 1.4f * density
        rimPaint.shader = LinearGradient(
            cx, cy - r, cx, cy + r,
            Color.argb(120, 255, 255, 255),
            Color.argb(80, Color.red(darkColor), Color.green(darkColor), Color.blue(darkColor)),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy - 0.5f * density, r - 0.9f * density, rimPaint)
    }

    override fun setAlpha(alpha: Int) {
        bodyPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bodyPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private fun blend(a: Int, b: Int, ratio: Float): Int {
    val inv = 1f - ratio
    return Color.argb(
        (Color.alpha(a) * inv + Color.alpha(b) * ratio).toInt(),
        (Color.red(a) * inv + Color.red(b) * ratio).toInt(),
        (Color.green(a) * inv + Color.green(b) * ratio).toInt(),
        (Color.blue(a) * inv + Color.blue(b) * ratio).toInt()
    )
}
