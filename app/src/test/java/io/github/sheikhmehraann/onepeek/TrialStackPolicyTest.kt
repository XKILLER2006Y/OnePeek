package io.github.sheikhmehraann.onepeek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrialStackPolicyTest {
    private fun candidate(
        productId: String,
        period: String,
        offerId: String? = "eft",
        offerToken: String = "tok_$productId",
        micros: Long = 0L,
    ): TrialStackCandidate = TrialStackCandidate(
        productId = productId,
        offerId = offerId,
        basePlanId = "monthly",
        offerToken = offerToken,
        period = period,
        firstPhaseAmountMicros = micros,
        months = TrialStackPolicy.periodToMonths(period),
    )

    @Test
    fun excludes15MonthPaidAndInvalidOffersAndSortsShortestToLongest() {
        val input = listOf(
            candidate("g1.2tb.ai.12months_eft", "P1Y"),
            candidate("g1.2tb.ai.15months_eft", "P15M"),
            candidate("g1.2tb.ai.1y3m", "P1Y3M"),
            candidate("g1.2tb.ai.2months_eft", "P2M"),
            candidate("g1.play.2tb.ai", "P3M"),
            candidate("g1.paid.sku", "P1M", micros = 1_990_000L),
            candidate("g1.empty.token", "P1M", offerToken = ""),
            candidate("g1.2tb.ai.subs_variant", "P6M", offerId = "6months-eft", offerToken = "tok_6m"),
            candidate("g1.2tb.ai.subs_variant", "P1Y", offerId = "12months-eft", offerToken = "tok_12m"),
        )

        val selection = TrialStackPolicy.select(input)

        assertEquals(
            listOf(
                "g1.2tb.ai.2months_eft",
                "g1.play.2tb.ai",
                "g1.2tb.ai.12months_eft",
                "g1.2tb.ai.subs_variant",
            ),
            selection.included.map { it.productId },
        )
        assertEquals("tok_12m", selection.included.last().offerToken)
        assertEquals(
            listOf("g1.2tb.ai.15months_eft", "g1.2tb.ai.1y3m"),
            selection.excludedP15m.map { it.productId },
        )
    }

    @Test
    fun parsesCompoundAndStandardIsoPeriodsConsistently() {
        assertEquals(12.0, TrialStackPolicy.periodToMonths("P1Y"), 0.001)
        assertEquals(15.0, TrialStackPolicy.periodToMonths("P15M"), 0.001)
        assertTrue(TrialStackPolicy.periodToMonths("P13W1D") in 3.0..3.1)
        assertEquals(0.0, TrialStackPolicy.periodToMonths("invalid"), 0.001)
        assertEquals(18, TrialStackPolicy.candidateSkus.distinct().size)
    }
}
