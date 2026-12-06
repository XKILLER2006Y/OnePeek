package io.github.sheikhmehraann.onepeek

internal data class SubscriptionRecord(
    val orderId: String,
    val packageName: String,
    val products: List<String>,
    val purchaseToken: String,
    val purchaseState: Int,
    val isAutoRenewing: Boolean,
    val isAcknowledged: Boolean,
    val purchaseTime: Long,
) {
    val isPurchased: Boolean
        get() = purchaseState == STATE_PURCHASED

    val isPending: Boolean
        get() = purchaseState == STATE_PENDING

    companion object {
        const val STATE_UNSPECIFIED = 0
        const val STATE_PURCHASED = 1
        const val STATE_PENDING = 2
    }
}

internal data class HistoryRecord(
    val products: List<String>,
    val purchaseTime: Long,
)

internal object SubscriptionPolicy {
    const val GOOGLE_ONE_PACKAGE = OverlayController.GOOGLE_ONE_PACKAGE

    fun isReplaceable(record: SubscriptionRecord): Boolean = record.isPurchased &&
        record.isAcknowledged &&
        record.packageName == GOOGLE_ONE_PACKAGE &&
        record.purchaseToken.isNotBlank() &&
        record.products.any { it.isNotBlank() }

    fun findReplaceable(records: List<SubscriptionRecord>): List<SubscriptionRecord> = records.filter(::isReplaceable)

    fun hasConflictForNewPurchase(records: List<SubscriptionRecord>, targetProductId: String): Boolean = records.any {
        it.packageName == GOOGLE_ONE_PACKAGE &&
            (it.isPurchased || it.isPending) &&
            (it.isAutoRenewing || targetProductId !in it.products)
    }

    fun isSameSubscription(previous: SubscriptionRecord, current: SubscriptionRecord): Boolean = isReplaceable(previous) &&
        isReplaceable(current) &&
        previous.purchaseToken == current.purchaseToken &&
        previous.products.toSet() == current.products.toSet() &&
        previous.isAutoRenewing == current.isAutoRenewing

    fun hasPriorHistoryForSku(history: List<HistoryRecord>, productId: String): Boolean = productId.isNotBlank() &&
        history.any { productId in it.products }

    fun findCheckoutRecords(
        records: List<SubscriptionRecord>,
        expectedProducts: Set<String>,
        baselineTokens: Set<String> = emptySet(),
    ): List<SubscriptionRecord> {
        val googleOne = records.filter { it.packageName == GOOGLE_ONE_PACKAGE }
        if (googleOne.isEmpty()) return emptyList()
        if (expectedProducts.isNotEmpty()) {
            val productMatched = googleOne.filter { rec -> rec.products.any { it in expectedProducts } }
            if (productMatched.isNotEmpty()) {
                val fresh = productMatched.filter { it.purchaseToken !in baselineTokens }
                return fresh.ifEmpty { productMatched }
            }
            val added = googleOne.filter { it.purchaseToken !in baselineTokens }
            return added
        }
        val added = googleOne.filter { it.purchaseToken !in baselineTokens }
        return added.ifEmpty { googleOne }
    }
}
