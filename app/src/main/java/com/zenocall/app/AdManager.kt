package com.zenocall.app

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.FrameLayout
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

object AdManager {
    // IDs de Teste Oficiais do Google AdMob (troque pelos seus IDs reais antes de publicar)
    private const val BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    private const val REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    private const val AD_EXPIRY_MS = 50 * 60_000L

    private val isSdkInitialized = AtomicBoolean(false)
    private var cachedRewardedAd: RewardedAd? = null
    private var adLoadedAtElapsed: Long = 0L
    private var isLoadingAd: Boolean = false

    fun initializeWithConsent(activity: Activity, onReady: () -> Unit) {
        val appCtx = activity.applicationContext
        if (isSdkInitialized.get()) {
            preloadRewardedAd(appCtx)
            onReady()
            return
        }
        val params = ConsentRequestParameters.Builder().build()
        val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
        consentInfo.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    startMobileAds(appCtx, onReady)
                }
            },
            {
                startMobileAds(appCtx, onReady)
            }
        )
    }

    private fun startMobileAds(appCtx: Context, onReady: () -> Unit) {
        if (isSdkInitialized.compareAndSet(false, true)) {
            MobileAds.initialize(appCtx) {
                preloadRewardedAd(appCtx)
                onReady()
            }
        } else {
            preloadRewardedAd(appCtx)
            onReady()
        }
    }

    fun attachBanner(activity: Activity, container: FrameLayout): AdView {
        container.removeAllViews()
        val adView = AdView(activity).apply {
            adUnitId = BANNER_AD_UNIT_ID
            setAdSize(AdSize.BANNER)
        }
        container.addView(adView)
        adView.loadAd(AdRequest.Builder().build())
        return adView
    }

    fun preloadRewardedAd(context: Context) {
        val appCtx = context.applicationContext
        if (!NetworkHelper.isInternetValidated(appCtx)) return
        if (isValidCachedAdAvailable()) return
        if (isLoadingAd) return

        isLoadingAd = true
        RewardedAd.load(
            appCtx,
            REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    cachedRewardedAd = ad
                    adLoadedAtElapsed = SystemClock.elapsedRealtime()
                    isLoadingAd = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    cachedRewardedAd = null
                    isLoadingAd = false
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        preloadNextAfterStart: Boolean,
        onEarnedReward: () -> Unit,
        onClosedWithoutReward: () -> Unit,
        onFailedToLoad: (isNoFill: Boolean) -> Unit
    ) {
        val appCtx = activity.applicationContext
        if (!NetworkHelper.isInternetValidated(appCtx)) {
            onFailedToLoad(false)
            return
        }

        val readyAd = if (isValidCachedAdAvailable()) cachedRewardedAd else null
        if (readyAd != null) {
            cachedRewardedAd = null
            presentAd(activity, readyAd, preloadNextAfterStart, onEarnedReward, onClosedWithoutReward)
            return
        }

        var timedOut = false
        val handler = Handler(Looper.getMainLooper())
        val timeoutTask = Runnable {
            timedOut = true
            isLoadingAd = false
            onFailedToLoad(false)
        }
        handler.postDelayed(timeoutTask, 8500L)

        isLoadingAd = true
        RewardedAd.load(
            appCtx,
            REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (timedOut) return
                    handler.removeCallbacks(timeoutTask)
                    isLoadingAd = false
                    presentAd(activity, ad, preloadNextAfterStart, onEarnedReward, onClosedWithoutReward)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (timedOut) return
                    handler.removeCallbacks(timeoutTask)
                    isLoadingAd = false
                    val isNoFill = error.code == AdRequest.ERROR_CODE_NO_FILL
                    onFailedToLoad(isNoFill)
                }
            }
        )
    }

    private fun presentAd(
        activity: Activity,
        ad: RewardedAd,
        preloadNextAfterStart: Boolean,
        onEarnedReward: () -> Unit,
        onClosedWithoutReward: () -> Unit
    ) {
        var rewardEarned = false
        ProtectionStateManager.isAdCurrentlyShowing = true
        if (preloadNextAfterStart) {
            preloadRewardedAd(activity.applicationContext)
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ProtectionStateManager.isAdCurrentlyShowing = false
                if (!rewardEarned) onClosedWithoutReward()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                ProtectionStateManager.isAdCurrentlyShowing = false
                onClosedWithoutReward()
            }
        }

        ad.show(activity) {
            rewardEarned = true
            ProtectionStateManager.isAdCurrentlyShowing = false
            onEarnedReward()
        }
    }

    private fun isValidCachedAdAvailable(): Boolean {
        if (cachedRewardedAd == null) return false
        val age = SystemClock.elapsedRealtime() - adLoadedAtElapsed
        if (age > AD_EXPIRY_MS) {
            cachedRewardedAd = null
            return false
        }
        return true
    }
}

