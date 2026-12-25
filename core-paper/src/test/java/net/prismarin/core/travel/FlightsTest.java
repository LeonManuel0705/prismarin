// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class FlightsTest {

    private final AtomicLong now = new AtomicLong(5_000L);
    private final Flights flights = new Flights(now::get);
    private final UUID player = UUID.randomUUID();

    @Test
    void onePlayerHasOneFlightUntilItLands() {
        Flights.Flight flight = flights.depart(player).orElseThrow();

        assertTrue(flights.flying(player));
        assertEquals(Optional.empty(), flights.depart(player));
        assertTrue(flights.depart(UUID.randomUUID()).isPresent());
        flight.land();
        assertFalse(flights.flying(player));
        assertTrue(flights.depart(player).isPresent());
    }

    @Test
    void aFlightThatNeverLandedCountsAsLandedAfterItsTime() {
        Flights.Flight stuck = flights.depart(player).orElseThrow();
        now.addAndGet(Flights.MAX_MILLIS - 1L);
        assertTrue(flights.flying(player));
        assertEquals(Optional.empty(), flights.depart(player));

        now.addAndGet(1L);
        assertFalse(flights.flying(player));
        Flights.Flight next = flights.depart(player).orElseThrow();
        stuck.land();
        assertTrue(flights.flying(player));
        next.land();
        assertFalse(flights.flying(player));
    }
}
