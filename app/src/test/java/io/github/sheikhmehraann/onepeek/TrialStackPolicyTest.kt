package io.github.sheikhmehraann.onepeek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrialStackPolicyTest {
    private fun candidate(
        productId: String,
        period: String,
        offerId: String? = "eft",
        offerToken: String = "tok_$productId",
        micros: Long = 0L,
        recurringPeriod: String = "P1M",
        isAutoRenewing: Boolean = true,
        hasInstallmentPlan: Boolean = false,
    ): TrialStackCandidate = TrialStackCandidate(
        productId = productId,
        offerId = offerId,
        basePlanId = "monthly",
        offerToken = offerToken,
        period = period,
        firstPhaseAmountMicros = micros,
        months = TrialStackPolicy.periodToMonths(period),
        recurringPeriod = recurringPeriod,
        isAutoRenewing = isAutoRenewing,
        hasInstallmentPlan = hasInstallmentPlan,
    )

    @Test
    fun enforcesSameRecurringPeriodExcludesP15mPrepaidInstallmentAndDefaultsToCore7() {
        val input = listOf(
            candidate("g1.2tb.ai.12months_eft", "P1Y"),
            candidate("g1.2tb.ai.15months_eft", "P15M"),
            candidate("g1.2tb.ai.1y3m", "P1Y3M"),
            candidate("g1.2tb.ai.2months_eft", "P2M"),
            candidate("g1.play.2tb.ai", "P3M"),
            candidate("g1.play.2tb.ai.student", "P1Y"),
            candidate("g1.2tb.ai.subs_variant", "P6M", offerId = "6months-eft", offerToken = "tok_6m_p1m", recurringPeriod = "P1M"),
            candidate("g1.2tb.ai.subs_variant", "P1Y", offerId = "12months-annual", offerToken = "tok_12m_p1y", recurringPeriod = "P1Y"),
            candidate("g1.annual.only", "P6M", recurringPeriod = "P1Y"),
            candidate("g1.prepaid.sku", "P1M", isAutoRenewing = false),
            candidate("g1.installment.sku", "P1M", hasInstallmentPlan = true),
            candidate("g1.paid.sku", "P1M", micros = 1_990_000L),
            candidate("g1.empty.token", "P1M", offerToken = ""),
        )

        val selection = TrialStackPolicy.select(input)

        assertEquals("P1M", selection.targetRecurringPeriod)
        assertEquals(
            listOf(
                "g1.2tb.ai.2months_eft",
                "g1.play.2tb.ai",
                "g1.2tb.ai.subs_variant",
                "g1.2tb.ai.12months_eft",
                "g1.play.2tb.ai.student",
            ),
            selection.included.map { it.productId },
        )
        // Must pick the P1M monthly offer for subs_variant rather than the P1Y annual offer.
        assertEquals(
            "tok_6m_p1m",
            selection.included.first { it.productId == "g1.2tb.ai.subs_variant" }.offerToken,
        )
        // Core 7 SKUs pre-checked; student & subs_variant unchecked by default to avoid Play multi-line rejections.
        assertEquals(
            setOf("g1.2tb.ai.2months_eft", "g1.play.2tb.ai", "g1.2tb.ai.12months_eft"),
            selection.defaultSelectedProductIds,
        )
        assertFalse("g1.play.2tb.ai.student" in selection.defaultSelectedProductIds)
        assertFalse("g1.2tb.ai.subs_variant" in selection.defaultSelectedProductIds)
        assertEquals(
            listOf("g1.2tb.ai.15months_eft", "g1.2tb.ai.1y3m"),
            selection.excludedP15m.map { it.productId },
        )
        assertTrue(selection.excludedIncompatible.any { it.contains("g1.annual.only") && it.contains("P1Y != P1M") })
        assertTrue(selection.excludedIncompatible.any { it.contains("g1.prepaid.sku") })
        assertTrue(selection.excludedIncompatible.any { it.contains("g1.installment.sku") })
    }

    @Test
    fun selectsCompatibleNonAiProTrialsWhenNoCoreAiProSkusPresent() {
        val input = listOf(
            candidate("g1.play.helium", "P1Y"),
            candidate("g1.2tb.1year_eft", "P1Y"),
            candidate("g1.play.helium.student", "P1Y"),
        )
        val selection = TrialStackPolicy.select(input)
        assertEquals(3, selection.included.size)
        assertEquals(setOf("g1.play.helium", "g1.2tb.1year_eft"), selection.defaultSelectedProductIds)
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
