package com.zenocall.app

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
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
    private val uiHandler = Handler(Looper.getMainLooper())

    private val tickerRunnable = object : Runnable {
        override fun run() {
            updateShieldUi()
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

        setupLanguageButtons()
        setupActionButtons()
        setupBackDispatcher()
        initAdsIfAvailable()
        checkPending72hSequence()
    }

    override fun onResume() {
        super.onResume()
        refreshAllStates()
        uiHandler.postDelayed({ refreshAllStates() }, 350L)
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
    private fun setupLanguageButtons() {
        val selectLang = { code: String ->
            StringsProvider.setLanguage(this, code)
            refreshAllStates()
        }
        binding.btnLangEn.setOnClickListener { selectLang("en") }
        binding.btnLangEs.setOnClickListener { selectLang("es") }
        binding.btnLangPt.setOnClickListener { selectLang("pt") }
        binding.tvGreeting.setOnClickListener { showNicknameDialog() }
        binding.tvPrivacyLink.setOnClickListener { showPrivacyDialog() }
    }

    private fun setupActionButtons() {
        binding.btnActivate24h.setOnClickListener {
            if (!guardActionReady()) return@setOnClickListener
            start24hFlow()
        }
        binding.btnActivate72h.setOnClickListener {
            if (!guardActionReady()) return@setOnClickListener
            start72hStepFlow(ProtectionStateManager.getValidAdSequenceStep(this))
        }
        binding.btnDisableProtection.setOnClickListener {
            if (isProcessingAction) return@setOnClickListener
            val lang = StringsProvider.getLanguage(this)
            AlertDialog.Builder(this)
                .setMessage(StringsProvider.text(lang, "confirm_disable"))
                .setPositiveButton("OK") { _, _ ->
                    ProtectionStateManager.disableProtection(this)
                    refreshAllStates()
                }
                .setNegativeButton("Cancel", null)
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
            requestCallScreeningRole()
            return false
        }
        if (!hasContactsPermission()) {
            showContactsDisclosureAndRequest()
            return false
        }
        return true
    }

    private fun start24hFlow() {
        val lang = StringsProvider.getLanguage(this)
        isProcessingAction = true
        Toast.makeText(this, StringsProvider.text(lang, "ad_loading"), Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            if (!ContactsIndexManager.hasIndexFile(applicationContext)) {
                ContactsIndexManager.rebuildIndexSync(applicationContext)
            }
            withContext(Dispatchers.Main) {
                AdManager.showRewardedAd(
                    activity = this@MainActivity,
                    preloadNextAfterStart = false,
                    onEarnedReward = {
                        ProtectionStateManager.activateProtection(this@MainActivity, 24)
                        isProcessingAction = false
                        refreshAllStates()
                    },
                    onClosedWithoutReward = {
                        isProcessingAction = false
                        refreshAllStates()
                    },
                    onFailedToLoad = {
                        isProcessingAction = false
                        Toast.makeText(this@MainActivity, StringsProvider.text(lang, "ad_error"), Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    private fun start72hStepFlow(completedSoFar: Int) {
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
                    preloadNextAfterStart = nextNumber < 3,
                    onEarnedReward = {
                        isProcessingAction = false
                        if (nextNumber >= 3) {
                            ProtectionStateManager.activateProtection(this@MainActivity, 72)
                            refreshAllStates()
                        } else {
                            ProtectionStateManager.saveAdSequenceStep(this@MainActivity, nextNumber)
                            show72hIntermediateDialog(nextNumber)
                        }
                    },
                    onClosedWithoutReward = {
                        isProcessingAction = false
                        if (completedSoFar > 0) show72hIntermediateDialog(completedSoFar)
                    },
                    onFailedToLoad = { isNoFill ->
                        isProcessingAction = false
                        if (isNoFill && completedSoFar >= 1) {
                            ProtectionStateManager.activateProtection(this@MainActivity, 24)
                            refreshAllStates()
                        } else {
                            Toast.makeText(this@MainActivity, StringsProvider.text(lang, "ad_error"), Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
        }
    }
    private fun show72hIntermediateDialog(completed: Int) {
        val lang = StringsProvider.getLanguage(this)
        val nextNum = completed + 1
        AlertDialog.Builder(this)
            .setCancelable(false)
            .setMessage(String.format(StringsProvider.text(lang, "ad_step"), completed))
            .setPositiveButton(String.format(StringsProvider.text(lang, "ad_next"), nextNum)) { _, _ ->
                start72hStepFlow(completed)
            }
            .setNegativeButton(StringsProvider.text(lang, "ad_take_24h")) { _, _ ->
                ProtectionStateManager.activateProtection(this, 24)
                refreshAllStates()
            }
            .show()
    }

    private fun checkPending72hSequence() {
        val pending = ProtectionStateManager.getValidAdSequenceStep(this)
        if (pending in 1..2 && ProtectionStateManager.getRemainingMillis(this) <= 0L) {
            show72hIntermediateDialog(pending)
        }
    }

    private fun setupBackDispatcher() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val pending = ProtectionStateManager.getValidAdSequenceStep(this@MainActivity)
                if (pending in 1..2) {
                    show72hIntermediateDialog(pending)
                } else {
                    finish()
                }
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
        val nick = StringsProvider.getNickname(this)
        binding.tvGreeting.text = if (nick.isEmpty()) {
            StringsProvider.text(lang, "greeting_default")
        } else {
            String.format(StringsProvider.text(lang, "greeting_user"), nick)
        }
        binding.btnLangEn.setTextColor(getColor(if (lang == "en") R.color.green_active else R.color.text_secondary))
        binding.btnLangEs.setTextColor(getColor(if (lang == "es") R.color.green_active else R.color.text_secondary))
        binding.btnLangPt.setTextColor(getColor(if (lang == "pt") R.color.green_active else R.color.text_secondary))

        binding.btnActivate24h.text = StringsProvider.text(lang, "btn_24h")
        binding.btnActivate72h.text = StringsProvider.text(lang, "btn_72h")
        binding.btnDisableProtection.text = StringsProvider.text(lang, "btn_disable")
        binding.tvDisableHint.text = StringsProvider.text(lang, "disable_hint")
        binding.tvPrivacyLink.text = StringsProvider.text(lang, "privacy_link")

        rebuildPermissionButtons(lang)
        updateShieldUi()
        updateNetworkAndButtonsUi()
    }

    private fun rebuildPermissionButtons(lang: String) {
        binding.layoutPermissions.removeAllViews()
        if (!isCallScreeningRoleHeld()) {
            addPermButton(StringsProvider.text(lang, "perm_role")) { requestCallScreeningRole() }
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
            setBackgroundColor(getColor(R.color.card_dark))
            setTextColor(getColor(R.color.amber_warn))
            setOnClickListener { onClick() }
        }
        binding.layoutPermissions.addView(btn)
    }
    private fun updateShieldUi() {
        val lang = StringsProvider.getLanguage(this)
        val rem = ProtectionStateManager.getRemainingMillis(this)
        val permsOk = isCallScreeningRoleHeld() && hasContactsPermission()
        if (rem > 0L && permsOk) {
            binding.tvShieldIcon.text = "🛡️"
            binding.tvStatusTitle.text = StringsProvider.text(lang, "status_active")
            binding.tvStatusTitle.setTextColor(getColor(R.color.green_active))
            binding.tvTimer.visibility = View.VISIBLE
            binding.tvTimer.text = formatRemaining(rem)
            binding.tvStatusDesc.text = StringsProvider.text(lang, "desc_active")
            binding.btnDisableProtection.visibility = View.VISIBLE
            binding.tvDisableHint.visibility = View.VISIBLE
        } else {
            binding.tvShieldIcon.text = "🔓"
            binding.tvStatusTitle.text = StringsProvider.text(lang, "status_inactive")
            binding.tvStatusTitle.setTextColor(getColor(R.color.red_danger))
            binding.tvTimer.visibility = View.GONE
            binding.tvStatusDesc.text = StringsProvider.text(lang, "desc_inactive")
            binding.btnDisableProtection.visibility = View.GONE
            binding.tvDisableHint.visibility = View.GONE
        }
    }

    private fun updateNetworkAndButtonsUi() {
        val lang = StringsProvider.getLanguage(this)
        val online = NetworkHelper.isInternetValidated(this)
        val rem = ProtectionStateManager.getRemainingMillis(this)
        val showActivation = rem <= 6 * 3_600_000L

        binding.tvOfflineNotice.text = StringsProvider.text(lang, "offline_notice")
        binding.tvOfflineNotice.visibility = if (!online && showActivation) View.VISIBLE else View.GONE

        binding.btnActivate24h.visibility = if (showActivation) View.VISIBLE else View.GONE
        binding.btnActivate72h.visibility = if (showActivation) View.VISIBLE else View.GONE
        binding.btnActivate24h.isEnabled = online
        binding.btnActivate72h.isEnabled = online
        binding.btnActivate24h.alpha = if (online) 1.0f else 0.45f
        binding.btnActivate72h.alpha = if (online) 1.0f else 0.45f
        binding.btnDisableProtection.isEnabled = true
        binding.btnDisableProtection.alpha = 1.0f

        if (online) {
            AdManager.preloadRewardedAd(this)
            if (bannerAdView == null) initAdsIfAvailable()
        }
    }

    private fun formatRemaining(ms: Long): String {
        val totalSec = ms / 1000L
        val days = totalSec / 86400L
        val hours = (totalSec % 86400L) / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (days > 0L) {
            "${days}d ${hours}h ${mins}m"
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

    private fun requestCallScreeningRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java) ?: return
            if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
            }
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

    private fun showNicknameDialog() {
        val input = EditText(this).apply {
            setText(StringsProvider.getNickname(this@MainActivity))
            hint = "Nickname (Optional)"
        }
        AlertDialog.Builder(this)
            .setTitle("ZenoCall")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                StringsProvider.setNickname(this, input.text.toString())
                refreshAllStates()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPrivacyDialog() {
        val lang = StringsProvider.getLanguage(this)
        AlertDialog.Builder(this)
            .setTitle(StringsProvider.text(lang, "privacy_link"))
            .setMessage(StringsProvider.text(lang, "privacy_body"))
            .setPositiveButton("OK", null)
            .setNeutralButton("Clear Local Data") { _, _ ->
                StringsProvider.setNickname(this, "")
                ContactsIndexManager.clearLocalIndex(this)
                ProtectionStateManager.disableProtection(this)
                refreshAllStates()
            }
            .show()
    }
}
