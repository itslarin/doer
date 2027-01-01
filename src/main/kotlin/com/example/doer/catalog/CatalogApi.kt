package com.example.doer.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.VenueId
import java.time.LocalDate

/**
 * Порт `CAP-CATALOG`: идентичность события и venue-specific рынков (`ADR-0029`).
 * `CAP-FEED` получает `FixtureId` только через каталог (`REQ-FEED-006`); каталог
 * не владеет котировками и результатами.
 */
interface CatalogApi {
    fun resolveEvent(query: EventQuery): EventResolution

    fun resolveMarketType(venueId: VenueId, venueMarketType: String): MarketTypeResolution

    /**
     * Совместимость с тонким скелетом: `FixtureId` только при однозначном
     * `Resolved`; `Ambiguous`/`NotFound` → `null` (вызывающий обязан отправить
     * запись в карантин).
     */
    fun resolve(
        sport: String,
        leagueCode: String?,
        date: LocalDate,
        home: String,
        away: String,
    ): FixtureId? =
        (resolveEvent(EventQuery(sport, leagueCode, date, home, away)) as? EventResolution.Resolved)
            ?.fixtureId
}
