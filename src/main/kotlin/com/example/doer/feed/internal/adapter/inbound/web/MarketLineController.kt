package com.example.doer.feed.internal.adapter.inbound.web

import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.LineQuery
import com.example.doer.feed.MarketLine
import com.example.doer.feed.MarketLinePort
import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Read-only HTTP API над `MarketLinePort` (`ADR-0044`):
 * `GET /api/lines/latest` и `GET /api/lines/history`.
 *
 * Ответ — `{"lines": [...]}`; дробные значения передаются строками, время —
 * ISO-8601 Instant, `at` — время исполнимой линии; пустой результат — `200` с
 * пустым массивом; ошибка параметров — `400 {"error": "..."}`. Аутентификация/
 * rate limit в этот срез не входят (read-only paper-сервис).
 */
@RestController
@RequestMapping("/api/lines")
class MarketLineController(
    private val linePort: MarketLinePort,
) {

    @GetMapping("/latest")
    fun latest(
        @RequestParam(name = "fixtureId", required = false) fixtureId: String?,
        @RequestParam(name = "market", required = false) market: String?,
        @RequestParam(name = "asOf", required = false) asOf: String?,
        @RequestParam(name = "bookmakerId", required = false) bookmakerId: String?,
        @RequestParam(name = "line", required = false) line: String?,
        @RequestParam(name = "maxAge", required = false) maxAge: String?,
    ): ResponseEntity<Map<String, Any?>> = handle {
        linePort.latest(
            LineQuery(
                fixtureId = FixtureId(required("fixtureId", fixtureId)),
                market = parseMarket(market),
                asOf = parseInstant("asOf", asOf),
                bookmakerId = optionalText("bookmakerId", bookmakerId)?.let(::BookmakerId),
                line = parseOptionalDecimal("line", line),
                maxAge = optionalText("maxAge", maxAge)?.let { parseDuration("maxAge", it) },
            ),
        )
    }

    @GetMapping("/history")
    fun history(
        @RequestParam(name = "fixtureId", required = false) fixtureId: String?,
        @RequestParam(name = "market", required = false) market: String?,
        @RequestParam(name = "from", required = false) from: String?,
        @RequestParam(name = "to", required = false) to: String?,
        @RequestParam(name = "bookmakerId", required = false) bookmakerId: String?,
        @RequestParam(name = "line", required = false) line: String?,
    ): ResponseEntity<Map<String, Any?>> = handle {
        linePort.history(
            LineHistoryQuery(
                fixtureId = FixtureId(required("fixtureId", fixtureId)),
                market = parseMarket(market),
                from = parseInstant("from", from),
                to = parseInstant("to", to),
                bookmakerId = optionalText("bookmakerId", bookmakerId)?.let(::BookmakerId),
                line = parseOptionalDecimal("line", line),
            ),
        )
    }

    private fun handle(block: () -> List<MarketLine>): ResponseEntity<Map<String, Any?>> =
        try {
            ResponseEntity.ok(mapOf("lines" to block().map { it.view() }))
        } catch (error: IllegalArgumentException) {
            badRequest(error)
        } catch (error: DateTimeException) {
            badRequest(error)
        }

    private fun badRequest(error: RuntimeException): ResponseEntity<Map<String, Any?>> =
        ResponseEntity.badRequest().body(
            mapOf("error" to (error.message ?: "некорректный запрос")),
        )

    private fun MarketLine.view(): Map<String, Any?> = linkedMapOf(
        "fixture_id" to fixtureId.value,
        "bookmaker_id" to bookmakerId.value,
        "market" to market.name,
        "line" to line?.toPlainString(),
        "at" to at.toString(),
        "odds" to odds.entries
            .sortedBy { it.key.ordinal }
            .associate { it.key.name to it.value.toPlainString() },
    )

    private fun required(name: String, value: String?): String =
        optionalText(name, value) ?: throw IllegalArgumentException("не передан параметр '$name'")

    private fun optionalText(name: String, value: String?): String? {
        if (value == null) return null
        require(value.isNotBlank()) { "параметр '$name' не может быть пустым" }
        return value.trim()
    }

    private fun parseMarket(value: String?): LineMarket {
        val raw = required("market", value).uppercase(Locale.ROOT)
        return try {
            LineMarket.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("неизвестный рынок '$raw' (X1X2 | AH | OU)")
        }
    }

    private fun parseInstant(name: String, value: String?): Instant =
        try {
            Instant.parse(required(name, value))
        } catch (error: DateTimeException) {
            throw IllegalArgumentException("параметр '$name' не является ISO-8601 Instant: ${error.message}")
        }

    private fun parseOptionalDecimal(name: String, value: String?): BigDecimal? {
        val text = optionalText(name, value) ?: return null
        return try {
            BigDecimal(text)
        } catch (_: NumberFormatException) {
            throw IllegalArgumentException("параметр '$name' не является числом")
        }
    }

    private fun parseDuration(name: String, value: String): Duration =
        try {
            Duration.parse(value)
        } catch (error: DateTimeException) {
            throw IllegalArgumentException("параметр '$name' не является ISO-8601 Duration: ${error.message}")
        }
}
