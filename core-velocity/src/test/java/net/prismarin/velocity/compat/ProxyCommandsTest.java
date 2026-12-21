package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class ProxyCommandsTest {

    private final Object prismarin = new Object();
    private final Object libertyBans = new Object();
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
    void aCommandRegisteredWithoutPluginStillBelongsToSomebodyElse() {
        manager.take(null, "queue", "leavequeue");

        assertEquals(List.of(), commands.register(List.of("queue"), command));
        assertEquals(Map.of("queue", ProxyCommands.UNKNOWN_OWNER), commands.skipped());
    }

    @Test
    void velocityBuiltInCommandsKeepTodaysBehaviourButAnotherPluginsSendIsLeftAlone() {
        manager.take(null, "send");

        assertEquals(List.of("send"), commands.register(List.of("send"), command));
        assertTrue(commands.ours("send"));

        FakeCommandManager other = new FakeCommandManager();
        other.take(libertyBans, "send");
        ProxyCommands second = commands(other, CompatibilitySettings.DEFAULT);
        assertEquals(List.of(), second.register(List.of("send"), command));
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
    void aSocialCommandStepsBackOnlyOnServersWhereAnotherPluginOwnsIt() {
        List<String> names = commands.registerYielding(ProxyModules.FRIENDS, List.of("friend", "friends", "f"),
                command);
        assertEquals(List.of("friend", "friends", "f"), names);
        assertEquals(Set.of("friend", "friends", "f"), backends.watched());
        backends.report("factions", CommandReports.report(UUID.randomUUID(), List.of("f", "warp")));

        Player onFactions = player("factions");
        Player inLobby = player("lobby");
        SimpleCommand registered = (SimpleCommand) manager.command("f");

        assertFalse(registered.hasPermission(invocation(onFactions, "f")));
        assertTrue(registered.hasPermission(invocation(onFactions, "friend")));
        assertTrue(registered.hasPermission(invocation(inLobby, "f")));
        assertTrue(registered.hasPermission(invocation(player(null), "f")));
        assertTrue(registered.hasPermission(invocation(mock(CommandSource.class), "f")));
        assertEquals(Optional.of("/friend list"), commands.route(onFactions, "/f list"));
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

        assertFalse(((SimpleCommand) manager.command("socialspy")).hasPermission(invocation(player("lobby"),
                "socialspy")));
    }

    @Test
    void aCommandThatIsNotYieldingNeverStepsBackPerServer() {
        commands.register(List.of("goto"), command);
        backends.report("factions", CommandReports.report(UUID.randomUUID(), List.of("goto")));

        assertTrue(((SimpleCommand) manager.command("goto")).hasPermission(invocation(player("factions"), "goto")));
        assertFalse(commands.yields(player("factions"), "goto"));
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
        assertTrue(((SimpleCommand) manager.command("p")).hasPermission(invocation(player("plots"), "p")));
        assertFalse(((SimpleCommand) manager.command("f")).hasPermission(invocation(player("plots"), "f")));
        assertTrue(((SimpleCommand) other.command("msg")).hasPermission(invocation(player("plots"), "msg")));
    }

    private ProxyCommands commands(FakeCommandManager target, CompatibilitySettings settings) {
        return new ProxyCommands(target, prismarin, owner -> owner == libertyBans ? "LibertyBans" : "Other",
                backends, settings, NOPLogger.NOP_LOGGER);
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

    private static SimpleCommand.Invocation invocation(CommandSource source, String alias) {
        SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
        when(invocation.source()).thenReturn(source);
        when(invocation.alias()).thenReturn(alias);
        when(invocation.arguments()).thenReturn(new String[0]);
        return invocation;
    }
}
