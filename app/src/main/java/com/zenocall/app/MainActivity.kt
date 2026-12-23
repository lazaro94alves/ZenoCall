package com.zenocall.app

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.ads.AdView
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.zenocall.app.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var bannerAdView: AdView? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var isProcessingAction = false
    private var currentPage = 1
    private val uiHandler = Handler(Looper.getMainLooper())

    private val tickerRunnable = object : Runnable {
        override fun run() {
            updateCountdownAndAutoSwitch()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshAllStates() }

    private val contactsPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            lifecycleScope.launch(Dispatchers.IO) {
                ContactsIndexManager.rebuildIndexSync(applicationContext)
                ContactsIndexManager.scheduleBackgroundSync(applicationContext)
                withContext(Dispatchers.Main) { refreshAllStates() }
            }
        } else {
            refreshAllStates()
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshAllStates() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupPage1Controls()
        setupPage2Controls()
        setupPage3Controls()
        setupBackDispatcher()
        initAdsIfAvailable()

        decideInitialPage(fromNotification = intent?.getBooleanExtra(AlarmAndBootReceivers.EXTRA_OPEN_RENEW, false) == true)
        checkPendingAdSequence()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(AlarmAndBootReceivers.EXTRA_OPEN_RENEW, false)) {
            showQuickSplashAndGoTo(2)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAllStates()
        uiHandler.removeCallbacks(tickerRunnable)
        uiHandler.post(tickerRunnable)
        networkCallback = NetworkHelper.registerCallback(this) {
            runOnUiThread { updateNetworkAndButtonsUi() }
        }
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(tickerRunnable)
        NetworkHelper.unregisterCallback(this, networkCallback)
        networkCallback = null
    }

    override fun onDestroy() {
        bannerAdView?.destroy()
        bannerAdView = null
        super.onDestroy()
    }

    private fun decideInitialPage(fromNotification: Boolean) {
        val active = ProtectionStateManager.getRemainingMillis(this) > 0L &&
            isCallScreeningRoleHeld() && hasContactsPermission()
        when {
            fromNotification -> {
                StringsProvider.setSetupDone(this, true)
                showQuickSplashAndGoTo(2)
            }
            active -> {
                StringsProvider.setSetupDone(this, true)
                showQuickSplashAndGoTo(3)
            }
            StringsProvider.isSetupDone(this) -> showQuickSplashAndGoTo(2)
            else -> switchToPage(1)
        }
    }
    private fun showQuickSplashAndGoTo(targetPage: Int) {
        switchToPage(targetPage)
        binding.splashOverlay.visibility = View.VISIBLE
        binding.splashOverlay.alpha = 1.0f
        uiHandler.postDelayed({
            binding.splashOverlay.animate()
                .alpha(0f)
                .setDuration(250L)
                .withEndAction { binding.splashOverlay.visibility = View.GONE }
                .start()
        }, 950L)
    }

    private fun switchToPage(page: Int) {
        currentPage = page
        binding.page1Welcome.visibility = if (page == 1) View.VISIBLE else View.GONE
        binding.page2Activate.visibility = if (page == 2) View.VISIBLE else View.GONE
        binding.page3Active.visibility = if (page == 3) View.VISIBLE else View.GONE
        refreshAllStates()
    }

    private fun setupPage1Controls() {
        val pickLang = { code: String ->
            StringsProvider.setLanguage(this, code)
            refreshAllStates()
        }
        binding.cardLangPt.setOnClickListener { pickLang("pt") }
        binding.cardLangEn.setOnClickListener { pickLang("en") }
        binding.cardLangEs.setOnClickListener { pickLang("es") }

        val toggleTheme = {
            val nextDark = !StringsProvider.isDarkMode(this)
            StringsProvider.setDarkMode(this, nextDark)
            refreshAllStates()
        }
        binding.btnThemeToggleP1.setOnClickListener { toggleTheme() }
        binding.btnThemeToggleP2.setOnClickListener { toggleTheme() }
        binding.btnThemeToggleP3.setOnClickListener { toggleTheme() }

        binding.btnStartP1.setOnClickListener {
            StringsProvider.setSetupDone(this, true)
            switchToPage(2)
        }
    }

    private fun setupPage2Controls() {
        binding.btnActivate24h.setOnClickListener {
            if (!guardActionReady()) return@setOnClickListener
            startAdPlanFlow(completedSoFar = 0, targetAds = 1, rewardHours = 24)
        }
        binding.btnActivate72h.setOnClickListener {
            if (!guardActionReady()) return@setOnClickListener
            val saved = ProtectionStateManager.getValidAdSequence(this)
            val startStep = if (saved.second == 3) saved.first else 0
            startAdPlanFlow(completedSoFar = startStep, targetAds = 3, rewardHours = 72)
        }
        binding.btnActivate7d.setOnClickListener {
            if (!guardActionReady()) return@setOnClickListener
            val saved = ProtectionStateManager.getValidAdSequence(this)
            val startStep = if (saved.second == 5) saved.first else 0
            startAdPlanFlow(completedSoFar = startStep, targetAds = 5, rewardHours = 168)
        }
    }

    private fun setupPage3Controls() {
        binding.btnDisableProtection.setOnClickListener {
            if (isProcessingAction) return@setOnClickListener
            val lang = StringsProvider.getLanguage(this)
            AlertDialog.Builder(this)
                .setMessage(StringsProvider.text(lang, "confirm_disable"))
                .setPositiveButton("OK") { _, _ ->
                    ProtectionStateManager.disableProtection(this)
                    switchToPage(2)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.btnResetApp.setOnClickListener {
            if (isProcessingAction) return@setOnClickListener
            val lang = StringsProvider.getLanguage(this)
            AlertDialog.Builder(this)
                .setMessage(StringsProvider.text(lang, "confirm_reset"))
                .setPositiveButton("OK") { _, _ ->
                    ProtectionStateManager.disableProtection(this)
                    ContactsIndexManager.clearLocalIndex(this)
                    StringsProvider.resetAllPreferences(this)
                    switchToPage(1)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.tvPrivacyLink.setOnClickListener {
            val lang = StringsProvider.getLanguage(this)
            AlertDialog.Builder(this)
                .setTitle(StringsProvider.text(lang, "privacy_link"))
                .setMessage(StringsProvider.text(lang, "privacy_body"))
                .setPositiveButton("OK", null)
                .show()
        }
    }
    private fun guardActionReady(): Boolean {
        if (isProcessingAction) return false
        if (!NetworkHelper.isInternetValidated(this)) {
            updateNetworkAndButtonsUi()
            return false
        }
        if (!isCallScreeningRoleHeld()) {
            requestCallScreeningRoleWithGuide()
            return false
        }
        if (!hasContactsPermission()) {
            showContactsDisclosureAndRequest()
            return false
        }
        return true
    }

    private fun startAdPlanFlow(completedSoFar: Int, targetAds: Int, rewardHours: Int) {
        val lang = StringsProvider.getLanguage(this)
        val nextNumber = completedSoFar + 1
        isProcessingAction = true
        Toast.makeText(this, StringsProvider.text(lang, "ad_loading"), Toast.LENGTH_SHORT).show()

        lifecycleScope.launch(Dispatchers.IO) {
            if (!ContactsIndexManager.hasIndexFile(applicationContext)) {
                ContactsIndexManager.rebuildIndexSync(applicationContext)
            }
            withContext(Dispatchers.Main) {
                AdManager.showRewardedAd(
                    activity = this@MainActivity,
                    preloadNextAfterStart = nextNumber < targetAds,
                    onEarnedReward = {
                        isProcessingAction = false
                        if (nextNumber >= targetAds) {
                            ProtectionStateManager.activateProtection(this@MainActivity, rewardHours)
                            switchToPage(3)
                        } else {
                            ProtectionStateManager.saveAdSequenceStep(this@MainActivity, nextNumber, targetAds)
                            showNextAdStepDialog(nextNumber, targetAds, rewardHours)
                        }
                    },
                    onClosedWithoutReward = {
                        isProcessingAction = false
                        if (completedSoFar > 0) {
                            showNextAdStepDialog(completedSoFar, targetAds, rewardHours)
                        }
                    },
                    onFailedToLoad = {
                        isProcessingAction = false
                        Toast.makeText(this@MainActivity, StringsProvider.text(lang, "ad_error"), Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    private fun showNextAdStepDialog(completed: Int, targetAds: Int, rewardHours: Int) {
        val lang = StringsProvider.getLanguage(this)
        val nextNum = completed + 1
        AlertDialog.Builder(this)
            .setCancelable(true)
            .setMessage(String.format(StringsProvider.text(lang, "ad_step"), completed, targetAds))
            .setPositiveButton(String.format(StringsProvider.text(lang, "ad_next"), nextNum, targetAds)) { _, _ ->
                startAdPlanFlow(completed, targetAds, rewardHours)
            }
            .show()
    }

    private fun checkPendingAdSequence() {
        val saved = ProtectionStateManager.getValidAdSequence(this)
        if (saved.first > 0 && saved.first < saved.second && ProtectionStateManager.getRemainingMillis(this) <= 0L) {
            val hours = when (saved.second) {
                5 -> 168
                3 -> 72
                else -> 24
            }
            showNextAdStepDialog(saved.first, saved.second, hours)
        }
    }

    private fun setupBackDispatcher() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    private fun initAdsIfAvailable() {
        val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
        if (status == ConnectionResult.SUCCESS) {
            AdManager.initializeWithConsent(this) {
                runOnUiThread {
                    if (bannerAdView == null) {
                        bannerAdView = AdManager.attachBanner(this, binding.adBannerContainer)
                    }
                }
            }
        }
    }
    private fun refreshAllStates() {
        val lang = StringsProvider.getLanguage(this)
        val isDark = StringsProvider.isDarkMode(this)
        applyDayNightPalette(isDark)

        val modeLabel = if (isDark) StringsProvider.text(lang, "mode_day") else StringsProvider.text(lang, "mode_night")
        binding.btnThemeToggleP1.text = modeLabel
        binding.btnThemeToggleP2.text = modeLabel
        binding.btnThemeToggleP3.text = modeLabel

        binding.tvP1SelectLang.text = StringsProvider.text(lang, "select_lang")
        binding.btnStartP1.text = StringsProvider.text(lang, "btn_start")
        binding.tvCreditsP1.text = StringsProvider.text(lang, "credits")

        highlightLanguageCard(binding.cardLangPt, binding.tvLangPt, lang == "pt", isDark)
        highlightLanguageCard(binding.cardLangEn, binding.tvLangEn, lang == "en", isDark)
        highlightLanguageCard(binding.cardLangEs, binding.tvLangEs, lang == "es", isDark)

        binding.tvP2Subtitle.text = StringsProvider.text(lang, "p2_subtitle")
        binding.btnActivate24h.text = StringsProvider.text(lang, "btn_1d")
        binding.btnActivate72h.text = StringsProvider.text(lang, "btn_3d")
        binding.btnActivate7d.text = StringsProvider.text(lang, "btn_7d")

        binding.tvStatusTitle.text = StringsProvider.text(lang, "status_active")
        binding.tvStatusDesc.text = StringsProvider.text(lang, "desc_active")
        binding.btnDisableProtection.text = StringsProvider.text(lang, "btn_disable")
        binding.tvDisableHint.text = StringsProvider.text(lang, "disable_hint")
        binding.btnResetApp.text = StringsProvider.text(lang, "btn_reset")
        binding.tvPrivacyLink.text = StringsProvider.text(lang, "privacy_link")

        rebuildPermissionButtons(lang)
        updateCountdownAndAutoSwitch()
        updateNetworkAndButtonsUi()
    }

    private fun applyDayNightPalette(isDark: Boolean) {
        val bg = getColor(if (isDark) R.color.night_bg else R.color.day_bg)
        val card = getColor(if (isDark) R.color.night_card else R.color.day_card)
        val border = getColor(if (isDark) R.color.night_border else R.color.day_border)
        val primary = getColor(if (isDark) R.color.night_text_primary else R.color.day_text_primary)
        val secondary = getColor(if (isDark) R.color.night_text_secondary else R.color.day_text_secondary)

        binding.rootLayout.setBackgroundColor(bg)
        binding.splashOverlay.setBackgroundColor(bg)
        binding.adDivider.setBackgroundColor(border)
        binding.cardStatus.setCardBackgroundColor(card)

        binding.tvP1AppName.setTextColor(primary)
        binding.tvP1SelectLang.setTextColor(primary)
        binding.tvCreditsP1.setTextColor(secondary)
        binding.tvP2Header.setTextColor(primary)
        binding.tvP2Subtitle.setTextColor(secondary)
        binding.tvP3Header.setTextColor(primary)
        binding.tvStatusDesc.setTextColor(secondary)
        binding.tvDisableHint.setTextColor(secondary)
        binding.tvPrivacyLink.setTextColor(primary)
        binding.tvSplashName.setTextColor(primary)

        binding.btnThemeToggleP1.setTextColor(primary)
        binding.btnThemeToggleP2.setTextColor(primary)
        binding.btnThemeToggleP3.setTextColor(primary)
        binding.btnResetApp.setTextColor(secondary)
    }

    private fun highlightLanguageCard(
        card: com.google.android.material.card.MaterialCardView,
        label: android.widget.TextView,
        selected: Boolean,
        isDark: Boolean
    ) {
        if (selected) {
            card.setCardBackgroundColor(getColor(R.color.green_active))
            card.strokeColor = getColor(R.color.green_active)
            label.setTextColor(getColor(android.R.color.white))
        } else {
            card.setCardBackgroundColor(getColor(if (isDark) R.color.night_card else R.color.day_card))
            card.strokeColor = getColor(if (isDark) R.color.night_border else R.color.day_border)
            label.setTextColor(getColor(if (isDark) R.color.night_text_primary else R.color.day_text_primary))
        }
    }

    private fun rebuildPermissionButtons(lang: String) {
        binding.layoutPermissions.removeAllViews()
        if (!isCallScreeningRoleHeld()) {
            addPermButton(StringsProvider.text(lang, "perm_role")) { requestCallScreeningRoleWithGuide() }
        }
        if (!hasContactsPermission()) {
            addPermButton(StringsProvider.text(lang, "perm_contacts")) { showContactsDisclosureAndRequest() }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            addPermButton(StringsProvider.text(lang, "perm_notif")) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName)) {
            addPermButton(StringsProvider.text(lang, "perm_battery")) {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun addPermButton(label: String, onClick: () -> Unit) {
        val btn = Button(this).apply {
            text = "⚠️ $label"
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.amber_warn))
            setTextColor(getColor(android.R.color.white))
            setOnClickListener { onClick() }
        }
        binding.layoutPermissions.addView(btn)
    }

    private fun updateCountdownAndAutoSwitch() {
        val rem = ProtectionStateManager.getRemainingMillis(this)
        val permsOk = isCallScreeningRoleHeld() && hasContactsPermission()
        if (rem > 0L && permsOk) {
            if (currentPage == 2) switchToPage(3)
            binding.tvTimer.text = formatRemainingWithSeconds(rem)
        } else if (currentPage == 3) {
            switchToPage(2)
        }
    }

    private fun updateNetworkAndButtonsUi() {
        val lang = StringsProvider.getLanguage(this)
        val online = NetworkHelper.isInternetValidated(this)
        binding.tvOfflineNotice.text = StringsProvider.text(lang, "offline_notice")
        binding.tvOfflineNotice.visibility = if (!online) View.VISIBLE else View.GONE

        val alphaVal = if (online) 1.0f else 0.45f
        binding.btnActivate24h.isEnabled = online
        binding.btnActivate72h.isEnabled = online
        binding.btnActivate7d.isEnabled = online
        binding.btnActivate24h.alpha = alphaVal
        binding.btnActivate72h.alpha = alphaVal
        binding.btnActivate7d.alpha = alphaVal

        if (online) {
            AdManager.preloadRewardedAd(this)
            if (bannerAdView == null) initAdsIfAvailable()
        }
    }

    private fun formatRemainingWithSeconds(ms: Long): String {
        val totalSec = ms / 1000L
        val days = totalSec / 86400L
        val hours = (totalSec % 86400L) / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (days > 0L) {
            String.format("%dd %02dh %02dm %02ds", days, hours, mins, secs)
        } else {
            String.format("%02dh %02dm %02ds", hours, mins, secs)
        }
    }

    private fun isCallScreeningRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val rm = getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    private fun requestCallScreeningRoleWithGuide() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val lang = StringsProvider.getLanguage(this)
            AlertDialog.Builder(this)
                .setTitle("ZenoCall")
                .setMessage(StringsProvider.text(lang, "role_guide"))
                .setPositiveButton("OK") { _, _ ->
                    val rm = getSystemService(RoleManager::class.java)
                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                        roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                    }
                }
                .show()
        }
    }

    private fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun showContactsDisclosureAndRequest() {
        val lang = StringsProvider.getLanguage(this)
        AlertDialog.Builder(this)
            .setMessage(StringsProvider.text(lang, "contacts_disclosure"))
            .setPositiveButton("OK") { _, _ ->
                contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
