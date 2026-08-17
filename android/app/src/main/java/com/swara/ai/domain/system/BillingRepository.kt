package com.swara.ai.domain.system

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Phase 24 — Google Play Billing integration.
 *
 * Plans:
 *   • swara_pro_monthly   — Pro monthly subscription
 *   • swara_pro_yearly    — Pro annual subscription (discounted)
 *   • swara_enterprise    — Enterprise plan
 *
 * Usage:
 *   1. Call [connect] once (done automatically on init).
 *   2. Observe [purchaseState] to react to subscription changes.
 *   3. Call [startSubscription] from an Activity context to launch billing flow.
 *   4. Call [restorePurchases] to verify existing purchases.
 */
@Singleton
class BillingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : PurchasesUpdatedListener {

    companion object {
        private const val TAG = "BillingRepository"

        const val SKU_PRO_MONTHLY = "swara_pro_monthly"
        const val SKU_PRO_YEARLY = "swara_pro_yearly"
        const val SKU_ENTERPRISE = "swara_enterprise"

        val ALL_SKUS = listOf(SKU_PRO_MONTHLY, SKU_PRO_YEARLY, SKU_ENTERPRISE)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _purchaseState = MutableStateFlow<PurchaseState>(PurchaseState.Unknown)
    val purchaseState: StateFlow<PurchaseState> = _purchaseState.asStateFlow()

    val isProUser: kotlinx.coroutines.flow.Flow<Boolean> = purchaseState.map { state ->
        state is PurchaseState.ProMonthly ||
        state is PurchaseState.ProYearly ||
        state is PurchaseState.Enterprise ||
        state is PurchaseState.Pro
    }

    private val _productDetails = MutableStateFlow<List<ProductDetails>>(emptyList())
    val productDetails: StateFlow<List<ProductDetails>> = _productDetails.asStateFlow()

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases()
        .build()

    init { connect() }

    // ─────────────────────────────────────────────────────────────────────────
    // Connection
    // ─────────────────────────────────────────────────────────────────────────

    fun connect() {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    Log.d(TAG, "Billing client connected")
                    scope.launch {
                        queryProductDetails()
                        restorePurchases()
                    }
                } else {
                    Log.w(TAG, "Billing setup failed: ${result.debugMessage}")
                }
            }

            override fun onBillingServiceDisconnected() {
                Log.w(TAG, "Billing service disconnected — retrying")
                connect()
            }
        })
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Product details
    // ─────────────────────────────────────────────────────────────────────────

    private suspend fun queryProductDetails() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(ALL_SKUS.map { sku ->
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(sku)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build()
            })
            .build()

        val result = suspendCancellableCoroutine<List<ProductDetails>> { cont ->
            billingClient.queryProductDetailsAsync(params) { _, details ->
                cont.resume(details)
            }
        }
        _productDetails.value = result
        Log.d(TAG, "Loaded ${result.size} product details")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Launch billing flow
    // ─────────────────────────────────────────────────────────────────────────

    fun startSubscription(activity: Activity, sku: String) {
        val details = _productDetails.value.firstOrNull { it.productId == sku } ?: run {
            Log.e(TAG, "ProductDetails not found for $sku")
            return
        }

        val offerToken = details.subscriptionOfferDetails?.firstOrNull()?.offerToken ?: return

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .setOfferToken(offerToken)
                    .build()
            ))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            Log.e(TAG, "launchBillingFlow failed: ${result.debugMessage}")
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Restore purchases
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun restorePurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        val purchases = suspendCancellableCoroutine<List<Purchase>> { cont ->
            billingClient.queryPurchasesAsync(params) { _, list -> cont.resume(list) }
        }

        processPurchases(purchases)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PurchasesUpdatedListener
    // ─────────────────────────────────────────────────────────────────────────

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                scope.launch { processPurchases(purchases ?: emptyList()) }
            }
            BillingClient.BillingResponseCode.USER_CANCELED ->
                _purchaseState.value = PurchaseState.Cancelled
            else -> {
                Log.e(TAG, "Purchase update error: ${result.debugMessage}")
                _purchaseState.value = PurchaseState.Error(result.debugMessage)
            }
        }
    }

    private suspend fun processPurchases(purchases: List<Purchase>) {
        val active = purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        if (active.isEmpty()) {
            _purchaseState.value = PurchaseState.Free
            return
        }

        for (purchase in active) {
            if (!purchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(ackParams) { result ->
                    Log.d(TAG, "Acknowledged purchase: ${result.responseCode}")
                }
            }
        }

        val sku = active.first().products.firstOrNull() ?: ""
        _purchaseState.value = when (sku) {
            SKU_PRO_MONTHLY -> PurchaseState.ProMonthly
            SKU_PRO_YEARLY -> PurchaseState.ProYearly
            SKU_ENTERPRISE -> PurchaseState.Enterprise
            else -> PurchaseState.Pro(sku)
        }
        Log.i(TAG, "Active subscription: ${_purchaseState.value}")
    }
}

sealed class PurchaseState {
    object Unknown : PurchaseState()
    object Free : PurchaseState()
    object ProMonthly : PurchaseState()
    object ProYearly : PurchaseState()
    object Enterprise : PurchaseState()
    data class Pro(val sku: String) : PurchaseState()
    object Cancelled : PurchaseState()
    data class Error(val message: String) : PurchaseState()
}
