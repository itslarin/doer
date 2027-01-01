package com.example.doer.feed.soccer.internal.adapter.outbound.memory

import com.example.doer.feed.QuarantineEntry
import com.example.doer.feed.QuarantineSink
import java.util.concurrent.CopyOnWriteArrayList

/** In-memory приёмник карантина для тонкого скелета и тестов. */
class InMemoryQuarantineSink : QuarantineSink {
    private val entries = CopyOnWriteArrayList<QuarantineEntry>()

    override fun record(entry: QuarantineEntry) {
        entries += entry
    }

    fun entries(): List<QuarantineEntry> = entries.toList()
}
