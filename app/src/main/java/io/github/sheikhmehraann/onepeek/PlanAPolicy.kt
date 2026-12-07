package io.github.sheikhmehraann.onepeek

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class PlanAOfferSnapshot(
    val productId: String,
    val offerToken: String,
    val phases: List<OfferPhase>,
)

internal data class PlanAState(
    val account: String = "",
    val latestToken: String = "",
    val products: Set<String> = emptySet(),
    val offerTokens: Map<String, String> = emptyMap(),
    val lastStage: String = "",
)

internal data class PlanAItem(
    val productId: String,
    val offerToken: String,
    val keep: Boolean,
    val replaceFrom: String? = null,
    val replacementMode: Int = 0,
)

internal data class PlanACheckoutSpec(
    val stage: String,
    val oldToken: String,
    val items: List<PlanAItem>,
    val expectedProducts: Set<String>,
)

internal class PlanAException(val reason: Reason) : IllegalArgumentException(reason.name) {
    enum class Reason {
        MISSING_OFFER,
        INVALID_STATE,
    }
}

/**
 * Pure state machine and offer selector for Billing 9.1.0 multi-line subscription replacement.
 */
internal object PlanAPolicy {
    const val STAGE_INITIAL = "initial"
    const val STAGE_ADD_ULTRA = "add-ultra"
    const val STAGE_UPGRADE_PRORATED = "upgrade-prorated"
    const val STAGE_STRIP_BASE = "strip-base"

    const val BASE_SKU = "g1.30gb"
    const val ADDON_SKU = "g1.workspace_addon"
    const val ULTRA_SKU = "g1.ai.pro"

    // Matches BillingFlowParams.ProductDetailsParams.SubscriptionProductReplacementParams.ReplacementMode values.
    const val MODE_CHARGE_PRORATED_PRICE = 2
    const val MODE_WITHOUT_PRORATION = 3
    const val MODE_KEEP_EXISTING = 6

    fun productsForStage(stage: String): List<String> = when (stage) {
        STAGE_INITIAL -> listOf(BASE_SKU, ADDON_SKU)
        STAGE_ADD_ULTRA, STAGE_UPGRADE_PRORATED -> listOf(BASE_SKU, ULTRA_SKU)
        STAGE_STRIP_BASE -> listOf(ULTRA_SKU)
        else -> listOf(BASE_SKU, ADDON_SKU, ULTRA_SKU)
    }

    fun validateStage(stage: String, state: PlanAState) {
        when (stage) {
            STAGE_INITIAL -> Unit

            STAGE_ADD_ULTRA, STAGE_UPGRADE_PRORATED -> {
                if (state.lastStage != STAGE_INITIAL || state.products != setOf(BASE_SKU, ADDON_SKU) || state.latestToken.isBlank()) {
                    throw PlanAException(PlanAException.Reason.INVALID_STATE)
                }
            }

            STAGE_STRIP_BASE -> {
                val fromUltra = state.lastStage == STAGE_ADD_ULTRA || state.lastStage == STAGE_UPGRADE_PRORATED
                if (!fromUltra || state.products != setOf(BASE_SKU, ULTRA_SKU) || state.latestToken.isBlank()) {
                    throw PlanAException(PlanAException.Reason.INVALID_STATE)
                }
            }

            else -> throw PlanAException(PlanAException.Reason.INVALID_STATE)
        }
    }

    fun selectRegularOffer(offers: List<PlanAOfferSnapshot>, productId: String): PlanAOfferSnapshot {
        val exact = offers.firstOrNull { offer ->
            offer.productId == productId &&
                offer.offerToken.isNotBlank() &&
                offer.phases.size == 1 &&
                offer.phases[0].amountMicros > 0L &&
                offer.phases[0].billingPeriod == "P1M"
        }
        if (exact != null) return exact
        // Fallback for regions/accounts that only expose promo-wrapped P1M offers (RX-003 PITFALLS §3.8).
        return offers.firstOrNull { offer ->
            offer.productId == productId &&
                offer.offerToken.isNotBlank() &&
                offer.phases.size > 1 &&
                offer.phases.last().amountMicros > 0L &&
                offer.phases.last().billingPeriod == "P1M"
        } ?: throw PlanAException(PlanAException.Reason.MISSING_OFFER)
    }

    fun buildCheckoutSpec(
        stage: String,
        offers: List<PlanAOfferSnapshot>,
        state: PlanAState,
    ): PlanACheckoutSpec {
        validateStage(stage, state)
        val oldToken = if (stage == STAGE_INITIAL) "" else state.latestToken
        val items = when (stage) {
            STAGE_INITIAL -> listOf(
                PlanAItem(
                    productId = BASE_SKU,
                    offerToken = selectRegularOffer(offers, BASE_SKU).offerToken,
                    keep = false,
                ),
                PlanAItem(
                    productId = ADDON_SKU,
                    offerToken = selectRegularOffer(offers, ADDON_SKU).offerToken,
                    keep = false,
                ),
            )

            STAGE_ADD_ULTRA, STAGE_UPGRADE_PRORATED -> {
                val baseToken = state.offerTokens[BASE_SKU].orEmpty()
                val replaceMode = if (stage == STAGE_UPGRADE_PRORATED) {
                    MODE_CHARGE_PRORATED_PRICE
                } else {
                    MODE_WITHOUT_PRORATION
                }
                listOf(
                    PlanAItem(
                        productId = BASE_SKU,
                        offerToken = baseToken,
                        keep = true,
                        replacementMode = MODE_KEEP_EXISTING,
                    ),
                    PlanAItem(
                        productId = ULTRA_SKU,
                        offerToken = selectRegularOffer(offers, ULTRA_SKU).offerToken,
                        keep = false,
                        replaceFrom = ADDON_SKU,
                        replacementMode = replaceMode,
                    ),
                )
            }

            STAGE_STRIP_BASE -> {
                val ultraToken = state.offerTokens[ULTRA_SKU].orEmpty()
                listOf(
                    PlanAItem(
                        productId = ULTRA_SKU,
                        offerToken = ultraToken,
                        keep = true,
                        replacementMode = MODE_KEEP_EXISTING,
                    ),
                )
            }

            else -> throw PlanAException(PlanAException.Reason.INVALID_STATE)
        }
        return PlanACheckoutSpec(
            stage = stage,
            oldToken = oldToken,
            items = items,
            expectedProducts = items.map { it.productId }.toSet(),
        )
    }

    fun hasActiveSubscription(purchases: List<SubscriptionRecord>): Boolean = purchases.any {
        it.packageName == SubscriptionPolicy.GOOGLE_ONE_PACKAGE && (it.isPurchased || it.isPending)
    }

    fun isStripCompleted(record: SubscriptionRecord, previousToken: String = ""): Boolean {
        if (record.packageName != SubscriptionPolicy.GOOGLE_ONE_PACKAGE || !record.isPurchased || record.purchaseToken.isBlank()) {
            return false
        }
        val productSet = record.products.toSet()
        if (productSet == setOf(ULTRA_SKU)) return true
        if (record.products.firstOrNull() == ULTRA_SKU && productSet == setOf(BASE_SKU, ULTRA_SKU)) return true
        return previousToken.isNotBlank() &&
            record.purchaseToken == previousToken &&
            productSet == setOf(BASE_SKU, ULTRA_SKU)
    }

    fun adoptActiveStage(purchases: List<SubscriptionRecord>): Pair<String, SubscriptionRecord>? {
        val active = purchases
            .filter { it.packageName == SubscriptionPolicy.GOOGLE_ONE_PACKAGE && it.isPurchased && it.purchaseToken.isNotBlank() }
            .sortedByDescending { it.purchaseTime }
        active.firstOrNull { isStripCompleted(it) }?.let { return STAGE_STRIP_BASE to it }
        active.firstOrNull { it.products.toSet() == setOf(BASE_SKU, ULTRA_SKU) }?.let { return STAGE_ADD_ULTRA to it }
        active.firstOrNull { it.products.toSet() == setOf(BASE_SKU, ADDON_SKU) }?.let { return STAGE_INITIAL to it }
        return null
    }

    fun selectCompletedPurchase(
        stage: String,
        purchases: List<SubscriptionRecord>,
        previousToken: String,
    ): SubscriptionRecord? {
        if (stage == STAGE_STRIP_BASE) {
            val promotedMatch = purchases
                .filter { it.purchaseToken != previousToken && isStripCompleted(it) }
                .maxByOrNull { it.purchaseTime }
            if (promotedMatch != null) return promotedMatch
            return purchases.firstOrNull { isStripCompleted(it, previousToken) }
        }
        val expected = when (stage) {
            STAGE_INITIAL -> setOf(BASE_SKU, ADDON_SKU)
            STAGE_ADD_ULTRA, STAGE_UPGRADE_PRORATED -> setOf(BASE_SKU, ULTRA_SKU)
            else -> return null
        }
        return purchases
            .filter {
                it.packageName == SubscriptionPolicy.GOOGLE_ONE_PACKAGE &&
                    it.isPurchased &&
                    it.purchaseToken.isNotBlank() &&
                    it.purchaseToken != previousToken &&
                    it.products.toSet() == expected
            }
            .maxByOrNull { it.purchaseTime }
    }
}

internal class PlanAStateStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(account: String?): PlanAState {
        val cleanAccount = account.orEmpty()
        val storedAccount = prefs.getString(KEY_ACCOUNT, "").orEmpty()
        if (cleanAccount.isNotEmpty() && storedAccount.isNotEmpty() && storedAccount != cleanAccount) {
            return PlanAState(account = cleanAccount)
        }
        val token = prefs.getString(KEY_TOKEN, "").orEmpty()
        val lastStage = prefs.getString(KEY_STAGE, "").orEmpty()
        val products = runCatching {
            val arr = JSONArray(prefs.getString(KEY_PRODUCTS, "[]") ?: "[]")
            buildSet {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptySet())
        val offerTokens = runCatching {
            val obj = JSONObject(prefs.getString(KEY_OFFER_TOKENS, "{}") ?: "{}")
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    obj.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) }
                }
            }
        }.getOrDefault(emptyMap())
        return PlanAState(
            account = storedAccount.ifEmpty { cleanAccount },
            latestToken = token,
            products = products,
            offerTokens = offerTokens,
            lastStage = lastStage,
        )
    }

    fun save(account: String?, purchase: SubscriptionRecord, offerTokens: Map<String, String>, stage: String) {
        val current = load(account)
        val mergedTokens = LinkedHashMap(current.offerTokens)
        offerTokens.forEach { (k, v) -> if (v.isNotBlank()) mergedTokens[k] = v }
        prefs.edit()
            .putString(KEY_ACCOUNT, account.orEmpty())
            .putString(KEY_TOKEN, purchase.purchaseToken)
            .putString(KEY_STAGE, stage)
            .putString(KEY_PRODUCTS, JSONArray(purchase.products).toString())
            .putString(KEY_OFFER_TOKENS, JSONObject(mergedTokens as Map<*, *>).toString())
            .apply()
    }

    fun reset() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "onepeek_plan_a"
        const val KEY_ACCOUNT = "account"
        const val KEY_TOKEN = "latest_token"
        const val KEY_PRODUCTS = "products"
        const val KEY_OFFER_TOKENS = "offer_tokens"
        const val KEY_STAGE = "last_stage"
    }
}
