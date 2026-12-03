package com.aistra.hail.ui.home

import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aistra.hail.BuildConfig
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailApi
import com.aistra.hail.app.HailApi.addTag
import com.aistra.hail.app.HailData
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.app.WorkingModePolicy
import com.aistra.hail.databinding.DialogInputBinding
import com.aistra.hail.databinding.FragmentPagerBinding
import com.aistra.hail.extensions.*
import com.aistra.hail.ui.clay.ClayStyle
import com.aistra.hail.ui.common.OperationLogDialog
import com.aistra.hail.ui.main.MainFragment
import com.aistra.hail.ui.theme.AppTheme
import com.aistra.hail.utils.*
import com.aistra.hail.widget.FreezeWidgetProvider
import com.aistra.hail.work.HWork
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class PagerFragment : MainFragment(), PagerAdapter.OnItemClickListener, PagerAdapter.OnItemLongClickListener,
    MenuProvider {
    private enum class HomeStatusFilter { ALL, UNFROZEN, FROZEN, WHITELISTED }

    private var query: String = String()
    private var statusFilter: HomeStatusFilter = HomeStatusFilter.ALL
    private var _binding: FragmentPagerBinding? = null
    private val binding get() = _binding!!
    private lateinit var pagerAdapter: PagerAdapter
    private var currentSearchView: SearchView? = null
    private val homeFragment: HomeFragment? get() = parentFragment as? HomeFragment
    private var multiselect: Boolean
        set(value) {
            homeFragment?.multiselect = value
        }
        get() = homeFragment?.multiselect ?: false
    private val selectedList get() = homeFragment?.selectedList ?: mutableListOf()
    private val adapter: HomeAdapter? get() = homeFragment?.binding?.pager?.adapter as? HomeAdapter
    private val pageTagId: Int? get() = arguments?.takeIf { it.containsKey(ARG_TAG_ID) }?.getInt(ARG_TAG_ID)
    private val tag: Pair<String, Int>?
        get() = pageTagId?.let { id -> HailData.tags.find { it.second == id } }
            ?: homeFragment?.let { HailData.tags.getOrNull(it.selectedTagPosition) }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val menuHost = requireActivity() as MenuHost
        menuHost.addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
        _binding = FragmentPagerBinding.inflate(inflater, container, false)
        pagerAdapter = PagerAdapter(selectedList).apply {
            onItemClickListener = this@PagerFragment
            onItemLongClickListener = this@PagerFragment
        }

        // Style C tactile surfaces
        binding.modeIdleBanner.background = ClayStyle.raisedDrawable(requireContext(), cornerDp = 18f)
        binding.emptyCard.background = ClayStyle.raisedDrawable(requireContext(), cornerDp = 24f)
        binding.btnGoApps.setOnClickListener { activity.navigateToDestination(R.id.nav_apps) }
        binding.btnGoSettings.setOnClickListener { activity.navigateToDestination(R.id.nav_settings) }
        binding.btnBannerSettings.setOnClickListener { activity.navigateToDestination(R.id.nav_settings) }

        setupFilterButtons()

        binding.recyclerView.run {
            layoutManager = GridLayoutManager(
                activity, resources.getInteger(
                    if (HailData.compactIcon) R.integer.home_span_compact else R.integer.home_span
                )
            )
            adapter = pagerAdapter
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    super.onScrollStateChanged(recyclerView, newState)
                    when (newState) {
                        RecyclerView.SCROLL_STATE_IDLE -> if (activity.isLandscape) {
                            activity.fab.postDelayed({ if (activity.fab.tag == true) activity.fab.show() }, 800)
                        }

                        RecyclerView.SCROLL_STATE_DRAGGING -> {
                            currentSearchView?.clearFocus()
                            if (activity.isLandscape) activity.fab.hide()
                        }
                    }
                }
            })
            applyDefaultInsetter { paddingRelative(isRtl, bottom = true) }
        }

        binding.refresh.apply {
            setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.clay_primary))
            setProgressBackgroundColorSchemeColor(ContextCompat.getColor(requireContext(), R.color.clay_surface_raised))
            setOnRefreshListener {
                updateCurrentList()
                binding.refresh.isRefreshing = false
            }
            applyDefaultInsetter { marginRelative(isRtl, start = !isLandscape, end = true) }
        }
        return binding.root
    }

    private fun filterButtonMap(): Map<HomeStatusFilter, TextView> = mapOf(
        HomeStatusFilter.ALL to binding.btnFilterAll,
        HomeStatusFilter.UNFROZEN to binding.btnFilterUnfrozen,
        HomeStatusFilter.FROZEN to binding.btnFilterFrozen,
        HomeStatusFilter.WHITELISTED to binding.btnFilterWhitelisted
    )

    private fun setupFilterButtons() {
        filterButtonMap().forEach { (filter, button) ->
            ClayStyle.attachTactilePress(button, 0.94f)
            button.setOnClickListener {
                if (statusFilter != filter) {
                    statusFilter = filter
                    renderFilterButtons()
                    updateCurrentList()
                }
            }
        }
        renderFilterButtons()
    }

    private fun renderFilterButtons() {
        val ctx = requireContext()
        val onPrimary = ContextCompat.getColor(ctx, R.color.clay_on_primary)
        val textPrimary = ContextCompat.getColor(ctx, R.color.clay_text_primary)
        filterButtonMap().forEach { (filter, button) ->
            val selected = filter == statusFilter
            button.background = if (selected) {
                ClayStyle.primaryPillDrawable(ctx, cornerDp = 15f)
            } else {
                ClayStyle.raisedDrawable(ctx, cornerDp = 15f, elevationDp = 2.6f)
            }
            button.setTextColor(if (selected) onPrimary else textPrimary)
            button.typeface = ClayStyle.typeface(ctx, if (selected) 700 else 500)
            button.isSelected = selected
        }
    }

    override fun onResume() {
        super.onResume()
        updateCurrentList()
        updateBarTitle()
        activity.refreshToolbarTray()
        homeFragment?.onActiveTagLongClick = {
            if (isResumed) showTagDialog()
        }
        activity.setCenterFreezeAction(
            onClick = {
                setListFrozen(true, pagerAdapter.currentList.filterNot { it.whitelisted })
            },
            onLongClick = {
                setListFrozen(true)
                true
            }
        )
    }

    private fun currentModeDisplayName(): String {
        val entries = resources.getStringArray(R.array.working_mode_entries)
        val idx = HailData.WORKING_MODE_VALUES.indexOf(HailData.workingMode).takeIf { it in entries.indices } ?: 0
        return entries[idx]
    }

    private fun updateCurrentList() {
        val tagScoped = HailData.checkedList.filter {
            if (query.isEmpty()) tag?.second?.let { tagId -> tagId in it.tagIdList } ?: false
            else ((HailData.nineKeySearch && NineKeySearch.search(
                query, it.packageName, it.name.toString()
            )) || FuzzySearch.search(it.packageName, query) || FuzzySearch.search(
                it.name.toString(), query
            ) || PinyinSearch.searchPinyinAll(it.name.toString(), query))
        }

        val isIdle = HailData.workingMode == HailData.MODE_DEFAULT
        val isSearching = query.isNotEmpty()

        val installedInScope = tagScoped.filter { it.applicationInfo != null }
        val frozenCount = installedInScope.count { AppManager.isAppFrozen(it.packageName) }
        val whitelistCount = tagScoped.count { it.whitelisted }

        val showStatusSection = !isSearching && tagScoped.isNotEmpty()
        homeFragment?.updateStatusSummary(
            modeLabel = currentModeDisplayName(),
            frozenCount = frozenCount,
            totalCount = installedInScope.size,
            whitelistCount = whitelistCount,
            visible = showStatusSection
        )
        binding.homeFilterRow.isVisible = showStatusSection

        val filtered = if (isSearching) tagScoped else when (statusFilter) {
            HomeStatusFilter.ALL -> tagScoped
            HomeStatusFilter.UNFROZEN -> tagScoped.filter {
                it.applicationInfo != null && !AppManager.isAppFrozen(it.packageName)
            }

            HomeStatusFilter.FROZEN -> tagScoped.filter {
                it.applicationInfo != null && AppManager.isAppFrozen(it.packageName)
            }

            HomeStatusFilter.WHITELISTED -> tagScoped.filter { it.whitelisted }
        }.sortedWith(NameComparator)

        val finalList = if (isSearching) tagScoped.sortedWith(NameComparator) else filtered

        binding.modeIdleBanner.isVisible = isIdle && tagScoped.isNotEmpty()
        binding.emptyContainer.isVisible = finalList.isEmpty()
        if (finalList.isEmpty()) {
            val isFilteredEmpty = !isSearching && tagScoped.isNotEmpty() && statusFilter != HomeStatusFilter.ALL
            binding.empty.setText(
                when {
                    isSearching -> R.string.msg_search_no_result
                    isFilteredEmpty -> R.string.msg_filter_no_result
                    else -> R.string.nothing_here
                }
            )
            val showOnboarding = !isSearching && !isFilteredEmpty
            binding.emptyGuide.isVisible = showOnboarding
            binding.emptyActions.isVisible = showOnboarding
            binding.btnGoSettings.isVisible = showOnboarding && isIdle
        }
        pagerAdapter.submitList(finalList)
        app.setAutoFreezeService()
        FreezeWidgetProvider.requestUpdateAll(app)
    }

    private fun updateBarTitle() {
        activity.supportActionBar?.title =
            if (multiselect) getString(R.string.msg_selected, selectedList.size.toString())
            else getString(R.string.app_name)
    }

    override fun onItemClick(info: AppInfo) {
        if (multiselect) {
            if (info in selectedList) selectedList.remove(info)
            else selectedList.add(info)
            updateCurrentList()
            updateBarTitle()
            return
        }
        if (info.applicationInfo == null) {
            Snackbar.make(activity.snackbarAnchorView, R.string.app_not_installed, Snackbar.LENGTH_LONG)
                .setAnchorView(activity.snackbarAnchorView)
                .setAction(R.string.action_remove_home) { removeCheckedApp(info.packageName) }.show()
            return
        }
        launchApp(info.packageName)
    }

    override fun onItemLongClick(info: AppInfo): Boolean {
        if (info.applicationInfo == null && (!multiselect || info !in selectedList)) {
            exportToClipboard(listOf(info))
            return true
        }
        if (info in selectedList) {
            onMultiSelect()
            return true
        }
        val pkg = info.packageName
        val frozen = AppManager.isAppFrozen(pkg)
        val actionText = getString(if (frozen) R.string.action_unfreeze else R.string.action_freeze)

        val actions = buildList<Pair<Int, () -> Unit>> {
            add(R.string.action_launch to { launchApp(pkg) })
            if (!frozen) {
                add(R.string.action_freeze to { setListFrozen(true, listOf(info)) })
            } else {
                add(R.string.action_unfreeze to { setListFrozen(false, listOf(info)) })
                add(R.string.action_temp_unfreeze to { showTempUnfreezeDialog(info) })
            }
            add(R.string.action_deferred_task to {
                val values = resources.getIntArray(R.array.deferred_task_values)
                val entries = arrayOfNulls<String>(values.size)
                values.forEachIndexed { i, it ->
                    entries[i] = resources.getQuantityString(R.plurals.deferred_task_entry, it, it)
                }
                MaterialAlertDialogBuilder(activity).setTitle(R.string.action_deferred_task)
                    .setItems(entries) { _, i ->
                        HWork.setDeferredFrozen(pkg, !frozen, values[i].toLong())
                        Snackbar.make(
                            activity.snackbarAnchorView, resources.getQuantityString(
                                R.plurals.msg_deferred_task, values[i], values[i], actionText, info.name
                            ), Snackbar.LENGTH_INDEFINITE
                        ).setAnchorView(activity.snackbarAnchorView)
                            .setAction(R.string.action_undo) { HWork.cancelWork(pkg) }.show()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            })
            add((if (info.pinned) R.string.action_unpin else R.string.action_pin) to {
                info.pinned = !info.pinned
                HailData.saveApps()
                updateCurrentList()
            })
            add((if (info.whitelisted) R.string.action_remove_whitelist else R.string.action_whitelist) to {
                info.whitelisted = !info.whitelisted
                HailData.saveApps()
                OperationLogStore.record(
                    action = if (info.whitelisted) OperationLogStore.ACTION_WHITELIST_ADD else OperationLogStore.ACTION_WHITELIST_REMOVE,
                    source = OperationLogStore.SOURCE_MANUAL,
                    summary = info.name.toString(),
                    success = true
                )
                updateCurrentList()
            })
            add(R.string.action_tag_set to { tagDialog(info) })
            add(R.string.action_add_pin_shortcut to {
                if (HailData.tags.size > 1) {
                    MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_unfreeze_tag)
                        .setItems(HailData.tags.map { t -> HailData.getDisplayTagName(t, requireContext()) }.toTypedArray()) { _, index ->
                            HShortcuts.addPinShortcut(
                                info,
                                pkg,
                                info.name,
                                HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg).addTag(HailData.tags[index].first)
                            )
                        }.setPositiveButton(R.string.action_skip) { _, _ ->
                            HShortcuts.addPinShortcut(
                                info, pkg, info.name, HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()
                } else {
                    HShortcuts.addPinShortcut(
                        info, pkg, info.name, HailApi.getIntentForPackage(HailApi.ACTION_LAUNCH, pkg)
                    )
                }
            })
            add(R.string.action_export_clipboard to { exportToClipboard(listOf(info)) })
            add(R.string.action_remove_home to { removeCheckedApp(pkg) })
            if (frozen) {
                add(R.string.action_unfreeze_remove_home to {
                    setListFrozen(false, listOf(info), false)
                    if (!AppManager.isAppFrozen(pkg)) removeCheckedApp(pkg)
                })
            }
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle(info.name)
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .setNeutralButton(R.string.action_details) { _, _ ->
                HUI.startActivity(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, HPackages.packageUri(pkg)
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        return true
    }

    private fun showTempUnfreezeDialog(info: AppInfo) {
        val values = intArrayOf(10, 15, 30, 60, 120)
        val entries = values.map { resources.getQuantityString(R.plurals.deferred_task_entry, it, it) }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.title_temp_unfreeze)
            .setItems(entries) { _, i ->
                val minutes = values[i]
                val pkg = info.packageName
                val unfroze = !AppManager.isAppFrozen(pkg) || AppManager.setAppFrozen(pkg, false)
                if (!unfroze) {
                    OperationLogStore.record(
                        action = OperationLogStore.ACTION_TEMP_UNFREEZE,
                        source = OperationLogStore.SOURCE_MANUAL,
                        summary = info.name.toString(),
                        success = false
                    )
                    HUI.showToast(R.string.permission_denied, true)
                    return@setItems
                }
                HWork.setDeferredFrozen(pkg, true, minutes.toLong())
                OperationLogStore.record(
                    action = OperationLogStore.ACTION_TEMP_UNFREEZE,
                    source = OperationLogStore.SOURCE_MANUAL,
                    summary = "${info.name} (${minutes}m)",
                    success = true
                )
                updateCurrentList()
                Snackbar.make(
                    activity.snackbarAnchorView,
                    getString(R.string.msg_temp_unfreeze, minutes, info.name),
                    Snackbar.LENGTH_LONG
                ).setAnchorView(activity.snackbarAnchorView)
                    .setAction(R.string.action_undo) { HWork.cancelWork(pkg) }.show()
                launchApp(pkg)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun cleanUninstalledApps() {
        val uninstalled = HailData.checkedList.filter { it.applicationInfo == null }
        if (uninstalled.isEmpty()) {
            HUI.showToast(R.string.msg_clean_uninstalled_empty)
            return
        }
        val preview = uninstalled.take(10).joinToString("\n") { "• ${it.packageName}" } +
            if (uninstalled.size > 10) "\n…" else ""
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.title_clean_uninstalled)
            .setMessage(getString(R.string.msg_clean_uninstalled_confirm, uninstalled.size, preview))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val count = uninstalled.size
                uninstalled.forEach { HailData.removeCheckedApp(it.packageName, false) }
                HailData.saveApps()
                updateCurrentList()
                HUI.showToast(getString(R.string.msg_clean_uninstalled_done, count))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun tagDialog(info: AppInfo) {
        val checkedItems = BooleanArray(HailData.tags.size) { index ->
            HailData.tags[index].second in info.tagIdList
        }
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_set).setMultiChoiceItems(
            HailData.tags.map { HailData.getDisplayTagName(it, requireContext()) }.toTypedArray(), checkedItems
        ) { _, index, isChecked ->
            checkedItems[index] = isChecked
        }.setPositiveButton(android.R.string.ok) { _, _ ->
            info.tagIdList.clear()
            checkedItems.forEachIndexed { index, checked ->
                if (checked) info.tagIdList.add(HailData.tags[index].second)
            }
            if (info.tagIdList.isEmpty()) {
                removeCheckedApp(info.packageName, false)
            }
            HailData.saveApps()
            updateCurrentList()
        }.setNeutralButton(R.string.action_tag_add) { _, _ ->
            showTagDialog(listOf(info))
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun deselect(update: Boolean = true) {
        selectedList.clear()
        if (!update) return
        updateCurrentList()
        updateBarTitle()
    }

    private fun onMultiSelect() {
        MaterialAlertDialogBuilder(activity).setTitle(
            getString(
                R.string.msg_selected, selectedList.size.toString()
            )
        ).setItems(
            intArrayOf(
                R.string.action_freeze,
                R.string.action_unfreeze,
                R.string.action_tag_set,
                R.string.action_export_clipboard,
                R.string.action_remove_home,
                R.string.action_unfreeze_remove_home
            ).map { getString(it) }.toTypedArray()
        ) { _, which ->
            when (which) {
                0 -> {
                    setListFrozen(true, selectedList, false)
                    deselect()
                }

                1 -> {
                    setListFrozen(false, selectedList, false)
                    deselect()
                }

                2 -> triStateTagDialog()

                3 -> {
                    exportToClipboard(selectedList)
                    deselect()
                }

                4 -> {
                    selectedList.forEach { removeCheckedApp(it.packageName, false) }
                    HailData.saveApps()
                    deselect()
                }

                5 -> {
                    setListFrozen(false, selectedList, false)
                    selectedList.forEach {
                        if (!AppManager.isAppFrozen(it.packageName)) removeCheckedApp(it.packageName, false)
                    }
                    HailData.saveApps()
                    deselect()
                }
            }
        }.setNegativeButton(R.string.action_deselect) { _, _ ->
            deselect()
        }.setNeutralButton(R.string.action_select_all) { _, _ ->
            selectedList.addAll(pagerAdapter.currentList.filterNot { it in selectedList })
            updateCurrentList()
            updateBarTitle()
            onMultiSelect()
        }.show()
    }

    private fun triStateTagDialog() {
        val initialStates = Array(HailData.tags.size) { index ->
            val tagId = HailData.tags[index].second
            when (selectedList.count { tagId in it.tagIdList }) {
                selectedList.size -> ToggleableState.On
                0 -> ToggleableState.Off
                else -> ToggleableState.Indeterminate
            }
        }
        val states = mutableStateListOf(*initialStates)
        MaterialAlertDialogBuilder(activity).setTitle(R.string.action_tag_set).setView(ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { AppTheme { TriStateTagList(initialStates, states) } }
        }).setPositiveButton(android.R.string.ok) { _, _ ->
            selectedList.forEach {
                states.forEachIndexed { index, state ->
                    val tagId = HailData.tags[index].second
                    when (state) {
                        ToggleableState.On -> {
                            if (tagId !in it.tagIdList) it.tagIdList.add(tagId)
                        }

                        ToggleableState.Off -> it.tagIdList.remove(tagId)
                        ToggleableState.Indeterminate -> {}
                    }
                }
                if (it.tagIdList.isEmpty()) removeCheckedApp(it.packageName, false)
            }
            HailData.saveApps()
            deselect()
        }.setNeutralButton(R.string.action_tag_add) { _, _ ->
            showTagDialog(selectedList)
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

    @Composable
    private fun TriStateTagList(initialStates: Array<ToggleableState>, states: MutableList<ToggleableState>) = Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        HailData.tags.forEachIndexed { index, tag ->
            Row(modifier = Modifier.fillMaxWidth().clickable {
                states[index] = if (initialStates[index] == ToggleableState.Indeterminate) when (states[index]) {
                    ToggleableState.On -> ToggleableState.Off
                    ToggleableState.Off -> ToggleableState.Indeterminate
                    ToggleableState.Indeterminate -> ToggleableState.On
                }
                else if (states[index] == ToggleableState.On) ToggleableState.Off
                else ToggleableState.On
            }.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TriStateCheckbox(
                    state = states[index],
                    onClick = null,
                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(24.dp))
                Text(
                    text = HailData.getDisplayTagName(tag, requireContext()),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }

    private fun launchApp(packageName: String) {
        if (AppManager.isAppFrozen(packageName) && AppManager.setAppFrozen(packageName, false)) {
            val label = HPackages.getApplicationInfoOrNull(packageName)?.loadLabel(app.packageManager)?.toString()
                ?: packageName
            OperationLogStore.record(
                action = OperationLogStore.ACTION_UNFREEZE,
                source = OperationLogStore.SOURCE_MANUAL,
                summary = label,
                success = true
            )
            updateCurrentList()
        }
        if (HailData.workingMode == HailData.MODE_ISLAND_HIDE) {
            HIsland.ensureLaunchIntentExists(packageName)
        }
        app.packageManager.getLaunchIntentForPackage(packageName)?.let {
            HShortcuts.addDynamicShortcut(packageName)
            runCatching {
                startActivity(it)
            }.onFailure { e ->
                HLog.e(e)
                HUI.showToast(
                    R.string.msg_launch_failed,
                    "${e.javaClass.simpleName}: ${e.localizedMessage ?: e.message.orEmpty()}",
                    true
                )
            }
        } ?: HUI.showToast(R.string.activity_not_found, true)
    }

    private fun setListFrozen(
        frozen: Boolean, list: List<AppInfo> = HailData.checkedList, updateList: Boolean = true
    ) {
        if (HailData.workingMode == HailData.MODE_DEFAULT) {
            MaterialAlertDialogBuilder(activity).setMessage(R.string.msg_guide)
                .setPositiveButton(R.string.action_go_settings) { _, _ ->
                    activity.navigateToDestination(R.id.nav_settings)
                }
                .setNegativeButton(android.R.string.cancel, null).show()
            return
        } else if (HailData.workingMode == HailData.MODE_SHIZUKU_HIDE) {
            runCatching { HShizuku.isRoot }.onSuccess {
                if (!it) {
                    MaterialAlertDialogBuilder(activity).setMessage(R.string.shizuku_hide_adb)
                        .setPositiveButton(android.R.string.ok, null).show()
                    return
                }
            }
        }
        val filtered = WorkingModePolicy.filterActionableApps(
            list = list,
            frozen = frozen,
            skipWhitelisted = false,
            selfPackageName = BuildConfig.APPLICATION_ID,
            isInstalled = { it.applicationInfo != null },
            isFrozen = { AppManager.isAppFrozen(it) }
        )
        when (val result = AppManager.setListFrozen(frozen, *filtered.toTypedArray())) {
            null -> {
                OperationLogStore.record(
                    action = if (frozen) OperationLogStore.ACTION_FREEZE else OperationLogStore.ACTION_UNFREEZE,
                    source = OperationLogStore.SOURCE_MANUAL,
                    summary = "${filtered.size}",
                    success = false
                )
                HUI.showToast(R.string.permission_denied, true)
            }

            else -> {
                if (filtered.isNotEmpty()) {
                    OperationLogStore.record(
                        action = if (frozen) OperationLogStore.ACTION_FREEZE else OperationLogStore.ACTION_UNFREEZE,
                        source = OperationLogStore.SOURCE_MANUAL,
                        summary = result,
                        success = true
                    )
                }
                if (updateList) updateCurrentList()
                else FreezeWidgetProvider.requestUpdateAll(app)
                HUI.showToast(
                    if (frozen) R.string.msg_freeze else R.string.msg_unfreeze, result
                )
            }
        }
    }

    private fun showTagDialog(list: List<AppInfo>? = null) {
        val home = homeFragment ?: return
        val homeAdapter = adapter ?: return

        val binding = DialogInputBinding.inflate(layoutInflater)
        binding.inputLayout.setHint(R.string.tag)
        list ?: binding.editText.setText(tag?.let { HailData.getDisplayTagName(it, requireContext()) } ?: "")
        MaterialAlertDialogBuilder(activity).setTitle(if (list != null) R.string.action_tag_add else R.string.action_tag_set)
            .setView(binding.root).setPositiveButton(android.R.string.ok) { _, _ ->
                val tagName = binding.editText.text.toString().trim()
                if (tagName.isEmpty()) {
                    HUI.showToast(R.string.msg_tag_empty, true)
                    return@setPositiveButton
                }
                val tagId = tagName.hashCode()
                if (HailData.tags.any { it.first == tagName || it.second == tagId }) {
                    HUI.showToast(R.string.msg_tag_exists, true)
                    return@setPositiveButton
                }
                if (list != null) { // Add tag
                    HailData.tags.add(tagName to tagId)
                    homeAdapter.notifyItemInserted(homeAdapter.itemCount - 1)
                    home.renderTagSegments()
                    if (list == selectedList) triStateTagDialog() else tagDialog(list.first())
                } else { // Rename tag
                    val position = home.selectedTagPosition
                    if (position !in HailData.tags.indices) return@setPositiveButton
                    val defaultTab = position == 0
                    val oldTagId = HailData.tags[position].second
                    HailData.tags[position] = tagName to if (defaultTab) 0 else tagId
                    if (!defaultTab) {
                        HailData.checkedList.forEach {
                            val index = it.tagIdList.indexOf(oldTagId)
                            if (index != -1) it.tagIdList[index] = tagId
                        }
                        HailData.saveApps()
                    }
                    homeAdapter.notifyItemChanged(position)
                    home.renderTagSegments()
                    updateCurrentList()
                }
                HailData.saveTags()
            }.apply {
                val position = home.selectedTagPosition
                if (list != null || position <= 0 || position !in HailData.tags.indices) return@apply
                setNeutralButton(R.string.action_tag_remove) { _, _ ->
                    val tagIdToRemove = HailData.tags[position].second
                    val toRemove = mutableListOf<String>()
                    HailData.checkedList.forEach {
                        if (it.tagIdList.remove(tagIdToRemove) && it.tagIdList.isEmpty()) {
                            toRemove.add(it.packageName)
                        }
                    }
                    toRemove.forEach { removeCheckedApp(it, false) }
                    HailData.tags.removeAt(position)
                    homeAdapter.notifyItemRemoved(position)
                    home.renderTagSegments()
                    HailData.saveApps()
                    HailData.saveTags()
                    updateCurrentList()
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun exportToClipboard(list: List<AppInfo>) {
        if (list.isEmpty()) return
        HUI.copyText(if (list.size > 1) JSONArray().run {
            list.forEach { put(it.packageName) }
            toString()
        } else list[0].packageName)
        HUI.showToast(
            R.string.msg_exported, if (list.size > 1) list.size.toString() else list[0].name
        )
    }

    private fun importFromClipboard() = runCatching {
        val str = HUI.pasteText() ?: throw IllegalArgumentException()
        val json = if (str.contains('[')) JSONArray(
            str.substring(
                str.indexOf('[')..str.indexOf(']', str.indexOf('['))
            )
        )
        else JSONArray().put(str)
        var i = 0
        for (index in 0 until json.length()) {
            val pkg = json.getString(index)
            if (HPackages.getApplicationInfoOrNull(pkg) != null && !HailData.isChecked(pkg)) {
                HailData.addCheckedApp(pkg, tag?.second ?: 0, false)
                i++
            }
        }
        if (i > 0) {
            HailData.saveApps()
            updateCurrentList()
        }
        HUI.showToast(getString(R.string.msg_imported, i.toString()))
    }

    private suspend fun importFrozenApp() = withContext(Dispatchers.IO) {
        HPackages.getInstalledApplications().map { it.packageName }
            .filter { AppManager.isAppFrozen(it) && !HailData.isChecked(it) }
            .onEach { HailData.addCheckedApp(it, tag?.second ?: 0, false) }.size
    }

    private fun removeCheckedApp(packageName: String, saveApps: Boolean = true) {
        HailData.removeCheckedApp(packageName, saveApps)
        if (saveApps) updateCurrentList()
    }

    private fun MenuItem.updateIcon() = icon?.setTint(
        ContextCompat.getColor(
            requireContext(),
            if (multiselect) R.color.clay_primary else R.color.clay_text_primary
        )
    )

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_multiselect -> {
                multiselect = !multiselect
                item.updateIcon()
                if (multiselect) {
                    updateBarTitle()
                    HUI.showToast(R.string.tap_to_select)
                } else deselect()
            }

            R.id.action_freeze_current -> setListFrozen(true, pagerAdapter.currentList.filterNot { it.whitelisted })

            R.id.action_unfreeze_current -> setListFrozen(false, pagerAdapter.currentList)
            R.id.action_freeze_all -> setListFrozen(true)
            R.id.action_unfreeze_all -> setListFrozen(false)
            R.id.action_freeze_non_whitelisted -> setListFrozen(true, HailData.checkedList.filterNot { it.whitelisted })

            R.id.action_import_clipboard -> importFromClipboard()
            R.id.action_import_frozen -> lifecycleScope.launch {
                val size = importFrozenApp()
                if (size > 0) {
                    HailData.saveApps()
                    updateCurrentList()
                }
                HUI.showToast(getString(R.string.msg_imported, size.toString()))
            }

            R.id.action_export_current -> exportToClipboard(pagerAdapter.currentList)
            R.id.action_export_all -> exportToClipboard(HailData.checkedList)
            R.id.action_clean_uninstalled -> cleanUninstalledApps()
            R.id.action_operation_log -> OperationLogDialog.show(requireActivity())
        }
        return false
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_home, menu)
        val searchView = menu.findItem(R.id.action_search).actionView as SearchView
        currentSearchView = searchView
        if (HailData.nineKeySearch) {
            val editText = searchView.findViewById<EditText>(androidx.appcompat.R.id.search_src_text)
            editText.inputType = InputType.TYPE_CLASS_PHONE
        }
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            private var inited = false
            override fun onQueryTextChange(newText: String): Boolean {
                if (inited) {
                    query = newText
                    homeFragment?.setTabsVisibleForSearch(query.isEmpty())
                    updateCurrentList()
                } else inited = true
                return true
            }

            override fun onQueryTextSubmit(query: String): Boolean {
                searchView.clearFocus()
                return true
            }
        })
        menu.findItem(R.id.action_multiselect).updateIcon()
        activity.refreshToolbarTray()
    }

    override fun onDestroyView() {
        currentSearchView = null
        pagerAdapter.onDestroy()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_TAG_ID = "arg_tag_id"

        fun newInstance(tagId: Int): PagerFragment = PagerFragment().apply {
            arguments = Bundle().apply { putInt(ARG_TAG_ID, tagId) }
        }
    }
}
