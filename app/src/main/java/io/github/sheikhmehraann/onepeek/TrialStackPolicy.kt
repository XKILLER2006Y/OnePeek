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
    val recurringPeriod: String = "P1M",
    val isAutoRenewing: Boolean = true,
    val hasInstallmentPlan: Boolean = false,
)

internal data class TrialStackSelection(
    val targetRecurringPeriod: String,
    val included: List<TrialStackCandidate>,
    val defaultSelectedProductIds: Set<String>,
    val excludedP15m: List<TrialStackCandidate>,
    val excludedIncompatible: List<String>,
)

/**
 * Pure selection, Play multi-line compatibility filtering, and ordering rules
 * for single-checkout multi-trial carts.
 */
internal object TrialStackPolicy {
    const val EXCLUDED_MONTHS = 15.0
    private val isoPeriodRegex = Regex("^P(?:(\\d+)Y)?(?:(\\d+)M)?(?:(\\d+)W)?(?:(\\d+)D)?$")

    val coreAiProSkus: Set<String> = setOf(
        "g1.2tb.ai.2months_eft",
        "g1.play.2tb.ai",
        "g1.2tb.ai.3months_eft",
        "g1.2tb.ai.4months_eft",
        "g1.2tb.ai.6months_eft",
        "g1.2tb.ai.12months_eft",
        "g1.2tb.ai.18months_eft",
    )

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

    fun isHighConflictSku(productId: String): Boolean {
        val low = productId.lowercase()
        return "student" in low ||
            "subs_variant" in low ||
            "5tb" in low ||
            "20tb" in low ||
            "30tb" in low ||
            "ultra" in low
    }

    fun select(candidates: List<TrialStackCandidate>): TrialStackSelection {
        val excludedP15m = mutableListOf<TrialStackCandidate>()
        val excludedReasons = LinkedHashMap<String, String>()
        val compatible = mutableListOf<TrialStackCandidate>()

        for (candidate in candidates) {
            if (candidate.productId.isBlank() || candidate.offerToken.isBlank()) continue
            if (candidate.firstPhaseAmountMicros != 0L) continue
            val months = if (candidate.months > 0.0) candidate.months else periodToMonths(candidate.period)
            if (months <= 0.0) continue

            val normalized = candidate.copy(
                months = months,
                recurringPeriod = candidate.recurringPeriod.trim().uppercase(),
            )
            if (abs(months - EXCLUDED_MONTHS) < 0.01) {
                if (excludedP15m.none { it.productId == normalized.productId }) {
                    excludedP15m.add(normalized)
                }
                continue
            }
            if (!normalized.isAutoRenewing) {
                excludedReasons.putIfAbsent(normalized.productId, "${normalized.productId} (non-recurring)")
                continue
            }
            if (normalized.hasInstallmentPlan) {
                excludedReasons.putIfAbsent(normalized.productId, "${normalized.productId} (installment)")
                continue
            }
            if (normalized.recurringPeriod.isEmpty()) {
                excludedReasons.putIfAbsent(normalized.productId, "${normalized.productId} (unknown renewal)")
                continue
            }
            compatible.add(normalized)
        }

        if (compatible.isEmpty()) {
            return TrialStackSelection(
                targetRecurringPeriod = "",
                included = emptyList(),
                defaultSelectedProductIds = emptySet(),
                excludedP15m = excludedP15m.sortedBy { it.productId },
                excludedIncompatible = excludedReasons.values.sorted(),
            )
        }

        val byPeriod = compatible.groupBy { it.recurringPeriod }
        val targetPeriod = if (byPeriod.containsKey("P1M")) {
            "P1M"
        } else {
            byPeriod.entries
                .maxWithOrNull(
                    compareBy<Map.Entry<String, List<TrialStackCandidate>>> {
                        it.value.map { c -> c.productId }.distinct().size
                    }.thenBy { it.key },
                )
                ?.key
                .orEmpty()
        }

        val bestByProduct = LinkedHashMap<String, TrialStackCandidate>()
        for (candidate in byPeriod[targetPeriod].orEmpty()) {
            excludedReasons.remove(candidate.productId)
            val existing = bestByProduct[candidate.productId]
            if (existing == null || candidate.months > existing.months) {
                bestByProduct[candidate.productId] = candidate
            }
        }

        for (candidate in compatible) {
            if (candidate.productId !in bestByProduct) {
                excludedReasons.putIfAbsent(
                    candidate.productId,
                    "${candidate.productId} (${candidate.recurringPeriod} != $targetPeriod)",
                )
            }
        }

        val sorted = bestByProduct.values.sortedWith(
            compareBy<TrialStackCandidate>({ it.months }, { it.productId }),
        )

        val coreMatches = sorted.filter { it.productId in coreAiProSkus }
        val defaultSelected = if (coreMatches.isNotEmpty()) {
            coreMatches.map { it.productId }.toSet()
        } else {
            val safe = sorted.filterNot { isHighConflictSku(it.productId) }
            (safe.ifEmpty { sorted }).map { it.productId }.toSet()
        }

        return TrialStackSelection(
            targetRecurringPeriod = targetPeriod,
            included = sorted,
            defaultSelectedProductIds = defaultSelected,
            excludedP15m = excludedP15m.sortedBy { it.productId },
            excludedIncompatible = excludedReasons.values.sorted(),
        )
    }
}
