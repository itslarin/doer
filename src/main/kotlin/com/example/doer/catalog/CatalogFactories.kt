package com.example.doer.catalog

import com.example.doer.catalog.internal.application.CatalogService

/**
 * Публичная фабрика порта `CAP-CATALOG` (ADR-0029).
 * Реализация — в `catalog.internal.application`.
 */
fun catalogApi(
    registry: CatalogRegistry,
    config: MatchingConfig = MatchingConfig(),
    fuzzyScorer: EventSimilarityScorer? = null,
    probabilisticScorer: EventSimilarityScorer? = null,
): CatalogApi = CatalogService(registry, config, fuzzyScorer, probabilisticScorer)
