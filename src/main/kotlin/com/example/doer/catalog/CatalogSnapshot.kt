package com.example.doer.catalog

/**
 * Справочный снимок `CAP-CATALOG` (`catalog-v1`, ADR-0029): команды, события,
 * алиасы и venue-specific отображения рынков. Не содержит котировок и результатов;
 * денежных проекций нет.
 */
data class CatalogSnapshot(
    val schemaVersion: String = SCHEMA_VERSION,
    val teams: List<Team>,
    val events: List<CatalogEvent>,
    val aliases: List<CatalogAlias>,
    val venueMarketMappings: List<VenueMarketMapping>,
) {
    init {
        require(schemaVersion == SCHEMA_VERSION) { "schemaVersion должен быть $SCHEMA_VERSION" }
    }

    companion object {
        const val SCHEMA_VERSION = "catalog-v1"
    }
}
