package io.github.sheikhmehraann.onepeek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlanAPolicyTest {
    private fun phase(period: String, micros: Long = 1_990_000L): OfferPhase = OfferPhase(
        amountMicros = micros,
        formattedPrice = "$1.99",
        billingPeriod = period,
        billingCycles = 0,
        recurrenceMode = OfferPhase.RECURRENCE_INFINITE,
    )

    private fun purchase(
        products: List<String>,
        token: String,
        time: Long = 1_700_000_000_000L,
    ): SubscriptionRecord = SubscriptionRecord(
        orderId = "SOP.1234",
        packageName = SubscriptionPolicy.GOOGLE_ONE_PACKAGE,
        products = products,
        purchaseToken = token,
        purchaseState = SubscriptionRecord.STATE_PURCHASED,
        isAutoRenewing = true,
        isAcknowledged = true,
        purchaseTime = time,
    )

    @Test
    fun buildsThreeStageCheckoutSpecsAndPrefersAnnualRegularOffer() {
        val initialOffers = listOf(
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_free", listOf(phase("P1M", 0L), phase("P1M"))),
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_m", listOf(phase("P1M"))),
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_y", listOf(phase("P1Y"))),
            PlanAOfferSnapshot(PlanAPolicy.ADDON_SKU, "tok_addon_m", listOf(phase("P1M"))),
        )
        val stage1 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_INITIAL, initialOffers, PlanAState())
        assertEquals("", stage1.oldToken)
        assertEquals(2, stage1.items.size)
        assertEquals("tok_base_y", stage1.items[0].offerToken)
        assertEquals("tok_addon_m", stage1.items[1].offerToken)

        val stateAfter1 = PlanAState(
            latestToken = "tok_order_1",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ADDON_SKU),
            offerTokens = mapOf(PlanAPolicy.BASE_SKU to "tok_base_y", PlanAPolicy.ADDON_SKU to "tok_addon_m"),
            lastStage = PlanAPolicy.STAGE_INITIAL,
        )
        val stage2Offers = listOf(PlanAOfferSnapshot(PlanAPolicy.ULTRA_SKU, "tok_ultra_y", listOf(phase("P1Y"))))
        val stage2 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_ADD_ULTRA, stage2Offers, stateAfter1)
        assertEquals("tok_order_1", stage2.oldToken)
        assertEquals(true, stage2.items[0].keep)
        assertEquals(PlanAPolicy.ADDON_SKU, stage2.items[1].replaceFrom)
        assertEquals(PlanAPolicy.MODE_WITHOUT_PRORATION, stage2.items[1].replacementMode)

        val stateAfter2 = PlanAState(
            latestToken = "tok_order_2",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU),
            offerTokens = mapOf(PlanAPolicy.BASE_SKU to "tok_base_y", PlanAPolicy.ULTRA_SKU to "tok_ultra_y"),
            lastStage = PlanAPolicy.STAGE_ADD_ULTRA,
        )
        val stage3 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_STRIP_BASE, emptyList(), stateAfter2)
        assertEquals("tok_order_2", stage3.oldToken)
        assertEquals(1, stage3.items.size)
        assertEquals(PlanAPolicy.ULTRA_SKU, stage3.items[0].productId)
        assertEquals(true, stage3.items[0].keep)
    }

    @Test
    fun rejectsOutOfOrderStageTransitionsAndFindsDeferredStripMatch() {
        assertThrows(PlanAException::class.java) {
            PlanAPolicy.validateStage(PlanAPolicy.STAGE_ADD_ULTRA, PlanAState())
        }
        val deferredMatch = PlanAPolicy.selectCompletedPurchase(
            stage = PlanAPolicy.STAGE_STRIP_BASE,
            purchases = listOf(purchase(listOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU), "tok_order_2")),
            previousToken = "tok_order_2",
        )
        assertEquals("tok_order_2", deferredMatch?.purchaseToken)
    }
}
