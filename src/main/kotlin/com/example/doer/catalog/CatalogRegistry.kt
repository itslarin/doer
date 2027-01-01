package com.example.doer.catalog

import com.example.doer.shared.MarketKey
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.shared.TeamId
import com.example.doer.shared.VenueId
import com.example.doer.shared.soccer.selections
/**
 * Холодный in-memory справочник идентичности `CAP-CATALOG` (`ADR-0029`):
 * команды, события, алиасы и venue-specific отображения рынков. Не денежная
 * проекция; запись идемпотентна при повторе тех же данных, конфликт отклоняется
 * без перезаписи. Регистрация — только через явные операции реестра.
 */
class CatalogRegistry {
    private data class EventKey(
        val sport: String,
        val leagueCode: String?,
        val date: java.time.LocalDate,
        val homeTeamId: TeamId,
        val awayTeamId: TeamId,
    )

    private data class AliasKey(
        val kind: AliasKind,
        val normalizedLabel: String,
    )

    private data class MarketKey(
        val venueId: VenueId,
        val venueMarketType: String,
    )

    private val teamsById = LinkedHashMap<TeamId, Team>()
    private val teamIdByNormalizedName = HashMap<String, TeamId>()
    private val eventsByFixture = LinkedHashMap<FixtureId, CatalogEvent>()
    private val fixtureByKey = HashMap<EventKey, FixtureId>()
    private val aliasesByKey = LinkedHashMap<AliasKey, CatalogAlias>()
    private val mappingsByKey = LinkedHashMap<MarketKey, VenueMarketMapping>()

    @Synchronized
    fun registerTeam(team: Team): CatalogResult<Team> {
        val normalizedName = CatalogNormalizer.normalize(team.canonicalName)
        val existingById = teamsById[team.teamId]
        if (existingById != null) {
            return if (existingById == team) {
                CatalogResult.Ok(existingById)
            } else {
                CatalogResult.Rejected(
                    CatalogReject.TEAM_CONFLICT,
                    "команда ${team.teamId.value} уже зарегистрирована с другим именем",
                )
            }
        }
        val ownerOfName = teamIdByNormalizedName[normalizedName]
        if (ownerOfName != null && ownerOfName != team.teamId) {
            return CatalogResult.Rejected(
                CatalogReject.TEAM_CONFLICT,
                "имя «${team.canonicalName}» уже принадлежит команде ${ownerOfName.value}",
            )
        }
        val aliasWithName = aliasesByKey[AliasKey(AliasKind.TEAM, normalizedName)]
        if (aliasWithName != null && aliasWithName.targetId != team.teamId.value) {
            return CatalogResult.Rejected(
                CatalogReject.TEAM_CONFLICT,
                "метка «${team.canonicalName}» уже является алиасом другой команды",
            )
        }
        teamsById[team.teamId] = team
        teamIdByNormalizedName[normalizedName] = team.teamId
        return CatalogResult.Ok(team)
    }

    @Synchronized
    fun registerEvent(event: CatalogEvent): CatalogResult<CatalogEvent> {
        if (team(event.homeTeamId) == null || team(event.awayTeamId) == null) {
            return CatalogResult.Rejected(
                CatalogReject.UNKNOWN_TEAM,
                "событие ${event.fixtureId.value} ссылается на неизвестную команду",
            )
        }
        val key = EventKey(
            sport = CatalogNormalizer.normalize(event.sport),
            leagueCode = CatalogNormalizer.normalizeOptional(event.leagueCode),
            date = event.date,
            homeTeamId = event.homeTeamId,
            awayTeamId = event.awayTeamId,
        )
        val existingById = eventsByFixture[event.fixtureId]
        if (existingById != null) {
            return if (existingById == event) {
                CatalogResult.Ok(existingById)
            } else {
                CatalogResult.Rejected(
                    CatalogReject.EVENT_CONFLICT,
                    "событие ${event.fixtureId.value} уже зарегистрировано с другими данными",
                )
            }
        }
        val existingByKey = fixtureByKey[key]
        if (existingByKey != null && existingByKey != event.fixtureId) {
            return CatalogResult.Rejected(
                CatalogReject.EVENT_CONFLICT,
                "событие с этой совокупностью уже имеет FixtureId ${existingByKey.value}",
            )
        }
        eventsByFixture[event.fixtureId] = event
        fixtureByKey[key] = event.fixtureId
        return CatalogResult.Ok(event)
    }

    @Synchronized
    fun registerAlias(alias: CatalogAlias): CatalogResult<CatalogAlias> {
        val normalizedLabel = CatalogNormalizer.normalize(alias.rawLabel)
        if (normalizedLabel.isEmpty()) {
            return CatalogResult.Rejected(CatalogReject.ALIAS_CONFLICT, "пустая метка алиаса")
        }
        if (alias.kind == AliasKind.TEAM) {
            val targetTeam = teamsById[TeamId(alias.targetId)]
                ?: return CatalogResult.Rejected(
                    CatalogReject.UNKNOWN_TEAM,
                    "алиас ${alias.rawLabel} ссылается на неизвестную команду ${alias.targetId}",
                )
            val canonicalOwner = teamIdByNormalizedName[normalizedLabel]
            if (canonicalOwner != null && canonicalOwner != targetTeam.teamId) {
                return CatalogResult.Rejected(
                    CatalogReject.ALIAS_CONFLICT,
                    "метка «${alias.rawLabel}» совпадает с каноническим именем другой команды",
                )
            }
        } else {
            val canonicalLeagueCollision = eventsByFixture.values.any {
                val code = it.leagueCode ?: return@any false
                CatalogNormalizer.normalize(code) == normalizedLabel &&
                    CatalogNormalizer.normalize(code) !=
                    CatalogNormalizer.normalize(alias.targetId)
            }
            if (canonicalLeagueCollision) {
                return CatalogResult.Rejected(
                    CatalogReject.ALIAS_CONFLICT,
                    "метка «${alias.rawLabel}» совпадает с кодом другой лиги",
                )
            }
        }
        val key = AliasKey(alias.kind, normalizedLabel)
        val existing = aliasesByKey[key]
        if (existing != null) {
            return if (existing.kind == alias.kind &&
                existing.rawLabel == alias.rawLabel &&
                existing.targetId == alias.targetId
            ) {
                CatalogResult.Ok(existing)
            } else if (existing.targetId == alias.targetId) {
                CatalogResult.Ok(existing)
            } else {
                CatalogResult.Rejected(
                    CatalogReject.ALIAS_CONFLICT,
                    "метка «${alias.rawLabel}» уже указывает на ${existing.targetId}",
                )
            }
        }
        aliasesByKey[key] = alias
        return CatalogResult.Ok(alias)
    }

    @Synchronized
    fun registerVenueMarketType(mapping: VenueMarketMapping): CatalogResult<VenueMarketMapping> {
        val normalized = mapping.copy(
            venueMarketType = CatalogNormalizer.normalizeVenueCode(mapping.venueMarketType),
        )
        val key = MarketKey(
            venueId = normalized.venueId,
            venueMarketType = normalized.venueMarketType,
        )
        val existing = mappingsByKey[key]
        if (existing != null) {
            return if (existing == normalized) {
                CatalogResult.Ok(existing)
            } else {
                CatalogResult.Rejected(
                    CatalogReject.MARKET_TYPE_CONFLICT,
                    "тип рынка ${mapping.venueMarketType} площадки ${mapping.venueId.value} уже отображён иначе",
                )
            }
        }
        mappingsByKey[key] = normalized
        return CatalogResult.Ok(normalized)
    }

    /**
     * Регистрация сырого отображения рынка с типизированным отказом
     * `INVALID_MARKET_MAPPING` при неполной/некорректной биекции исходов.
     */
    fun registerVenueMarketType(
        venueId: VenueId,
        venueMarketType: String,
        market: Market,
        selectionMap: Map<String, Selection>,
    ): CatalogResult<VenueMarketMapping> {
        val normalizedType = CatalogNormalizer.normalizeVenueCode(venueMarketType)
        val valid = runCatching {
            VenueMarketMapping(venueId, normalizedType, market, selectionMap)
        }.getOrNull()
        if (valid == null) {
            val missing = (market.selections - selectionMap.values.toSet()).map { it.name }
            return CatalogResult.Rejected(
                CatalogReject.INVALID_MARKET_MAPPING,
                "отображение рынка $market неполно/некорректно" +
                    if (missing.isEmpty()) "" else " (нет исходов $missing)",
            )
        }
        return registerVenueMarketType(valid)
    }

    @Synchronized
    fun teams(): List<Team> = teamsById.values.sortedBy { it.teamId.value }

    @Synchronized
    fun events(): List<CatalogEvent> = eventsByFixture.values.sortedBy { it.fixtureId.value }

    @Synchronized
    fun aliases(): List<CatalogAlias> = aliasesByKey.values.sortedWith(
        compareBy({ it.kind.ordinal }, { it.rawLabel }, { it.targetId }),
    )

    @Synchronized
    fun venueMarketMappings(): List<VenueMarketMapping> = mappingsByKey.values.sortedWith(
        compareBy({ it.venueId.value }, { it.venueMarketType }),
    )

    @Synchronized
    fun team(teamId: TeamId): Team? = teamsById[teamId]

    @Synchronized
    fun event(fixtureId: FixtureId): CatalogEvent? = eventsByFixture[fixtureId]

    /**
     * Точный поиск события по каноническому ключу (лига нормализуется, как при
     * регистрации). Нужен для O(1) exact-сопоставления на больших архивах.
     */
    @Synchronized
    fun findEvent(
        sport: String,
        leagueCode: String?,
        date: java.time.LocalDate,
        homeTeamId: TeamId,
        awayTeamId: TeamId,
    ): CatalogEvent? {
        val fixtureId = fixtureByKey[
            EventKey(
                sport = CatalogNormalizer.normalize(sport),
                leagueCode = CatalogNormalizer.normalizeOptional(leagueCode),
                date = date,
                homeTeamId = homeTeamId,
                awayTeamId = awayTeamId,
            ),
        ] ?: return null
        return eventsByFixture[fixtureId]
    }

    @Synchronized
    fun findTeamByNormalizedName(normalizedName: String): Team? =
        teamIdByNormalizedName[normalizedName]?.let { teamsById[it] }

    @Synchronized
    fun findAlias(kind: AliasKind, rawLabel: String): CatalogAlias? =
        aliasesByKey[AliasKey(kind, CatalogNormalizer.normalize(rawLabel))]

    @Synchronized
    fun marketMapping(venueId: VenueId, venueMarketType: String): VenueMarketMapping? =
        mappingsByKey[MarketKey(venueId, CatalogNormalizer.normalizeVenueCode(venueMarketType))]

    @Synchronized
    fun snapshot(): CatalogSnapshot = CatalogSnapshot(
        teams = teams(),
        events = events(),
        aliases = aliases(),
        venueMarketMappings = venueMarketMappings(),
    )
}
