// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.velocity.motd.MotdValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceMotdTest {

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private TestProxy proxy;

    @BeforeEach
    void setUp() {
        proxy = new TestProxy(folder.resolve("a"), new TestDocuments(new JsonFileDocumentStore(
                folder.resolve("data"))), new LocalMessageBus("test"), clock);
        proxy.yaml = "timezone: Europe/Berlin\n";
        proxy.start();
    }

    private void close(String reason, Duration length) {
        proxy.module.service().open(new MaintenanceOrder(MaintenanceTarget.NETWORK, "", reason, clock.millis(),
                length == null ? 0L : clock.millis() + length.toMillis()), MaintenanceActor.named("Leon")).join();
    }

    @Test
    void onlyAClosedNetworkChangesTheServerList() {
        assertEquals(Optional.empty(), proxy.module.motd());
        proxy.on(MaintenanceTarget.group("lobby"), Duration.ZERO, null);
        proxy.on(MaintenanceTarget.NETWORK, Duration.ofMinutes(10), null);
        assertEquals(Optional.empty(), proxy.module.motd());
    }

    @Test
    void theEndIsShownInTheZoneOfTheSettings() {
        close("Database update", Duration.ofMinutes(80));
        assertEquals(Optional.of(new MotdValues("14:20", "1 h 20 min", "Database update")),
                proxy.module.motd());
        clock.advance(Duration.ofSeconds(1));
        assertEquals("1 h 20 min", proxy.module.motd().orElseThrow().left());
        clock.advance(Duration.ofMinutes(75));
        assertEquals("5 min", proxy.module.motd().orElseThrow().left());
    }

    @Test
    void anUnknownEndIsEmpty() {
        close("", null);
        assertEquals(Optional.of(new MotdValues("", "", "")), proxy.module.motd());
    }

    @Test
    void aPassedEndIsEmpty() {
        close("Update", Duration.ofMinutes(5));
        clock.advance(Duration.ofMinutes(5));
        assertEquals(Optional.of(new MotdValues("", "", "Update")), proxy.module.motd());
    }

    @Test
    void coloursOfTheReasonAreLeftOut() {
        close(" §cBig §lupdate <red>now</red> §r", null);
        assertEquals("Big update <red>now</red>", proxy.module.motd().orElseThrow().reason());
    }

    @Test
    void aLongReasonIsCutBetweenWholeCharacters() {
        String start = "a".repeat(96) + "\uD83D\uDE00";
        close("§c" + start + "bcd", null);
        assertEquals(start + "bcd", proxy.module.motd().orElseThrow().reason());
        proxy.module.service().off(MaintenanceTarget.NETWORK, MaintenanceActor.named("Leon")).join();
        close(start + "bcde", null);
        assertEquals(start + "...", proxy.module.motd().orElseThrow().reason());
    }

    @Test
    void aNetworkClosedByAPluginKeepsTheMaintenanceTextsWithoutDetails() {
        assertTrue(proxy.module.service().setNetwork(true, "Plugin").join());
        assertEquals(Optional.of(new MotdValues("", "", "")), proxy.module.motd());
    }
}
