package io.github.sheikhmehraann.onepeek

internal data class ScanStats(
    val label: String,
    val requestedSkus: Int,
    val totalBatches: Int,
    val completedBatches: Int = 0,
    val okBatches: Int = 0,
    val failedBatches: Int = 0,
    val timedOutBatches: Int = 0,
    val retriedBatches: Int = 0,
    val queriedSkus: Int = 0,
    val returnedProducts: Int = 0,
    val returnedOffers: Int = 0,
    val unfetchedNoOffer: Int = 0,
    val unfetchedNotFound: Int = 0,
    val unfetchedInvalid: Int = 0,
    val unfetchedOther: Int = 0,
    val lastErrorCode: Int? = null,
    val lastErrorMessage: String = "",
    val canceled: Boolean = false,
) {
    val unfetchedTotal: Int
        get() = unfetchedNoOffer + unfetchedNotFound + unfetchedInvalid + unfetchedOther

    fun formatSummary(): String = buildString {
        append("$label: $okBatches/$totalBatches batches OK")
        if (failedBatches > 0) append(", $failedBatches failed")
        if (timedOutBatches > 0) append(" ($timedOutBatches timed out)")
        if (retriedBatches > 0) append(", $retriedBatches retries")
        if (canceled) append(", stopped early")
        append(" | $queriedSkus/$requestedSkus SKUs, $returnedProducts products, $returnedOffers offers")
        if (unfetchedTotal > 0) {
            append(" | unfetched: noOffer=$unfetchedNoOffer, notFound=$unfetchedNotFound")
            if (unfetchedInvalid > 0) append(", invalid=$unfetchedInvalid")
            if (unfetchedOther > 0) append(", other=$unfetchedOther")
        }
        if (lastErrorCode != null) {
            append(" | last error=$lastErrorCode")
            if (lastErrorMessage.isNotBlank()) append(" ($lastErrorMessage)")
        }
    }
}

internal object BatchPolicy {
    const val MAX_CONCURRENCY = 2
    const val LAUNCH_INTERVAL_MS = 100L
    const val BATCH_TIMEOUT_MS = 15_000L
    const val MAX_RETRIES = 2

    const val CODE_SERVICE_TIMEOUT = -3
    const val CODE_SERVICE_DISCONNECTED = -1
    const val CODE_OK = 0
    const val CODE_SERVICE_UNAVAILABLE = 2
    const val CODE_ERROR = 6

    fun isTransientError(responseCode: Int): Boolean = responseCode == CODE_SERVICE_TIMEOUT ||
        responseCode == CODE_SERVICE_DISCONNECTED ||
        responseCode == CODE_SERVICE_UNAVAILABLE ||
        responseCode == CODE_ERROR

    fun shouldRetry(responseCode: Int, attemptsUsed: Int): Boolean = isTransientError(responseCode) && attemptsUsed < MAX_RETRIES

    fun retryDelayMs(attemptNumber: Int): Long = 500L * attemptNumber.coerceAtLeast(1)

    fun nextConcurrencyAfterFailure(current: Int, responseCode: Int): Int = if (isTransientError(responseCode)) 1 else current.coerceAtLeast(1)
}
