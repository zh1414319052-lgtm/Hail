package com.aistra.hail.ui.about

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.HailData
import com.aistra.hail.ui.main.MainFragment
import com.aistra.hail.ui.theme.*
import com.aistra.hail.updates.HaokeUpdateController
import com.aistra.hail.utils.AppLocaleHelper
import com.aistra.hail.utils.HPackages
import com.aistra.hail.utils.HUI
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import java.text.DateFormat

class AboutFragment : MainFragment() {
    private var manualUpdateHost: HaokeUpdateController.ManualCheckHost? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        manualUpdateHost = HaokeUpdateController.ManualCheckHost(requireActivity())
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    AboutScreen(
                        HPackages.getUnhiddenPackageInfoOrNull(app.packageName)?.firstInstallTime
                            ?: System.currentTimeMillis()
                    )
                }
            }
        }
    }

    override fun onDestroyView() {
        manualUpdateHost?.onDestroy()
        manualUpdateHost = null
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        activity.refreshToolbarTray()
    }

    @Preview(showBackground = true)
    @Composable
    fun PreviewAboutScreen() = AppTheme { AboutScreen(System.currentTimeMillis()) }

    @Composable
    private fun AboutScreen(installTime: Long) {
        val clay = LocalClayColors.current
        var openLicenseDialog by remember { mutableStateOf(false) }
        var isCheckingUpdate by remember { mutableStateOf(false) }
        var updateStatusMessage by remember { mutableStateOf<String?>(null) }
        if (openLicenseDialog) LicenseDialog { openLicenseDialog = false }
        val dateText = remember(installTime) {
            DateFormat.getDateInstance(DateFormat.MEDIUM, AppLocaleHelper.getSystemPrimaryLocale())
                .format(installTime)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(clay.canvas)
                .verticalScroll(state = rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Style C 2.5D Brand Hero Card
            ClayRaisedCard(
                cornerRadius = 24.dp,
                onClick = { HUI.openLink(HailData.URL_WHY_FREE_SOFTWARE) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(clay.surfaceRecessed)
                            .border(1.dp, clay.border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(68.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = clay.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.app_slogan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = clay.textSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(clay.surfaceRecessed)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.haoke_edition_notice),
                            style = MaterialTheme.typography.labelMedium,
                            color = clay.textPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Card 1: Version / Haoke Update Check / Install Time / Haoke Tools
            ClayRaisedCard(cornerRadius = 20.dp) {
                ClayPreferenceRow(
                    icon = Icons.Outlined.Update,
                    title = stringResource(R.string.label_version),
                    summary = HailData.VERSION,
                    onClick = { HUI.openLink(HailData.URL_RELEASES) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = stringResource(R.string.action_check_haoke_updates),
                    summary = updateStatusMessage ?: stringResource(R.string.summary_check_haoke_updates),
                    summaryHighlighted = isCheckingUpdate,
                    enabled = !isCheckingUpdate,
                    onClick = {
                        if (!isCheckingUpdate) {
                            manualUpdateHost?.trigger { checking, message ->
                                isCheckingUpdate = checking
                                updateStatusMessage = message
                            }
                        }
                    }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.InstallMobile,
                    title = stringResource(R.string.label_time),
                    summary = dateText,
                    onClick = { HUI.showToast("\uD83E\uDD76\uD83D\uDCA8\uD83D\uDC09") }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.Public,
                    title = stringResource(R.string.action_haoke_tools),
                    summary = stringResource(R.string.summary_haoke_tools),
                    summaryHighlighted = true,
                    onClick = { HUI.openLink(HailData.URL_HAOKE) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Card 2: Community & Support
            ClayRaisedCard(cornerRadius = 20.dp) {
                ClayPreferenceRow(
                    icon = Icons.AutoMirrored.Filled.Send,
                    title = stringResource(R.string.action_telegram),
                    onClick = { HUI.openLink(HailData.URL_TELEGRAM) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.Group,
                    title = stringResource(R.string.action_qq),
                    onClick = { HUI.openLink(HailData.URL_QQ) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.LocalMall,
                    title = stringResource(R.string.action_fdroid),
                    onClick = { HUI.openLink(HailData.URL_FDROID) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.CardGiftcard,
                    title = stringResource(R.string.action_donate),
                    onClick = ::openDonateDialog
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Card 3: Source / Translation / Licenses
            ClayRaisedCard(cornerRadius = 20.dp) {
                ClayPreferenceRow(
                    icon = Icons.Outlined.Code,
                    title = stringResource(R.string.action_github),
                    onClick = { HUI.openLink(HailData.URL_GITHUB) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.Translate,
                    title = stringResource(R.string.action_translate),
                    onClick = { HUI.openLink(HailData.URL_TRANSLATE) }
                )
                ClayCardDivider()
                ClayPreferenceRow(
                    icon = Icons.Outlined.Description,
                    title = stringResource(R.string.action_licenses),
                    onClick = { openLicenseDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(116.dp))
        }
    }

    @Composable
    private fun LicenseDialog(onDismiss: () -> Unit) {
        val clay = LocalClayColors.current
        AlertDialog(
            containerColor = clay.surfaceRaised,
            titleContentColor = clay.textPrimary,
            textContentColor = clay.textPrimary,
            shape = RoundedCornerShape(24.dp),
            title = { Text(text = stringResource(R.string.action_licenses), fontWeight = FontWeight.Bold) },
            text = {
                SelectionContainer {
                    Text(
                        text = buildAnnotatedString {
                            val lines = resources.openRawResource(R.raw.licenses).bufferedReader().readLines()
                            lines.forEach {
                                if (it.isNotBlank()) withLink(
                                    LinkAnnotation.Url(
                                        it.substringAfter(": "),
                                        TextLinkStyles(style = SpanStyle(color = clay.primary))
                                    )
                                ) {
                                    append(it.substringBefore(": "))
                                }
                                if (it != lines.last()) append("\n\n")
                            }
                            append("\n\nNoto Sans SC (SIL OFL 1.1)")
                        },
                        modifier = Modifier.verticalScroll(state = rememberScrollState()),
                        fontSize = 13.sp
                    )
                }
            },
            onDismissRequest = onDismiss,
            confirmButton = {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = clay.primary,
                        contentColor = androidx.compose.ui.graphics.Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    private fun openDonateDialog() {
        MaterialAlertDialogBuilder(activity).setTitle(R.string.title_donate)
            .setSingleChoiceItems(R.array.donate_payment_entries, 0) { dialog, which ->
                dialog.dismiss()
                when (which) {
                    0 -> if (HUI.openLink(HailData.URL_ALIPAY_API, notifyFailure = false).not()) {
                        HUI.openLink(HailData.URL_ALIPAY)
                    }

                    1 -> MaterialAlertDialogBuilder(activity).setTitle(R.string.title_donate)
                        .setView(ShapeableImageView(activity).apply {
                            val padding = resources.getDimensionPixelOffset(R.dimen.padding_large)
                            setPadding(0, padding, 0, padding)
                            setImageResource(R.mipmap.qr_wechat)
                        }).setPositiveButton(R.string.donate_wechat_scan) { _, _ ->
                            app.packageManager.getLaunchIntentForPackage("com.tencent.mm")?.let {
                                it.putExtra("LauncherUI.From.Scaner.Shortcut", true)
                                runCatching { startActivity(it) }.onFailure { HUI.showToast(R.string.app_not_installed, true) }
                            } ?: HUI.showToast(R.string.app_not_installed)
                        }.setNegativeButton(android.R.string.cancel, null).show()

                    2 -> MaterialAlertDialogBuilder(activity).setTitle(R.string.title_donate)
                        .setMessage(R.string.donate_bilibili_msg)
                        .setPositiveButton(R.string.donate_bilibili_space) { _, _ ->
                            HUI.openLink(HailData.URL_BILIBILI)
                        }.setNegativeButton(R.string.donate_bilibili_cancel, null).show()

                    3 -> HUI.openLink(HailData.URL_LIBERAPAY)
                    4 -> HUI.openLink(HailData.URL_PAYPAL)
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
