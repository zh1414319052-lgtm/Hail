package com.aistra.hail.ui.clay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.aistra.hail.R
import kotlin.math.roundToInt

/**
 * Style C Floating Ceramic Island Dock with animated central cradle notch and
 * tactile 2.5D spherical Freeze primary button (shown on Home, smoothly collapsed on other tabs).
 */
class TactileBottomDockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    data class TabSpec(
        @IdRes val destinationId: Int,
        @StringRes val labelRes: Int,
        @DrawableRes val iconRes: Int
    )

    private val tabs = listOf(
        TabSpec(R.id.nav_home, R.string.title_home, R.drawable.ic_round_frozen),
        TabSpec(R.id.nav_apps, R.string.title_apps, R.drawable.ic_clay_nav_apps),
        TabSpec(R.id.nav_settings, R.string.title_settings, R.drawable.ic_outline_settings),
        TabSpec(R.id.nav_about, R.string.title_about, R.drawable.ic_outline_info)
    )

    private val density = context.resources.displayMetrics.density
    private val dockMarginH = (12f * density)
    private val dockHeight = (62f * density)
    private val dockCorner = (31f * density)
    private val topOffset = (16f * density)
    private val fabSize = (60f * density).roundToInt()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dockPath = Path()
    private val shadowPath = Path()

    private val tabContainer: LinearLayout
    private val centerSpacer: View
    private val centerFreezeBtn: FrameLayout
    private val tabViews = mutableMapOf<Int, TabItemViews>()

    private var selectedDestinationId: Int = R.id.nav_home
    private var notchProgress: Float = 1f // 1f = Home (center button visible), 0f = other pages (even 4 tabs)
    private var notchAnimator: ValueAnimator? = null

    var onTabSelected: ((Int) -> Unit)? = null
    var onCenterFreezeClick: (() -> Unit)? = null
    var onCenterFreezeLongClick: (() -> Boolean)? = null

    private class TabItemViews(
        val root: LinearLayout,
        val pill: LinearLayout,
        val icon: ImageView,
        val label: TextView
    )

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false

        tabContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        centerSpacer = View(context)

        tabs.forEachIndexed { index, spec ->
            if (index == 2) {
                tabContainer.addView(
                    centerSpacer,
                    LinearLayout.LayoutParams((74f * density).roundToInt(), LayoutParams.MATCH_PARENT)
                )
            }
            val item = createTabItem(spec)
            tabViews[spec.destinationId] = item
            tabContainer.addView(
                item.root,
                LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
            )
        }

        val containerParams = LayoutParams(
            LayoutParams.MATCH_PARENT,
            dockHeight.roundToInt(),
            Gravity.TOP
        ).apply {
            topMargin = topOffset.roundToInt()
            marginStart = (dockMarginH + 6f * density).roundToInt()
            marginEnd = (dockMarginH + 6f * density).roundToInt()
        }
        addView(tabContainer, containerParams)

        // Tactile spherical freeze primary button nestled in the dock cradle
        centerFreezeBtn = FrameLayout(context).apply {
            background = ClayStyle.sphereFreezeDrawable(context)
            contentDescription = context.getString(R.string.action_freeze_non_whitelisted)
            isClickable = true
            isFocusable = true
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_round_frozen)
                setColorFilter(ContextCompat.getColor(context, R.color.clay_on_primary))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val iconSize = (30f * density).roundToInt()
            addView(icon, LayoutParams(iconSize, iconSize, Gravity.CENTER))
            ClayStyle.attachTactilePress(this, 0.91f)
            setOnClickListener { onCenterFreezeClick?.invoke() }
            setOnLongClickListener { onCenterFreezeLongClick?.invoke() ?: false }
        }
        val fabParams = LayoutParams(fabSize, fabSize, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (2f * density).roundToInt()
        }
        addView(centerFreezeBtn, fabParams)

        updateSelectionVisuals()
    }

    private fun createTabItem(spec: TabSpec): TabItemViews {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(spec.labelRes)
            setOnClickListener {
                if (selectedDestinationId != spec.destinationId) {
                    onTabSelected?.invoke(spec.destinationId)
                }
            }
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumWidth = (66f * density).roundToInt()
            setPadding(
                (14f * density).roundToInt(),
                (5f * density).roundToInt(),
                (14f * density).roundToInt(),
                (5f * density).roundToInt()
            )
        }
        val icon = ImageView(context).apply {
            setImageResource(spec.iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val iconSize = (22f * density).roundToInt()
        pill.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize))

        val label = TextView(context).apply {
            setText(spec.labelRes)
            textSize = 11f
            maxLines = 1
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        pill.addView(
            label,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = (2f * density).roundToInt()
            }
        )
        root.addView(
            pill,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, (48f * density).roundToInt())
        )
        ClayStyle.attachTactilePress(pill, 0.94f)
        return TabItemViews(root, pill, icon, label)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = (topOffset + dockHeight + 10f * density).roundToInt() + paddingTop + paddingBottom
        val resolvedHeightSpec = MeasureSpec.makeMeasureSpec(desiredHeight, MeasureSpec.EXACTLY)
        super.onMeasure(widthMeasureSpec, resolvedHeightSpec)
    }

    fun setSelectedDestination(@IdRes destinationId: Int) {
        selectedDestinationId = destinationId
        updateSelectionVisuals()
        setCenterFreezeVisible(destinationId == R.id.nav_home)
    }

    fun setCenterFreezeVisible(visible: Boolean) {
        val target = if (visible) 1f else 0f
        if (notchProgress == target && notchAnimator == null) {
            applyNotchProgress(target)
            return
        }
        notchAnimator?.cancel()
        if (ClayStyle.isReducedMotion(context)) {
            applyNotchProgress(target)
            return
        }
        notchAnimator = ValueAnimator.ofFloat(notchProgress, target).apply {
            duration = ClayStyle.MOTION_NORMAL_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { applyNotchProgress(it.animatedValue as Float) }
            start()
        }
    }

    private fun applyNotchProgress(progress: Float) {
        notchProgress = progress.coerceIn(0f, 1f)
        val lp = centerSpacer.layoutParams as LinearLayout.LayoutParams
        val newW = (74f * density * notchProgress).roundToInt()
        if (lp.width != newW) {
            lp.width = newW
            centerSpacer.layoutParams = lp
        }
        centerFreezeBtn.apply {
            visibility = if (notchProgress <= 0.02f) View.INVISIBLE else View.VISIBLE
            alpha = notchProgress
            val s = 0.72f + 0.28f * notchProgress
            scaleX = s
            scaleY = s
            translationY = (1f - notchProgress) * 14f * density
        }
        invalidate()
    }

    private fun updateSelectionVisuals() {
        val activeColor = ContextCompat.getColor(context, R.color.clay_primary)
        val inactiveColor = ContextCompat.getColor(context, R.color.clay_text_primary)
        val activeContainer = ContextCompat.getColor(context, R.color.clay_primary_container)
        val showPillOnSelected = selectedDestinationId != R.id.nav_home

        tabViews.forEach { (id, views) ->
            val selected = id == selectedDestinationId
            views.icon.setColorFilter(if (selected) activeColor else inactiveColor)
            views.label.setTextColor(if (selected) activeColor else inactiveColor)
            views.label.typeface = ClayStyle.typeface(context, if (selected) 700 else 500)
            views.pill.background = if (selected && showPillOnSelected) {
                ClayStyle.recessedDrawable(
                    context = context,
                    cornerDp = 22f,
                    fillColor = activeContainer,
                    borderColor = Color.TRANSPARENT
                )
            } else null
            views.root.isSelected = selected
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (w <= 0f) return

        val left = dockMarginH
        val right = w - dockMarginH
        val top = topOffset + paddingTop
        val bottom = top + dockHeight
        val cx = w / 2f

        buildDockPath(dockPath, left, top, right, bottom, cx, notchProgress)

        // Warm ambient drop shadow
        val shadowColor = ContextCompat.getColor(context, R.color.clay_shadow_soft)
        shadowPath.set(dockPath)
        shadowPath.offset(0f, 3.2f * density)
        shadowPaint.color = Color.argb(125, Color.red(shadowColor), Color.green(shadowColor), Color.blue(shadowColor))
        canvas.drawPath(shadowPath, shadowPaint)

        shadowPath.set(dockPath)
        shadowPath.offset(0f, 1.4f * density)
        shadowPaint.color = Color.argb(65, Color.red(shadowColor), Color.green(shadowColor), Color.blue(shadowColor))
        canvas.drawPath(shadowPath, shadowPaint)

        // Ceramic raised island face
        val surfaceColor = ContextCompat.getColor(context, R.color.clay_surface_raised)
        val highlightColor = ContextCompat.getColor(context, R.color.clay_highlight)
        bodyPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            highlightColor, surfaceColor, Shader.TileMode.CLAMP
        )
        canvas.drawPath(dockPath, bodyPaint)

        // Subtle inner top highlight + crisp warm rim
        highlightPaint.strokeWidth = 1.2f * density
        highlightPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            Color.argb(210, Color.red(highlightColor), Color.green(highlightColor), Color.blue(highlightColor)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(dockPath, highlightPaint)

        borderPaint.color = ContextCompat.getColor(context, R.color.clay_border)
        borderPaint.strokeWidth = 1f * density
        canvas.drawPath(dockPath, borderPaint)
    }

    /**
     * Draws a pill-shaped island with an optional smooth cradle notch in the top-center
     * that hugs the spherical Freeze button like Style C's master design.
     */
    private fun buildDockPath(
        path: Path,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cx: Float,
        notch: Float
    ) {
        path.reset()
        val r = dockCorner.coerceAtMost((bottom - top) / 2f)
        if (notch <= 0.01f) {
            path.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW)
            return
        }

        val cradleHalfW = (42f * density) * notch
        val cradleDepth = (32f * density) * notch
        val shoulder = (14f * density) * notch

        path.moveTo(left + r, top)
        path.lineTo(cx - cradleHalfW - shoulder, top)

        // Left smooth shoulder curving down into the circular cradle
        path.cubicTo(
            cx - cradleHalfW + (2f * density * notch), top,
            cx - cradleHalfW + (8f * density * notch), top + cradleDepth,
            cx, top + cradleDepth
        )
        // Right smooth shoulder rising back up to top edge
        path.cubicTo(
            cx + cradleHalfW - (8f * density * notch), top + cradleDepth,
            cx + cradleHalfW - (2f * density * notch), top,
            cx + cradleHalfW + shoulder, top
        )

        path.lineTo(right - r, top)
        path.arcTo(RectF(right - 2 * r, top, right, bottom), -90f, 180f, false)
        path.lineTo(left + r, bottom)
        path.arcTo(RectF(left, top, left + 2 * r, bottom), 90f, 180f, false)
        path.close()
    }

    override fun onDetachedFromWindow() {
        notchAnimator?.cancel()
        notchAnimator = null
        super.onDetachedFromWindow()
    }
}
