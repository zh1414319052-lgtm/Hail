package com.aistra.hail.ui.home

import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistra.hail.R
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.HailData
import com.aistra.hail.ui.clay.ClayStyle
import com.aistra.hail.utils.AppIconCache
import com.aistra.hail.utils.HPackages.myUserId
import kotlinx.coroutines.Job

class PagerAdapter(
    private val selectedList: List<AppInfo>,
    private val flags: MutableMap<String, Int> = mutableMapOf()
) : ListAdapter<AppInfo, PagerAdapter.ViewHolder>(HomeDiff(selectedList, flags)) {
    private var loadIconJob: Job? = null
    lateinit var onItemClickListener: OnItemClickListener
    lateinit var onItemLongClickListener: OnItemLongClickListener

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder = ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_home, parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val info = currentList[position]
        flags[info.packageName] = info.getFlag(selectedList)
        holder.itemView.run {
            val isFrozen = info.state == AppInfo.State.FROZEN
            val isSelected = info in selectedList
            val strokeColor = if (isSelected) ContextCompat.getColor(context, R.color.clay_primary) else null

            // Style C 2.5D Tactile contrast: raised ivory when active/unfrozen, recessed warm stone when frozen
            background = if (isFrozen) {
                ClayStyle.recessedDrawable(
                    context = context,
                    cornerDp = 20f,
                    fillColor = ContextCompat.getColor(context, R.color.clay_surface_frozen),
                    selectedStrokeColor = strokeColor
                )
            } else {
                ClayStyle.raisedDrawable(
                    context = context,
                    cornerDp = 20f,
                    selectedStrokeColor = strokeColor,
                    elevationDp = 3.5f
                )
            }
            ClayStyle.attachTactilePress(this, 0.95f)
            setOnClickListener { onItemClickListener.onItemClick(info) }
            setOnLongClickListener { onItemLongClickListener.onItemLongClick(info) }

            findViewById<ImageView>(R.id.app_icon).run {
                alpha = if (isFrozen && HailData.grayscaleIcon) 0.78f else 1f
                info.applicationInfo?.let {
                    loadIconJob = AppIconCache.loadIconBitmapAsync(
                        context,
                        it,
                        myUserId,
                        this,
                        HailData.grayscaleIcon && isFrozen
                    )
                } ?: run {
                    setImageDrawable(context.packageManager.defaultActivityIcon)
                    colorFilter = null
                }
            }

            // Uniform top-right ribbon/shield status indicators (no inline emoji clutter)
            val badgePrimary = findViewById<ImageView>(R.id.badge_primary)
            val badgeSecondary = findViewById<ImageView>(R.id.badge_secondary)
            badgePrimary.isVisible = false
            badgeSecondary.isVisible = false
            when {
                isFrozen -> {
                    badgePrimary.setImageResource(R.drawable.ic_clay_ribbon_frozen)
                    badgePrimary.isVisible = true
                    if (info.whitelisted) {
                        badgeSecondary.setImageResource(R.drawable.ic_clay_ribbon_shield)
                        badgeSecondary.isVisible = true
                    } else if (info.pinned) {
                        badgeSecondary.setImageResource(R.drawable.ic_clay_ribbon_pin)
                        badgeSecondary.isVisible = true
                    }
                }
                info.whitelisted -> {
                    badgePrimary.setImageResource(R.drawable.ic_clay_ribbon_shield)
                    badgePrimary.isVisible = true
                    if (info.pinned) {
                        badgeSecondary.setImageResource(R.drawable.ic_clay_ribbon_pin)
                        badgeSecondary.isVisible = true
                    }
                }
                info.pinned -> {
                    badgePrimary.setImageResource(R.drawable.ic_clay_ribbon_pin)
                    badgePrimary.isVisible = true
                }
            }

            findViewById<TextView>(R.id.app_name).run {
                text = info.name
                typeface = ClayStyle.typeface(context, if (isSelected) 700 else 500)
                setTextColor(
                    when {
                        isSelected -> ContextCompat.getColor(context, R.color.clay_primary)
                        info.state == AppInfo.State.NOT_FOUND -> ContextCompat.getColor(context, R.color.clay_error)
                        isFrozen && HailData.grayscaleIcon -> ContextCompat.getColor(context, R.color.clay_text_primary)
                        else -> ContextCompat.getColor(context, R.color.clay_text_primary)
                    }
                )
                alpha = if (isFrozen && HailData.grayscaleIcon) 0.88f else 1f
                val effectiveSize = (HailData.homeFontSize - 1f).coerceIn(11f, 15f)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, effectiveSize)
            }
        }
    }

    fun onDestroy() {
        if (loadIconJob?.isActive == true) loadIconJob?.cancel()
    }

    private class HomeDiff(
        private val selectedList: List<AppInfo>, private val flags: Map<String, Int>
    ) : DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean = oldItem == newItem

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean =
            flags[oldItem.packageName] == newItem.getFlag(selectedList)
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

    interface OnItemClickListener {
        fun onItemClick(info: AppInfo)
    }

    interface OnItemLongClickListener {
        fun onItemLongClick(info: AppInfo): Boolean
    }
}

private fun AppInfo.getFlag(selectedList: List<AppInfo>) =
    (1 shl state.ordinal) or (this in selectedList).shl(3) or whitelisted.shl(4) or pinned.shl(5)

private fun Boolean.shl(bitCount: Int) = if (this) 1 shl bitCount else 0
