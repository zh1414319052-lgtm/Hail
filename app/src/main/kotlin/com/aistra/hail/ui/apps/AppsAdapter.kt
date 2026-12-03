package com.aistra.hail.ui.apps

import android.content.pm.ApplicationInfo
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistra.hail.R
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.databinding.ItemAppsBinding
import com.aistra.hail.ui.clay.ClayStyle
import com.aistra.hail.utils.AppIconCache
import com.aistra.hail.utils.HPackages
import kotlinx.coroutines.Job

class AppsAdapter : ListAdapter<ApplicationInfo, AppsAdapter.ViewHolder>(DIFF) {

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ApplicationInfo>() {
            override fun areItemsTheSame(
                oldItem: ApplicationInfo, newItem: ApplicationInfo
            ): Boolean = oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: ApplicationInfo, newItem: ApplicationInfo): Boolean =
                oldItem.flags and ApplicationInfo.FLAG_INSTALLED == newItem.flags and ApplicationInfo.FLAG_INSTALLED
        }
    }

    lateinit var onItemClickListener: OnItemClickListener
    lateinit var onItemCheckedChangeListener: OnItemCheckedChangeListener
    private var loadIconJob: Job? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder = ViewHolder(
        ItemAppsBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val info = currentList[position]
        holder.bindInfo(info)
    }

    fun onDestroy() {
        if (loadIconJob?.isActive == true) loadIconJob?.cancel()
    }

    inner class ViewHolder(private val binding: ItemAppsBinding) : RecyclerView.ViewHolder(binding.root) {
        lateinit var info: ApplicationInfo
        private val pkg get() = info.packageName
        private var updating = false

        init {
            binding.root.apply {
                background = ClayStyle.raisedDrawable(context, cornerDp = 18f, elevationDp = 3f)
                ClayStyle.attachTactilePress(this, 0.975f)
                setOnClickListener { onItemClickListener.onItemClick(binding.appStar) }
                isLongClickable = true
            }
            binding.clayCheckBox.setOnClickListener {
                onItemClickListener.onItemClick(binding.appStar)
            }
            binding.appStar.setOnCheckedChangeListener { button, isChecked ->
                if (!updating) {
                    onItemCheckedChangeListener.onItemCheckedChange(button, isChecked, pkg)
                    renderCheckVisual(button.isChecked)
                }
            }
        }

        private fun renderCheckVisual(checked: Boolean) {
            val ctx = binding.root.context
            binding.clayCheckBox.background = if (checked) {
                ClayStyle.primaryPillDrawable(ctx, cornerDp = 8f)
            } else {
                ClayStyle.recessedDrawable(ctx, cornerDp = 8f)
            }
            binding.clayCheckMark.isVisible = checked
        }

        fun bindInfo(info: ApplicationInfo) {
            updating = true
            this.info = info
            val ctx = binding.root.context
            val frozen = AppManager.isAppFrozen(pkg)
            val checkedApp = HailData.checkedList.find { it.packageName == pkg }
            val checked = checkedApp != null

            binding.appIcon.apply {
                alpha = if (HailData.grayscaleIcon && frozen) 0.78f else 1f
                loadIconJob = AppIconCache.loadIconBitmapAsync(
                    ctx, info, HPackages.myUserId, this, HailData.grayscaleIcon && frozen
                )
            }
            binding.appName.apply {
                text = info.loadLabel(ctx.packageManager)
                typeface = ClayStyle.typeface(ctx, 600)
                setTextColor(
                    if (HPackages.isAppUninstalled(pkg)) ContextCompat.getColor(ctx, R.color.clay_error)
                    else ContextCompat.getColor(ctx, R.color.clay_text_primary)
                )
                alpha = if (HailData.grayscaleIcon && frozen) 0.85f else 1f
            }
            binding.appDesc.apply {
                text = pkg
                typeface = ClayStyle.typeface(ctx, 400)
                setTextColor(ContextCompat.getColor(ctx, R.color.clay_text_secondary))
            }
            binding.appStateTag.apply {
                val stateLabel = when {
                    frozen -> ctx.getString(R.string.chip_filter_frozen)
                    checkedApp?.whitelisted == true -> ctx.getString(R.string.chip_filter_whitelisted)
                    checked -> ctx.getString(R.string.chip_filter_unfrozen)
                    else -> null
                }
                isVisible = stateLabel != null
                if (stateLabel != null) {
                    text = stateLabel
                    typeface = ClayStyle.typeface(ctx, 600)
                    when {
                        frozen -> {
                            setTextColor(ContextCompat.getColor(ctx, R.color.clay_primary))
                            background = ClayStyle.recessedDrawable(
                                ctx, cornerDp = 8f,
                                fillColor = ContextCompat.getColor(ctx, R.color.clay_primary_container),
                                borderColor = android.graphics.Color.TRANSPARENT
                            )
                        }
                        checkedApp?.whitelisted == true -> {
                            setTextColor(ContextCompat.getColor(ctx, R.color.clay_accent_whitelist))
                            background = ClayStyle.recessedDrawable(
                                ctx, cornerDp = 8f,
                                fillColor = ContextCompat.getColor(ctx, R.color.clay_surface_recessed),
                                borderColor = android.graphics.Color.TRANSPARENT
                            )
                        }
                        else -> {
                            setTextColor(ContextCompat.getColor(ctx, R.color.clay_text_secondary))
                            background = ClayStyle.recessedDrawable(
                                ctx, cornerDp = 8f,
                                fillColor = ContextCompat.getColor(ctx, R.color.clay_surface_recessed),
                                borderColor = android.graphics.Color.TRANSPARENT
                            )
                        }
                    }
                }
            }
            binding.appStar.isChecked = checked
            renderCheckVisual(checked)
            updating = false
        }
    }

    interface OnItemClickListener {
        fun onItemClick(buttonView: CompoundButton)
    }

    interface OnItemCheckedChangeListener {
        fun onItemCheckedChange(buttonView: CompoundButton, isChecked: Boolean, packageName: String)
    }
}
