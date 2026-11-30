package com.nationnums.app

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.view.ViewGroup
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.appopen.AppOpenAd.AppOpenAdLoadCallback
import java.lang.ref.WeakReference

internal object NationAds {
    private const val PRODUCTION_APP_OPEN_ID = "ca-app-pub-5510521281550715/6985403600"
    private const val TEST_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
    private var initialized = false
    private var appOpenAd: AppOpenAd? = null
    private var loading = false
    private var pendingActivity: WeakReference<Activity>? = null
    private var showing = false

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        MobileAds.initialize(context.applicationContext) {
            loadAppOpen(context.applicationContext)
        }
    }

    private fun isDebug(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun appOpenUnitId(context: Context): String =
        if (isDebug(context)) TEST_APP_OPEN_ID else PRODUCTION_APP_OPEN_ID

    private fun loadAppOpen(context: Context) {
        if (loading || appOpenAd != null) return
        loading = true
        AppOpenAd.load(
            context,
            appOpenUnitId(context),
            AdRequest.Builder().build(),
            object : AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    loading = false
                    appOpenAd = ad
                    val activity = pendingActivity?.get()
                    if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                        showLoaded(activity)
                    }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loading = false
                    appOpenAd = null
                    Log.w("NationAds", "App-open ad failed to load: ${error.code} ${error.message}")
                    pendingActivity = null
                    // Retry later; a single early no-fill/network failure should not disable
                    // app-open ads for the rest of the user's session.
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        loadAppOpen(context.applicationContext)
                    }, 30_000L)
                }
            }
        )
    }

    fun showAppOpenIfReady(activity: Activity) {
        if (showing || activity.isFinishing || activity.isDestroyed) return
        val ad = appOpenAd
        if (ad == null) {
            pendingActivity = WeakReference(activity)
            loadAppOpen(activity.applicationContext)
            return
        }
        showLoaded(activity)
    }

    private fun showLoaded(activity: Activity) {
        val ad = appOpenAd ?: return
        if (showing || activity.isFinishing || activity.isDestroyed) return
        pendingActivity = null
        showing = true
        appOpenAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                showing = false
                loadAppOpen(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                showing = false
                Log.w("NationAds", "App-open ad failed to show: ${error.code} ${error.message}")
                loadAppOpen(activity.applicationContext)
            }
        }
        runCatching { ad.show(activity) }
            .onFailure { error ->
                showing = false
                Log.w("NationAds", "App-open ad show threw an exception", error)
                loadAppOpen(activity.applicationContext)
            }
    }

    fun bannerUnitId(context: Context): String =
        if (isDebug(context)) "ca-app-pub-3940256099942544/9214589741"
        else "ca-app-pub-5510521281550715/6490579587"
}

@Composable
internal fun NationBannerAd(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val adView = remember { mutableStateOf<AdView?>(null) }

    AndroidView(
        modifier = modifier.fillMaxWidth().height(50.dp),
        factory = { viewContext ->
            AdView(viewContext).apply {
                adUnitId = NationAds.bannerUnitId(viewContext)
                setAdSize(AdSize.BANNER)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (50 * viewContext.resources.displayMetrics.density).toInt()
                )
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        Log.i("NationAds", "Banner ad loaded successfully")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.w("NationAds", "Banner ad failed to load: ${error.code} ${error.message}")
                    }
                }
                adView.value = this
                loadAd(AdRequest.Builder().build())
            }
        }
    )

    DisposableEffect(context) {
        onDispose {
            adView.value?.pause()
            adView.value?.destroy()
            adView.value = null
        }
    }
}
