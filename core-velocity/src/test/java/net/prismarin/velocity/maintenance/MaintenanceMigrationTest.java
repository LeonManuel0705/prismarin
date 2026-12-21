package net.prismarin.velocity.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.prismarin.shared.messaging.LocalMessageBus;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceMigrationTest {

    private static final String LEGACY = "[\"server:bw-1\",\"group:survival\"]";

    @TempDir
    Path folder;

    private final TestClock clock = new TestClock();
    private final LocalMessageBus bus = new LocalMessageBus("test");
    private JsonFileDocumentStore shared;

    @BeforeEach
    void setUp() {
        shared = new JsonFileDocumentStore(folder.resolve("data"));
    }

    private TestProxy proxy(String name, boolean enabled) {
        return proxy(name, enabled, TestProxy.BOTH);
    }

    private TestProxy proxy(String name, boolean enabled, MaintenanceScope scope) {
        try {
            Files.createDirectories(folder.resolve(name));
            Files.writeString(file(name), "maintenance:\n  enabled: " + enabled + "\nmax-players: 50\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new TestProxy(folder.resolve(name), new TestDocuments(shared), bus, clock, scope);
    }

    private Path file(String name) {
        return folder.resolve(name).resolve("proxy.yml");
    }

    private boolean keyKept(String name) throws IOException {
        return Files.readString(file(name)).contains("enabled:");
    }

    @Test
    void onWinsWhateverProxyStartsFirst() throws IOException {
        TestProxy off = proxy("a", false).start();
        assertFalse(off.module.access().networkClosed());

        TestProxy on = proxy("b", true).start();

        assertTrue(on.module.access().networkClosed());
        assertTrue(off.module.access().networkClosed());
        assertFalse(keyKept("a"));
        assertFalse(keyKept("b"));
        assertTrue(Files.readString(file("b")).contains("max-players: 50"));
        assertEquals(List.of(), off.transitions);
        assertEquals(List.of(), on.transitions);
        assertTrue(off.warned("changed without a start or an end this proxy heard of: network is closed"));
        assertEquals(List.of(true), off.changes.stream().map(change -> change.state().network()).toList());
    }

    @Test
    void theNetworkClosedOn11OnlyKeepsStoppingNewJoins() {
        TestProxy proxy = proxy("a", true).start();
        TestPlayer player = proxy.join("Steve", "survival");

        TestProxy.seconds(clock, 120, proxy);

        assertNull(player.disconnected);
        assertEquals(List.of(), player.heard());
        assertTrue(proxy.module.access().networkClosedFor(player.player).isPresent());
    }

    @Test
    void aProxyUpdatedAfterTheFirstSwitchOn12CannotCloseTheNetworkAgain() throws IOException {
        TestProxy first = proxy("a", true).start();
        first.run(null, "off");
        assertFalse(first.module.access().networkClosed());

        TestProxy late = proxy("b", true).start();

        assertFalse(late.module.access().networkClosed());
        assertFalse(first.module.access().networkClosed());
        assertFalse(keyKept("b"));
        assertTrue(late.warned("Ignoring maintenance.enabled: true in proxy.yml"));
        assertTrue(late.warned("It is open now, see /maintenance status"));
    }

    @Test
    void anOffOnAnOpenNetworkAlsoCountsAsTheFirstSwitch() {
        proxy("a", false).start().run(null, "off");

        assertFalse(proxy("b", true).start().module.access().networkClosed());
    }

    @Test
    void aCrashBetweenBothWritesChangesNothingOnTheNextStart() throws IOException {
        proxy("a", true).start();
        String state = shared.find("maintenance", "state").orElseThrow();
        proxy("a", true);
        assertTrue(keyKept("a"));

        TestProxy again = new TestProxy(folder.resolve("a"), new TestDocuments(shared), bus, clock).start();

        assertTrue(again.module.access().networkClosed());
        assertFalse(keyKept("a"));
        assertEquals(state, shared.find("maintenance", "state").orElseThrow());
    }

    @Test
    void theKeyStaysUntilTheSharedStateIsWritten() throws IOException {
        TestProxy proxy = proxy("a", true);
        proxy.documents.failWrites = true;
        proxy.start();

        assertTrue(keyKept("a"));
        assertTrue(proxy.module.access().networkClosed());

        proxy.documents.failWrites = false;
        TestProxy.seconds(clock, 30, proxy);

        assertFalse(keyKept("a"));
        assertTrue(proxy.module.access().networkClosed());
        assertTrue(shared.find("maintenance", "state").isPresent());
    }

    @Test
    void theServersOf11AreTakenOverOnceAndTheirDocumentIsLeftAlone() {
        shared.save("maintenance", "targets", LEGACY);
        TestProxy proxy = proxy("a", false).start();
        TestPlayer player = proxy.join("Steve", "bw-1");

        assertEquals(Set.of("bw-1"), proxy.module.service().current().servers());
        assertEquals(Set.of("survival"), proxy.module.service().current().groups());
        TestProxy.seconds(clock, 120, proxy);
        assertEquals("bw-1", player.on());
        assertNull(player.disconnected);

        proxy.run(null, "server bw-1 off");
        TestProxy late = proxy("b", false).start();

        assertEquals(Set.of(), late.module.service().current().servers());
        assertEquals(LEGACY, shared.find("maintenance", "targets").orElseThrow());
    }

    @Test
    void anUnreadableDocumentOf11IsSkippedAndTriedAgain() {
        shared.save("maintenance", "targets", "{\"broken\":true}");
        TestProxy first = proxy("a", false).start();
        assertEquals(Set.of(), first.module.service().current().servers());

        shared.save("maintenance", "targets", LEGACY);

        assertEquals(Set.of("bw-1"), proxy("b", false).start().module.service().current().servers());
    }

    @Test
    void onlyActiveModulesMigrate() throws IOException {
        shared.save("maintenance", "targets", LEGACY);
        TestProxy servers = proxy("a", true, new MaintenanceScope(false, true)).start();

        assertTrue(keyKept("a"));
        assertEquals(Set.of("bw-1"), servers.module.service().current().servers());

        TestProxy network = proxy("b", true, new MaintenanceScope(true, false)).start();

        assertTrue(network.module.access().networkClosed());
        assertEquals(Set.of(), network.module.service().current().servers());
        assertFalse(servers.module.service().current().network());
    }

    @Test
    void aFreshNetworkWritesNothing() {
        TestProxy proxy = new TestProxy(folder.resolve("fresh"), new TestDocuments(shared), bus, clock).start();

        assertFalse(proxy.module.access().networkClosed());
        assertTrue(shared.find("maintenance", "state").isEmpty());
    }
}
