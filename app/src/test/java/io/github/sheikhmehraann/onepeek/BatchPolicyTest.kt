package io.github.sheikhmehraann.onepeek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchPolicyTest {
    @Test
    fun identifiesTransientPlayBillingErrorsAndBackoff() {
        assertTrue(BatchPolicy.isTransientError(BatchPolicy.CODE_SERVICE_TIMEOUT))
        assertTrue(BatchPolicy.isTransientError(BatchPolicy.CODE_SERVICE_DISCONNECTED))
        assertTrue(BatchPolicy.isTransientError(BatchPolicy.CODE_SERVICE_UNAVAILABLE))
        assertTrue(BatchPolicy.isTransientError(BatchPolicy.CODE_ERROR))
        assertFalse(BatchPolicy.isTransientError(BatchPolicy.CODE_OK))
        assertFalse(BatchPolicy.isTransientError(3))

        assertTrue(BatchPolicy.shouldRetry(BatchPolicy.CODE_SERVICE_TIMEOUT, 0))
        assertTrue(BatchPolicy.shouldRetry(BatchPolicy.CODE_SERVICE_TIMEOUT, 1))
        assertFalse(BatchPolicy.shouldRetry(BatchPolicy.CODE_SERVICE_TIMEOUT, 2))
        assertFalse(BatchPolicy.shouldRetry(3, 0))

        assertEquals(500L, BatchPolicy.retryDelayMs(1))
        assertEquals(1000L, BatchPolicy.retryDelayMs(2))
        assertEquals(1, BatchPolicy.nextConcurrencyAfterFailure(2, BatchPolicy.CODE_SERVICE_UNAVAILABLE))
        assertEquals(2, BatchPolicy.nextConcurrencyAfterFailure(2, 3))
    }

    @Test
    fun formatsScanStatsSummaryClearly() {
        val stats = ScanStats(
            label = "Full Scan",
            requestedSkus = 231,
            totalBatches = 13,
            completedBatches = 13,
            okBatches = 12,
            failedBatches = 1,
            timedOutBatches = 1,
            retriedBatches = 2,
            queriedSkus = 231,
            returnedProducts = 40,
            returnedOffers = 75,
            unfetchedNoOffer = 12,
            unfetchedNotFound = 179,
            lastErrorCode = BatchPolicy.CODE_SERVICE_TIMEOUT,
            lastErrorMessage = "Batch timed out",
        )
        val summary = stats.formatSummary()
        assertTrue(summary.contains("Full Scan: 12/13 batches OK"))
        assertTrue(summary.contains("1 failed (1 timed out)"))
        assertTrue(summary.contains("2 retries"))
        assertTrue(summary.contains("40 products, 75 offers"))
        assertTrue(summary.contains("unfetched: noOffer=12, notFound=179"))
        assertTrue(summary.contains("last error=-3"))
    }
}
