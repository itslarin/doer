package com.example.doer.validate.internal.hypothesis.application

import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
/**
 * Порт источника стандартизованных наблюдений для оценки гипотезы (ADR-0040).
 * Реализация получает протокол (селектор данных и OOS-разбиение) и возвращает
 * ставки/события с атрибуцией; первый адаптер — `ReplayObservationSource`,
 * тиковый источник `data/archive-movement/` подключается отдельно (`Q-0045`).
 */
fun interface ObservationSource {
    fun observations(protocol: HypothesisProtocol): ObservationBatch
}
