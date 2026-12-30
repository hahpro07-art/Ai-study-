package com.example.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal fun planId(tier: String, ai: Boolean) = "knowra_" + tier + if (ai) "_ai" else ""
internal val salePlans = mapOf("plus" to planId("plus", false), "pro" to planId("pro", true))
// Keep restoring previously purchased variants, without offering them to new customers.
internal val restorableProducts = salePlans.values.toSet() + setOf(planId("plus", true), planId("pro", false))
internal data class PlayOffer(val product: ProductDetails, val token: String, val price: String)
internal enum class PlayStatus { LOADING, READY, UNAVAILABLE, PENDING, VERIFYING, ACTIVE, FAILED, CHECKOUT }
internal data class PlayState(
    val offers: Map<Pair<String, String>, PlayOffer> = emptyMap(),
    val status: PlayStatus = PlayStatus.LOADING,
    val active: String? = null
)

internal class PlaySubscriptions(context: Context) {
    private val state = MutableStateFlow(PlayState())
    val updates = state.asStateFlow()
    private var account: String? = null
    private var closed = false
    private var connecting = false
    private var verification = 0
    private val client = BillingClient.newBuilder(context.applicationContext)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .setListener { result, purchases ->
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> verify(purchases.orEmpty())
                BillingClient.BillingResponseCode.USER_CANCELED,
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
                else -> status(PlayStatus.FAILED)
            }
        }.build()

    private fun status(next: PlayStatus) = state.update { it.copy(status = next) }

    fun refresh() {
        if (closed || connecting) return
        if (client.isReady) return query()
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingServiceDisconnected() {
                connecting = false
                status(PlayStatus.UNAVAILABLE)
            }
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (!closed && result.responseCode == BillingClient.BillingResponseCode.OK) query()
                else status(PlayStatus.UNAVAILABLE)
            }
        })
    }

    private fun query() {
        status(PlayStatus.LOADING)
        val params = QueryProductDetailsParams.newBuilder().setProductList(salePlans.values.map {
            QueryProductDetailsParams.Product.newBuilder().setProductType(BillingClient.ProductType.SUBS)
                .setProductId(it).build()
        }).build()
        client.queryProductDetailsAsync(params) { result, response ->
            val offers = mutableMapOf<Pair<String, String>, PlayOffer>()
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                for (item in response.productDetailsList) {
                    for (offer in item.subscriptionOfferDetails.orEmpty()) {
                        if (offer.offerId != null) continue
                        val phase = offer.pricingPhases.pricingPhaseList.singleOrNull() ?: continue
                        val period = when (offer.basePlanId) {
                            "monthly" -> "P1M"
                            "yearly" -> "P1Y"
                            else -> continue
                        }
                        if (phase.billingPeriod == period &&
                            phase.recurrenceMode == ProductDetails.RecurrenceMode.INFINITE_RECURRING) {
                            offers[item.productId to offer.basePlanId] =
                                PlayOffer(item, offer.offerToken, phase.formattedPrice)
                        }
                    }
                }
            }
            state.update { it.copy(offers = offers) }
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) verify(purchases)
            else status(PlayStatus.UNAVAILABLE)
        }
    }

    private fun verify(purchases: List<Purchase>) {
        if (closed) return
        val request = ++verification
        val owned = purchases.filter { p -> p.products.any { it in restorableProducts } }
        val purchase = owned.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        if (owned.isNotEmpty() && purchase == null) return status(PlayStatus.PENDING)
        status(if (purchase == null) PlayStatus.LOADING else PlayStatus.VERIFYING)
        FirebaseFunctions.getInstance().getHttpsCallable("knowraSubscription")
            .call(mapOf("token" to purchase?.purchaseToken))
            .addOnSuccessListener { response ->
                if (closed || request != verification) return@addOnSuccessListener
                val data = response.data as? Map<*, *>
                account = data?.get("account") as? String
                val active = data?.get("product") as? String
                val next = when {
                    active != null && active in restorableProducts -> PlayStatus.ACTIVE
                    purchase != null -> PlayStatus.FAILED
                    account != null -> PlayStatus.READY
                    else -> PlayStatus.UNAVAILABLE
                }
                state.update { it.copy(status = next, active = active) }
            }.addOnFailureListener {
                if (!closed && request == verification)
                    status(if (purchase == null) PlayStatus.UNAVAILABLE else PlayStatus.FAILED)
            }
    }

    fun buy(activity: Activity, offer: PlayOffer) {
        if (offer.product.productId !in salePlans.values) return
        val owner = account ?: return
        if (closed || state.value.status != PlayStatus.READY || offer !in state.value.offers.values) return
        status(PlayStatus.CHECKOUT)
        val item = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(offer.product).setOfferToken(offer.token).build()
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder()
            .setObfuscatedAccountId(owner).setProductDetailsParamsList(listOf(item)).build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK) status(PlayStatus.FAILED)
    }

    fun close() {
        closed = true
        client.endConnection()
    }
}
