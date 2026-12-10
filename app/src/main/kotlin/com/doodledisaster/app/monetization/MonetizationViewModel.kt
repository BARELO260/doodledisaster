package com.doodledisaster.app.monetization

import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.doodledisaster.core.AdPolicy
import com.doodledisaster.core.Entitlements
import com.doodledisaster.core.Palette

/**
 * Único punto de contacto de la app con anuncios y compras. Reglas:
 * - El intersticial solo se pide al terminar una partida ([showInterstitialThen]); ninguna pantalla de turno lo llama.
 * - Sin consentimiento o con anuncios quitados no se muestra nada.
 */
class MonetizationViewModel(private val app: Application) : AndroidViewModel(app) {
    private val main = Handler(Looper.getMainLooper())
    private val store = EntitlementsStore(app)
    private val consent = ConsentManager(app)
    private val ads = AdManager(app)
    private val policy = AdPolicy(startedAtMs = SystemClock.elapsedRealtime())
    private var started = false

    var ent by mutableStateOf(store.load()); private set
    /** Precio localizado de "quitar anuncios"; null = no disponible (sin conexión o producto sin crear). */
    var price by mutableStateOf<String?>(null); private set
    var privacyOptionsRequired by mutableStateOf(false); private set
    /** Mensaje puntual para la UI: purchase_failed | purchase_pending | billing_unavailable | restored | ad_unavailable | palette_unlocked */
    var message by mutableStateOf<String?>(null); private set
    fun consumeMessage() { message = null }

    private val billing = BillingManager(
        app,
        onAdsRemoved = { removed -> main.post { update { it.copy(adsRemoved = removed).normalized() } } },
        onPrice = { p -> main.post { price = p } },
        onMessage = { m -> main.post { message = m } },
    )

    /** Llamar una vez desde MainActivity.onCreate. */
    fun start(activity: Activity) {
        if (started) return
        started = true
        billing.connect()
        consent.gather(activity) {
            privacyOptionsRequired = consent.privacyOptionsRequired
            if (consent.canRequestAds) { ads.initialize(); ads.ensureLoaded() }
        }
        // Si el consentimiento ya estaba dado de una sesión anterior, se puede inicializar sin esperar al formulario.
        if (consent.canRequestAds) ads.initialize()
    }

    private fun update(block: (Entitlements) -> Entitlements) { ent = block(ent); store.save(ent) }

    // ───── Cosméticos ─────
    fun select(p: Palette) = update { it.select(p) }

    fun unlockWithAd(activity: Activity?, p: Palette) {
        if (activity == null || !consent.canRequestAds) { message = "ad_unavailable"; return }
        ads.showRewarded(activity, onReward = { main.post { update { it.unlock(p).select(p) }; message = "palette_unlocked" } },
            onUnavailable = { main.post { message = "ad_unavailable" } })
    }

    // ───── Compras ─────
    fun buyRemoveAds(activity: Activity?) { if (activity != null) billing.purchase(activity) }
    fun restorePurchases() = billing.restore()

    // ───── Anuncios entre partidas ─────
    /** Se llama al salir de la pantalla final de una partida; [action] se ejecuta siempre (después del anuncio si lo hubo). */
    fun showInterstitialThen(activity: Activity?, action: () -> Unit) {
        val show = activity != null && policy.onGameFinished(SystemClock.elapsedRealtime(), ent.adsRemoved, consent.canRequestAds, ads.interstitialReady)
        if (show) ads.showInterstitial(activity!!, action) else { ads.ensureLoaded(); action() }
    }

    fun showPrivacyOptions(activity: Activity?) { if (activity != null) consent.showPrivacyOptions(activity) { } }

    override fun onCleared() { billing.end() }
}
