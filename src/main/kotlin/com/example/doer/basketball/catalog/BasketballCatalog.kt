package com.example.doer.basketball.catalog

import com.example.doer.shared.FixtureId
import com.example.doer.shared.TeamId
import java.time.LocalDate

/** Каноническая команда баскетбольного каталога (`REQ-BASKETBALL-003`). */
data class BasketballTeam(
    val teamId: TeamId,
    val canonicalName: String,
) {
    init {
        require(teamId.value.isNotBlank()) { "teamId не может быть пустым" }
        require(canonicalName.isNotBlank()) { "canonicalName не может быть пустым" }
    }
}

sealed interface BasketballTeamResolution {
    data class Resolved(val teamId: TeamId) : BasketballTeamResolution

    data class Unresolved(val reason: String) : BasketballTeamResolution
}

sealed interface BasketballEventResolution {
    data class Resolved(
        val fixtureId: FixtureId,
        val season: String,
        val date: LocalDate,
        val homeTeamId: TeamId,
        val awayTeamId: TeamId,
    ) : BasketballEventResolution

    data class Unresolved(val reason: String) : BasketballEventResolution
}

/** Собственный каталог NBA (`REQ-BASKETBALL-003`, `ADR-0047`); цены/результаты не принадлежат каталогу. */
class BasketballCatalog(
    teams: List<BasketballTeam> = DEFAULT_NBA_TEAMS,
    private val league: String = "NBA",
) {
    private data class EventIdentity(
        val league: String,
        val date: LocalDate,
        val homeTeamId: TeamId,
        val awayTeamId: TeamId,
    )

    private val aliasToTeam: Map<String, TeamId> = buildMap {
        val seen = HashMap<TeamId, String>()
        for (team in teams) {
            val alias = team.canonicalName.trim()
            require(alias.isNotEmpty()) { "пустое имя команды в каталоге" }
            val previous = put(alias, team.teamId)
            require(previous == null || previous == team.teamId) {
                "конфликт алиаса команды '$alias': $previous и ${team.teamId}"
            }
            val previousName = seen.put(team.teamId, alias)
            require(previousName == null || previousName == alias) {
                "конфликт TeamId ${team.teamId.value}: '$previousName' и '$alias'"
            }
        }
    }

    private val identityByFixture = HashMap<FixtureId, EventIdentity>()
    private val fixtureByIdentity = HashMap<EventIdentity, FixtureId>()
    private val fixtureByEventId = HashMap<String, FixtureId>()
    private val eventIdByFixture = HashMap<FixtureId, String>()

    fun teams(): List<BasketballTeam> =
        aliasToTeam.entries.map { BasketballTeam(it.value, it.key) }.sortedBy { it.teamId.value }

    fun resolveTeam(rawName: String): BasketballTeamResolution {
        val alias = rawName.trim()
        if (alias.isEmpty()) return BasketballTeamResolution.Unresolved("пустое имя команды")
        val teamId = aliasToTeam[alias] ?: return BasketballTeamResolution.Unresolved("неизвестная команда: '$alias'")
        return BasketballTeamResolution.Resolved(teamId)
    }

    fun resolveEvent(
        eventId: String,
        season: String,
        date: LocalDate,
        homeTeamName: String,
        awayTeamName: String,
    ): BasketballEventResolution {
        require(eventId.isNotBlank()) { "eventId не может быть пустым" }
        require(season.isNotBlank()) { "season не может быть пустым" }
        val home = when (val r = resolveTeam(homeTeamName)) {
            is BasketballTeamResolution.Resolved -> r.teamId
            is BasketballTeamResolution.Unresolved -> return BasketballEventResolution.Unresolved(r.reason)
        }
        val away = when (val r = resolveTeam(awayTeamName)) {
            is BasketballTeamResolution.Resolved -> r.teamId
            is BasketballTeamResolution.Unresolved -> return BasketballEventResolution.Unresolved(r.reason)
        }
        if (home == away) {
            return BasketballEventResolution.Unresolved("домашняя и гостевая команды совпадают: ${home.value}")
        }
        val identity = EventIdentity(league, date, home, away)
        val fixtureId = FixtureId("nba-$season-$eventId")
        val knownFixtureForEvent = fixtureByEventId[eventId]
        if (knownFixtureForEvent != null) {
            return if (knownFixtureForEvent == fixtureId && identityByFixture[fixtureId] == identity) {
                BasketballEventResolution.Resolved(fixtureId, season, date, home, away)
            } else {
                BasketballEventResolution.Unresolved("конфликт event_id $eventId: несовпадающая идентичность события")
            }
        }
        val existingFixture = fixtureByIdentity[identity]
        if (existingFixture != null && existingFixture != fixtureId) {
            return BasketballEventResolution.Unresolved(
                "событие уже зарегистрировано под другим event_id: ${eventIdByFixture[existingFixture]}",
            )
        }
        identityByFixture[fixtureId] = identity
        fixtureByIdentity[identity] = fixtureId
        fixtureByEventId[eventId] = fixtureId
        eventIdByFixture[fixtureId] = eventId
        return BasketballEventResolution.Resolved(fixtureId, season, date, home, away)
    }

    companion object {
        private fun team(name: String): BasketballTeam {
            val slug = name.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
            return BasketballTeam(TeamId("nba-$slug"), name)
        }

        val DEFAULT_NBA_TEAMS: List<BasketballTeam> = listOf(
            "Atlanta Hawks", "Boston Celtics", "Brooklyn Nets", "Charlotte Hornets",
            "Chicago Bulls", "Cleveland Cavaliers", "Dallas Mavericks", "Denver Nuggets",
            "Detroit Pistons", "Golden State Warriors", "Houston Rockets", "Indiana Pacers",
            "LA Clippers", "Los Angeles Lakers", "Memphis Grizzlies", "Miami Heat",
            "Milwaukee Bucks", "Minnesota Timberwolves", "New Orleans Pelicans", "New York Knicks",
            "Oklahoma City Thunder", "Orlando Magic", "Philadelphia 76ers", "Phoenix Suns",
            "Portland Trail Blazers", "Sacramento Kings", "San Antonio Spurs", "Toronto Raptors",
            "Utah Jazz", "Washington Wizards",
        ).map(::team)
    }
}
