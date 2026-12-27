package com.example.doer.basketball

import com.example.doer.basketball.feed.BasketballArchiveLoader

object BasketballTestData {
    val EVENT_COLUMNS = BasketballArchiveLoader.EVENTS_COLUMNS
    val ODDS_COLUMNS = BasketballArchiveLoader.ODDS_COLUMNS

    fun eventsCsv(vararg rows: List<String>): ByteArray =
        (listOf(EVENT_COLUMNS) + rows.toList()).joinToString("\n") { row -> row.joinToString(",") }.toByteArray(Charsets.UTF_8)

    fun oddsCsv(vararg rows: List<String>): ByteArray =
        (listOf(ODDS_COLUMNS) + rows.toList()).joinToString("\n") { row -> row.joinToString(",") }.toByteArray(Charsets.UTF_8)

    fun event(
        eventId: String = "1001",
        sport: String = "Basketball",
        league: String = "NBA",
        leagueSlug: String = "usa-nba",
        season: String = "2025-26",
        kickoff: String = "2026-01-10T00:00:00Z",
        home: String = "Boston Celtics",
        away: String = "New York Knicks",
        homeScore: String = "112",
        awayScore: String = "108",
        homeReg: String = "104",
        awayReg: String = "104",
        overtime: String = "true",
        shootout: String = "false",
        result: String = "home",
    ): List<String> = listOf(
        eventId, sport, league, leagueSlug, season, kickoff, home, away,
        homeScore, awayScore, homeReg, awayReg, overtime, shootout, result,
    )

    fun odds(
        eventId: String = "1001",
        sport: String = "Basketball",
        league: String = "NBA",
        leagueSlug: String = "usa-nba",
        season: String = "2025-26",
        kickoff: String = "2026-01-10T00:00:00Z",
        home: String = "Boston Celtics",
        away: String = "New York Knicks",
        homeScore: String = "112",
        awayScore: String = "108",
        result: String = "home",
        bookmaker: String = "Bet365",
        market: String = "ML",
        line: String = "",
        priceHome: String = "1.90",
        priceDraw: String = "",
        priceAway: String = "1.95",
        priceOver: String = "",
        priceUnder: String = "",
    ): List<String> = listOf(
        eventId, sport, league, leagueSlug, season, kickoff, home, away, homeScore, awayScore, result,
        bookmaker, market, line, priceHome, priceDraw, priceAway, priceOver, priceUnder,
    )
}
