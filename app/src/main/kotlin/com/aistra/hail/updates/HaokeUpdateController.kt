/*
 * Copyright (C) 2026 Haoke Community Contributors
 *
 * This file is part of Hail (Haoke Community Edition).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.aistra.hail.updates

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistra.hail.R
import com.aistra.hail.ui.theme.AppTheme
import com.aistra.hail.ui.theme.LocalClayColors
import com.aistra.hail.utils.AppLocaleHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

internal class SharedPreferencesUpdateStore(
    context: Context
) : UpdateStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        HaokeUpdateConfig.PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(key: String, value: String) {
        if (!prefs.edit().putString(key, value).commit()) {
            throw IOException("Failed to persist update state")
        }
    }
}

internal object HaokeUpdateController {
    private const val FOREGROUND_SETTLE_MILLIS = 600L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "haoke-update-worker").apply { isDaemon = true }
    }

    private val clientLock = Any()
    @Volatile
    private var cachedClient: HaokeUpdateClient? = null
    @Volatile
    private var activeDialog: AlertDialog? = null

    private fun resolveIdentity(context: Context): UpdateIdentity? {
        val appContext = context.applicationContext
        val applicationId = appContext.packageName
        val channel = HaokeUpdateConfig.channelForPackage(applicationId) ?: return null

        val pm = appContext.packageManager
        val versionCode: Long
        val certificateSha256: String

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(applicationId, PackageManager.GET_SIGNING_CERTIFICATES)
            versionCode = info.longVersionCode
            val signingInfo = info.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) return null
            val signers = signingInfo.apkContentsSigners
            if (signers == null || signers.size != 1) return null
            certificateSha256 = StrictEncoding.sha256Hex(signers[0].toByteArray())
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(applicationId, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            versionCode = info.versionCode.toLong()
            @Suppress("DEPRECATION")
            val signatures = info.signatures
            if (signatures == null || signatures.size != 1) return null
            certificateSha256 = StrictEncoding.sha256Hex(signatures[0].toByteArray())
        }

        if (versionCode <= 0L) return null
        if (channel == HaokeUpdateConfig.CHANNEL_STABLE &&
            certificateSha256 != HaokeUpdateConfig.STABLE_CERTIFICATE_SHA256
        ) {
            return null
        }

        val abis = Build.SUPPORTED_ABIS?.filter { it.isNotEmpty() } ?: emptyList()
        if (abis.isEmpty()) return null

        return UpdateIdentity(
            softwareId = HaokeUpdateConfig.SOFTWARE_ID,
            applicationId = applicationId,
            channel = channel,
            versionCode = versionCode,
            certificateSha256 = certificateSha256,
            sdkInt = Build.VERSION.SDK_INT,
            supportedAbis = abis
        )
    }

    /**
     * Resolves or creates the singleton client.
     * Transient platform initialization failures are never permanently cached.
     */
    private fun getOrCreateClient(context: Context): HaokeUpdateClient? {
        cachedClient?.let { return it }
        synchronized(clientLock) {
            cachedClient?.let { return it }
            val identity = runCatching { resolveIdentity(context) }.getOrNull() ?: return null
            val created = HaokeUpdateClient(
                identity = identity,
                verifier = UpdateManifestVerifier(HaokeUpdateConfig.trustedKeys()),
                store = SharedPreferencesUpdateStore(context.applicationContext),
                fetcher = { token -> AndroidUpdateTransport.fetchManifest(identity, token) }
            )
            cachedClient = created
            return created
        }
    }

    fun isDialogShowing(): Boolean = activeDialog?.isShowing == true

    fun dismissActiveDialog() {
        val dlg = activeDialog
        activeDialog = null
        if (dlg != null && dlg.isShowing) {
            runCatching { dlg.dismiss() }
        }
    }

    internal fun isAllowedReleasePageUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "https" &&
            uri.host == HaokeUpdateConfig.RELEASE_PAGE_HOST &&
            uri.port == -1 &&
            uri.rawUserInfo == null &&
            uri.rawQuery == null &&
            uri.rawFragment == null &&
            (uri.rawPath ?: "").startsWith("/software/${HaokeUpdateConfig.SOFTWARE_ID}/releases/")
    }.getOrDefault(false)

    private fun openExternalBrowser(context: Context, url: String) {
        if (!isAllowedReleasePageUrl(url)) {
            Toast.makeText(context, R.string.update_open_browser_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, R.string.update_open_browser_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showUpdateDialog(
        activity: Activity,
        client: HaokeUpdateClient,
        release: UpdateRelease
    ) {
        dismissActiveDialog()
        val sizeLabel = Formatter.formatShortFileSize(activity, release.sizeBytes)
        val versionMeta = activity.getString(
            R.string.update_dialog_version_meta,
            release.versionName,
            release.versionCode,
            sizeLabel
        )
        // Render signed release notes strictly as plain text (never HTML or auto-linkified).
        val notesPlainText = release.localizedNotes(AppLocaleHelper.getSystemPrimaryLocale())

        lateinit var dialog: AlertDialog
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    HaokeUpdateClayDialogCard(
                        versionMeta = versionMeta,
                        notes = notesPlainText,
                        onDownload = {
                            dialog.dismiss()
                            openExternalBrowser(activity, release.pageUrl)
                        },
                        onLater = {
                            client.snooze(release)
                            dialog.dismiss()
                        },
                        onIgnore = {
                            client.ignore(release)
                            dialog.dismiss()
                        }
                    )
                }
            }
        }
        dialog = MaterialAlertDialogBuilder(activity)
            .setView(composeView)
            .setCancelable(true)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
            }
        }
        activeDialog = dialog
        dialog.show()
    }

    @Composable
    private fun HaokeUpdateClayDialogCard(
        versionMeta: String,
        notes: String,
        onDownload: () -> Unit,
        onLater: () -> Unit,
        onIgnore: () -> Unit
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
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.update_dialog_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        ),
                        color = clay.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = versionMeta,
                        style = MaterialTheme.typography.labelMedium,
                        color = clay.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(wellShape)
                    .background(clay.surfaceRecessed)
                    .border(1.dp, clay.border, wellShape)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = clay.textPrimary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = clay.shadow, spotColor = clay.shadow)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(colors = listOf(clay.primaryBright, clay.primary, clay.primaryDark))
                    )
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.update_dialog_download),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(clay.surfaceRecessed)
                        .border(1.dp, clay.border, RoundedCornerShape(15.dp))
                        .clickable(onClick = onIgnore),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.update_dialog_ignore),
                        style = MaterialTheme.typography.labelMedium,
                        color = clay.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(clay.surfaceRaised)
                        .border(1.dp, clay.border, RoundedCornerShape(15.dp))
                        .clickable(onClick = onLater),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.update_dialog_later),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = clay.textPrimary
                    )
                }
            }
        }
    }

    /**
     * Manual update check entry point for AboutFragment.
     * Bypasses debounce, snooze, and ignore while enforcing all cryptographic and compatibility checks.
     */
    class ManualCheckHost(activity: Activity) {
        private val activityRef = WeakReference(activity)
        private val generation = AtomicInteger(0)

        fun trigger(onStateChanged: (checking: Boolean, statusMessage: String?) -> Unit = { _, _ -> }) {
            val activity = activityRef.get() ?: return
            if (activity.isFinishing || activity.isDestroyed) return

            val gen = generation.incrementAndGet()
            onStateChanged(true, activity.getString(R.string.update_status_checking))

            val appContext = activity.applicationContext
            workerExecutor.execute {
                val client = getOrCreateClient(appContext)
                val result = client?.check(manual = true)
                    ?: UpdateCheckResult(UpdateCheckStatus.UNSUPPORTED)

                mainHandler.post {
                    val currentActivity = activityRef.get()
                    if (gen != generation.get() ||
                        currentActivity == null ||
                        currentActivity.isFinishing ||
                        currentActivity.isDestroyed
                    ) {
                        return@post
                    }

                    when (result.status) {
                        UpdateCheckStatus.AVAILABLE -> {
                            onStateChanged(false, null)
                            val presented = if (client != null) {
                                runCatching {
                                    client.present(
                                        result = result,
                                        automatic = false,
                                        canPresent = {
                                            gen == generation.get() &&
                                                !currentActivity.isFinishing &&
                                                !currentActivity.isDestroyed
                                        },
                                        show = {
                                            showUpdateDialog(currentActivity, client, result.release!!)
                                        }
                                    )
                                }.getOrDefault(false)
                            } else {
                                false
                            }
                            if (!presented) {
                                val msg = currentActivity.getString(R.string.update_status_failed)
                                onStateChanged(false, msg)
                                Toast.makeText(currentActivity, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                        UpdateCheckStatus.CURRENT -> {
                            val msg = currentActivity.getString(R.string.update_status_current)
                            onStateChanged(false, msg)
                            Toast.makeText(currentActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                        UpdateCheckStatus.INCOMPATIBLE -> {
                            val msg = currentActivity.getString(R.string.update_status_incompatible)
                            onStateChanged(false, msg)
                            Toast.makeText(currentActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                        UpdateCheckStatus.UNSUPPORTED -> {
                            val msg = currentActivity.getString(R.string.update_status_unsupported)
                            onStateChanged(false, msg)
                            Toast.makeText(currentActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                        UpdateCheckStatus.CANCELLED -> {
                            onStateChanged(false, null)
                        }
                        else -> {
                            val msg = currentActivity.getString(R.string.update_status_failed)
                            onStateChanged(false, msg)
                            Toast.makeText(currentActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        fun onDestroy() {
            generation.incrementAndGet()
            dismissActiveDialog()
        }
    }

    /**
     * Settled foreground automatic update check host for MainActivity home route.
     * Cancels timers and automatic requests on route exit, biometric lock, competing modals, pause, or disposal.
     */
    class ForegroundAutoCheckHost(
        activity: Activity,
        private val canCheckRoute: () -> Boolean
    ) {
        private val activityRef = WeakReference(activity)
        private val generation = AtomicInteger(0)
        private var resumed = false
        private var sessionCheckedSuccessfully = false
        private var settleRunnable: Runnable? = null

        private val retryScheduler = ForegroundRetryScheduler { delayMillis, action ->
            val runnable = Runnable { action() }
            mainHandler.postDelayed(runnable, delayMillis)
            ({ mainHandler.removeCallbacks(runnable) })
        }

        fun onResume() {
            resumed = true
            sessionCheckedSuccessfully = false
            retryScheduler.resetSession()
            evaluateRouteEligibility()
        }

        fun onRouteStateChanged() {
            evaluateRouteEligibility()
        }

        fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus) {
                if (!isDialogShowing()) {
                    cancelPendingAutomaticWork()
                }
            } else {
                evaluateRouteEligibility()
            }
        }

        fun onPause() {
            resumed = false
            cancelPendingAutomaticWork()
        }

        fun onDestroy() {
            resumed = false
            cancelPendingAutomaticWork()
            dismissActiveDialog()
        }

        private fun evaluateRouteEligibility() {
            val activity = activityRef.get() ?: return
            if (!resumed || !canCheckRoute() || !activity.hasWindowFocus() || activity.isFinishing || activity.isDestroyed) {
                if (!isDialogShowing()) {
                    cancelPendingAutomaticWork()
                }
                return
            }
            if (!sessionCheckedSuccessfully && !isDialogShowing()) {
                val gen = generation.incrementAndGet()
                scheduleSettledCheck(gen)
            }
        }

        private fun cancelPendingAutomaticWork() {
            generation.incrementAndGet()
            settleRunnable?.let { mainHandler.removeCallbacks(it) }
            settleRunnable = null
            retryScheduler.cancel()
            cachedClient?.cancelAutomatic()
        }

        private fun isSafeForegroundRoute(activity: Activity, expectedGen: Int): Boolean =
            resumed &&
                expectedGen == generation.get() &&
                !activity.isFinishing &&
                !activity.isDestroyed &&
                activity.hasWindowFocus() &&
                canCheckRoute() &&
                !isDialogShowing()

        private fun scheduleSettledCheck(expectedGen: Int) {
            settleRunnable?.let { mainHandler.removeCallbacks(it) }
            val runnable = Runnable {
                settleRunnable = null
                runAutomaticCheck(expectedGen)
            }
            settleRunnable = runnable
            mainHandler.postDelayed(runnable, FOREGROUND_SETTLE_MILLIS)
        }

        private fun runAutomaticCheck(expectedGen: Int) {
            val activity = activityRef.get() ?: return
            if (!isSafeForegroundRoute(activity, expectedGen)) return

            val appContext = activity.applicationContext
            workerExecutor.execute {
                val client = getOrCreateClient(appContext)
                if (client == null) {
                    mainHandler.post {
                        val current = activityRef.get()
                        if (current != null && isSafeForegroundRoute(current, expectedGen)) {
                            retryScheduler.scheduleAfterOutcome(
                                UpdateCheckResult(UpdateCheckStatus.UNAVAILABLE)
                            ) { runAutomaticCheck(expectedGen) }
                        }
                    }
                    return@execute
                }

                val result = client.check(manual = false)
                mainHandler.post {
                    val current = activityRef.get()
                    if (current == null || !isSafeForegroundRoute(current, expectedGen)) {
                        return@post
                    }

                    when (result.status) {
                        UpdateCheckStatus.AVAILABLE -> {
                            val presented = runCatching {
                                client.present(
                                    result = result,
                                    automatic = true,
                                    canPresent = { isSafeForegroundRoute(current, expectedGen) },
                                    show = {
                                        showUpdateDialog(current, client, result.release!!)
                                    }
                                )
                            }.getOrDefault(false)
                            if (presented) {
                                sessionCheckedSuccessfully = true
                            }
                        }
                        UpdateCheckStatus.CURRENT,
                        UpdateCheckStatus.INCOMPATIBLE,
                        UpdateCheckStatus.UNSUPPORTED -> {
                            sessionCheckedSuccessfully = true
                        }
                        UpdateCheckStatus.SKIPPED -> {
                            if (result.retryAfterMillis != null) {
                                retryScheduler.scheduleAfterOutcome(result) {
                                    runAutomaticCheck(expectedGen)
                                }
                            } else {
                                sessionCheckedSuccessfully = true
                            }
                        }
                        UpdateCheckStatus.UNAVAILABLE,
                        UpdateCheckStatus.INVALID -> {
                            retryScheduler.scheduleAfterOutcome(result) {
                                runAutomaticCheck(expectedGen)
                            }
                        }
                        UpdateCheckStatus.CANCELLED -> Unit
                    }
                }
            }
        }
    }
}
