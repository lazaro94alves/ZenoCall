package com.zenocall.app

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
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
    private const val BANNER_UNIT_ID = "ca-app-pub-1196327630205654/2465983715"
    private const val REWARDED_UNIT_ID = "ca-app-pub-1196327630205654/6726819040"

    private val isInitialized = AtomicBoolean(false)
    private var preloadedRewarded: RewardedAd? = null
    private var isLoadingRewarded = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun initializeWithConsent(activity: Activity, onReady: () -> Unit) {
        val params = ConsentRequestParameters.Builder().setTagForUnderAgeOfConsent(false).build()
        val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
        consentInfo.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    startSdkOnce(activity.applicationContext, onReady)
                }
            },
            { startSdkOnce(activity.applicationContext, onReady) }
        )
    }

    private fun startSdkOnce(context: Context, onReady: () -> Unit) {
        if (isInitialized.compareAndSet(false, true)) {
            MobileAds.initialize(context) {
                preloadRewardedAd(context)
                onReady()
            }
        } else {
            preloadRewardedAd(context)
            onReady()
        }
    }

    fun attachBanner(activity: Activity, container: FrameLayout): AdView {
        container.removeAllViews()
        val adView = AdView(activity)
        adView.adUnitId = BANNER_UNIT_ID
        val widthDp = (activity.resources.displayMetrics.widthPixels /
            activity.resources.displayMetrics.density).toInt().coerceAtLeast(320)
        adView.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp))
        container.addView(adView)
        adView.loadAd(AdRequest.Builder().build())
        return adView
    }

    fun preloadRewardedAd(context: Context) {
        if (!isInitialized.get() || preloadedRewarded != null || isLoadingRewarded) return
        if (!NetworkHelper.isInternetValidated(context)) return
        isLoadingRewarded = true
        RewardedAd.load(
            context.applicationContext,
            REWARDED_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoadingRewarded = false
                    preloadedRewarded = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingRewarded = false
                    preloadedRewarded = null
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        preloadNextAfterStart: Boolean,
        onEarnedReward: () -> Unit,
        onClosedWithoutReward: () -> Unit,
        onFailedToLoad: () -> Unit
    ) {
        val cached = preloadedRewarded
        if (cached != null) {
            preloadedRewarded = null
            if (preloadNextAfterStart) preloadRewardedAd(activity)
            presentAd(activity, cached, onEarnedReward, onClosedWithoutReward)
            return
        }

        var timedOut = false
        val timeoutRunnable = Runnable {
            timedOut = true
            isLoadingRewarded = false
            onFailedToLoad()
        }
        mainHandler.postDelayed(timeoutRunnable, 8500L)

        RewardedAd.load(
            activity.applicationContext,
            REWARDED_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (timedOut) return
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (preloadNextAfterStart) preloadRewardedAd(activity)
                    presentAd(activity, ad, onEarnedReward, onClosedWithoutReward)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (timedOut) return
                    mainHandler.removeCallbacks(timeoutRunnable)
                    onFailedToLoad()
                }
            }
        )
    }

    private fun presentAd(
        activity: Activity,
        ad: RewardedAd,
        onEarnedReward: () -> Unit,
        onClosedWithoutReward: () -> Unit
    ) {
        var rewardEarned = false
        ProtectionStateManager.isAdCurrentlyShowing = true
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ProtectionStateManager.isAdCurrentlyShowing = false
                if (rewardEarned) onEarnedReward() else onClosedWithoutReward()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                ProtectionStateManager.isAdCurrentlyShowing = false
                onClosedWithoutReward()
            }
        }
        ad.show(activity) { rewardEarned = true }
    }
}
