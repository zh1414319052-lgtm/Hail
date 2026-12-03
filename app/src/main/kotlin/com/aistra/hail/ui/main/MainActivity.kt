package com.aistra.hail.ui.main

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.ActionMenuView
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.MenuCompat
import androidx.core.view.WindowCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupActionBarWithNavController
import androidx.navigation.ui.setupWithNavController
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.HailData
import com.aistra.hail.databinding.ActivityMainBinding
import com.aistra.hail.extensions.*
import com.aistra.hail.ui.clay.ClayStyle
import com.aistra.hail.updates.HaokeUpdateController
import com.aistra.hail.utils.AppLocaleHelper
import com.aistra.hail.utils.HPolicy
import com.aistra.hail.utils.HUI
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), NavController.OnDestinationChangedListener {
    lateinit var fab: ExtendedFloatingActionButton
    lateinit var appbar: AppBarLayout
    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private var appliedLanguageTag: String = ""
    private var needsBiometricVerify: Boolean = true
    private var isBiometricPromptShowing: Boolean = false
    private lateinit var updateAutoHost: HaokeUpdateController.ForegroundAutoCheckHost

    val snackbarAnchorView: View
        get() = binding.clayDock ?: fab

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appliedLanguageTag = AppLocaleHelper.getTargetLanguageTag()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        initView()
        updateAutoHost = HaokeUpdateController.ForegroundAutoCheckHost(this) {
            !needsBiometricVerify &&
                !isBiometricPromptShowing &&
                ::navController.isInitialized &&
                navController.currentDestination?.id == R.id.nav_home
        }
        needsBiometricVerify = savedInstanceState?.getBoolean(KEY_NEEDS_BIOMETRIC, true) ?: true
        maybeTriggerBiometric()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_NEEDS_BIOMETRIC, needsBiometricVerify)
    }

    override fun onResume() {
        super.onResume()
        val currentTag = AppLocaleHelper.getTargetLanguageTag()
        if (currentTag != appliedLanguageTag) {
            AppLocaleHelper.applyToContextResources(app)
            recreate()
            return
        }
        maybeTriggerBiometric()
        updateAutoHost.onResume()
    }

    override fun onPause() {
        updateAutoHost.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (::updateAutoHost.isInitialized) {
            updateAutoHost.onWindowFocusChanged(hasFocus)
        }
    }

    override fun onDestroy() {
        if (::updateAutoHost.isInitialized) {
            updateAutoHost.onDestroy()
        }
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && HailData.biometricLogin) {
            needsBiometricVerify = true
            binding.root.isVisible = false
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentTag = AppLocaleHelper.getTargetLanguageTag()
        if (currentTag != appliedLanguageTag) {
            AppLocaleHelper.applyToContextResources(app)
            recreate()
        }
    }

    private fun maybeTriggerBiometric() {
        if (!HailData.biometricLogin) {
            needsBiometricVerify = false
            binding.root.isVisible = true
            return
        }
        if (!needsBiometricVerify || isBiometricPromptShowing) return
        val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            needsBiometricVerify = false
            binding.root.isVisible = true
            return
        }
        binding.root.isVisible = false
        isBiometricPromptShowing = true
        val biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    isBiometricPromptShowing = false
                    HUI.showToast(errString, true)
                    finishAndRemoveTask()
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    isBiometricPromptShowing = false
                    needsBiometricVerify = false
                    binding.root.isVisible = true
                    if (::updateAutoHost.isInitialized) {
                        updateAutoHost.onRouteStateChanged()
                    }
                }
            })
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.action_biometric))
            .setSubtitle(getString(R.string.msg_biometric))
            .setAllowedAuthenticators(authenticators)
            .build()
        biometricPrompt.authenticate(promptInfo)
    }

    private fun initView() {
        binding = ActivityMainBinding.inflate(layoutInflater)
        binding.apply {
            setContentView(root)
            setSupportActionBar(appBarMain.toolbar)
            fab = appBarMain.fab
            appbar = appBarMain.appBarLayout

            val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
            navController = navHostFragment.navController
            val appBarConfiguration = AppBarConfiguration.Builder(
                R.id.nav_home, R.id.nav_apps, R.id.nav_settings, R.id.nav_about
            ).build()
            setupActionBarWithNavController(navController, appBarConfiguration)
            navRail?.setupWithNavController(navController)
            clayDock?.onTabSelected = { destinationId ->
                navigateToDestination(destinationId)
            }
            navController.addOnDestinationChangedListener(this@MainActivity)

            val isRtl = isRtl
            val isLandscape = isLandscape
            appBarMain.appBarLayout.applyDefaultInsetter {
                paddingRelative(isRtl, start = !isLandscape, end = true, top = true)
            }
            clayDock?.applyDefaultInsetter { paddingRelative(isRtl, start = true, end = true, bottom = true) }
            navRail?.applyDefaultInsetter { paddingRelative(isRtl, start = true, top = true, bottom = true) }
            if (isLandscape) {
                fab.applyDefaultInsetter { marginRelative(isRtl, end = true, bottom = true) }
            } else {
                fab.isVisible = false
            }

            styleToolbarAppearance()
        }
    }

    private fun styleToolbarAppearance() {
        val toolbar = binding.appBarMain.toolbar
        toolbar.post {
            toolbar.children.forEach { child ->
                if (child is TextView) {
                    child.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                    child.typeface = ClayStyle.typeface(this, 700)
                    child.setTextColor(ContextCompat.getColor(this, R.color.clay_text_primary))
                } else if (child is ActionMenuView) {
                    styleActionMenuTray(child)
                }
            }
        }
    }

    private fun styleActionMenuTray(menuView: ActionMenuView) {
        val hasItems = menuView.childCount > 0
        if (hasItems) {
            val hPad = ClayStyle.dp(this, 6f).roundToInt()
            val vPad = ClayStyle.dp(this, 2f).roundToInt()
            menuView.background = ClayStyle.recessedDrawable(this, cornerDp = 22f)
            menuView.setPadding(hPad, vPad, hPad, vPad)
            (menuView.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { lp ->
                val endMargin = ClayStyle.dp(this, 10f).roundToInt()
                if (lp.marginEnd != endMargin) {
                    lp.marginEnd = endMargin
                    menuView.layoutParams = lp
                }
            }
        } else {
            menuView.background = null
            menuView.setPadding(0, 0, 0, 0)
        }
    }

    fun refreshToolbarTray() {
        styleToolbarAppearance()
    }

    fun setCenterFreezeAction(onClick: () -> Unit, onLongClick: () -> Boolean) {
        binding.clayDock?.onCenterFreezeClick = onClick
        binding.clayDock?.onCenterFreezeLongClick = onLongClick
        fab.setOnClickListener { onClick() }
        fab.setOnLongClickListener { onLongClick() }
    }

    fun navigateToDestination(destinationId: Int) {
        binding.clayDock?.setSelectedDestination(destinationId)
        binding.navRail?.selectedItemId = destinationId
        if (navController.currentDestination?.id != destinationId) {
            runCatching { navController.navigate(destinationId) }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menu?.let { MenuCompat.setGroupDividerEnabled(it, true) }
        styleToolbarAppearance()
        return super.onCreateOptionsMenu(menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu?): Boolean {
        styleToolbarAppearance()
        return super.onPrepareOptionsMenu(menu)
    }

    fun ownerRemoveDialog() {
        MaterialAlertDialogBuilder(this).setTitle(R.string.title_remove_owner).setMessage(R.string.msg_remove_owner)
            .setPositiveButton(R.string.action_continue) { _, _ ->
                HPolicy.setOrganizationName()
                HPolicy.removeDeviceOwner()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    override fun onDestinationChanged(
        controller: NavController, destination: NavDestination, arguments: Bundle?
    ) {
        binding.clayDock?.setSelectedDestination(destination.id)
        val isHome = destination.id == R.id.nav_home
        fab.tag = isHome
        if (isLandscape) {
            if (isHome) fab.show() else fab.hide()
        } else {
            fab.isVisible = false
        }
        styleToolbarAppearance()
        if (::updateAutoHost.isInitialized) {
            updateAutoHost.onRouteStateChanged()
        }
    }

    companion object {
        private const val KEY_NEEDS_BIOMETRIC = "needs_biometric_verify"
    }
}
