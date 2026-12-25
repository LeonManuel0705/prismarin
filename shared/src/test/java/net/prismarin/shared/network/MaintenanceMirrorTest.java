// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenancePhase;
import net.prismarin.api.admin.MaintenancePhaseEvent;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.LocalMessageBus;
import org.junit.jupiter.api.Test;

class MaintenanceMirrorTest {

    private static final Instant START = Instant.parse("2026-12-21T12:00:00Z");
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");

    private Instant now = START;
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final SimpleEventBus events = new SimpleEventBus();
    private final List<MaintenancePhaseEvent> heard = new ArrayList<>();
    private final MaintenanceMirror mirror = mirror(true);

    private MaintenanceMirror mirror(boolean repeated) {
        events.subscribe(MaintenancePhaseEvent.class, heard::add);
        return new MaintenanceMirror(events::publish, repeated, clock);
    }

    private static MaintenanceWindow window(MaintenanceTarget target, Integer seconds, boolean active) {
        return new MaintenanceWindow("w-" + target.id(), target, "build", "<red>Update", START,
                Optional.ofNullable(seconds).map(START::plusSeconds), "Leon", active, false);
    }

    private JsonObject view(String proxy, boolean shared, long revision, MaintenanceWindow... windows) {
        return MaintenanceWire.view(new MaintenanceView(proxy, shared, revision,
                new MaintenanceOverview(List.of(windows))), now.toEpochMilli());
    }

    private static MaintenancePhaseEvent phase(String id) {
        return new MaintenancePhaseEvent(id, "m-1", MaintenancePhase.EXTENDED, SERVER, "build", "Update", START,
                Optional.of(START.plusSeconds(60)), START, "Leon", true, false);
    }

    private List<String> targets(MaintenanceMirror of) {
        return of.current().windows().stream().map(window -> window.target().id()).toList();
    }

    @Test
    void everyFieldSurvivesTheWireAndClocksDoNotMatter() {
        long ahead = START.toEpochMilli() + 90_000L;
        MaintenanceWindow window = window(SERVER, 600, true);

        MaintenanceView view = MaintenanceWire.view(JsonParser.parseString(view("a", true, 7L, window).toString())
                .getAsJsonObject(), START.toEpochMilli());
        MaintenancePhaseEvent event = MaintenanceWire.phase(JsonParser.parseString(MaintenanceWire.phase(phase("e"),
                START.toEpochMilli()).toString()).getAsJsonObject(), START.toEpochMilli()).orElseThrow();
        MaintenanceView skewed = MaintenanceWire.view(view("a", true, 7L, window), ahead);

        assertEquals(new MaintenanceView("a", true, 7L, new MaintenanceOverview(List.of(window))), view);
        assertEquals(phase("e"), event);
        assertEquals(Optional.of(Duration.ofSeconds(600)),
                skewed.overview().windows().getFirst().left(Instant.ofEpochMilli(ahead)));
    }

    @Test
    void aLongListIsCutInsteadOfBreakingTheMessage() {
        MaintenanceWindow[] windows = IntStream.range(0, 400).mapToObj(index -> window(
                MaintenanceTarget.server("server-" + index), 600, true)).toArray(MaintenanceWindow[]::new);

        JsonObject message = view("a", true, 1L, windows);

        assertTrue(message.get("truncated").getAsBoolean());
        assertTrue(message.toString().length() < 32_000, String.valueOf(message.toString().length()));
        assertFalse(MaintenanceWire.view(message, now.toEpochMilli()).overview().windows().isEmpty());
    }

    @Test
    void anEventIsPublishedOnceHoweverOftenItArrives() {
        JsonObject message = MaintenanceWire.phase(phase("e-1"), START.toEpochMilli());
        mirror.accept(message);
        mirror.accept(message);
        mirror.accept(MaintenanceWire.phase(phase("e-2"), START.toEpochMilli()));

        assertEquals(List.of(phase("e-1"), phase("e-2")), heard);
    }

    @Test
    void aViewIsNoEvent() {
        mirror.accept(view("a", true, 1L, window(SERVER, null, true)));
        mirror.accept(view("a", true, 1L, window(SERVER, null, true)));

        assertEquals(List.of(), heard);
        assertEquals(List.of("server:bw-1"), targets(mirror));
    }

    @Test
    void anOlderRevisionOfTheSharedStateIsIgnored() {
        mirror.accept(view("a", true, 8L));
        mirror.accept(view("b", true, 7L, window(SERVER, null, true)));
        assertEquals(List.of(), targets(mirror));

        now = now.plusSeconds(61);
        mirror.accept(view("b", true, 7L, window(SERVER, null, true)));
        assertEquals(List.of("server:bw-1"), targets(mirror));
    }

    @Test
    void whatHasEndedIsGoneWithoutANewView() {
        mirror.accept(view("a", true, 1L, window(SERVER, 60, true), window(GROUP, null, true)));

        now = now.plusSeconds(60);

        assertEquals(List.of("group:bedwars"), targets(mirror));
    }

    @Test
    void withoutNewsForTwoMinutesTheViewIsForgottenUnlessNoneAreRepeated() {
        MaintenanceMirror carried = mirror(false);
        for (MaintenanceMirror each : List.of(mirror, carried)) {
            each.accept(view("a", true, 1L, window(SERVER, null, true)));
        }

        now = now.plus(MaintenanceMirror.EXPIRY);
        assertEquals(List.of("server:bw-1"), targets(mirror));
        now = now.plusSeconds(1);

        assertEquals(List.of(), targets(mirror));
        assertEquals(List.of("server:bw-1"), targets(carried));
    }

    @Test
    void proxiesWithTheirOwnStateAreMerged() {
        mirror.accept(view("a", false, 3L, window(SERVER, 60, true)));
        mirror.accept(view("b", false, 1L, window(SERVER, 600, true), window(GROUP, null, false)));

        assertEquals(List.of("server:bw-1", "group:bedwars"), targets(mirror));
        mirror.accept(view("a", false, 4L));
        assertEquals(List.of("server:bw-1", "group:bedwars"), targets(mirror));
        mirror.accept(view("b", false, 2L));
        assertEquals(List.of(), targets(mirror));
    }

    @Test
    void withoutRepeatsTheLastViewWinsEvenWhenProxiesHaveTheirOwnState() {
        MaintenanceMirror carried = mirror(false);
        carried.accept(view("a", false, 3L, window(SERVER, null, true)));
        carried.accept(view("b", false, 1L, window(GROUP, null, true)));
        assertEquals(List.of("group:bedwars"), targets(carried));

        now = now.plus(MaintenanceMirror.EXPIRY).plusSeconds(1);
        assertEquals(List.of("group:bedwars"), targets(carried));
        carried.accept(view("a", false, 3L, window(SERVER, null, true)));

        assertEquals(List.of("server:bw-1"), targets(carried));
    }

    @Test
    void aLookWakesWhoeverWaitsForJobs() {
        List<String> looked = new ArrayList<>();
        mirror.accept(MaintenanceWire.look());
        mirror.lookWith(() -> looked.add("look"));

        mirror.accept(MaintenanceWire.look());

        assertEquals(List.of("look"), looked);
    }

    @Test
    void aStartAsksTheProxies() {
        LocalMessageBus bus = new LocalMessageBus("test");
        List<String> asked = new ArrayList<>();
        bus.subscribe(MaintenanceWire.CHANNEL, message -> asked.add(MaintenanceWire.event(
                JsonParser.parseString(message.payloadJson()).getAsJsonObject())));

        mirror.start(bus);
        bus.publish(MaintenanceWire.CHANNEL, view("a", true, 1L, window(SERVER, null, true)).toString());

        assertEquals(List.of(MaintenanceWire.QUERY, MaintenanceWire.VIEW), asked);
        assertEquals(List.of("server:bw-1"), targets(mirror));
    }

    @Test
    void whatAnEarlierBuildLeavesOutIsEmpty() {
        JsonObject phase = MaintenanceWire.phase(phase("e-1"), START.toEpochMilli());
        phase.remove("maintenance-id");
        JsonObject view = view("a", true, 1L, window(SERVER, null, true));
        view.getAsJsonArray("windows").get(0).getAsJsonObject().remove("actor");

        mirror.accept(phase);
        mirror.accept(view);

        assertEquals("", heard.getFirst().maintenanceId());
        assertEquals("", mirror.current().windows().getFirst().actor());
    }

    @Test
    void whatANewerProxyAddsIsSkipped() {
        JsonObject unknown = MaintenanceWire.phase(phase("e-1"), START.toEpochMilli());
        unknown.addProperty("phase", "paused");
        JsonObject view = view("a", true, 1L, window(SERVER, null, true), window(GROUP, null, true));
        view.getAsJsonArray("windows").get(0).getAsJsonObject().addProperty("target", "world:nether");

        mirror.accept(unknown);
        mirror.accept(view);

        assertEquals(List.of(), heard);
        assertEquals(List.of("group:bedwars"), targets(mirror));
    }
}
