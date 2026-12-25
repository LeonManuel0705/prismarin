// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.home;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HomeSettingsTest {

    @TempDir
    Path directory;

    @Test
    void theDefaultsAreWrittenWithCommentsAndStayStable() throws IOException {
        Path file = directory.resolve("homes.yml");

        HomeSettings settings = HomeSettings.load(file, "Gems");
        String text = Files.readString(file);

        assertTrue(text.startsWith("# Homes:"), text);
        assertTrue(text.contains("MYSQL, MARIADB or MONGO"));
        assertTrue(text.contains("scope: network"));
        assertTrue(text.contains("default-limit: 3"));
        assertTrue(text.contains("warmup-seconds: 3"));
        assertTrue(text.contains("currency: gems"));
        assertTrue(text.contains("# Each list entry names a place:"));
        assertTrue(text.contains("group:survival/world"));
        assertTrue(text.contains("prismarin.homes.limit.<n>"));
        for (String command : HomeSettings.COMMANDS) {
            assertTrue(text.contains("  " + command + ": true"), command);
        }
        assertEquals(List.of(), settings.problems());
        assertEquals(HomeScope.NETWORK, settings.scope());
        assertEquals(3, settings.defaultLimit());
        assertEquals(TravelSettings.defaults("gems"), settings.teleport());
        assertEquals(PlaceRules.EVERYWHERE, settings.use());
        assertEquals(new PlaceRules(PlaceRules.Mode.BLACKLIST, List.of(
                new PlaceRules.Entry(PlaceRules.Target.GROUP, "lobby", Optional.empty()),
                new PlaceRules.Entry(PlaceRules.Target.GROUP, "game", Optional.empty()))), settings.set());
        assertFalse(settings.set().allows("lobby", "lobby", "world"));
        assertTrue(settings.set().allows("survival-1", "survival", "world"));
        assertEquals("RED_BED", settings.defaultIcon());
        assertEquals(HomeSettings.DEFAULT_ICONS, settings.icons());
        assertEquals(HomeMenuLayout.DEFAULT, settings.menu());
        assertTrue(text.contains("10-16"));
        assertTrue(text.contains("filler: BLACK_STAINED_GLASS_PANE"));
        assertTrue(text.contains("# Layout of the homes menus."));
        assertTrue(text.contains("update from 1.1"));
        assertTrue(HomeSettings.COMMANDS.stream().allMatch(settings::command));
        assertEquals(HomeSettings.defaults("gems"), settings);

        assertEquals(settings, HomeSettings.load(file, "gems"));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void changedValuesAreKeptAndMissingOnesAdded() throws IOException {
        Path file = directory.resolve("homes.yml");
        Files.writeString(file, """
                scope: group
                default-limit: 5
                teleport:
                  warmup-seconds: 0
                  cost:
                    amount: 250
                rules:
                  set:
                    mode: whitelist
                    list:
                    - group:survival
                    - creative-1/plots
                commands:
                  delhome: false
                """);

        HomeSettings settings = HomeSettings.load(file, "coins");

        assertEquals(List.of(), settings.problems());
        assertEquals(HomeScope.GROUP, settings.scope());
        assertEquals(5, settings.defaultLimit());
        assertEquals(new TravelSettings(0, 0, true, true, 250L, "coins"), settings.teleport());
        assertEquals(PlaceRules.EVERYWHERE, settings.use());
        assertEquals(PlaceRules.Mode.WHITELIST, settings.set().mode());
        assertEquals(List.of(new PlaceRules.Entry(PlaceRules.Target.GROUP, "survival", Optional.empty()),
                new PlaceRules.Entry(PlaceRules.Target.SERVER, "creative-1", Optional.of("plots"))),
                settings.set().entries());
        assertEquals(Set.of("delhome"), settings.commandsOff());
        assertFalse(settings.command("delhome"));
        assertTrue(settings.command("home"));
        String text = Files.readString(file);
        assertTrue(text.contains("scope: group"));
        assertTrue(text.contains("delhome: false"));
        assertTrue(text.contains("cancel-on-damage: true"));
        assertTrue(text.contains("default-icon: RED_BED"));
        assertEquals(settings, HomeSettings.load(file, "coins"));
    }

    @Test
    void badValuesBecomeProblems() throws IOException {
        Path file = directory.resolve("homes.yml");
        Files.writeString(file, """
                scope: world
                default-limit: lots
                teleport:
                  warmup-seconds: 900
                  cancel-on-move: maybe
                  cost:
                    amount: -5
                    currency: "gold coins"
                rules:
                  use:
                    mode: greylist
                    list:
                    - lobby
                    - "group:"
                    - a/b/c
                default-icon: "bad icon"
                icons:
                - chest
                - minecraft:beacon
                - not an item
                - CHEST
                commands:
                  sethome: false
                  warp: true
                """);

        HomeSettings settings = HomeSettings.load(file, "coins");
        List<String> problems = settings.problems();

        assertEquals(HomeScope.NETWORK, settings.scope());
        assertEquals(3, settings.defaultLimit());
        assertEquals(new TravelSettings(300, 0, true, true, 0L, "coins"), settings.teleport());
        assertEquals(PlaceRules.Mode.BLACKLIST, settings.use().mode());
        assertEquals(List.of(new PlaceRules.Entry(PlaceRules.Target.SERVER, "lobby", Optional.empty())),
                settings.use().entries());
        assertEquals("RED_BED", settings.defaultIcon());
        assertEquals(List.of("CHEST", "BEACON"), settings.icons());
        assertEquals(Set.of("sethome"), settings.commandsOff());
        assertTrue(contains(problems, "scope 'world'"), problems.toString());
        assertTrue(contains(problems, "default-limit 'lots'"), problems.toString());
        assertTrue(contains(problems, "teleport.warmup-seconds 900 is outside 0 to 300"), problems.toString());
        assertTrue(contains(problems, "teleport.cancel-on-move 'maybe'"), problems.toString());
        assertTrue(contains(problems, "teleport.cost.amount -5"), problems.toString());
        assertTrue(contains(problems, "teleport.cost.currency 'gold coins'"), problems.toString());
        assertTrue(contains(problems, "rules.use.mode 'greylist'"), problems.toString());
        assertTrue(contains(problems, "rules.use.list entry 'group:'"), problems.toString());
        assertTrue(contains(problems, "rules.use.list entry 'a/b/c'"), problems.toString());
        assertTrue(contains(problems, "default-icon 'bad icon'"), problems.toString());
        assertTrue(contains(problems, "icons 'not an item'"), problems.toString());
        assertTrue(contains(problems, "commands.warp is unknown"), problems.toString());
        assertEquals(12, problems.size(), problems.toString());
    }

    @Test
    void theMenuLayoutIsReadFromTheFile() throws IOException {
        Path file = directory.resolve("homes.yml");
        Files.writeString(file, """
                menu:
                  filler: none
                  list:
                    rows: 3
                    home-slots:
                    - 0-6
                    - 9
                    empty:
                      slot: 4
                    previous:
                      slot: 18
                      material: minecraft:spectral_arrow
                    next:
                      slot: 26
                    close:
                      slot: 22
                  confirm:
                    rows: 1
                    preview: 4
                    confirm:
                      slot: 0
                    cancel:
                      slot: 8
                """);

        HomeSettings settings = HomeSettings.load(file, "coins");
        HomeMenuLayout menu = settings.menu();

        assertEquals(List.of(), settings.problems());
        assertFalse(menu.filled());
        assertEquals(3, menu.list().rows());
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 9), menu.list().homeSlots());
        assertEquals(new HomeMenuLayout.Button(18, "SPECTRAL_ARROW"), menu.list().previous());
        assertEquals(new HomeMenuLayout.Button(22, "BARRIER"), menu.list().close());
        assertEquals(HomeMenuLayout.DEFAULT.edit(), menu.edit());
        assertEquals(new HomeMenuLayout.ConfirmMenu(1, 4, new HomeMenuLayout.Button(0, "LIME_DYE"),
                new HomeMenuLayout.Button(8, "RED_DYE")), menu.confirm());
        assertTrue(Files.readString(file).contains("filler: none"));
        assertEquals(settings, HomeSettings.load(file, "coins"));
    }

    @Test
    void aMenuThatDoesNotFitUsesItsDefaultLayout() throws IOException {
        Path file = directory.resolve("homes.yml");
        Files.writeString(file, """
                menu:
                  filler: "glass pane"
                  list:
                    rows: 2
                    home-slots:
                    - 0-8
                    next:
                      slot: 8
                      material: SPECTRAL_ARROW
                  edit:
                    rows: 9
                    icon:
                      material: "a b"
                  confirm:
                    preview: 11
                """);

        HomeSettings settings = HomeSettings.load(file, "coins");
        HomeMenuLayout menu = settings.menu();
        List<String> problems = settings.problems();

        assertEquals("BLACK_STAINED_GLASS_PANE", menu.filler());
        assertEquals(HomeMenuLayout.DEFAULT.list().homeSlots(), menu.list().homeSlots());
        assertEquals(6, menu.list().rows());
        assertEquals(new HomeMenuLayout.Button(53, "SPECTRAL_ARROW"), menu.list().next());
        assertEquals(HomeMenuLayout.DEFAULT.edit(), menu.edit());
        assertEquals(HomeMenuLayout.DEFAULT.confirm(), menu.confirm());
        assertTrue(contains(problems, "menu.filler 'glass pane'"), problems.toString());
        assertTrue(contains(problems, "menu.list.previous.slot '45' is no slot from 0 to 17"), problems.toString());
        assertTrue(contains(problems, "menu.list uses slot 8 twice"), problems.toString());
        assertTrue(contains(problems, "menu.edit.rows '9'"), problems.toString());
        assertTrue(contains(problems, "menu.edit.icon.material 'a b'"), problems.toString());
        assertTrue(contains(problems, "menu.confirm uses slot 11 twice"), problems.toString());
    }

    @Test
    void tooManyIconsAreCutToOnePage() throws IOException {
        Path file = directory.resolve("homes.yml");
        StringBuilder yaml = new StringBuilder("icons:\n");
        for (int index = 0; index < 30; index++) {
            yaml.append("- ICON_").append(index).append('\n');
        }
        Files.writeString(file, yaml.toString());

        HomeSettings settings = HomeSettings.load(file, "coins");

        assertEquals(HomeLayout.PER_PAGE, settings.icons().size());
        assertTrue(contains(settings.problems(), "icons has 30 entries"), settings.problems().toString());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaultsAndIsKept() throws IOException {
        Path file = directory.resolve("homes.yml");
        Files.writeString(file, "scope: [network\n  default-limit: : 4\n");

        HomeSettings settings = HomeSettings.load(file, "coins");

        assertEquals(1, settings.problems().size());
        assertTrue(settings.problems().getFirst().startsWith("homes.yml could not be read"));
        assertEquals(HomeScope.NETWORK, settings.scope());
        assertEquals(HomeSettings.DEFAULT_LIMIT, settings.defaultLimit());
        assertEquals("scope: [network\n  default-limit: : 4\n", Files.readString(file));
    }

    private static boolean contains(List<String> problems, String start) {
        return problems.stream().anyMatch(problem -> problem.startsWith(start));
    }
}
