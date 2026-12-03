package com.aistra.hail.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.MenuHost
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.ConfigBackupManager
import com.aistra.hail.app.HailApi
import com.aistra.hail.app.HailData
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.app.WorkingModePolicy
import com.aistra.hail.databinding.DialogInputBinding
import com.aistra.hail.ui.common.OperationLogDialog
import com.aistra.hail.ui.main.MainActivity
import com.aistra.hail.ui.main.MainFragment
import com.aistra.hail.ui.theme.*
import com.aistra.hail.utils.*
import com.aistra.hail.widget.FreezeWidgetProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textview.MaterialTextView
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.rememberPreferenceState
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class SettingsFragment : MainFragment(), MenuProvider {
    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val backupConfigLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                runCatching {
                    val json = HailData.exportBackupJson()
                    val appCount = HailData.checkedList.size
                    val tagCount = HailData.tags.size
                    withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openOutputStream(uri, "rwt")?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: throw IllegalStateException("OutputStream unavailable")
                    }
                    appCount to tagCount
                }.onSuccess { (appCount, tagCount) ->
                    HUI.showToast(getString(R.string.msg_backup_success, appCount, tagCount))
                }.onFailure { e ->
                    HLog.e(e)
                    HUI.showToast(
                        R.string.operation_failed,
                        "${e.javaClass.simpleName}: ${e.localizedMessage ?: getString(R.string.error_unknown)}",
                        true
                    )
                }
            }
        }

    private val restoreConfigLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            lifecycleScope.launch {
                val parsed = runCatching {
                    val text = withContext(Dispatchers.IO) {
                        requireContext().contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                            ?: throw IllegalStateException("InputStream unavailable")
                    }
                    ConfigBackupManager.parseFromJson(text, getString(R.string.label_default))
                }
                parsed.onFailure { e ->
                    HLog.e(e)
                    HUI.showToast(
                        R.string.msg_restore_invalid,
                        "${e.javaClass.simpleName}: ${e.localizedMessage ?: getString(R.string.error_unknown)}",
                        true
                    )
                }.onSuccess { snapshot ->
                    if (!isAdded) return@onSuccess
                    MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.action_restore_config)
                        .setMessage(getString(R.string.msg_restore_confirm, snapshot.apps.size, snapshot.tags.size))
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            HailData.applyBackupSnapshot(snapshot)
                            FreezeWidgetProvider.requestUpdateAll(app)
                            HUI.showToast(
                                getString(R.string.msg_restore_success, snapshot.apps.size, snapshot.tags.size)
                            )
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val menuHost = requireActivity() as MenuHost
        menuHost.addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    ProvidePreferenceLocals {
                        SettingsScreen()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activity.refreshToolbarTray()
    }

    private fun showChoiceDialog(
        @StringRes titleId: Int,
        values: List<String>,
        labels: List<String>,
        currentValue: String,
        onSelected: (String) -> Unit
    ) {
        val checkedIndex = values.indexOf(currentValue).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(titleId)
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                dialog.dismiss()
                if (which in values.indices) onSelected(values[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @Composable
    private fun SettingsScreen() {
        val clay = LocalClayColors.current
        val workingModeState = rememberPreferenceState(HailData.WORKING_MODE, HailData.MODE_DEFAULT)
        val forceStopState = rememberPreferenceState(HailData.FORCE_STOP_BEFORE_SUSPEND, false)
        val biometricState = rememberPreferenceState(HailData.BIOMETRIC_LOGIN, false)

        val appThemeState = rememberPreferenceState(HailData.APP_THEME, HailData.FOLLOW_SYSTEM)
        val iconPackState = rememberPreferenceState(HailData.ICON_PACK, HailData.ACTION_NONE)
        val grayscaleState = rememberPreferenceState(HailData.GRAYSCALE_ICON, true)
        val compactIconState = rememberPreferenceState(HailData.COMPACT_ICON, false)
        val adaptiveIconState = rememberPreferenceState(HailData.SYNTHESIZE_ADAPTIVE_ICONS, false)
        val homeFontSizeState = rememberPreferenceState(HailData.HOME_FONT_SIZE, 14f)
        val fuzzySearchState = rememberPreferenceState(HailData.FUZZY_SEARCH, false)
        val nineKeyState = rememberPreferenceState(HailData.NINE_KEY_SEARCH, false)
        val tileActionState = rememberPreferenceState(HailData.TILE_ACTION, HailData.tileAction)

        val autoFreezeState = rememberPreferenceState(HailData.AUTO_FREEZE_AFTER_LOCK, false)
        val autoFreezeDelayState = rememberPreferenceState(HailData.AUTO_FREEZE_DELAY, 0f)
        val skipChargingState = rememberPreferenceState(HailData.SKIP_WHILE_CHARGING, false)
        val skipForegroundState = rememberPreferenceState(HailData.SKIP_FOREGROUND_APP, false)
        val skipNotifyingState = rememberPreferenceState(HailData.SKIP_NOTIFYING_APP, false)

        val dynamicShortcutState = rememberPreferenceState(HailData.DYNAMIC_SHORTCUT_ACTION, HailData.ACTION_NONE)

        val iconPackValues = remember {
            mutableListOf(HailData.ACTION_NONE).apply {
                addAll(Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME").let {
                    if (HTarget.T) app.packageManager.queryIntentActivities(
                        it, PackageManager.ResolveInfoFlags.of(0)
                    ) else app.packageManager.queryIntentActivities(it, 0)
                }.map { it.activityInfo.packageName })
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(clay.canvas),
            contentPadding = PaddingValues(bottom = 116.dp)
        ) {
            // Section 1: Core Mode & Security
            item(key = "sec_core") {
                ClaySectionTitle(text = stringResource(R.string.title_core_mode_security))
                ClayRaisedCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Tune,
                        title = stringResource(R.string.working_mode),
                        summary = workingModeState.value.toEntry(HailData.WORKING_MODE_VALUES, R.array.working_mode_entries),
                        summaryHighlighted = true,
                        onClick = {
                            val entries = resources.getStringArray(R.array.working_mode_entries).toList()
                            showChoiceDialog(
                                titleId = R.string.working_mode,
                                values = HailData.WORKING_MODE_VALUES,
                                labels = entries,
                                currentValue = workingModeState.value
                            ) { chosen ->
                                if (onWorkingModeChange(workingModeState, chosen)) {
                                    workingModeState.value = chosen
                                }
                            }
                        }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.HealthAndSafety,
                        title = stringResource(R.string.action_env_check),
                        summary = stringResource(R.string.summary_env_check),
                        onClick = ::showEnvironmentDiagnostics
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.StopCircle,
                        title = stringResource(R.string.force_stop_before_suspend),
                        summary = stringResource(R.string.summary_force_stop_before_suspend),
                        trailing = {
                            ClaySwitch(
                                checked = forceStopState.value,
                                onCheckedChange = { forceStopState.value = it }
                            )
                        },
                        onClick = { forceStopState.value = !forceStopState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Fingerprint,
                        title = stringResource(R.string.action_biometric),
                        trailing = {
                            ClaySwitch(
                                checked = biometricState.value,
                                onCheckedChange = { enabled ->
                                    if (enabled) resetDynamicShortcuts()
                                    biometricState.value = enabled
                                }
                            )
                        },
                        onClick = {
                            val next = !biometricState.value
                            if (next) resetDynamicShortcuts()
                            biometricState.value = next
                        }
                    )
                }
            }

            // Section 2: Customize
            item(key = "sec_customize") {
                ClaySectionTitle(text = stringResource(R.string.title_customize))
                ClayRaisedCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.app_theme),
                        summary = appThemeState.value.toEntry(HailData.APP_THEME_VALUES, R.array.app_theme_entries),
                        onClick = {
                            val entries = resources.getStringArray(R.array.app_theme_entries).toList()
                            showChoiceDialog(
                                titleId = R.string.app_theme,
                                values = HailData.APP_THEME_VALUES,
                                labels = entries,
                                currentValue = appThemeState.value
                            ) { chosen ->
                                appThemeState.value = chosen
                                app.setAppTheme(chosen)
                            }
                        }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.FilterBAndW,
                        title = stringResource(R.string.grayscale_icon),
                        trailing = {
                            ClaySwitch(
                                checked = grayscaleState.value,
                                onCheckedChange = { grayscaleState.value = it }
                            )
                        },
                        onClick = { grayscaleState.value = !grayscaleState.value }
                    )
                    ClayCardDivider()
                    ClaySliderRow(
                        icon = Icons.Outlined.TextFields,
                        title = stringResource(R.string.home_font_size),
                        value = homeFontSizeState.value,
                        valueRange = 11f..16f,
                        steps = 4,
                        valueText = "${homeFontSizeState.value.roundToInt()}",
                        onValueChange = { homeFontSizeState.value = it.roundToInt().toFloat() }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Apps,
                        title = stringResource(R.string.compact_icon),
                        trailing = {
                            ClaySwitch(
                                checked = compactIconState.value,
                                onCheckedChange = { compactIconState.value = it }
                            )
                        },
                        onClick = { compactIconState.value = !compactIconState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Layers,
                        title = stringResource(R.string.synthesize_adaptive_icons),
                        trailing = {
                            ClaySwitch(
                                checked = adaptiveIconState.value,
                                onCheckedChange = { adaptiveIconState.value = it }
                            )
                        },
                        onClick = { adaptiveIconState.value = !adaptiveIconState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.DarkMode,
                        title = stringResource(R.string.icon_pack),
                        summary = iconPackName(iconPackState.value),
                        onClick = {
                            showChoiceDialog(
                                titleId = R.string.icon_pack,
                                values = iconPackValues,
                                labels = iconPackValues.map(::iconPackName),
                                currentValue = iconPackState.value
                            ) { chosen ->
                                AppIconCache.clear()
                                iconPackState.value = chosen
                            }
                        }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.AutoMirrored.Outlined.ManageSearch,
                        title = stringResource(R.string.fuzzy_search),
                        trailing = {
                            ClaySwitch(
                                checked = fuzzySearchState.value,
                                onCheckedChange = { fuzzySearchState.value = it }
                            )
                        },
                        onClick = { fuzzySearchState.value = !fuzzySearchState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Dialpad,
                        title = stringResource(R.string.nine_key),
                        trailing = {
                            ClaySwitch(
                                checked = nineKeyState.value,
                                onCheckedChange = { nineKeyState.value = it }
                            )
                        },
                        onClick = { nineKeyState.value = !nineKeyState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.DashboardCustomize,
                        title = stringResource(R.string.tile_action),
                        summary = tileActionState.value.toEntry(HailData.TILE_ACTION_VALUES, R.array.tile_action_entries),
                        onClick = {
                            val entries = resources.getStringArray(R.array.tile_action_entries).toList()
                            showChoiceDialog(
                                titleId = R.string.tile_action,
                                values = HailData.TILE_ACTION_VALUES,
                                labels = entries,
                                currentValue = tileActionState.value
                            ) { chosen ->
                                tileActionState.value = chosen
                            }
                        }
                    )
                }
            }

            // Section 3: Backup, Restore & Operation Logs
            item(key = "sec_backup_logs") {
                ClaySectionTitle(text = stringResource(R.string.title_backup_restore))
                ClayRaisedCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ClayPreferenceRow(
                        icon = Icons.Outlined.UploadFile,
                        title = stringResource(R.string.action_backup_config),
                        summary = stringResource(R.string.summary_backup_config),
                        onClick = ::launchBackupConfig
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Download,
                        title = stringResource(R.string.action_restore_config),
                        summary = stringResource(R.string.summary_restore_config),
                        onClick = ::launchRestoreConfig
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.action_operation_log),
                        summary = stringResource(R.string.summary_operation_log),
                        onClick = { OperationLogDialog.show(requireActivity()) }
                    )
                }
            }

            // Section 4: Auto Freeze
            item(key = "sec_auto_freeze") {
                ClaySectionTitle(text = stringResource(R.string.auto_freeze))
                ClayRaisedCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ClayPreferenceRow(
                        icon = Icons.Outlined.ScreenLockPortrait,
                        title = stringResource(R.string.auto_freeze_after_lock),
                        trailing = {
                            ClaySwitch(
                                checked = autoFreezeState.value,
                                onCheckedChange = { enabled ->
                                    app.setAutoFreezeService(enabled)
                                    autoFreezeState.value = enabled
                                }
                            )
                        },
                        onClick = {
                            val next = !autoFreezeState.value
                            app.setAutoFreezeService(next)
                            autoFreezeState.value = next
                        }
                    )
                    ClayCardDivider()
                    ClaySliderRow(
                        icon = Icons.Outlined.LockClock,
                        title = stringResource(R.string.auto_freeze_delay),
                        value = autoFreezeDelayState.value,
                        valueRange = 0f..30f,
                        steps = 29,
                        valueText = "${autoFreezeDelayState.value.roundToInt()}",
                        enabled = autoFreezeState.value,
                        onValueChange = { autoFreezeDelayState.value = it.roundToInt().toFloat() }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.BatteryChargingFull,
                        title = stringResource(R.string.skip_while_charging),
                        enabled = autoFreezeState.value,
                        trailing = {
                            ClaySwitch(
                                checked = skipChargingState.value,
                                enabled = autoFreezeState.value,
                                onCheckedChange = { skipChargingState.value = it }
                            )
                        },
                        onClick = { skipChargingState.value = !skipChargingState.value }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.Android,
                        title = stringResource(R.string.skip_foreground_app),
                        enabled = autoFreezeState.value,
                        trailing = {
                            ClaySwitch(
                                checked = skipForegroundState.value,
                                enabled = autoFreezeState.value,
                                onCheckedChange = { enabled ->
                                    if (enabled && !HSystem.checkOpUsageStats(requireContext())) {
                                        startActivity(
                                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } else {
                                        skipForegroundState.value = enabled
                                    }
                                }
                            )
                        }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = stringResource(R.string.skip_notifying_app),
                        enabled = autoFreezeState.value,
                        trailing = {
                            ClaySwitch(
                                checked = skipNotifyingState.value,
                                enabled = autoFreezeState.value,
                                onCheckedChange = { enabled ->
                                    val isGranted = NotificationManagerCompat.getEnabledListenerPackages(requireContext())
                                        .contains(requireContext().packageName)
                                    if (enabled && !isGranted) {
                                        app.setAutoFreezeServiceEnabled(true)
                                        startActivity(
                                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } else {
                                        skipNotifyingState.value = enabled
                                    }
                                }
                            )
                        }
                    )
                }
            }

            // Section 5: Shortcuts
            item(key = "sec_shortcuts") {
                ClaySectionTitle(text = stringResource(R.string.title_shortcuts))
                ClayRaisedCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ClayPreferenceRow(
                        icon = Icons.AutoMirrored.Outlined.Shortcut,
                        title = stringResource(R.string.action_add_pin_shortcut),
                        onClick = ::addPinShortcut
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.AppShortcut,
                        title = stringResource(R.string.dynamic_shortcut_action),
                        summary = dynamicShortcutState.value.toEntry(
                            HailData.DYNAMIC_SHORTCUT_ACTIONS, R.array.dynamic_shortcut_entries
                        ),
                        onClick = {
                            val entries = resources.getStringArray(R.array.dynamic_shortcut_entries).toList()
                            showChoiceDialog(
                                titleId = R.string.dynamic_shortcut_action,
                                values = HailData.DYNAMIC_SHORTCUT_ACTIONS,
                                labels = entries,
                                currentValue = dynamicShortcutState.value
                            ) { chosen ->
                                HShortcuts.removeAllDynamicShortcuts()
                                HShortcuts.addDynamicShortcutAction(chosen)
                                dynamicShortcutState.value = chosen
                            }
                        }
                    )
                    ClayCardDivider()
                    ClayPreferenceRow(
                        icon = Icons.Outlined.CleaningServices,
                        title = stringResource(R.string.action_clear_dynamic_shortcuts),
                        onClick = ::resetDynamicShortcuts
                    )
                }
            }
        }
    }

    private fun showEnvironmentDiagnostics() {
        val checkingDialog = MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.title_env_check)
            .setMessage(R.string.env_checking)
            .setCancelable(false)
            .show()
        lifecycleScope.launch {
            val report = EnvironmentDiagnostics.run(requireContext())
            checkingDialog.dismiss()
            if (!isAdded) return@launch
            val recLabel = report.recommendedMode.toEntry(HailData.WORKING_MODE_VALUES, R.array.working_mode_entries)
            val copyTextBody = buildString {
                report.items.forEach { item ->
                    val badge = if (item.ready) "✓" else "✗"
                    val state = getString(if (item.ready) R.string.env_status_ready else R.string.env_status_unavailable)
                    append(badge).append(" ")
                    append(getString(item.labelRes)).append(" (").append(state).append(")\n")
                    append("   ").append(getString(item.detailRes)).append("\n\n")
                }
                append(getString(R.string.env_recommended_prefix)).append(" ").append(recLabel)
            }

            lateinit var dialog: androidx.appcompat.app.AlertDialog
            val composeView = ComposeView(requireActivity()).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AppTheme {
                        EnvironmentDiagnosticsClayCard(
                            report = report,
                            recommendedLabel = recLabel,
                            onCopy = {
                                HUI.copyText(copyTextBody)
                                HUI.showToast(R.string.msg_text_copied, getString(R.string.title_env_check))
                            },
                            onConfirm = { dialog.dismiss() }
                        )
                    }
                }
            }
            dialog = MaterialAlertDialogBuilder(requireActivity())
                .setView(composeView)
                .create()
            dialog.window?.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            dialog.show()
        }
    }

    @Composable
    private fun EnvironmentDiagnosticsClayCard(
        report: DiagnosticReport,
        recommendedLabel: String,
        onCopy: () -> Unit,
        onConfirm: () -> Unit
    ) {
        val clay = LocalClayColors.current
        val outerShape = RoundedCornerShape(26.dp)
        val wellShape = RoundedCornerShape(16.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(12.dp, outerShape, ambientColor = clay.shadow, spotColor = clay.shadow)
                .clip(outerShape)
                .background(clay.surfaceRaised)
                .border(1.dp, clay.border, outerShape)
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(4.dp, CircleShape, ambientColor = clay.shadow, spotColor = clay.shadow)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(clay.primaryBright, clay.primary, clay.primaryDark)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.title_env_check),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
                    color = clay.textPrimary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Recessed warm-stone cavity for the 6 diagnostic items
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(wellShape)
                    .background(clay.surfaceRecessed)
                    .border(1.dp, clay.border, wellShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                report.items.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        androidx.compose.material3.HorizontalDivider(
                            color = clay.border.copy(alpha = 0.7f),
                            thickness = 0.8.dp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (item.ready) Icons.Outlined.Check else Icons.Outlined.Close,
                            contentDescription = null,
                            tint = if (item.ready) clay.primary else clay.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(item.labelRes),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = clay.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(item.detailRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = clay.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (item.ready) R.string.env_status_ready else R.string.env_status_unavailable
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (item.ready) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (item.ready) clay.primary else clay.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(clay.primaryContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${stringResource(R.string.env_recommended_prefix)} $recommendedLabel",
                    style = MaterialTheme.typography.labelLarge,
                    color = clay.primary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .shadow(2.dp, RoundedCornerShape(16.dp), ambientColor = clay.shadow, spotColor = clay.shadow)
                        .clip(RoundedCornerShape(16.dp))
                        .background(clay.surfaceRaised)
                        .border(1.dp, clay.border, RoundedCornerShape(16.dp))
                        .clickable(onClick = onCopy),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(android.R.string.copy),
                        style = MaterialTheme.typography.labelLarge,
                        color = clay.textPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = clay.shadow, spotColor = clay.shadow)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(colors = listOf(clay.primaryBright, clay.primary, clay.primaryDark))
                        )
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(android.R.string.ok),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }
    }

    private fun launchBackupConfig() {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        backupConfigLauncher.launch("hail-backup-$stamp.json")
    }

    private fun launchRestoreConfig() {
        restoreConfigLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    private fun String.toEntry(values: List<String>, @ArrayRes entriesId: Int): String {
        val entries = resources.getStringArray(entriesId)
        val index = values.indexOf(this).takeIf { it in entries.indices } ?: 0
        return entries[index]
    }

    private fun resetDynamicShortcuts() {
        HShortcuts.removeAllDynamicShortcuts()
        HShortcuts.addDynamicShortcutAction(HailData.dynamicShortcutAction)
    }

    private fun iconPackName(pack: String): String = if (pack == HailData.ACTION_NONE) getString(R.string.action_none)
    else HPackages.getApplicationInfoOrNull(pack)?.loadLabel(app.packageManager)?.toString() ?: pack

    private fun addPinShortcut() {
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_add_pin_shortcut)
            .setItems(R.array.pin_shortcut_entries) { _, which ->
                when (which) {
                    0 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_freeze_tag)
                        .setItems(HailData.tags.map { HailData.getDisplayTagName(it, requireContext()) }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_frozen_shortcut
                                )!!,
                                HailApi.ACTION_FREEZE_TAG + tag,
                                HailData.getDisplayTagName(HailData.tags[index], requireContext()),
                                HailApi.getIntentForTag(HailApi.ACTION_FREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    1 -> MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_unfreeze_tag)
                        .setItems(HailData.tags.map { HailData.getDisplayTagName(it, requireContext()) }.toTypedArray()) { _, index ->
                            val tag = HailData.tags[index].first
                            HShortcuts.addPinShortcut(
                                AppCompatResources.getDrawable(
                                    requireContext(), R.drawable.ic_round_unfrozen_shortcut
                                )!!,
                                HailApi.ACTION_UNFREEZE_TAG + tag,
                                HailData.getDisplayTagName(HailData.tags[index], requireContext()),
                                HailApi.getIntentForTag(HailApi.ACTION_UNFREEZE_TAG, tag)
                            )
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    2 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_ALL,
                        getString(R.string.action_freeze_all),
                        Intent(HailApi.ACTION_FREEZE_ALL)
                    )

                    3 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_unfrozen_shortcut
                        )!!,
                        HailApi.ACTION_UNFREEZE_ALL,
                        getString(R.string.action_unfreeze_all),
                        Intent(HailApi.ACTION_UNFREEZE_ALL)
                    )

                    4 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_round_frozen_shortcut
                        )!!,
                        HailApi.ACTION_FREEZE_NON_WHITELISTED,
                        getString(R.string.action_freeze_non_whitelisted),
                        Intent(HailApi.ACTION_FREEZE_NON_WHITELISTED)
                    )

                    5 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!, HailApi.ACTION_LOCK, getString(R.string.action_lock), Intent(HailApi.ACTION_LOCK)
                    )

                    6 -> HShortcuts.addPinShortcut(
                        AppCompatResources.getDrawable(
                            requireContext(), R.drawable.ic_outline_lock_shortcut
                        )!!,
                        HailApi.ACTION_LOCK_FREEZE,
                        getString(R.string.action_lock_freeze),
                        Intent(HailApi.ACTION_LOCK_FREEZE)
                    )
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun guardModeSwitchIfNeeded(
        rememberState: MutableState<String>,
        targetMode: String,
        onConfirmed: () -> Unit = {}
    ): Boolean {
        val currentMode = HailData.workingMode
        if (!WorkingModePolicy.isModeSwitchRisky(currentMode, targetMode)) {
            onConfirmed()
            FreezeWidgetProvider.requestUpdateAll(app)
            return true
        }
        val frozenApps = AppManager.getFrozenInstalledApps()
        if (frozenApps.isEmpty()) {
            onConfirmed()
            FreezeWidgetProvider.requestUpdateAll(app)
            return true
        }
        val currentLabel = currentMode.toEntry(HailData.WORKING_MODE_VALUES, R.array.working_mode_entries)
        val targetLabel = targetMode.toEntry(HailData.WORKING_MODE_VALUES, R.array.working_mode_entries)
        MaterialAlertDialogBuilder(requireActivity())
            .setTitle(R.string.title_switch_mode_warning)
            .setMessage(getString(R.string.msg_switch_mode_warning, frozenApps.size, currentLabel, targetLabel))
            .setPositiveButton(R.string.action_unfreeze_and_switch) { _, _ ->
                lifecycleScope.launch {
                    val resultAndRemaining = withContext(Dispatchers.IO) {
                        val res = AppManager.setListFrozen(false, *frozenApps.toTypedArray())
                        res to AppManager.getFrozenInstalledApps()
                    }
                    val res = resultAndRemaining.first
                    val remaining = resultAndRemaining.second
                    OperationLogStore.record(
                        action = OperationLogStore.ACTION_UNFREEZE,
                        source = OperationLogStore.SOURCE_MODE_SWITCH,
                        summary = res ?: "${frozenApps.size}",
                        success = remaining.isEmpty()
                    )
                    if (remaining.isEmpty()) {
                        rememberState.value = targetMode
                        onConfirmed()
                        app.setAutoFreezeService()
                        FreezeWidgetProvider.requestUpdateAll(app)
                        activity.invalidateOptionsMenu()
                    } else {
                        HUI.showToast(R.string.msg_switch_mode_unfreeze_failed, true)
                    }
                }
            }
            .setNeutralButton(R.string.action_switch_anyway) { _, _ ->
                rememberState.value = targetMode
                onConfirmed()
                app.setAutoFreezeService()
                FreezeWidgetProvider.requestUpdateAll(app)
                activity.invalidateOptionsMenu()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        return false
    }

    fun onWorkingModeChange(rememberState: MutableState<String>, mode: String): Boolean {
        when {
            mode.startsWith(HailData.OWNER) -> if (!HPolicy.isDeviceOwnerActive) {
                MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.title_set_owner)
                    .setMessage(getString(R.string.msg_set_owner, HPolicy.ADB_COMMAND))
                    .setPositiveButton(android.R.string.ok, null)
                    .setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(HPolicy.ADB_COMMAND) }.show()
                    .findViewById<MaterialTextView>(android.R.id.message)?.setTextIsSelectable(true)
                return false
            }

            mode.startsWith(HailData.DHIZUKU) -> return runCatching {
                Dhizuku.init(app)
                when {
                    Dhizuku.isPermissionGranted() -> guardModeSwitchIfNeeded(rememberState, mode) {
                        activity.invalidateOptionsMenu()
                    }

                    else -> {
                        lifecycleScope.launch {
                            val result = callbackFlow {
                                Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
                                    override fun onRequestPermission(grantResult: Int) {
                                        trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                                    }
                                })
                                awaitClose()
                            }.first()
                            if (result && isAdded) {
                                if (guardModeSwitchIfNeeded(rememberState, mode) {
                                        if (HTarget.O) HDhizuku.setDelegatedScopes()
                                        activity.invalidateOptionsMenu()
                                    }
                                ) {
                                    rememberState.value = mode
                                }
                            }
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.permission_denied, true)
                false
            }

            mode.startsWith(HailData.SU) -> if (!HShell.checkSU) {
                HUI.showToast(R.string.permission_denied, true)
                return false
            }

            mode.startsWith(HailData.SHIZUKU) -> return runCatching {
                when {
                    Shizuku.isPreV11() -> throw IllegalStateException("unsupported shizuku version")
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ->
                        guardModeSwitchIfNeeded(rememberState, mode) { activity.invalidateOptionsMenu() }

                    Shizuku.shouldShowRequestPermissionRationale() -> {
                        HUI.showToast(R.string.permission_denied, true)
                        false
                    }

                    else -> {
                        lifecycleScope.launch {
                            val result = callbackFlow {
                                val shizukuRequestCode = 0
                                val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                                    if (requestCode != shizukuRequestCode) return@OnRequestPermissionResultListener
                                    trySendBlocking(grantResult == PackageManager.PERMISSION_GRANTED)
                                }
                                Shizuku.addRequestPermissionResultListener(listener)
                                Shizuku.requestPermission(shizukuRequestCode)
                                awaitClose {
                                    Shizuku.removeRequestPermissionResultListener(listener)
                                }
                            }.first()
                            if (result && isAdded) {
                                if (guardModeSwitchIfNeeded(rememberState, mode) {
                                        activity.invalidateOptionsMenu()
                                    }
                                ) {
                                    rememberState.value = mode
                                }
                            }
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.shizuku_missing, true)
                false
            }

            mode.startsWith(HailData.ISLAND) -> return runCatching {
                when {
                    mode == HailData.MODE_ISLAND_HIDE && HIsland.freezePermissionGranted() -> true
                    mode == HailData.MODE_ISLAND_SUSPEND && HIsland.suspendPermissionGranted() -> true
                    else -> {
                        lifecycleScope.launch {
                            requestPermissionLauncher.launch(
                                if (mode == HailData.MODE_ISLAND_HIDE) HIsland.PERMISSION_FREEZE_PACKAGE
                                else HIsland.PERMISSION_SUSPEND_PACKAGE
                            )
                        }
                        false
                    }
                }
            }.getOrElse {
                HLog.e(it)
                HUI.showToast(R.string.permission_denied, true)
                false
            }.let { granted ->
                if (!granted) false
                else guardModeSwitchIfNeeded(rememberState, mode) {
                    HIsland.checkOwnerApp()
                    activity.invalidateOptionsMenu()
                }
            }

            mode.startsWith(HailData.PRIVAPP) -> if (!HPackages.isPrivilegedApp(app.packageName)) {
                HUI.showToast(R.string.permission_denied, true)
                return false
            }
        }

        return guardModeSwitchIfNeeded(rememberState, mode) {
            activity.invalidateOptionsMenu()
        }
    }

    private suspend fun onTerminalResult(exitValue: Int, msg: String?) = withContext(Dispatchers.Main) {
        if (exitValue == 0 && msg.isNullOrBlank()) return@withContext
        MaterialAlertDialogBuilder(requireActivity()).apply {
            if (!msg.isNullOrBlank()) {
                if (exitValue != 0) {
                    setTitle(getString(R.string.operation_failed, exitValue.toString()))
                }
                setMessage(msg)
                setNeutralButton(android.R.string.copy) { _, _ -> HUI.copyText(msg) }
            } else if (exitValue != 0) {
                setMessage(getString(R.string.operation_failed, exitValue.toString()))
            }
        }.setPositiveButton(android.R.string.ok, null).show().findViewById<MaterialTextView>(android.R.id.message)
            ?.setTextIsSelectable(true)
    }

    override fun onMenuItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_terminal -> showTerminalDialog()
            R.id.action_remove_owner -> (requireActivity() as MainActivity).ownerRemoveDialog()
            R.id.action_help -> HUI.openLink(HailData.URL_README)
        }
        return false
    }

    override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.menu_settings, menu)
        activity.refreshToolbarTray()
    }

    override fun onPrepareMenu(menu: Menu) {
        super.onPrepareMenu(menu)
        if (HailData.workingMode.startsWith(HailData.SU) || HailData.workingMode.startsWith(
                HailData.SHIZUKU
            )
        ) menu.findItem(R.id.action_terminal).isVisible = true
        else if (HPolicy.isDeviceOwnerActive) menu.findItem(R.id.action_remove_owner).isVisible = true
        activity.refreshToolbarTray()
    }

    private fun showTerminalDialog() {
        val binding = DialogInputBinding.inflate(layoutInflater)
        binding.inputLayout.setHint(R.string.command)
        binding.editText.run {
            setSingleLine()
            filters = arrayOf()
        }
        MaterialAlertDialogBuilder(requireActivity()).setTitle(R.string.action_terminal).setView(binding.root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val result = AppManager.execute(binding.editText.text.toString())
                    onTerminalResult(result.first, result.second)
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
