// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.core.compat.LabelClaim.Outcome;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class CommandLabelsTest {

    private final Set<String> refused = new HashSet<>();
    private final Map<String, Command> known = new HashMap<>() {
        @Override
        public Command put(String key, Command value) {
            return refused.contains(key) ? get(key) : super.put(key, value);
        }
    };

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
                new LabelClaim("v", "SuperVanish", "vanish", "prismarincore:v", Outcome.LEFT),
                new LabelClaim("vanish", "SuperVanish", "vanish", "prismarincore:vanish", Outcome.LEFT)), sorted(claims));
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
        assertEquals(List.of(new LabelClaim("spawn", "EssentialsSpawn", "spawn", "prismarincore:spawn", Outcome.KEPT)),
                claims);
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

        assertEquals(List.of(new LabelClaim("parkour", "Parkour", "parkour", "prismarinlobby:parkour", Outcome.LEFT)),
                settle(command -> false));
    }

    @Test
    void keptCommandsTakeBackANameAPluginRegisteredFirst() {
        Command other = register(new Owned("EazyNick", "nick"));
        Command own = register(new Owned("PrismarinCore", "nick"));
        assertSame(other, known.get("nick"));

        List<LabelClaim> claims = settle(command -> true);

        assertSame(own, known.get("nick"));
        assertSame(other, known.get("eazynick:nick"));
        assertEquals(List.of(new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.TAKEN_BACK)),
                claims);
        assertEquals(List.of(new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.KEPT)),
                settle(command -> true));
    }

    @Test
    void keptCommandsTakeBackAliasesThatFailedToRegister() {
        Command other = register(new Owned("SuperVanish", "sv", "v"));
        Command own = register(new Owned("PrismarinCore", "vanish", "v"));
        assertSame(other, known.get("v"));

        List<LabelClaim> claims = settle(command -> true);

        assertSame(own, known.get("v"));
        assertSame(own, known.get("vanish"));
        assertEquals(List.of(new LabelClaim("v", "SuperVanish", "vanish", "prismarincore:v", Outcome.TAKEN_BACK)),
                claims);
    }

    @Test
    void autoCommandsLeaveANameAnotherPluginAlreadyHolds() {
        Command other = register(new Owned("EazyNick", "nick"));
        register(new Owned("PrismarinCore", "nick"));

        assertTrue(settle(command -> false).isEmpty());
        assertSame(other, known.get("nick"));
    }

    @Test
    void aNameThatCannotBeTakenBackIsReportedAsNotKeptByTheCheck() {
        Command other = register(new Owned("EazyNick", "nick"));
        register(new Owned("PrismarinCore", "nick"));
        refused.add("nick");

        List<LabelClaim> claims = check(settle(command -> true));

        assertSame(other, known.get("nick"));
        assertEquals(List.of(new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.NOT_KEPT)),
                claims);
        assertFalse(claims.getFirst().kept());
    }

    @Test
    void theCheckLooksAtWhoHoldsTheNameAfterTheFact() {
        Command other = register(new Owned("EazyNick", "nick"));
        Command own = register(new Owned("PrismarinCore", "nick"));
        LabelClaim taken = new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.TAKEN_BACK);
        assertEquals(List.of(taken), settle(command -> true));

        known.put("nick", other);
        List<LabelClaim> overridden = check(List.of(taken));

        assertEquals(List.of(taken.with(Outcome.NOT_KEPT, "EazyNick")), overridden);
        assertEquals(List.of(taken), settle(command -> true));
        assertSame(own, known.get("nick"));
        assertEquals(List.of(taken), check(overridden));
    }

    @Test
    void theCheckLeavesNamesLeftToAnotherPluginAlone() {
        register(new Owned("PrismarinCore", "vanish"));
        register(new Owned("SuperVanish", "vanish"));
        List<LabelClaim> claims = settle(command -> false);

        assertEquals(claims, check(claims));
    }

    @Test
    void textsNameTheLabelThatStillReachesPrismarin() {
        UnaryOperator<String> route = CommandLabels.router(Map.of("setspawn", "prismarinlobby:setspawn",
                "warp", "prismarincore:warp"));

        assertEquals("Tip: set a spawn with <color:#22D3EE>/prismarinlobby:setspawn</color> as well.",
                route.apply("Tip: set a spawn with <color:#22D3EE>/setspawn</color> as well."));
        assertEquals("/prismarincore:warp edit spawn, /warps, /prismarinlobby:setspawn [clear] or /SetSpawnX",
                route.apply("/warp edit spawn, /warps, /SetSpawn [clear] or /SetSpawnX"));
        assertEquals("example.org/setspawn, /essentials:setspawn, </warp>, /setspawn:x",
                route.apply("example.org/setspawn, /essentials:setspawn, </warp>, /setspawn:x"));
        assertEquals("&b/prismarinlobby:setspawn, \u00a7b/prismarinlobby:setspawn, &#22D3EE/prismarincore:warp",
                route.apply("&b/setspawn, \u00a7b/setspawn, &#22D3EE/warp"));
        assertEquals("&b&l/prismarincore:warp, &l&#22d3ee/prismarincore:warp",
                route.apply("&b&l/warp, &l&#22d3ee/warp"));
        assertEquals("<click:run_command:/prismarincore:warp>go</click>"
                        + " <click:suggest_command:/prismarinlobby:setspawn>set</click>",
                route.apply("<click:run_command:/warp>go</click> <click:suggest_command:/setspawn>set</click>"));
        String loose = "Q&A/warp, https://example.org/&b/warp, https://example.org/run_command:/warp";
        assertEquals(loose, route.apply(loose));
        String untouched = "/setspawn";
        assertSame(untouched, CommandLabels.router(Map.of()).apply(untouched));
    }

    @Test
    void keptCommandsLeaveMinecraftCommandsAlone() {
        Command vanilla = new Builtin("list");
        known.put("minecraft:list", vanilla);
        known.put("prismarincore:list", new Owned("PrismarinCore", "list"));
        known.put("list", vanilla);

        assertTrue(settle(command -> true).isEmpty());
        assertSame(vanilla, known.get("list"));
    }

    @Test
    void aFreedNameNobodyElseRegisteredGoesBackToMinecraft() {
        Command vanilla = new Builtin("list");
        known.put("minecraft:list", vanilla);
        known.put("list", vanilla);
        Command own = register(new Owned("PrismarinCore", "list"));
        assertSame(own, known.get("list"));

        assertEquals(Map.of("list", "minecraft"), CommandLabels.release(known, own, CommandLabels::prismarin));
        assertSame(vanilla, known.get("list"));
        assertSame(vanilla, known.get("minecraft:list"));
    }

    @Test
    void aPluginNameBeatsMinecraftForAFreedName() {
        Command vanilla = new Builtin("list");
        known.put("minecraft:list", vanilla);
        known.put("list", vanilla);
        Command own = register(new Owned("PrismarinCore", "list"));
        Command other = register(new Owned("Essentials", "list", "who"));

        assertEquals(Map.of("list", "Essentials"), CommandLabels.release(known, own, CommandLabels::prismarin));
        assertSame(other, known.get("list"));
    }

    @Test
    void disabledPluginsGetNoName() {
        Command own = register(new Owned("PrismarinCore", "fly"));
        Owned broken = new Owned("Broken", "fly");
        when(broken.getPlugin().isEnabled()).thenReturn(false);
        register(broken);

        assertTrue(settle(command -> false).isEmpty());
        assertSame(own, known.get("fly"));
        assertTrue(CommandLabels.release(known, own, CommandLabels::prismarin).isEmpty());
        assertFalse(known.containsKey("fly"));
    }

    @Test
    void clickableCommandsUseTheCoreNamespace() {
        assertEquals("/prismarincore:stats Leon", CommandLabels.core("stats Leon"));
    }

    private List<LabelClaim> settle(Predicate<Command> keep) {
        return CommandLabels.settle(known, CommandLabels::prismarin, keep);
    }

    private List<LabelClaim> check(List<LabelClaim> claims) {
        return CommandLabels.check(known, claims, CommandLabels::prismarin);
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
        when(plugin.isEnabled()).thenReturn(true);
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
