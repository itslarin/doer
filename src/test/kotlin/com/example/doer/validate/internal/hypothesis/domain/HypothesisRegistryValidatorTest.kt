package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HypothesisRegistryValidatorTest {

    @Test
    fun `валидный реестр не даёт ошибок`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 2)
        val p2 = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 2)
        val evaluation = HypothesisTestSupport.evaluation(p1)
        val snapshot = HypothesisRegistrySnapshot(
            protocols = listOf(p1, p2),
            evaluations = listOf(evaluation),
        )
        val errors = HypothesisRegistryValidator.validate(snapshot)
        assertTrue(errors.isEmpty(), "ожидали валидный реестр, ошибки: $errors")
    }

    @Test
    fun `дубликат протокола по id и версии отклоняется`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 2)
        val errors = HypothesisRegistryValidator.validate(listOf(p1, p1.copy(familySize = 2)))
        assertTrue(errors.any { it.contains("дубликат протокола") }, errors.toString())
    }

    @Test
    fun `family_size меньше числа протоколов семейства отклоняется`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 1)
        val p2 = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 1)
        val errors = HypothesisRegistryValidator.validate(listOf(p1, p2))
        assertTrue(errors.any { it.contains("family_size=1 меньше числа протоколов 2") }, errors.toString())
    }

    @Test
    fun `разный family_size в одном семействе отклоняется`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 2)
        val p2 = HypothesisTestSupport.protocol(id = "h2", familyId = "fam", familySize = 3)
        val errors = HypothesisRegistryValidator.validate(listOf(p1, p2))
        assertTrue(errors.any { it.contains("разный family_size") }, errors.toString())
    }

    @Test
    fun `результат на незарегистрированный протокол отклоняется`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 1)
        val evaluation = HypothesisTestSupport.evaluation(p1)
        val errors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(protocols = emptyList(), evaluations = listOf(evaluation)),
        )
        assertTrue(errors.any { it.contains("незарегистрированный протокол") }, errors.toString())
    }

    @Test
    fun `результат с другим семейством или размером отклоняется`() {
        val p1 = HypothesisTestSupport.protocol(id = "h1", familyId = "fam", familySize = 2)
        val evaluation = HypothesisTestSupport.evaluation(p1)
        val wrongFamily = evaluation.copy(
            familyId = "other",
            family = evaluation.family.copy(familyId = "other"),
        )
        val familyErrors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(listOf(p1), listOf(wrongFamily)),
        )
        assertTrue(familyErrors.any { it.contains("family_id=other") }, familyErrors.toString())

        val wrongSize = evaluation.copy(
            familySize = 3,
            family = evaluation.family.copy(familySize = 3),
        )
        val sizeErrors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(listOf(p1), listOf(wrongSize)),
        )
        assertTrue(sizeErrors.any { it.contains("family_size=3") }, sizeErrors.toString())
    }

    @Test
    fun `новая версия после результата должна быть в новом семействе`() {
        val v1 = HypothesisTestSupport.protocol(id = "h1", version = 1, familyId = "fam", familySize = 2)
        val v2 = HypothesisTestSupport.protocol(id = "h1", version = 2, familyId = "fam", familySize = 2)
        val evaluation = HypothesisTestSupport.evaluation(v1)
        val errors = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(protocols = listOf(v1, v2), evaluations = listOf(evaluation)),
        )
        assertTrue(
            errors.any { it.contains("должна быть в новом семействе") },
            errors.toString(),
        )

        val newFamily = v2.copy(familyId = "fam-v2")
        val clean = HypothesisRegistryValidator.validate(
            HypothesisRegistrySnapshot(protocols = listOf(v1, newFamily), evaluations = listOf(evaluation)),
        )
        assertTrue(clean.isEmpty(), clean.toString())
    }
}
