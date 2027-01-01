package com.example.doer.validate.internal.hypothesis.domain

import java.math.BigDecimal
import java.math.RoundingMode

data class FamilyHypothesisRef(
    val hypothesisId: String,
    val version: HypothesisVersion,
)

/**
 * Holm-Bonferroni по зарегистрированному `family_size` семейства (REQ-VALIDATE-010).
 *
 * Вход — `family_size` из протокола, а не число переданных результатов: ещё не
 * оценённые гипотезы учитываются как `p = 1` (консервативно, знаменатель полный).
 * Формула та же, что в [com.example.doer.validate.internal.domain.Strata.holmBonferroni].
 */
object FamilyCorrectionCalculator {
    private const val P_SCALE = 12

    fun correct(
        familyId: String,
        familySize: Int,
        alpha: BigDecimal,
        target: FamilyHypothesisRef,
        targetRawP: BigDecimal,
        evaluated: Map<FamilyHypothesisRef, BigDecimal> = emptyMap(),
        registered: List<FamilyHypothesisRef> = emptyList(),
    ): FamilyCorrection {
        require(HypothesisProtocol.ID_PATTERN.matches(familyId)) { "некорректный family_id: '$familyId'" }
        require(familySize >= 1) { "family_size должен быть ≥ 1" }
        require(alpha > BigDecimal.ZERO && alpha < BigDecimal.ONE) { "alpha должна быть в (0,1)" }
        requireP(targetRawP)
        evaluated.forEach { (_, p) -> requireP(p) }

        val refs = (registered + evaluated.keys + target).distinct()
        require(refs.size <= familySize) {
            "известных гипотез ${refs.size} больше family_size=$familySize"
        }

        fun rawOf(ref: FamilyHypothesisRef): BigDecimal? = when {
            ref == target -> targetRawP
            evaluated.containsKey(ref) -> evaluated.getValue(ref)
            else -> null
        }

        val ordered = refs.map { ref ->
            val raw = rawOf(ref)
            ref to (raw ?: BigDecimal.ONE)
        }.sortedWith(
            compareBy<Pair<FamilyHypothesisRef, BigDecimal>>(
                { it.second },
                { it.first.hypothesisId },
                { it.first.version.value },
            ),
        )

        val adjustedByRef = LinkedHashMap<FamilyHypothesisRef, BigDecimal>()
        var runningMax = BigDecimal.ZERO
        ordered.forEachIndexed { index, (ref, p) ->
            val factor = BigDecimal.valueOf((familySize - index).toLong())
            val raw = p.multiply(factor).min(BigDecimal.ONE)
            runningMax = runningMax.max(raw)
            adjustedByRef[ref] = runningMax.setScale(P_SCALE, RoundingMode.HALF_UP)
        }

        val targetRaw = targetRawP.setScale(P_SCALE, RoundingMode.HALF_UP)
        val entries = refs.sortedWith(compareBy({ it.hypothesisId }, { it.version.value })).map { ref ->
            val raw = rawOf(ref)?.setScale(P_SCALE, RoundingMode.HALF_UP)
            FamilyCorrectionEntry(
                hypothesisId = ref.hypothesisId,
                version = ref.version,
                rawP = raw,
                adjustedP = adjustedByRef.getValue(ref),
                missing = raw == null,
                target = ref == target,
            )
        }
        val adjustedTarget = adjustedByRef.getValue(target)
        return FamilyCorrection(
            familyId = familyId,
            familySize = familySize,
            rawP = targetRaw,
            adjustedP = adjustedTarget,
            alpha = alpha,
            entries = entries,
        )
    }

    private fun requireP(p: BigDecimal) {
        require(p >= BigDecimal.ZERO && p <= BigDecimal.ONE) { "p-значение вне [0,1]: $p" }
    }
}
