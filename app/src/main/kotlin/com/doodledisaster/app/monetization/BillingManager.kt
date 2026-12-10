package com.doodledisaster.app.monetization

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.doodledisaster.app.BuildConfig

/**
 * Compra única "quitar anuncios" con Google Play Billing 8. Escrito contra la API de la versión 8.0;
 * si subes a la 9, revisa las notas de versión (los nombres pueden cambiar).
 * LIMITACIÓN: la compra se valida en el dispositivo (sin servidor propio): suficiente para un artículo de bajo valor,
 * pero puede falsearse en dispositivos con root. Para evitarlo habría que verificar el token en un servidor con la
 * API de Google Play Developer.
 */
class BillingManager(
    context: Context,
    private val onAdsRemoved: (Boolean) -> Unit,
    private val onPrice: (String?) -> Unit,
    /** "purchase_failed" | "purchase_pending" | "billing_unavailable" | "restored" */
    private val onMessage: (String) -> Unit,
) : PurchasesUpdatedListener {

    private val productId = BuildConfig.REMOVE_ADS_PRODUCT_ID
    private var details: ProductDetails? = null
    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun connect() {
        if (client.isReady) { queryProduct(); restore(silent = true); return }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) { queryProduct(); restore(silent = true) }
                else onPrice(null)
            }
            override fun onBillingServiceDisconnected() { details = null; onPrice(null) }
        })
    }

    private fun queryProduct() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(productId).setProductType(BillingClient.ProductType.INAPP).build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, detailsResult ->
            details = if (result.responseCode == BillingClient.BillingResponseCode.OK) detailsResult.productDetailsList.firstOrNull() else null
            onPrice(details?.oneTimePurchaseOfferDetails?.formattedPrice)
        }
    }

    fun purchase(activity: Activity) {
        val d = details
        if (d == null || !client.isReady) { onMessage("billing_unavailable"); connect(); return }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
            .build()
        val r = client.launchBillingFlow(activity, params)
        if (r.responseCode != BillingClient.BillingResponseCode.OK) onMessage("purchase_failed")
    }

    /** Vuelve a consultar a Google Play qué compras tiene la cuenta (reinstalación, otro dispositivo, reembolso). */
    fun restore(silent: Boolean = false) {
        if (!client.isReady) { if (!silent) onMessage("billing_unavailable"); connect(); return }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) { if (!silent) onMessage("billing_unavailable"); return@queryPurchasesAsync }
            val owned = purchases.filter { it.owns() }
            owned.forEach { acknowledge(it) }
            onAdsRemoved(owned.isNotEmpty()) // también pone false si se reembolsó
            if (!silent) onMessage("restored")
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty().forEach { p ->
                if (p.owns()) { acknowledge(p); onAdsRemoved(true) }
                else if (p.products.contains(productId) && p.purchaseState == Purchase.PurchaseState.PENDING) onMessage("purchase_pending")
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> restore(silent = true)
            else -> onMessage("purchase_failed")
        }
    }

    private fun Purchase.owns() = products.contains(productId) && purchaseState == Purchase.PurchaseState.PURCHASED

    /** Google reembolsa automáticamente las compras sin confirmar en 3 días. */
    private fun acknowledge(p: Purchase) {
        if (p.isAcknowledged) return
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
    }

    fun end() { client.endConnection() }
}
