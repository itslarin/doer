package com.example.doer.validate.hypothesis.application

import com.example.doer.validate.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.hypothesis.domain.HypothesisRegistrySnapshot
import com.example.doer.validate.hypothesis.domain.HypothesisRegistryValidator
import com.example.doer.validate.hypothesis.domain.HypothesisVersion
import java.nio.file.Path

/**
 * Порт append-only реестра гипотез (REQ-VALIDATE-008, ADR-0040):
 * протоколы и результаты не перезаписываются и не удаляются; реестр можно
 * целиком провалидировать по снимку.
 */
interface HypothesisRegistry {
    fun saveProtocol(protocol: HypothesisProtocol): Path

    fun saveEvaluation(evaluation: HypothesisEvaluation): Path

    fun findProtocol(hypothesisId: String, version: HypothesisVersion): HypothesisProtocol?

    fun listProtocols(): List<HypothesisProtocol>

    fun listEvaluations(): List<HypothesisEvaluation>

    fun snapshot(): HypothesisRegistrySnapshot =
        HypothesisRegistrySnapshot(listProtocols(), listEvaluations())

    fun validateSnapshot() {
        HypothesisRegistryValidator.requireValid(snapshot())
    }
}
