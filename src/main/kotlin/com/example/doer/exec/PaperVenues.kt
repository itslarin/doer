package com.example.doer.exec

import com.example.doer.exec.adapter.outbound.paper.PaperVenueAdapter
import com.example.doer.shared.ClockPort
import com.example.doer.shared.VenueId

/** Публичная фабрика paper-площадки для операционного архивного прогона (`ADR-0030`). */
object PaperVenues {
    fun create(venueId: VenueId, clock: ClockPort): VenuePort = PaperVenueAdapter(venueId, clock)
}
