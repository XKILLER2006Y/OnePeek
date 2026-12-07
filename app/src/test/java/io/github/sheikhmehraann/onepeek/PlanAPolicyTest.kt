package io.github.sheikhmehraann.onepeek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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
    fun buildsThreeStageMonthlyCheckoutSpecsTargetingAiUltraWithoutSavedKeepTokens() {
        assertEquals("g1.ai.pro", PlanAPolicy.ULTRA_SKU)
        val initialOffers = listOf(
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_free", listOf(phase("P1M", 0L), phase("P1M"))),
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_y", listOf(phase("P1Y"))),
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_m", listOf(phase("P1M"))),
            PlanAOfferSnapshot(PlanAPolicy.ADDON_SKU, "tok_addon_m", listOf(phase("P1M"))),
        )
        val stage1 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_INITIAL, initialOffers, PlanAState())
        assertEquals("", stage1.oldToken)
        assertEquals(2, stage1.items.size)
        assertEquals("tok_base_m", stage1.items[0].offerToken)
        assertEquals("tok_addon_m", stage1.items[1].offerToken)

        // Adopted state may have empty saved offerTokens; KEEP_EXISTING does not require one.
        val stateAfter1 = PlanAState(
            latestToken = "tok_order_1",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ADDON_SKU),
            offerTokens = emptyMap(),
            lastStage = PlanAPolicy.STAGE_INITIAL,
        )
        val stage2Offers = listOf(PlanAOfferSnapshot(PlanAPolicy.ULTRA_SKU, "tok_ultra_m", listOf(phase("P1M"))))
        val stage2 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_ADD_ULTRA, stage2Offers, stateAfter1)
        assertEquals("tok_order_1", stage2.oldToken)
        assertEquals(true, stage2.items[0].keep)
        assertEquals(PlanAPolicy.ADDON_SKU, stage2.items[1].replaceFrom)
        assertEquals(PlanAPolicy.MODE_WITHOUT_PRORATION, stage2.items[1].replacementMode)

        val stateAfter2 = PlanAState(
            latestToken = "tok_order_2",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU),
            offerTokens = emptyMap(),
            lastStage = PlanAPolicy.STAGE_ADD_ULTRA,
        )
        val stage3 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_STRIP_BASE, emptyList(), stateAfter2)
        assertEquals("tok_order_2", stage3.oldToken)
        assertEquals(1, stage3.items.size)
        assertEquals(PlanAPolicy.ULTRA_SKU, stage3.items[0].productId)
        assertEquals(true, stage3.items[0].keep)
    }

    @Test
    fun rejectsOutOfOrderStagesRecognizesPromotedBaseStripAndAdoptsLiveOrders() {
        assertThrows(PlanAException::class.java) {
            PlanAPolicy.validateStage(PlanAPolicy.STAGE_ADD_ULTRA, PlanAState())
        }
        assertThrows(PlanAException::class.java) {
            PlanAPolicy.selectRegularOffer(
                listOf(PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_y", listOf(phase("P1Y")))),
                PlanAPolicy.BASE_SKU,
            )
        }

        // Play Billing 9.1.0 strip-base promotes ULTRA_SKU to index 0 with a new purchaseToken while retaining BASE_SKU until expiry.
        val promotedStrip = purchase(listOf(PlanAPolicy.ULTRA_SKU, PlanAPolicy.BASE_SKU), "tok_order_3")
        assertTrue(PlanAPolicy.isStripCompleted(promotedStrip))
        assertFalse(PlanAPolicy.isStripCompleted(purchase(listOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU), "tok_order_2")))

        val promotedMatch = PlanAPolicy.selectCompletedPurchase(
            stage = PlanAPolicy.STAGE_STRIP_BASE,
            purchases = listOf(promotedStrip),
            previousToken = "tok_order_2",
        )
        assertEquals("tok_order_3", promotedMatch?.purchaseToken)

        val deferredMatch = PlanAPolicy.selectCompletedPurchase(
            stage = PlanAPolicy.STAGE_STRIP_BASE,
            purchases = listOf(purchase(listOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU), "tok_order_2")),
            previousToken = "tok_order_2",
        )
        assertEquals("tok_order_2", deferredMatch?.purchaseToken)

        assertEquals(PlanAPolicy.STAGE_STRIP_BASE, PlanAPolicy.adoptActiveStage(listOf(promotedStrip))?.first)
        assertEquals(
            PlanAPolicy.STAGE_ADD_ULTRA,
            PlanAPolicy.adoptActiveStage(listOf(purchase(listOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU), "tok_2")))?.first,
        )
        assertEquals(
            PlanAPolicy.STAGE_INITIAL,
            PlanAPolicy.adoptActiveStage(listOf(purchase(listOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ADDON_SKU), "tok_1")))?.first,
        )
        assertTrue(PlanAPolicy.hasActiveSubscription(listOf(promotedStrip)))
        assertFalse(PlanAPolicy.hasActiveSubscription(emptyList()))
    }

    @Test
    fun supportsPlanBProratedUpgradeAndPromoWrappedMonthlyFallback() {
        val promoOnlyOffers = listOf(
            PlanAOfferSnapshot(PlanAPolicy.BASE_SKU, "tok_base_promo", listOf(phase("P1M", 0L), phase("P1M", 890_000L))),
            PlanAOfferSnapshot(PlanAPolicy.ADDON_SKU, "tok_addon_m", listOf(phase("P1M", 2_000_000L))),
        )
        val stage1 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_INITIAL, promoOnlyOffers, PlanAState())
        assertEquals("tok_base_promo", stage1.items[0].offerToken)

        val stateAfter1 = PlanAState(
            latestToken = "tok_order_1",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ADDON_SKU),
            lastStage = PlanAPolicy.STAGE_INITIAL,
        )
        val ultraOffers = listOf(PlanAOfferSnapshot(PlanAPolicy.ULTRA_SKU, "tok_ultra_m", listOf(phase("P1M"))))
        val planB = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_UPGRADE_PRORATED, ultraOffers, stateAfter1)
        assertEquals(PlanAPolicy.MODE_CHARGE_PRORATED_PRICE, planB.items[1].replacementMode)
        assertEquals(PlanAPolicy.ADDON_SKU, planB.items[1].replaceFrom)

        val stateAfterPlanB = PlanAState(
            latestToken = "tok_order_2b",
            products = setOf(PlanAPolicy.BASE_SKU, PlanAPolicy.ULTRA_SKU),
            lastStage = PlanAPolicy.STAGE_UPGRADE_PRORATED,
        )
        val stage3 = PlanAPolicy.buildCheckoutSpec(PlanAPolicy.STAGE_STRIP_BASE, emptyList(), stateAfterPlanB)
        assertEquals(PlanAPolicy.ULTRA_SKU, stage3.items.single().productId)
        assertTrue(stage3.items.single().keep)
    }
}
