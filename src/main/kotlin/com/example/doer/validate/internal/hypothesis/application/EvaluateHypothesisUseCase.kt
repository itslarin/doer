package com.example.doer.validate.internal.hypothesis.application

import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.HypothesisJson
import com.example.doer.validate.internal.hypothesis.domain.EvaluateHypothesis
import com.example.doer.validate.internal.hypothesis.domain.EvaluationSource
import com.example.doer.validate.internal.hypothesis.domain.FamilyCorrectionCalculator
import com.example.doer.validate.internal.hypothesis.domain.FamilyHypothesisRef
import com.example.doer.validate.internal.hypothesis.domain.HypothesisDecision
import com.example.doer.validate.internal.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRegistrySnapshot
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRegistryValidator
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import java.math.BigDecimal
import java.time.Instant

/**
 * Сценарий оценки зарегистрированной гипотезы (ADR-0040, REQ-VALIDATE-008..011):
 * протокол из реестра → наблюдения источника → OOS-метрики → семейная поправка →
 * решение → запись отчёта в append-only реестр только при валидном протоколе и отчёте.
 */
class EvaluateHypothesisUseCase(
    private val registry: HypothesisRegistry,
    private val source: ObservationSource,
    private val replicates: Int = 10_000,
) {
    init {
        require(replicates >= 1) { "replicates должен быть ≥ 1" }
    }

    fun evaluate(
        hypothesisId: String,
        version: HypothesisVersion,
        generatedAt: Instant,
    ): HypothesisEvaluation {
        val snapshot = registry.snapshot()
        HypothesisRegistryValidator.requireValid(snapshot)

        val protocol = snapshot.protocols.firstOrNull {
            it.id == hypothesisId && it.version == version
        } ?: throw IllegalArgumentException(
            "протокол $hypothesisId v${version.value} не зарегистрирован в реестре",
        )

        val batch = source.observations(protocol)
        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)
        val family = familyCorrection(protocol, snapshot, analysis.rawP)
        val decision = HypothesisDecision.decide(
            protocol = protocol,
            oos = analysis.outOfSample.metrics,
            family = family,
            comparatorAvailable = analysis.comparator != null,
        )

        val evaluation = HypothesisEvaluation(
            protocolId = protocol.id,
            protocolVersion = protocol.version,
            protocolHash = HypothesisJson.protocolHash(protocol),
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            generatedAt = generatedAt,
            source = EvaluationSource(
                dataset = protocol.dataset,
                inputHash = analysis.inputHash,
                sourceVersion = batch.sourceVersion,
            ),
            splits = com.example.doer.validate.internal.hypothesis.domain.SplitEvaluation(
                dimension = protocol.split.dimension,
                inSample = analysis.inSample,
                outOfSample = analysis.outOfSample,
            ),
            comparator = analysis.comparator,
            calibration = analysis.calibration,
            family = family,
            decision = decision.decision,
            reasons = decision.reasons,
        )

        // Отчёт обязан переживать round-trip контракта и ссылаться на валидный реестр.
        val encoded = HypothesisJson.encodeEvaluation(evaluation)
        check(HypothesisJson.decodeEvaluation(encoded) == evaluation) {
            "отчёт гипотезы не прошёл round-trip контракта hypothesis-evaluation-v1"
        }
        val candidate = HypothesisRegistrySnapshot(
            protocols = snapshot.protocols,
            evaluations = snapshot.evaluations + evaluation,
        )
        val errors = HypothesisRegistryValidator.validate(candidate)
        require(errors.isEmpty()) { "реестр гипотез невалиден: ${errors.joinToString("; ")}" }

        registry.saveEvaluation(evaluation)
        return evaluation
    }

    private fun familyCorrection(
        protocol: HypothesisProtocol,
        snapshot: HypothesisRegistrySnapshot,
        rawP: BigDecimal,
    ): com.example.doer.validate.internal.hypothesis.domain.FamilyCorrection {
        val memberProtocols = snapshot.protocols
            .filter { it.familyId == protocol.familyId }
            .map { FamilyHypothesisRef(it.id, it.version) }
        val target = FamilyHypothesisRef(protocol.id, protocol.version)
        val evaluated = snapshot.evaluations
            .filter { it.familyId == protocol.familyId }
            .mapNotNull { evaluation ->
                val ref = FamilyHypothesisRef(evaluation.protocolId, evaluation.protocolVersion)
                if (ref == target) null else ref to evaluation.family.rawP
            }
            .toMap()
        val registered = (memberProtocols + evaluated.keys + target).distinct()
        return FamilyCorrectionCalculator.correct(
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            alpha = protocol.decisionRule.alpha,
            target = target,
            targetRawP = rawP,
            evaluated = evaluated,
            registered = registered,
        )
    }
}
