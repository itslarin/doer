package com.example.doer.shared

import java.time.Instant

/**
 * Управляемые часы replay (ADR-0014: `ClockPort` — replay-часы и wall-clock один порт).
 * ReplayRunner двигает время только вперёд; назад — ошибка replay-контура.
 */
class ReplayClock(initial: Instant) : ClockPort {
    private var current: Instant = initial

    override fun now(): Instant = current

    fun advanceTo(at: Instant) {
        require(!at.isBefore(current)) {
            "replay-часы не могут идти назад: $current -> $at"
        }
        current = at
    }
}
