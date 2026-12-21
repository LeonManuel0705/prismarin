package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class CommandLabelsTest {

    private final Map<String, Command> known = new HashMap<>();

    @Test
    void removingACommandGivesTheLabelBackToThePluginItHid() {
        Command own = register(new Owned("PrismarinCore", "fly"));
        Command other = register(new Owned("Essentials", "fly", "efly"));

        Map<String, String> restored = CommandLabels.release(known, own, CommandLabels::prismarin);

        assertEquals(Map.of("fly", "Essentials"), restored);
        assertSame(other, known.get("fly"));
        assertFalse(known.containsKey("prismarincore:fly"));
        assertSame(other, known.get("essentials:fly"));
    }

    @Test
    void removingACommandWithoutRivalOnlyFreesItsLabels() {
        Command own = register(new Owned("PrismarinCore", "joinme"));

        assertTrue(CommandLabels.release(known, own, CommandLabels::prismarin).isEmpty());
        assertTrue(known.isEmpty());
    }

    @Test
    void unregisterWorksOnTheServerCommandMap() {
        Command own = register(new Owned("PrismarinCore", "home", "h"));
        Command other = register(new Owned("HuskHomes", "home"));
        CommandMap map = mock(CommandMap.class);
        when(map.getKnownCommands()).thenReturn(known);

        assertTrue(CommandLabels.registered(map, own));
        assertEquals(Map.of("home", "HuskHomes"), CommandLabels.unregister(map, own));
        assertFalse(CommandLabels.registered(map, own));
        assertSame(other, known.get("home"));
        assertFalse(known.containsKey("h"));
    }

    @Test
    void anotherPluginsCommandNameTakesTheLabel() {
        Command own = register(new Owned("PrismarinCore", "vanish", "v"));
        Command other = register(new Owned("SuperVanish", "sv", "supervanish", "v", "vanish"));

        List<LabelClaim> claims = settle(command -> false);

        assertSame(other, known.get("vanish"));
        assertSame(other, known.get("v"));
        assertSame(own, known.get("prismarincore:vanish"));
        assertEquals(List.of(
                new LabelClaim("v", "SuperVanish", "vanish", "prismarincore:v", false),
                new LabelClaim("vanish", "SuperVanish", "vanish", "prismarincore:vanish", false)), sorted(claims));
    }

    @Test
    void aliasesThatFailedToRegisterStillCount() {
        register(new Owned("PrismarinCore", "hat"));
        Command other = register(new Owned("Cosmetic", "headwear", "hat"));

        assertFalse(other.getAliases().contains("hat"));
        settle(command -> false);

        assertSame(other, known.get("hat"));
    }

    @Test
    void keptLabelsStayButAreReported() {
        Command own = register(new Owned("PrismarinCore", "spawn"));
        register(new Owned("EssentialsSpawn", "spawn"));

        List<LabelClaim> claims = settle(command -> true);

        assertSame(own, known.get("spawn"));
        assertEquals(List.of(new LabelClaim("spawn", "EssentialsSpawn", "spawn", "prismarincore:spawn", true)), claims);
    }

    @Test
    void builtInCommandsAreNoRivals() {
        Command vanilla = new Builtin("list");
        known.put("minecraft:list", vanilla);
        known.put("list", vanilla);
        Command own = register(new Owned("PrismarinCore", "list"));

        assertTrue(settle(command -> false).isEmpty());
        assertSame(own, known.get("list"));
    }

    @Test
    void prismarinPluginsAreNoRivalsOfEachOther() {
        Command own = register(new Owned("PrismarinCore", "spawn"));
        register(new Owned("PrismarinLobby", "lobby", "spawn"));

        assertTrue(settle(command -> false).isEmpty());
        assertSame(own, known.get("spawn"));
    }

    @Test
    void aNameBeatsAnAliasAndTiesGoByPluginName() {
        register(new Owned("PrismarinCore", "warp"));
        register(new Owned("Alpha", "travel", "warp"));
        Command beta = register(new Owned("Beta", "warp"));
        register(new Owned("Zeta", "warp"));

        settle(command -> false);

        assertSame(beta, known.get("warp"));
    }

    @Test
    void lobbyCommandsFallBackToTheLobbyNamespace() {
        register(new Owned("PrismarinLobby", "parkour"));
        register(new Owned("Parkour", "parkour"));

        assertEquals(List.of(new LabelClaim("parkour", "Parkour", "parkour", "prismarinlobby:parkour", false)),
                settle(command -> false));
    }

    @Test
    void clickableCommandsUseTheCoreNamespace() {
        assertEquals("/prismarincore:stats Leon", CommandLabels.core("stats Leon"));
    }

    private List<LabelClaim> settle(Predicate<Command> keep) {
        return CommandLabels.settle(known, CommandLabels::prismarin, keep);
    }

    private static List<LabelClaim> sorted(List<LabelClaim> claims) {
        List<LabelClaim> copy = new ArrayList<>(claims);
        copy.sort((first, second) -> first.label().compareTo(second.label()));
        return copy;
    }

    private Command register(Owned command) {
        String prefix = command.getPlugin().getName().toLowerCase(Locale.ROOT);
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean registered = register(name, command, false, prefix);
        Iterator<String> aliases = command.getAliases().iterator();
        while (aliases.hasNext()) {
            if (!register(aliases.next(), command, true, prefix)) {
                aliases.remove();
            }
        }
        if (!registered) {
            command.setLabel(prefix + ":" + name);
        }
        return command;
    }

    private boolean register(String label, Command command, boolean alias, String prefix) {
        known.put(prefix + ":" + label, command);
        Command conflict = known.get(label);
        boolean locked = conflict != null && !conflict.canBeOverriden();
        if (locked && (alias || conflict.getLabel().equals(label))) {
            return false;
        }
        if (!alias) {
            command.setLabel(label);
        }
        known.put(label, command);
        return true;
    }

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }

    private static final class Owned extends Command implements PluginIdentifiableCommand {

        private final Plugin plugin;

        Owned(String plugin, String name, String... aliases) {
            super(name, "", "/" + name, new ArrayList<>(List.of(aliases)));
            this.plugin = plugin(plugin);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }

        @Override
        public Plugin getPlugin() {
            return plugin;
        }
    }

    private static final class Builtin extends Command {

        Builtin(String name) {
            super(name);
        }

        @Override
        public boolean canBeOverriden() {
            return true;
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }
    }
}
