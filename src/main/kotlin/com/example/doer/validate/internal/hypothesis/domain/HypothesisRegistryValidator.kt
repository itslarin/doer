package com.example.doer.validate.internal.hypothesis.domain

/** Снимок append-only реестра гипотез для проверки инвариантов (REQ-VALIDATE-008). */
data class HypothesisRegistrySnapshot(
    val protocols: List<HypothesisProtocol>,
    val evaluations: List<HypothesisEvaluation>,
)

/**
 * Проверка целостности реестра гипотез:
 * - уникальность `(id, version)`;
 * - единый `family_size` и `family_size ≥ числа протоколов` семейства;
 * - одна версия гипотезы на семейство;
 * - результат ссылается на существующий протокол и совпадает с ним по семейству;
 * - после результата новая версия гипотезы обязана быть в новом семействе.
 */
object HypothesisRegistryValidator {

    fun validate(protocols: List<HypothesisProtocol>): List<String> =
        validate(HypothesisRegistrySnapshot(protocols, emptyList()))

    fun validate(snapshot: HypothesisRegistrySnapshot): List<String> {
        val errors = mutableListOf<String>()

        val byIdVersion = mutableMapOf<Pair<String, Int>, HypothesisProtocol>()
        for (protocol in snapshot.protocols) {
            val key = protocol.id to protocol.version.value
            val existing = byIdVersion.putIfAbsent(key, protocol)
            if (existing != null) {
                errors += "дубликат протокола ${protocol.id} v${protocol.version.value}"
            }
        }

        val protocolsByFamily = snapshot.protocols.groupBy { it.familyId }
        for ((familyId, members) in protocolsByFamily) {
            val sizes = members.map { it.familySize }.distinct()
            if (sizes.size > 1) {
                errors += "семейство $familyId: разный family_size $sizes"
            }
            val familySize = members.first().familySize
            if (familySize < members.size) {
                errors += "семейство $familyId: family_size=$familySize меньше числа протоколов ${members.size}"
            }
            val duplicateIds = members.groupBy { it.id }.filterValues { it.size > 1 }
            for ((id, versions) in duplicateIds) {
                errors += "семейство $familyId: гипотеза $id имеет несколько версий " +
                    versions.map { it.version.value }.sorted()
            }
        }

        val protocolByKey = byIdVersion
        val evaluatedVersions = snapshot.evaluations.map { it.protocolId to it.protocolVersion.value }.toSet()
        for (evaluation in snapshot.evaluations) {
            val key = evaluation.protocolId to evaluation.protocolVersion.value
            val protocol = protocolByKey[key]
            if (protocol == null) {
                errors += "результат ${evaluation.protocolId} v${evaluation.protocolVersion.value} " +
                    "ссылается на незарегистрированный протокол"
                continue
            }
            if (protocol.familyId != evaluation.familyId) {
                errors += "результат ${evaluation.protocolId} v${evaluation.protocolVersion.value}: " +
                    "family_id=${evaluation.familyId} ≠ family_id протокола ${protocol.familyId}"
            }
            if (protocol.familySize != evaluation.familySize) {
                errors += "результат ${evaluation.protocolId} v${evaluation.protocolVersion.value}: " +
                    "family_size=${evaluation.familySize} ≠ family_size протокола ${protocol.familySize}"
            }
        }

        // Новая версия после результата обязана быть в новом семействе.
        val byId = snapshot.protocols.groupBy { it.id }
        for ((id, versions) in byId) {
            for (version in versions) {
                val evaluated = (id to version.version.value) in evaluatedVersions
                if (!evaluated) continue
                val sameFamilyNewer = versions.filter {
                    it.version.value > version.version.value && it.familyId == version.familyId
                }
                if (sameFamilyNewer.isNotEmpty()) {
                    errors += "гипотеза $id: после результата v${version.version.value} " +
                        "новая версия ${sameFamilyNewer.map { it.version.value }.sorted()} " +
                        "должна быть в новом семействе"
                }
            }
        }

        return errors
    }

    fun requireValid(snapshot: HypothesisRegistrySnapshot) {
        val errors = validate(snapshot)
        require(errors.isEmpty()) { "реестр гипотез невалиден: ${errors.joinToString("; ")}" }
    }
}
