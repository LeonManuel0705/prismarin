// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.compat.LabelClaim.Outcome;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.Test;

class CompatibilityTest {

    @Test
    void onlyAutoStepsBackAndOnlyWhenARivalExists() {
        assertEquals(Optional.of("EssentialsX"), Compatibility.stepBack(CompatibilityMode.AUTO,
                List.of("EssentialsX", "CMI")));
        assertEquals(Optional.empty(), Compatibility.stepBack(CompatibilityMode.AUTO, List.of()));
        assertEquals(Optional.empty(), Compatibility.stepBack(CompatibilityMode.KEEP, List.of("CMI")));
        assertEquals(Optional.empty(), Compatibility.stepBack(CompatibilityMode.OFF, List.of("CMI")));
    }

    @Test
    void commandsBelongToTheirModule() {
        assertEquals(Optional.of(CoreModules.ESSENTIALS), Compatibility.moduleOf("fly"));
        assertEquals(Optional.of(CoreModules.ESSENTIALS), Compatibility.moduleOf("gmc"));
        assertEquals(Optional.of(CoreModules.HOMES), Compatibility.moduleOf("sethome"));
        assertEquals(Optional.of(CoreModules.WARPS), Compatibility.moduleOf("warps"));
        assertEquals(Optional.of(CoreModules.SPAWN), Compatibility.moduleOf("setspawn"));
        assertEquals(Optional.of(CoreModules.NICK), Compatibility.moduleOf("realname"));
        assertEquals(Optional.of(CoreModules.DAILY_REWARDS), Compatibility.moduleOf("daily"));
        assertEquals(Optional.empty(), Compatibility.moduleOf("prismarin"));
    }

    @Test
    void aCommandKeepsItsLabelOnlyWhenItsModuleIsKept() {
        Compatibility compatibility = new Compatibility(state(new CompatibilitySettings(
                Map.of(CoreModules.ESSENTIALS, CompatibilityMode.KEEP), false, List.of()), name -> false));

        assertTrue(compatibility.keeps(new Owned("PrismarinCore", "fly")));
        assertFalse(compatibility.keeps(new Owned("PrismarinCore", "home")));
        assertTrue(compatibility.keeps(new Owned("PrismarinCore", "prismarin")));
    }

    @Test
    void theLobbyDecidesForItsOwnCommands() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.allKeep(), name -> false));
        Owned parkour = new Owned("PrismarinLobby", "parkour");

        assertFalse(compatibility.keeps(parkour));
        compatibility.keepCommandsOf("PrismarinLobby", true);
        assertTrue(compatibility.keeps(parkour));
        compatibility.keepCommandsOf("PrismarinLobby", false);
        assertFalse(compatibility.keeps(parkour));
    }

    @Test
    void theSummaryNamesEveryPluginPrismarinSteppedBackFor() {
        CompatibilitySettings settings = new CompatibilitySettings(
                Map.of(CoreModules.VANISH, CompatibilityMode.KEEP), false, List.of());
        Compatibility compatibility = new Compatibility(state(settings, Set.of("Essentials", "SuperVanish")::contains));
        compatibility.leftLater(CoreModules.VAULT, "CMI");
        compatibility.labels(List.of(
                new LabelClaim("ping", "PingPlus", "ping", "prismarincore:ping", Outcome.LEFT),
                new LabelClaim("parkour", "Parkour", "parkour", "prismarinlobby:parkour", Outcome.KEPT)));

        assertEquals(List.of(
                "Compatibility: PRISMARIN steps back where another plugin already does the same",
                "  Modules left to CMI: vault",
                "  Modules left to Essentials: economy-commands, essentials, homes, nick, playtime, warps",
                "  Commands left to PingPlus: /ping (PRISMARIN: /prismarincore:ping)",
                "  Kept although Parkour does the same: /parkour",
                "  Kept although SuperVanish does the same: vanish"), withoutHint(compatibility.summary(false)));
        assertTrue(compatibility.summary(true).getLast().contains("The lobby reads compatibility"));
        assertFalse(compatibility.summary(false).getLast().contains("The lobby"));
    }

    @Test
    void laterClaimsReplaceEarlierOnesForTheSameLabel() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.DEFAULT, name -> false));
        compatibility.labels(List.of(new LabelClaim("ping", "PingPlus", "ping", "prismarincore:ping", Outcome.LEFT)));
        compatibility.labels(List.of(new LabelClaim("ping", "PingPlus", "ping", "prismarincore:ping", Outcome.KEPT)));

        Compatibility.Overview overview = compatibility.overview();

        assertTrue(overview.commandsLeft().isEmpty());
        assertEquals(Map.of("PingPlus", List.of("/ping")), overview.kept());
    }

    @Test
    void namesTakenBackCountAsKeptAndNamesThatCouldNotBeKeptAreNamed() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.allKeep(), name -> false));
        LabelClaim nick = new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.NOT_KEPT);
        compatibility.labels(List.of(nick,
                new LabelClaim("v", "SuperVanish", "vanish", "prismarincore:v", Outcome.TAKEN_BACK)));

        assertEquals(List.of(
                "Compatibility: PRISMARIN steps back where another plugin already does the same",
                "  Kept although SuperVanish does the same: /v",
                "  Not kept, EazyNick holds the name: /nick (PRISMARIN: /prismarincore:nick)"),
                withoutHint(compatibility.summary(false)));
        assertEquals(Map.of("EazyNick", List.of(nick)), compatibility.overview().notKept());
        assertTrue(compatibility.overview().commandsLeft().isEmpty());
    }

    @Test
    void tellsWhetherANameWasLeftToAPlugin() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.DEFAULT, name -> false));
        compatibility.labels(List.of(
                new LabelClaim("setspawn", "EssentialsSpawn", "setspawn", "prismarinlobby:setspawn", Outcome.LEFT),
                new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.NOT_KEPT),
                new LabelClaim("fly", "CMI", "fly", "prismarincore:fly", Outcome.KEPT)));

        assertTrue(compatibility.leftTo("EssentialsSpawn"::equals));
        assertFalse(compatibility.leftTo("EazyNick"::equals));
        assertFalse(compatibility.leftTo("CMI"::equals));
    }

    @Test
    void textsAndHintsNameTheLabelThatStillReachesPrismarin() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.DEFAULT, name -> false));
        compatibility.labels(List.of(
                new LabelClaim("setspawn", "EssentialsSpawn", "setspawn", "prismarinlobby:setspawn", Outcome.LEFT),
                new LabelClaim("nick", "EazyNick", "nick", "prismarincore:nick", Outcome.NOT_KEPT),
                new LabelClaim("fly", "CMI", "fly", "prismarincore:fly", Outcome.TAKEN_BACK)));

        assertEquals(Map.of("nick", "prismarincore:nick", "setspawn", "prismarinlobby:setspawn"),
                compatibility.routes());
        assertEquals("/prismarinlobby:setspawn", compatibility.typed("setspawn"));
        assertEquals("/fly", compatibility.typed("fly"));
        assertEquals("/setvoid", compatibility.typed("setvoid"));
    }

    @Test
    void hintsWaitUntilTheNamesAreSettled() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.DEFAULT, name -> false));
        List<String> ran = new ArrayList<>();

        compatibility.whenSettled(() -> ran.add("early"));
        assertTrue(ran.isEmpty());
        compatibility.settled();
        compatibility.whenSettled(() -> ran.add("late"));
        compatibility.settled();

        assertEquals(List.of("early", "late"), ran);
    }

    @Test
    void theVaultEconomyRegistersLowestSoAnyOtherWinsAtOnceUnlessKept() {
        assertEquals(ServicePriority.Lowest, Compatibility.vaultPriority(CompatibilityMode.AUTO));
        assertEquals(ServicePriority.High, Compatibility.vaultPriority(CompatibilityMode.KEEP));
    }

    @Test
    void nothingToReportIsOneLine() {
        Compatibility compatibility = new Compatibility(state(CompatibilitySettings.DEFAULT, name -> false));

        assertTrue(compatibility.overview().empty());
        assertEquals(1, compatibility.summary(false).size());
    }

    private static List<String> withoutHint(List<String> lines) {
        List<String> copy = new ArrayList<>(lines);
        copy.removeLast();
        return copy;
    }

    private static ModuleState state(CompatibilitySettings settings, Predicate<String> installed) {
        CoreConfig config = new CoreConfig("lobby", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        return ModuleState.compute(config, settings, installed);
    }

    private static final class Owned extends Command implements PluginIdentifiableCommand {

        private final Plugin plugin = mock(Plugin.class);

        Owned(String plugin, String name) {
            super(name);
            when(this.plugin.getName()).thenReturn(plugin);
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
}
