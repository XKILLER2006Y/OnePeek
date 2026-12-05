package io.github.sheikhmehraann.onepeek

import kotlin.math.abs

internal data class TrialStackCandidate(
    val productId: String,
    val offerId: String?,
    val basePlanId: String,
    val offerToken: String,
    val period: String,
    val firstPhaseAmountMicros: Long,
    val months: Double,
)

internal data class TrialStackSelection(
    val included: List<TrialStackCandidate>,
    val excludedP15m: List<TrialStackCandidate>,
)

/**
 * Pure selection and ordering rules for single-checkout multi-trial Play Billing carts.
 */
internal object TrialStackPolicy {
    const val EXCLUDED_MONTHS = 15.0
    private val isoPeriodRegex = Regex("^P(?:(\\d+)Y)?(?:(\\d+)M)?(?:(\\d+)W)?(?:(\\d+)D)?$")

    val candidateSkus: List<String> = listOf(
        "g1.2tb.ai.18months_eft",
        "g1.2tb.ai.12months_eft",
        "g1.2tb.ai.9months_eft",
        "g1.2tb.ai.6months_eft",
        "g1.2tb.ai.4months_eft",
        "g1.2tb.ai.3months_eft",
        "g1.2tb.ai.2months_eft",
        "g1.2tb.ai.1month_eft",
        "g1.2tb.ai.subs_variant",
        "g1.5tb.ai.12months_eft",
        "g1.5tb.ai.6months_eft",
        "g1.30tb.ai.12months_eft",
        "g1.play.2tb.ai",
        "g1.play.2tb.ai.student",
        "g1.play.ai",
        "g1.ai.2tb.12months_eft",
        "g1.ai.5tb.12months_eft",
        "g1.gemini.2tb.12months_eft",
    )

    fun periodToMonths(period: String?): Double {
        if (period.isNullOrBlank()) return 0.0
        val match = isoPeriodRegex.matchEntire(period.trim()) ?: return 0.0
        val years = match.groupValues[1].toIntOrNull() ?: 0
        val months = match.groupValues[2].toIntOrNull() ?: 0
        val weeks = match.groupValues[3].toIntOrNull() ?: 0
        val days = match.groupValues[4].toIntOrNull() ?: 0
        return years * 12.0 + months + weeks * 7.0 / 30.0 + days / 30.0
    }

    fun select(candidates: List<TrialStackCandidate>): TrialStackSelection {
        val excludedP15m = mutableListOf<TrialStackCandidate>()
        val bestByProduct = LinkedHashMap<String, TrialStackCandidate>()

        for (candidate in candidates) {
            if (candidate.productId.isBlank() || candidate.offerToken.isBlank()) continue
            if (candidate.firstPhaseAmountMicros != 0L) continue
            val months = if (candidate.months > 0.0) candidate.months else periodToMonths(candidate.period)
            if (months <= 0.0) continue

            val normalized = if (candidate.months == months) candidate else candidate.copy(months = months)
            if (abs(months - EXCLUDED_MONTHS) < 0.01) {
                if (excludedP15m.none { it.productId == normalized.productId }) {
                    excludedP15m.add(normalized)
                }
                continue
            }

            val existing = bestByProduct[normalized.productId]
            if (existing == null || normalized.months > existing.months) {
                bestByProduct[normalized.productId] = normalized
            }
        }

        val sorted = bestByProduct.values.sortedWith(
            compareBy<TrialStackCandidate>({ it.months }, { it.productId }),
        )
        return TrialStackSelection(
            included = sorted,
            excludedP15m = excludedP15m.sortedBy { it.productId },
        )
    }
}
