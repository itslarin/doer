package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.MetricSummary
import java.math.BigDecimal
import java.time.Instant

/** Версия протокола гипотезы: неизменяемый номер, изменение после результата — новая версия и семья. */
@JvmInline
value class HypothesisVersion(val value: Int) {
    init {
        require(value >= 1) { "версия протокола должна быть ≥ 1" }
    }
}

data class HypothesisRule(
    val description: String,
    val parameters: Map<String, String>,
) {
    init {
        require(description.isNotBlank()) { "описание правила не может быть пустым" }
        require(parameters.keys.all { it.isNotBlank() }) { "ключи параметров правила не могут быть пустыми" }
    }
}

/** Селектор данных протокола: имя источника и ограничения выборки. */
data class DatasetSelector(
    val source: String,
    val seasons: List<String> = emptyList(),
    val tournaments: List<String> = emptyList(),
    val league: String? = null,
    val extra: Map<String, String> = emptyMap(),
) {
    init {
        require(source.isNotBlank()) { "источник данных не может быть пустым" }
        require(seasons.all { it.isNotBlank() } && seasons.distinct().size == seasons.size) {
            "seasons должны быть непустыми и уникальными"
        }
        require(tournaments.all { it.isNotBlank() } && tournaments.distinct().size == tournaments.size) {
            "tournaments должны быть непустыми и уникальными"
        }
        require(league == null || league.isNotBlank()) { "league не может быть пустой строкой" }
        require(extra.keys.all { it.isNotBlank() }) { "ключи extra не могут быть пустыми" }
    }
}

enum class SplitDimension { SEASON, TOURNAMENT }

/** Пре-регистрированное разбиение на in-sample и out-of-sample по сезону или турниру. */
data class OosSplit(
    val dimension: SplitDimension,
    val inSample: List<String>,
    val outOfSample: List<String>,
) {
    init {
        require(inSample.isNotEmpty()) { "in_sample не может быть пустым" }
        require(outOfSample.isNotEmpty()) { "out_of_sample не может быть пустым" }
        require(inSample.all { it.isNotBlank() }) { "in_sample не может содержать пустые значения" }
        require(outOfSample.all { it.isNotBlank() }) { "out_of_sample не может содержать пустые значения" }
        require(inSample.distinct().size == inSample.size) { "in_sample содержит дубликаты" }
        require(outOfSample.distinct().size == outOfSample.size) { "out_of_sample содержит дубликаты" }
        val overlap = inSample.toSet().intersect(outOfSample.toSet())
        require(overlap.isEmpty()) { "in_sample и out_of_sample пересекаются: ${overlap.sorted()}" }
    }
}

/** Компаратор результата гипотезы: имя и правило/описание базы сравнения. */
data class ComparatorSpec(
    val name: String,
    val description: String,
) {
    init {
        require(name.isNotBlank()) { "имя компаратора не может быть пустым" }
        require(description.isNotBlank()) { "описание компаратора не может быть пустым" }
    }
}

enum class PrimaryMetric { CLV_SHIN, ROI_NET }

data class MetricDefinition(
    val description: String,
    val reference: String? = null,
    val direction: String? = null,
) {
    init {
        require(description.isNotBlank()) { "описание метрики не может быть пустым" }
        require(reference == null || reference.isNotBlank()) { "reference не может быть пустой строкой" }
        require(direction == null || direction.isNotBlank()) { "direction не может быть пустой строкой" }
    }
}

data class DecisionRule(
    val alpha: BigDecimal,
    val minOosEvents: Int,
    val minOosBets: Int,
    val minClvCoverage: BigDecimal,
) {
    init {
        require(alpha > BigDecimal.ZERO && alpha < BigDecimal.ONE) { "alpha должна быть в (0,1)" }
        require(minOosEvents >= 0) { "min_oos_events не может быть отрицательным" }
        require(minOosBets >= 0) { "min_oos_bets не может быть отрицательным" }
        require(minClvCoverage >= BigDecimal.ZERO && minClvCoverage <= BigDecimal.ONE) {
            "min_clv_coverage должна быть в [0,1]"
        }
    }
}

/**
 * Неизменяемый протокол гипотезы `hypothesis-protocol-v1` (REQ-VALIDATE-008).
 * Изменение любого поля после результата оформляется новой версией и новым `family_id`.
 */
data class HypothesisProtocol(
    val schemaVersion: String = SCHEMA_VERSION,
    val id: String,
    val version: HypothesisVersion,
    val familyId: String,
    val familySize: Int,
    val rule: HypothesisRule,
    val dataset: DatasetSelector,
    val split: OosSplit,
    val comparator: ComparatorSpec,
    val primaryMetric: PrimaryMetric,
    val decisionRule: DecisionRule,
    val metricDefinition: MetricDefinition,
    val seed: Long,
    val sources: List<String>,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(ID_PATTERN.matches(id)) { "некорректный id гипотезы: '$id'" }
        require(ID_PATTERN.matches(familyId)) { "некорректный family_id: '$familyId'" }
        require(familySize >= 1) { "family_size должен быть ≥ 1" }
        require(sources.isNotEmpty()) { "sources не может быть пустым" }
        require(sources.all { it.isNotBlank() }) { "sources не может содержать пустые значения" }
        if (primaryMetric == PrimaryMetric.CLV_SHIN) {
            require(!metricDefinition.reference.isNullOrBlank()) {
                "для CLV метрики эталон (metric_definition.reference) обязателен"
            }
            require(!metricDefinition.direction.isNullOrBlank()) {
                "для CLV метрики направление (metric_definition.direction) обязательно"
            }
        }
    }

    companion object {
        const val SCHEMA_VERSION = "hypothesis-protocol-v1"
        val ID_PATTERN: Regex = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    }
}

data class HypothesisVersionRef(
    val hypothesisId: String,
    val version: HypothesisVersion,
)

data class HypothesisFamily(
    val familyId: String,
    val familySize: Int,
    val members: List<HypothesisVersionRef>,
) {
    init {
        require(HypothesisProtocol.ID_PATTERN.matches(familyId)) { "некорректный family_id: '$familyId'" }
        require(familySize >= 1) { "family_size должен быть ≥ 1" }
        require(members.size <= familySize) {
            "членов семейства ${members.size} больше family_size=$familySize"
        }
        require(members.distinct().size == members.size) { "члены семейства не уникальны" }
        require(members.all { HypothesisProtocol.ID_PATTERN.matches(it.hypothesisId) }) {
            "некорректный id гипотезы в семействе"
        }
    }
}

/**
 * Стандартизованное наблюдение для оценки гипотезы: ставка/событие с атрибуцией
 * и опциональными данными для CLV, калибровки и ROI (ADR-0040).
 */
data class Observation(
    val eventId: String,
    val season: String? = null,
    val tournament: String? = null,
    val market: Market,
    val league: String,
    val selection: Selection,
    val accepted: Boolean = true,
    val settled: Boolean = true,
    val odds: BigDecimal,
    val stake: BigDecimal,
    val pnl: BigDecimal,
    val won: Boolean? = null,
    val marketOutcome: Selection? = null,
    val closingOdds: Map<Selection, BigDecimal>? = null,
    val strategyProbability: BigDecimal? = null,
) {
    init {
        require(eventId.isNotBlank()) { "event_id не может быть пустым" }
        require(season == null || season.isNotBlank()) { "season не может быть пустой строкой" }
        require(tournament == null || tournament.isNotBlank()) { "tournament не может быть пустой строкой" }
        require(league.isNotBlank()) { "league не может быть пустым" }
        require(odds > BigDecimal.ONE) { "odds должен быть > 1" }
        require(stake >= BigDecimal.ZERO) { "stake не может быть отрицательным" }
        require(closingOdds == null || closingOdds.values.all { it > BigDecimal.ONE }) {
            "closing_odds должны быть > 1"
        }
        require(
            strategyProbability == null ||
                (strategyProbability > BigDecimal.ZERO && strategyProbability < BigDecimal.ONE),
        ) { "strategy_probability должна быть в (0,1)" }
    }
}

data class ObservationBatch(
    val observations: List<Observation>,
    val comparator: List<Observation>? = null,
    val sourceVersion: String,
) {
    init {
        require(sourceVersion.isNotBlank()) { "sourceVersion не может быть пустым" }
    }
}

data class EvaluationMetrics(
    val nBets: Int,
    val nEvents: Int,
    val nSettledBets: Int,
    val nClvBets: Int,
    val clvCoverage: BigDecimal,
    val turnover: BigDecimal,
    val pnl: BigDecimal,
    val roiNet: BigDecimal,
    val clvShin: MetricSummary?,
    val clvProportional: MetricSummary?,
    val roiBootstrap: MetricSummary?,
) {
    init {
        require(nBets >= 0) { "n_bets не может быть отрицательным" }
        require(nEvents >= 0) { "n_events не может быть отрицательным" }
        require(nSettledBets >= 0) { "n_settled_bets не может быть отрицательным" }
        require(nClvBets >= 0) { "n_clv_bets не может быть отрицательным" }
        require(clvCoverage >= BigDecimal.ZERO && clvCoverage <= BigDecimal.ONE) {
            "clv_coverage должна быть в [0,1]"
        }
    }
}

data class SplitMetrics(
    val labels: List<String>,
    val metrics: EvaluationMetrics,
) {
    init {
        require(labels.isNotEmpty()) { "labels сплита не могут быть пустыми" }
        require(labels.all { it.isNotBlank() }) { "labels сплита не могут содержать пустые значения" }
    }
}

data class SplitEvaluation(
    val dimension: SplitDimension,
    val inSample: SplitMetrics,
    val outOfSample: SplitMetrics,
)

data class ComparatorEvaluation(
    val name: String,
    val metrics: EvaluationMetrics,
) {
    init {
        require(name.isNotBlank()) { "имя компаратора не может быть пустым" }
    }
}

/** Элемент учтённых результатов семейства; `rawP = null` — гипотеза ещё не оценена (p=1). */
data class FamilyCorrectionEntry(
    val hypothesisId: String,
    val version: HypothesisVersion,
    val rawP: BigDecimal?,
    val adjustedP: BigDecimal,
    val missing: Boolean,
    val target: Boolean,
) {
    init {
        require(HypothesisProtocol.ID_PATTERN.matches(hypothesisId)) {
            "некорректный id гипотезы в семейной поправке: '$hypothesisId'"
        }
        require(rawP == null || (rawP >= BigDecimal.ZERO && rawP <= BigDecimal.ONE)) {
            "raw_p вне [0,1]: $rawP"
        }
        require(adjustedP >= BigDecimal.ZERO && adjustedP <= BigDecimal.ONE) {
            "adjusted_p вне [0,1]: $adjustedP"
        }
        require(missing == (rawP == null)) {
            "missing должен совпадать с отсутствием raw_p"
        }
    }
}

/** Семейная поправка Holm-Bonferroni по зарегистрированному `family_size` (REQ-VALIDATE-010). */
data class FamilyCorrection(
    val familyId: String,
    val familySize: Int,
    val rawP: BigDecimal,
    val adjustedP: BigDecimal,
    val alpha: BigDecimal,
    val entries: List<FamilyCorrectionEntry>,
) {
    init {
        require(HypothesisProtocol.ID_PATTERN.matches(familyId)) { "некорректный family_id: '$familyId'" }
        require(familySize >= 1) { "family_size должен быть ≥ 1" }
        require(rawP >= BigDecimal.ZERO && rawP <= BigDecimal.ONE) { "raw_p вне [0,1]: $rawP" }
        require(adjustedP >= BigDecimal.ZERO && adjustedP <= BigDecimal.ONE) { "adjusted_p вне [0,1]: $adjustedP" }
        require(alpha > BigDecimal.ZERO && alpha < BigDecimal.ONE) { "alpha должна быть в (0,1)" }
        require(entries.size <= familySize) {
            "записей ${entries.size} больше family_size=$familySize"
        }
        val targets = entries.filter { it.target }
        require(targets.size == 1) { "семейная поправка должна содержать ровно одну целевую гипотезу" }
        val target = targets.single()
        require(target.rawP == rawP) { "raw_p цели не совпадает с записью цели" }
        require(target.adjustedP == adjustedP) { "adjusted_p цели не совпадает с записью цели" }
    }
}

data class EvaluationSource(
    val dataset: DatasetSelector,
    val inputHash: String,
    val sourceVersion: String? = null,
) {
    init {
        require(SHA256_PATTERN.matches(inputHash)) { "input_hash должен быть sha256 hex" }
        require(sourceVersion == null || sourceVersion.isNotBlank()) {
            "source_version не может быть пустой строкой"
        }
    }

    companion object {
        val SHA256_PATTERN: Regex = Regex("[0-9a-f]{64}")
    }
}

enum class Decision { CONTINUE_RESEARCH, REJECT_CANDIDATE, INSUFFICIENT_DATA }

/**
 * Отчёт оценки гипотезы `hypothesis-evaluation-v1` (REQ-VALIDATE-011).
 * Не является доказательством Gate M1; `PolicyCertificate` не выдаётся.
 */
data class HypothesisEvaluation(
    val schemaVersion: String = SCHEMA_VERSION,
    val protocolId: String,
    val protocolVersion: HypothesisVersion,
    val protocolHash: String,
    val familyId: String,
    val familySize: Int,
    val generatedAt: Instant,
    val source: EvaluationSource,
    val splits: SplitEvaluation,
    val comparator: ComparatorEvaluation?,
    val calibration: List<CalibrationEntry>?,
    val family: FamilyCorrection,
    val decision: Decision,
    val reasons: List<String>,
    val gateM1Evidence: Boolean = false,
    val notice: String = NOTICE,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
        require(HypothesisProtocol.ID_PATTERN.matches(protocolId)) { "некорректный protocol_id: '$protocolId'" }
        require(SHA256_PATTERN.matches(protocolHash)) { "protocol_hash должен быть sha256 hex" }
        require(HypothesisProtocol.ID_PATTERN.matches(familyId)) { "некорректный family_id: '$familyId'" }
        require(familySize >= 1) { "family_size должен быть ≥ 1" }
        require(family.familyId == familyId) { "семейная поправка относится к другому семейству" }
        require(family.familySize == familySize) { "family_size поправки не совпадает с отчётом" }
        require(!gateM1Evidence) { "отчёт гипотезы не может быть доказательством Gate M1" }
        require(reasons.isNotEmpty()) { "решение должно содержать причины" }
        require(reasons.all { it.isNotBlank() }) { "причины не могут быть пустыми" }
        require(notice.isNotBlank()) { "notice не может быть пустым" }
        require(calibration == null || calibration.isNotEmpty()) {
            "calibration должна быть null или непустой"
        }
    }

    companion object {
        const val SCHEMA_VERSION = "hypothesis-evaluation-v1"
        const val NOTICE = "не доказательство Gate M1: исследовательский слой; PolicyCertificate не выдаётся"
        val SHA256_PATTERN: Regex = Regex("[0-9a-f]{64}")
    }
}
