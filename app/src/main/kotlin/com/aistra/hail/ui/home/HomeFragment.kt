package com.aistra.hail.ui.home

import android.graphics.Color
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.viewpager2.widget.ViewPager2
import com.aistra.hail.R
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.HailData
import com.aistra.hail.app.HailData.tags
import com.aistra.hail.databinding.FragmentHomeBinding
import com.aistra.hail.extensions.applyDefaultInsetter
import com.aistra.hail.extensions.isLandscape
import com.aistra.hail.extensions.isRtl
import com.aistra.hail.extensions.paddingRelative
import com.aistra.hail.ui.clay.ClayStyle
import com.aistra.hail.ui.main.MainFragment
import kotlin.math.roundToInt

class HomeFragment : MainFragment() {
    var multiselect: Boolean = false
    val selectedList: MutableList<AppInfo> = mutableListOf()
    private var _binding: FragmentHomeBinding? = null
    val binding get() = _binding!!

    var selectedTagPosition: Int = 0
        private set
    var onActiveTagLongClick: (() -> Unit)? = null

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedTagPosition = position
            renderTagSegments()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        binding.homeControlTray.background = ClayStyle.recessedDrawable(requireContext(), cornerDp = 20f)
        binding.tagTabsContainer.background = ClayStyle.recessedDrawable(
            context = requireContext(),
            cornerDp = 16f,
            fillColor = ContextCompat.getColor(requireContext(), R.color.clay_surface_recessed),
            borderColor = Color.TRANSPARENT
        )
        binding.homeStatusText.apply {
            typeface = ClayStyle.typeface(requireContext(), 500)
            setOnClickListener { activity.navigateToDestination(R.id.nav_settings) }
        }
        binding.pager.adapter = HomeAdapter(this)
        binding.pager.registerOnPageChangeCallback(pageChangeCallback)
        binding.homeControlTray.applyDefaultInsetter {
            paddingRelative(isRtl, start = !activity.isLandscape, end = true)
        }
        renderTagSegments()
        return binding.root
    }

    fun renderTagSegments() {
        if (_binding == null) return
        val multi = tags.size > 1
        binding.tagTabsScroll.isVisible = multi
        if (!multi) {
            binding.tagTabsContainer.removeAllViews()
            (binding.homeStatusText.layoutParams as? LinearLayout.LayoutParams)?.topMargin = 0
            return
        }
        (binding.homeStatusText.layoutParams as? LinearLayout.LayoutParams)?.topMargin =
            ClayStyle.dp(requireContext(), 6f).roundToInt()

        val container = binding.tagTabsContainer
        container.removeAllViews()
        val activeIndex = selectedTagPosition.coerceIn(0, tags.lastIndex)
        val useEqualWeights = tags.size <= 4
        val textPrimary = ContextCompat.getColor(requireContext(), R.color.clay_text_primary)
        val textSecondary = ContextCompat.getColor(requireContext(), R.color.clay_text_secondary)

        tags.forEachIndexed { index, pair ->
            val selected = index == activeIndex
            val tv = TextView(requireContext()).apply {
                text = HailData.getDisplayTagName(pair, requireContext())
                gravity = Gravity.CENTER
                maxLines = 1
                textSize = 13f
                includeFontPadding = false
                setTextColor(if (selected) textPrimary else textSecondary)
                typeface = ClayStyle.typeface(requireContext(), if (selected) 700 else 500)
                setPadding(
                    ClayStyle.dp(requireContext(), 14f).roundToInt(),
                    0,
                    ClayStyle.dp(requireContext(), 14f).roundToInt(),
                    0
                )
                background = if (selected) {
                    ClayStyle.raisedDrawable(requireContext(), cornerDp = 15f, elevationDp = 2.0f)
                } else null
                setOnClickListener {
                    if (binding.pager.currentItem != index) {
                        binding.pager.setCurrentItem(index, true)
                    }
                }
                setOnLongClickListener {
                    if (index == selectedTagPosition) {
                        onActiveTagLongClick?.invoke()
                        true
                    } else {
                        binding.pager.setCurrentItem(index, true)
                        true
                    }
                }
            }
            val lp = if (useEqualWeights) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)
            }
            container.addView(tv, lp)
        }
    }

    fun updateStatusSummary(
        modeLabel: String,
        frozenCount: Int,
        totalCount: Int,
        whitelistCount: Int,
        visible: Boolean
    ) {
        if (_binding == null) return
        val hasMultiTags = tags.size > 1
        binding.homeControlTray.isVisible = visible || hasMultiTags
        binding.homeStatusText.isVisible = visible
        if (!visible) return

        val raw = getString(R.string.home_status_summary, modeLabel, frozenCount, totalCount, whitelistCount)
        val ratio = "$frozenCount/$totalCount"
        val span = SpannableString(raw)
        val ratioStart = raw.indexOf(ratio)
        if (ratioStart >= 0) {
            span.setSpan(
                ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.clay_primary)),
                ratioStart,
                ratioStart + ratio.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            span.setSpan(
                StyleSpan(android.graphics.Typeface.BOLD),
                ratioStart,
                ratioStart + ratio.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        binding.homeStatusText.text = span
    }

    fun setTabsVisibleForSearch(show: Boolean) {
        if (_binding == null) return
        binding.homeControlTray.isVisible = show
    }

    override fun onDestroyView() {
        binding.pager.unregisterOnPageChangeCallback(pageChangeCallback)
        multiselect = false
        selectedList.clear()
        onActiveTagLongClick = null
        super.onDestroyView()
        _binding = null
    }
}
