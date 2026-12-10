package com.doodledisaster.app.monetization

import android.app.Activity
import android.content.Context
import com.doodledisaster.app.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Intersticiales (entre partidas) y recompensados (cosméticos opcionales). Los IDs vienen de BuildConfig:
 * en este repositorio son los de PRUEBA de Google. No inicializa nada hasta que [initialize] se llama,
 * y eso solo ocurre cuando el consentimiento lo permite.
 */
class AdManager(private val app: Context) {
    private var initialized = false
    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingInterstitial = false
    private var loadingRewarded = false

    val interstitialReady get() = interstitial != null
    val rewardedReady get() = rewarded != null

    fun initialize() {
        if (initialized) return
        initialized = true
        // Contenido de anuncios apto para público general (máx. PG); ajusta según tu clasificación en Play Console.
        MobileAds.setRequestConfiguration(
            RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG).build()
        )
        MobileAds.initialize(app) { ensureLoaded() }
    }

    /** Precarga lo que falte; es seguro llamarlo varias veces. */
    fun ensureLoaded() {
        if (!initialized) return
        if (interstitial == null && !loadingInterstitial) {
            loadingInterstitial = true
            InterstitialAd.load(app, BuildConfig.ADMOB_INTERSTITIAL_ID, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad; loadingInterstitial = false }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null; loadingInterstitial = false }
            })
        }
        if (rewarded == null && !loadingRewarded) {
            loadingRewarded = true
            RewardedAd.load(app, BuildConfig.ADMOB_REWARDED_ID, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; loadingRewarded = false }
                override fun onAdFailedToLoad(error: LoadAdError) { rewarded = null; loadingRewarded = false }
            })
        }
    }

    /** Muestra el intersticial y llama a [onDone] al cerrarlo (o si no se pudo mostrar). */
    fun showInterstitial(activity: Activity, onDone: () -> Unit) {
        val ad = interstitial ?: return onDone()
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { ensureLoaded(); onDone() }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { ensureLoaded(); onDone() }
        }
        ad.show(activity)
    }

    /** [onReward] solo se llama si el jugador ve el anuncio hasta ganar la recompensa. */
    fun showRewarded(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit) {
        val ad = rewarded ?: run { ensureLoaded(); return onUnavailable() }
        rewarded = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { ensureLoaded() }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { ensureLoaded(); onUnavailable() }
        }
        ad.show(activity) { onReward() }
    }
}
