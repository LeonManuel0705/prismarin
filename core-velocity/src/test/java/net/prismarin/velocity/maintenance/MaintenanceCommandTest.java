// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionException;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.prismarin.api.admin.MaintenanceState;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceCommandTest {

    private static final String ADMIN = "prismarin.admin.maintenance";

    private record Call(CommandSource source, String[] arguments)
            implements SimpleCommand.Invocation {

        @Override
        public String alias() {
            return "maintenance";
        }
    }

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private TestProxy proxy;
    private TestPlayer leon;

    @BeforeEach
    void setUp() {
        proxy = proxy(TestProxy.BOTH);
        leon = proxy.join("Leon", "lobby", ADMIN, "prismarin.maintenance.bypass");
    }

    private TestProxy proxy(MaintenanceScope scope) {
        return new TestProxy(folder.resolve("a"), new TestDocuments(new JsonFileDocumentStore(
                folder.resolve("data"))), null, clock, scope).start();
    }

    private String say(String line) {
        proxy.run(leon, line);
        List<String> heard = leon.heard();
        return heard.isEmpty() ? "" : String.join("\n", heard);
    }

    private void hears(String line, String answer) {
        String heard = say(line);
        assertTrue(heard.contains(answer), line + " -> " + heard);
    }

    private static List<ClickEvent> clicks(Component component) {
        List<ClickEvent> clicks = new ArrayList<>();
        if (component.clickEvent() != null) {
            clicks.add(component.clickEvent());
        }
        component.children().forEach(child -> clicks.addAll(clicks(child)));
        return clicks;
    }

    @Test
    void needsThePermission() {
        TestPlayer guest = proxy.join("Steve", "lobby");

        proxy.run(guest, "on confirm");

        assertTrue(guest.heard().getFirst().contains("You do not have permission"));
        assertFalse(proxy.networkClosed());
        assertTrue(proxy.command.suggest(new Call(guest.player, new String[]{""})).isEmpty());
    }

    @Test
    void aPlayerIsAskedBeforeAnImmediateStart() {
        proxy.run(leon, "server bw-1 on build for 2h reason New map");

        assertTrue(leon.heard().getFirst().contains("bw-1: start maintenance now?"));
        assertFalse(proxy.module.access().closed("bw-1"));
        List<ClickEvent> clicks = clicks(leon.components.getLast());
        assertEquals(2, clicks.size());
        assertEquals(ClickEvent.Action.RUN_COMMAND, clicks.getFirst().action());
        assertEquals(ClickEvent.suggestCommand("/maintenance server bw-1 on build for 2h in 10m reason New map"),
                clicks.getLast());
        clock.advance(Duration.ofSeconds(59));

        String confirm = ((ClickEvent.Payload.Text) clicks.getFirst().payload()).value();
        hears(confirm.substring("/maintenance ".length()), "bw-1 is now under maintenance.");

        MaintenanceEntry entry = proxy.module.service().book().entry(MaintenanceTarget.server("bw-1")).orElseThrow();
        assertEquals(clock.millis(), entry.startAt());
        assertEquals(clock.millis() + Duration.ofHours(2).toMillis(), entry.endAt());
        assertEquals("New map", entry.reason());
        assertEquals("build", entry.kind());
        hears(confirm.substring("/maintenance ".length()), "There is nothing to confirm.");
    }

    @Test
    void whoeverHasNoAccessIsToldInTheQuestionAndInTheAnswer() {
        TestPlayer alex = proxy.join("Alex", "bw-1", ADMIN);
        String hint = "You have no access during this maintenance yourself. [Give me access]";

        proxy.run(alex, "server bw-1 on");
        assertTrue(alex.heard().getLast().contains(hint));
        assertEquals(List.of(ClickEvent.runCommand("/maintenance add Alex")), clicks(alex.components.getLast()));
        proxy.run(alex, "confirm");
        assertTrue(alex.heard().stream().anyMatch(message -> message.contains(hint)));
        proxy.run(alex, "on in 1h");
        assertTrue(alex.heard().getLast().contains(hint));

        proxy.run(alex, "add Alex");
        proxy.run(alex, "server bw-2 on in 1h");
        assertFalse(alex.heard().stream().anyMatch(message -> message.contains(hint)));
        proxy.run(leon, "server survival on");
        assertFalse(leon.heard().stream().anyMatch(message -> message.contains(hint)));
    }

    @Test
    void theQuestionExpiresAndBelongsToWhoeverAsked() {
        TestPlayer alex = proxy.join("Alex", "lobby", ADMIN);
        say("on");
        proxy.run(alex, "confirm");
        assertTrue(alex.heard().getFirst().contains("nothing to confirm"));
        hears("confirm wrong", "nothing to confirm");
        clock.advance(Duration.ofSeconds(60));

        hears("confirm", "nothing to confirm");

        assertFalse(proxy.networkClosed());
    }

    @Test
    void confirmTheTimerAndTheConsoleSkipTheQuestion() {
        hears("on confirm", "The network is now under maintenance.");
        hears("server bw-1 on in 10m", "bw-1 goes under maintenance in 10 min (12:10).");
        proxy.run(null, "server bw-2 on");

        assertTrue(proxy.console.getLast().contains("bw-2 is now under maintenance."), proxy.console.toString());
        assertTrue(proxy.module.access().closed("bw-2"));
    }

    @Test
    void whatAlreadyRunsIsNotAskedAbout() {
        say("server bw-1 on confirm");
        say("on in 10m");

        hears("server bw-1 on", "bw-1 is already under maintenance. End it with /maintenance server bw-1 off first.");
        hears("on", "The network already has a maintenance planned for 12:10. Cancel it with /maintenance cancel");
    }

    @Test
    void everyActionHasItsAnswer() {
        hears("extend 30m", "The network is not under maintenance.");
        hears("off", "The network is not under maintenance.");
        hears("cancel", "The network has no planned maintenance.");
        say("group bedwars on for 1h confirm");
        hears("group bedwars extend 30m", "Group bedwars: new end of the maintenance: 13:30.");
        hears("group bedwars cancel", "Group bedwars is already under maintenance. /maintenance group bedwars off");
        hears("group bedwars off", "Group bedwars is open again.");
        say("on confirm");
        hears("extend 30m", "The network: the maintenance has no planned end.");
        hears("off", "The network is open again.");
        say("on in 1h");
        hears("cancel", "The network: the planned maintenance is cancelled.");
        say("on in 1h");
        hears("off", "The network: the planned maintenance is cancelled.");
        hears("on until 25:00", "25:00 is no time.");
        hears("", "/maintenance on [kind]");
    }

    @Test
    void aServerWhoseGroupIsClosedIsNotCalledOpen() {
        say("group bedwars on confirm");
        say("server bw-1 on confirm");

        hears("server bw-1 off", "bw-1: maintenance ended. It stays closed because of Group bedwars.");
        say("on confirm");
        hears("group bedwars off", "It stays closed because of The network.");
        hears("off", "The network is open again.");
    }

    @Test
    void statusListsActiveAndPlannedOnes() {
        hears("status", "No maintenance is active or planned.");
        say("server bw-1 on build for 90m confirm reason New map");
        say("on in 1d");
        proxy.module.service().setGroup("survival", true, "Reset").join();

        String status = say("status");

        assertTrue(status.contains("● bw-1 active · until 13:30, 1 h 30 min left · build · New map"), status);
        assertTrue(status.contains("● The network in 1 day (22 Dec, 12:00)"), status);
        assertTrue(status.contains("● Group survival active · new joins only"), status);
    }

    @Test
    void theAccessList() {
        TestPlayer steve = proxy.join("Steve", "lobby");
        hears("list", "Nobody is on the access list.");
        hears("add steve", "steve now has access: all maintenance.");
        hears("add Steve", "Steve already has access: all maintenance.");
        hears("add Alex group bedwars", "Alex now has access: Group bedwars.");
        assertEquals(Optional.of(steve.id), proxy.module.service().book().access().getFirst().player());
        assertEquals(Optional.empty(), proxy.module.service().book().access().getLast().player());

        String list = say("list");
        assertTrue(list.contains("Access during maintenance: 2"), list);
        assertTrue(list.contains("Alex · Group bedwars"), list);
        hears("remove Alex network", "Alex is not on the list: The network.");
        hears("remove Alex", "Alex no longer has access: all maintenance.");
        assertEquals(1, proxy.module.service().book().access().size());
    }

    @Test
    void aStorageThatIsDownIsToldAndChangesNothing() {
        proxy.documents.down = true;

        hears("on confirm", "The maintenance could not be saved.");

        assertFalse(proxy.networkClosed());
    }

    @Test
    void withOnlyTheServerModuleTheNetworkIsRefused() {
        proxy = proxy(new MaintenanceScope(false, true));
        leon = proxy.join("Leon", "lobby", ADMIN);

        hears("on confirm", "The module maintenance is off on this proxy.");
        hears("server bw-1 on confirm", "bw-1 is now under maintenance.");
    }

    @Test
    void theApiKeepsItsContract() {
        ProxyMaintenance service = proxy.module.service();
        assertTrue(service.setServer("BW-1", true, " ").join());
        assertFalse(service.setServer("bw-1", true, "x").join());
        assertTrue(service.setGroup("Bedwars", true, "y".repeat(80)).join());

        assertEquals(new MaintenanceState(false, Set.of("bw-1"), Set.of("bedwars")), service.state().join());
        assertEquals("API", proxy.transitions.getFirst().actor());
        assertEquals(64, proxy.transitions.getLast().actor().length());
        assertEquals(2, proxy.changes.size());
        assertThrows(IllegalArgumentException.class, () -> service.setServer("a b", true, "x"));

        assertTrue(service.setServer("bw-1", false, "x").join());
        assertFalse(service.setServer("bw-1", false, "x").join());
        List<AuditLog.Entry> audit = proxy.audit.latest("server:bw-1", 10).join();
        assertEquals(Set.of("on", "off"), Set.copyOf(audit.stream().map(AuditLog.Entry::details).toList()));
        assertTrue(audit.stream().allMatch(entry -> entry.action().equals("maintenance")));
    }

    @Test
    void anApiCallThatOpensEndsAStaffMaintenanceButKeepsAPlan() {
        ProxyMaintenance service = proxy.module.service();
        say("server bw-1 on confirm");
        say("server bw-2 on in 1h");

        assertTrue(service.setServer("bw-1", false, "Reset").join());
        assertFalse(service.setServer("bw-2", false, "Reset").join());

        assertFalse(proxy.module.access().closed("bw-1"));
        assertTrue(service.book().entry(MaintenanceTarget.server("bw-2")).isPresent());
    }

    @Test
    void theApiNamesTheModuleThatIsOff() {
        ProxyMaintenance service = proxy(new MaintenanceScope(false, false)).module.service();

        assertEquals("network maintenance is off on this proxy (modules.maintenance)",
                assertThrows(CompletionException.class, () -> service.setNetwork(true, "x").join()).getCause()
                        .getMessage());
        assertEquals("server maintenance is off on this proxy (modules.server-maintenance)",
                assertThrows(CompletionException.class, () -> service.setGroup("x", true, "x").join()).getCause()
                        .getMessage());
    }
}
