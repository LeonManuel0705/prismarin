// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.PluginDescription;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.compat.FakeCommandManager.Outcome;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ProxyCommandsTest {

    private final Object prismarin = new Object();
    private final Object libertyBans = new Object();
    private final Object velocity = new Object();
    private final FakeCommandManager manager = new FakeCommandManager();
    private final SimpleCommand command = invocation -> {
    };
    private BackendCommands backends;
    private ProxyCommands commands;

    @BeforeEach
    void setUp() {
        backends = new BackendCommands(new ModerationChannel(new VanishRegistry(), new PlayerLocaleRegistry()),
                () -> 0L);
        commands = commands(manager, CompatibilitySettings.DEFAULT);
    }

    @Test
    void freeNamesAreRegisteredForPrismarin() {
        assertEquals(List.of("hub", "lobby"), commands.register(List.of("hub", "Lobby"), command));

        assertTrue(commands.ours("hub"));
        assertTrue(commands.ours("lobby"));
        assertSame(prismarin, manager.getCommandMeta("lobby").getPlugin());
        assertEquals(Map.of(), commands.skipped());
    }

    @Test
    void aNameAnotherPluginOwnsIsLeftToItAndTheNextFreeNameBecomesTheMainCommand() {
        manager.take(libertyBans, "ban", "history");

        assertEquals(List.of(), commands.register(List.of("ban"), command));
        assertEquals(List.of("hist"), commands.register(List.of("history", "hist"), command));

        assertSame(libertyBans, manager.getCommandMeta("ban").getPlugin());
        assertFalse(commands.ours("history"));
        assertEquals(Map.of("ban", "LibertyBans", "history", "LibertyBans"), commands.skipped());
    }

    @Test
    void aModuleSetToKeepTakesItsNamesBackFromAnotherPlugin() {
        manager.take(libertyBans, "ban", "history", "party");
        ProxyCommands keep = commands(manager, new CompatibilitySettings(Map.of(ProxyModules.PUNISHMENTS,
                CompatibilityMode.KEEP, ProxyModules.PARTY, CompatibilityMode.KEEP), true, List.of()));

        assertEquals(List.of("ban"), keep.register(ProxyModules.PUNISHMENTS, List.of("ban"), command));
        assertEquals(List.of(), keep.register(ProxyModules.REPORTS, List.of("history"), command));
        assertEquals(List.of("party"), keep.registerYielding(ProxyModules.PARTY, List.of("party"), command));

        assertSame(prismarin, manager.getCommandMeta("ban").getPlugin());
        assertSame(prismarin, manager.getCommandMeta("party").getPlugin());
        assertSame(libertyBans, manager.getCommandMeta("history").getPlugin());
        assertEquals(Map.of("ban", "LibertyBans", "party", "LibertyBans"), keep.takenBack());
        assertEquals(Map.of("history", "LibertyBans"), keep.skipped());
        assertEquals(Set.of(), keep.yielding());
    }

    @Test
    void autoDetectOffTakesTheNamesBackLikeKeep() {
        manager.take(libertyBans, "ban", "party");
        ProxyCommands noDetection = commands(manager, new CompatibilitySettings(Map.of(), false, List.of()));

        assertEquals(List.of("ban"), noDetection.register(ProxyModules.PUNISHMENTS, List.of("ban"), command));
        assertEquals(List.of("party"), noDetection.registerYielding(ProxyModules.PARTY, List.of("party"), command));

        assertSame(prismarin, manager.getCommandMeta("ban").getPlugin());
        assertEquals(Map.of("ban", "LibertyBans", "party", "LibertyBans"), noDetection.takenBackUndetected());
        assertEquals(Map.of(), noDetection.takenBack());
    }

    @Test
    void aModuleOnAutoLeavesItsNamesToAnotherPlugin() {
        manager.take(libertyBans, "ban");

        assertEquals(List.of(), commands.register(ProxyModules.PUNISHMENTS, List.of("ban"), command));

        assertSame(libertyBans, manager.getCommandMeta("ban").getPlugin());
        assertEquals(Map.of(), commands.takenBack());
        assertEquals(Map.of("ban", "LibertyBans"), commands.skipped());
    }

    @Test
    void aCommandRegisteredWithoutPluginStillBelongsToSomebodyElse() {
        manager.take(null, "queue", "leavequeue");

        assertEquals(List.of(), commands.register(List.of("queue"), command));
        assertEquals(Map.of("queue", ProxyCommands.UNKNOWN_OWNER), commands.skipped());
    }

    @Test
    void velocitysOwnSendIsReplacedButASendOfAnotherPluginOrWithoutPluginIsLeftAlone() {
        manager.take(velocity, "send");
        manager.take(velocity, "callback");

        assertEquals(List.of("send"), commands.register(List.of("send"), command));
        assertTrue(commands.ours("send"));
        assertEquals(List.of(), commands.register(List.of("callback"), command));
        assertEquals(Map.of("callback", "Velocity"), commands.skipped());

        FakeCommandManager other = new FakeCommandManager();
        other.take(libertyBans, "send");
        assertEquals(List.of(), commands(other, CompatibilitySettings.DEFAULT).register(List.of("send"), command));

        FakeCommandManager unnamed = new FakeCommandManager();
        unnamed.take(null, "send");
        ProxyCommands third = commands(unnamed, CompatibilitySettings.DEFAULT);
        assertEquals(List.of(), third.register(List.of("send"), command));
        assertEquals(Map.of("send", ProxyCommands.UNKNOWN_OWNER), third.skipped());
    }

    @Test
    void clicksRunPrismarinsOwnNameOrNothing() {
        manager.take(libertyBans, "friend", "check");
        commands.register(List.of("friend", "friends", "f"), command);
        commands.register(List.of("check"), command);
        commands.register(List.of("goto"), command);

        assertEquals(Optional.of("/friends accept Alex"), commands.route(null, "/friend accept Alex"));
        assertEquals(Optional.of("/goto Alex"), commands.route(null, "/goto Alex"));
        assertEquals(Optional.empty(), commands.route(null, "/check Alex"));
        assertEquals(Optional.empty(), commands.route(null, "/unknown"));
        assertEquals("/friends", commands.label(List.of("friend", "friends", "f")));
        assertFalse(commands.runs(null, "check"));
    }

    @Test
    void whereABackendPluginOwnsTheNameTheCommandIsUnknownWithAndWithoutArguments() {
        Recorder recorder = new Recorder();
        commands.registerYielding(ProxyModules.PRIVATE_MESSAGES, List.of("msg", "tell"), recorder);
        backends.report("survival", CommandReports.report(UUID.randomUUID(), List.of("msg")));
        Player onSurvival = player("survival");

        assertEquals(Outcome.FORWARDED, manager.run(onSurvival, "msg"));
        assertEquals(Outcome.FORWARDED, manager.run(onSurvival, "msg Bob hi"));
        assertFalse(manager.hasCommand("msg", onSurvival));
        assertEquals(Optional.empty(), manager.complete(onSurvival, "msg b"));
        assertEquals(List.of(), recorder.calls);

        assertEquals(Outcome.EXECUTED, manager.run(onSurvival, "tell Bob hi"));
        assertTrue(manager.hasCommand("tell", onSurvival));
        assertEquals(List.of("tell [Bob, hi]"), recorder.calls);
    }

    @Test
    void everywhereElseTheYieldingCommandKeepsArgumentsPermissionsSuggestionsAndTheConsole() {
        Recorder recorder = new Recorder();
        commands.registerYielding(ProxyModules.PRIVATE_MESSAGES, List.of("msg"), recorder);
        backends.report("survival", CommandReports.report(UUID.randomUUID(), List.of("msg")));
        Player inLobby = player("lobby");
        CommandSource console = mock(CommandSource.class);

        assertEquals(Outcome.EXECUTED, manager.run(inLobby, "msg"));
        assertEquals(Outcome.EXECUTED, manager.run(inLobby, "msg Bob  hi"));
        assertEquals(Outcome.EXECUTED, manager.run(console, "msg Bob hi"));
        assertEquals(Outcome.EXECUTED, manager.run(player(null), "msg Bob hi"));
        assertEquals(List.of("msg []", "msg [Bob, , hi]", "msg [Bob, hi]", "msg [Bob, hi]"), recorder.calls);
        assertEquals(Outcome.SYNTAX_ERROR, manager.run(inLobby, "msg secret hi"));
        assertTrue(manager.hasCommand("msg", inLobby));

        assertEquals(Optional.of(List.of("alex", "anna")), manager.complete(inLobby, "msg a").map(this::sorted));
        assertEquals(Optional.of(List.of("alex", "anna", "bob")), manager.complete(inLobby, "msg ").map(this::sorted));
        assertEquals(Optional.of(List.of("bob")), manager.complete(inLobby, "msg alex b"));
        assertEquals(Optional.of(List.of()), manager.complete(inLobby, "msg secret b"));
    }

    @Test
    void aYieldingCommandKeepsItsOwnPermissionCheck() {
        SimpleCommand guarded = new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
            }

            @Override
            public boolean hasPermission(Invocation invocation) {
                return false;
            }
        };
        commands.registerYielding(ProxyModules.PRIVATE_MESSAGES, List.of("socialspy"), guarded);

        assertEquals(Outcome.FORWARDED, manager.run(player("lobby"), "socialspy"));
        assertEquals(Outcome.SYNTAX_ERROR, manager.run(player("lobby"), "socialspy on"));
    }

    @Test
    void aSocialCommandStepsBackOnlyOnServersWhereAnotherPluginOwnsIt() {
        List<String> names = commands.registerYielding(ProxyModules.FRIENDS, List.of("friend", "friends", "f"),
                command);
        assertEquals(List.of("friend", "friends", "f"), names);
        assertEquals(Set.of("friend", "friends", "f"), backends.watched());
        backends.report("factions", CommandReports.report(UUID.randomUUID(), List.of("f", "warp")));

        Player onFactions = player("factions");
        assertFalse(manager.hasCommand("f", onFactions));
        assertEquals(Outcome.FORWARDED, manager.run(onFactions, "f claim"));
        assertEquals(Outcome.EXECUTED, manager.run(onFactions, "friend list"));
        assertEquals(Outcome.EXECUTED, manager.run(player("lobby"), "f list"));
        assertTrue(commands.ours("f"));
        assertTrue(commands.yields(onFactions, "f"));
        assertFalse(commands.yields(mock(CommandSource.class), "f"));
        assertEquals(Optional.of("/friend list"), commands.route(onFactions, "/f list"));
    }

    @Test
    void aCommandThatIsNotYieldingNeverStepsBackPerServer() {
        commands.register(List.of("goto"), command);
        backends.report("factions", CommandReports.report(UUID.randomUUID(), List.of("goto")));

        assertEquals(Outcome.EXECUTED, manager.run(player("factions"), "goto Alex"));
        assertTrue(manager.hasCommand("goto", player("factions")));
        assertFalse(commands.yields(player("factions"), "goto"));
    }

    @Test
    void onlyModulesThatAnUpdateFrom11KeepsMayYield() {
        assertThrows(IllegalArgumentException.class, () -> commands.registerYielding(ProxyModules.REPORTS,
                List.of("report"), command));
        assertFalse(commands.ours("report"));
    }

    @Test
    void keepAndAutoDetectOffAlsoKeepTheCommandOnEveryServer() {
        ProxyCommands keep = commands(manager, new CompatibilitySettings(Map.of(ProxyModules.PARTY,
                CompatibilityMode.KEEP), true, List.of()));
        keep.registerYielding(ProxyModules.PARTY, List.of("party", "p"), command);
        keep.registerYielding(ProxyModules.FRIENDS, List.of("friend", "f"), command);
        FakeCommandManager other = new FakeCommandManager();
        ProxyCommands noDetection = commands(other, new CompatibilitySettings(Map.of(), false, List.of()));
        noDetection.registerYielding(ProxyModules.PRIVATE_MESSAGES, List.of("msg"), command);

        assertEquals(Set.of("friend", "f"), keep.yielding());
        assertEquals(Set.of(), noDetection.yielding());
        backends.report("plots", CommandReports.report(UUID.randomUUID(), List.of("p", "f", "msg")));
        assertEquals(Outcome.EXECUTED, manager.run(player("plots"), "p h"));
        assertEquals(Outcome.FORWARDED, manager.run(player("plots"), "f claim"));
        assertEquals(Outcome.EXECUTED, other.run(player("plots"), "msg Bob hi"));
    }

    private List<String> sorted(List<String> values) {
        return values.stream().sorted().toList();
    }

    private ProxyCommands commands(FakeCommandManager target, CompatibilitySettings settings) {
        Map<Object, PluginContainer> containers = Map.of(prismarin, container("prismarin-core", "PRISMARIN"),
                libertyBans, container("libertybans", "LibertyBans"), velocity, container("velocity", "Velocity"));
        return new ProxyCommands(target, prismarin, owner -> Optional.ofNullable(containers.get(owner)), backends,
                settings, NOPLogger.NOP_LOGGER);
    }

    private static PluginContainer container(String id, String name) {
        PluginDescription description = new PluginDescription() {
            @Override
            public String getId() {
                return id;
            }

            @Override
            public Optional<String> getName() {
                return Optional.of(name);
            }
        };
        PluginContainer container = mock(PluginContainer.class);
        when(container.getDescription()).thenReturn(description);
        return container;
    }

    private static Player player(String server) {
        Player player = mock(Player.class);
        if (server == null) {
            when(player.getCurrentServer()).thenReturn(Optional.empty());
            return player;
        }
        ServerConnection connection = mock(ServerConnection.class);
        when(connection.getServerInfo()).thenReturn(new ServerInfo(server, InetSocketAddress.createUnresolved("localhost", 25566)));
        when(player.getCurrentServer()).thenReturn(Optional.of(connection));
        return player;
    }

    private static final class Recorder implements SimpleCommand {

        private final List<String> calls = new ArrayList<>();

        @Override
        public void execute(Invocation invocation) {
            calls.add(invocation.alias() + " " + Arrays.toString(invocation.arguments()));
        }

        @Override
        public boolean hasPermission(Invocation invocation) {
            return !Arrays.asList(invocation.arguments()).contains("secret");
        }

        @Override
        public CompletableFuture<List<String>> suggestAsync(Invocation invocation) {
            String[] arguments = invocation.arguments();
            String typed = arguments.length == 0 ? "" : arguments[arguments.length - 1];
            return CompletableFuture.completedFuture(List.of("alex", "anna", "bob").stream()
                    .filter(name -> name.startsWith(typed))
                    .toList());
        }
    }
}
