// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.travel.MenuYaml.Button;
import net.prismarin.core.travel.PlaceRules;
import net.prismarin.core.travel.TravelSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WarpSettingsTest {

    @TempDir
    Path directory;

    @Test
    void theDefaultsAreWrittenWithCommentsAndStayStable() throws IOException {
        Path file = directory.resolve("warps.yml");

        WarpSettings settings = WarpSettings.load(file, "Gems");
        String text = Files.readString(file);

        assertTrue(text.startsWith("# Warps:"), text);
        assertTrue(text.contains("MYSQL (also MARIADB) or MONGO"));
        assertTrue(text.contains("warmup-seconds: 3"));
        assertTrue(text.contains("currency: gems"));
        assertTrue(text.contains("# Each list entry names a place:"));
        assertTrue(text.contains("show-locked: false"));
        assertTrue(text.contains("default-icon: ENDER_EYE"));
        assertTrue(text.contains("unless the warp has its own price"));
        assertTrue(text.contains("# Layout of the warps menus."));
        assertTrue(text.contains("tab-slots"));
        assertTrue(text.contains("10-16"));
        assertTrue(text.contains("rename gives the warp a new name"), text);
        assertTrue(text.contains("at most 64 places"), text);
        assertTrue(text.contains("Allgemein"), text);
        for (String command : WarpSettings.COMMANDS) {
            assertTrue(text.contains("  " + command + ": true"), command);
        }
        assertEquals(List.of(), settings.problems());
        assertEquals(TravelSettings.defaults("gems"), settings.teleport());
        assertEquals(PlaceRules.EVERYWHERE, settings.use());
        assertFalse(settings.showLocked());
        assertEquals("ENDER_EYE", settings.defaultIcon());
        assertEquals(List.of("general", "farms", "shops"), settings.categoryIds());
        WarpCategory general = settings.category("general").orElseThrow();
        assertEquals("COMPASS", general.icon());
        assertEquals("<color:#22D3EE>Allgemein</color>", general.name(Locale.GERMAN));
        assertEquals("<color:#22D3EE>General</color>", general.name(Locale.ENGLISH));
        assertEquals("<color:#22D3EE>General</color>", general.name(Locale.FRENCH));
        assertEquals(WarpMenuLayout.DEFAULT, settings.menu());
        assertTrue(WarpSettings.COMMANDS.stream().allMatch(settings::command));
        assertEquals(WarpSettings.defaults("gems"), settings);

        assertEquals(settings, WarpSettings.load(file, "gems"));
        assertEquals(text, Files.readString(file));
    }

    @Test
    void changedValuesAreKeptAndMissingOnesAdded() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, """
                teleport:
                  warmup-seconds: 5
                  cost:
                    amount: 25
                rules:
                  use:
                    mode: blacklist
                    list:
                    - group:game
                show-locked: true
                categories:
                  events:
                    name: "<red>Events"
                    icon: firework_rocket
                  pvp: "<dark_red>PvP"
                commands:
                  delwarp: false
                """);

        WarpSettings settings = WarpSettings.load(file, "coins");

        assertEquals(List.of(), settings.problems());
        assertEquals(new TravelSettings(5, 0, true, true, 25L, "coins"), settings.teleport());
        assertEquals(List.of(new PlaceRules.Entry(PlaceRules.Target.GROUP, "game", Optional.empty())),
                settings.use().entries());
        assertTrue(settings.showLocked());
        assertEquals(List.of("events", "pvp"), settings.categoryIds());
        assertEquals("FIREWORK_ROCKET", settings.category("events").orElseThrow().icon());
        assertEquals("<red>Events", settings.category("events").orElseThrow().name(Locale.GERMAN));
        assertEquals("<dark_red>PvP", settings.category("pvp").orElseThrow().name(Locale.ENGLISH));
        assertEquals(WarpSettings.DEFAULT_CATEGORY_ICON, settings.category("pvp").orElseThrow().icon());
        assertEquals(Set.of("delwarp"), settings.commandsOff());
        assertFalse(settings.command("delwarp"));
        String text = Files.readString(file);
        assertTrue(text.contains("delwarp: false"));
        assertTrue(text.contains("cancel-on-damage: true"));
        assertFalse(text.contains("Allgemein"));
        assertEquals(settings, WarpSettings.load(file, "coins"));
    }

    @Test
    void anEmptyCategoryListStaysEmpty() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, "categories: {}\n");

        WarpSettings settings = WarpSettings.load(file, "coins");

        assertEquals(List.of(), settings.categories());
        assertEquals(List.of(), settings.problems());
        assertEquals(List.of(), WarpSettings.load(file, "coins").categories());
    }

    @Test
    void badValuesBecomeProblems() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, """
                teleport:
                  cooldown-seconds: -4
                rules:
                  use:
                    mode: greylist
                    list:
                    - a/b/c
                show-locked: maybe
                default-icon: "bad icon"
                categories:
                  "my shops":
                    icon: CHEST
                  farms:
                    icon: "a b"
                commands:
                  home: true
                """);

        WarpSettings settings = WarpSettings.load(file, "coins");
        List<String> problems = settings.problems();

        assertEquals(TravelSettings.defaults("coins"), settings.teleport());
        assertEquals(PlaceRules.EVERYWHERE, settings.use());
        assertFalse(settings.showLocked());
        assertEquals("ENDER_EYE", settings.defaultIcon());
        assertEquals(List.of("farms"), settings.categoryIds());
        assertEquals(WarpSettings.DEFAULT_CATEGORY_ICON, settings.category("farms").orElseThrow().icon());
        assertEquals("farms", settings.category("farms").orElseThrow().name(Locale.ENGLISH));
        assertTrue(contains(problems, "teleport.cooldown-seconds -4"), problems.toString());
        assertTrue(contains(problems, "rules.use.mode 'greylist'"), problems.toString());
        assertTrue(contains(problems, "rules.use.list entry 'a/b/c'"), problems.toString());
        assertTrue(contains(problems, "show-locked 'maybe'"), problems.toString());
        assertTrue(contains(problems, "default-icon 'bad icon'"), problems.toString());
        assertTrue(contains(problems, "categories.my shops is no id"), problems.toString());
        assertTrue(contains(problems, "categories.farms.icon 'a b'"), problems.toString());
        assertTrue(contains(problems, "commands.home is unknown"), problems.toString());
        assertEquals(8, problems.size(), problems.toString());
    }

    @Test
    void theGeneralRulesKeepTheFirstSixtyFourPlaces() throws IOException {
        Path file = directory.resolve("warps.yml");
        StringBuilder yaml = new StringBuilder("rules:\n  use:\n    mode: whitelist\n    list:\n");
        for (int i = 0; i < 70; i++) {
            yaml.append("    - server-").append(i).append('\n');
        }
        Files.writeString(file, yaml.toString());

        WarpSettings settings = WarpSettings.load(file, "coins");

        assertEquals(WarpRules.MAX_PLACES, settings.use().entries().size());
        assertEquals(WarpRules.MAX_PLACES, settings.generalRules().places().size());
        assertEquals("server-0", settings.generalRules().places().getFirst());
        assertEquals("server-63", settings.generalRules().places().getLast());
        assertTrue(contains(settings.problems(), "rules.use.list has 70 places, warps take the first 64"),
                settings.problems().toString());
        assertEquals(1, settings.problems().size(), settings.problems().toString());

        List<String> problems = new ArrayList<>();
        PlaceRules few = PlaceRules.of(PlaceRules.Mode.BLACKLIST, List.of("group:pvp"), "rules.use.list", problems);
        assertEquals(few, WarpSettings.capped(few, problems));
        assertEquals(List.of(), problems);
    }

    @Test
    void theMenuLayoutIsReadFromTheFile() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, """
                menu:
                  filler: none
                  list:
                    rows: 4
                    tab-slots:
                    - 0
                    - 9
                    - 18
                    all-tab: minecraft:compass
                    warp-slots:
                    - 1-8
                    - 10-17
                    unavailable: barrier
                    empty:
                      slot: 12
                    previous:
                      slot: 27
                    next:
                      slot: 35
                    close:
                      slot: 31
                  confirm:
                    rows: 1
                    preview: 4
                    confirm:
                      slot: 0
                    cancel:
                      slot: 8
                """);

        WarpSettings settings = WarpSettings.load(file, "coins");
        WarpMenuLayout menu = settings.menu();

        assertTrue(contains(settings.problems(), "categories has 3 entries, but menu.list.tab-slots has room for 2"),
                settings.problems().toString());
        assertEquals(1, settings.problems().size(), settings.problems().toString());
        assertFalse(menu.filled());
        assertEquals(4, menu.list().rows());
        assertEquals(List.of(0, 9, 18), menu.list().tabSlots());
        assertEquals("COMPASS", menu.list().allTab());
        assertEquals(16, menu.list().perPage());
        assertEquals("BARRIER", menu.list().unavailable());
        assertEquals(new Button(27, "ARROW"), menu.list().previous());
        assertEquals(WarpMenuLayout.DEFAULT.edit(), menu.edit());
        assertEquals(new WarpMenuLayout.ConfirmMenu(1, 4, new Button(0, "LIME_DYE"), new Button(8, "RED_DYE")),
                menu.confirm());
        assertEquals(settings, WarpSettings.load(file, "coins"));
    }

    @Test
    void aMenuThatDoesNotFitUsesItsDefaultLayout() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, """
                menu:
                  list:
                    tab-slots:
                    - 10
                    next:
                      slot: 53
                      material: SPECTRAL_ARROW
                  edit:
                    rows: 3
                    rules:
                      material: "a b"
                  confirm:
                    preview: 11
                """);

        WarpSettings settings = WarpSettings.load(file, "coins");
        WarpMenuLayout menu = settings.menu();
        List<String> problems = settings.problems();

        assertEquals(WarpMenuLayout.DEFAULT.list().tabSlots(), menu.list().tabSlots());
        assertEquals(new Button(53, "SPECTRAL_ARROW"), menu.list().next());
        assertEquals(WarpMenuLayout.DEFAULT.edit(), menu.edit());
        assertEquals(WarpMenuLayout.DEFAULT.confirm(), menu.confirm());
        assertTrue(contains(problems, "menu.list uses slot 10 twice"), problems.toString());
        assertTrue(contains(problems, "menu.edit.back.slot '27' is no slot from 0 to 26"), problems.toString());
        assertTrue(contains(problems, "menu.edit.rules.material 'a b'"), problems.toString());
        assertTrue(contains(problems, "menu.confirm uses slot 11 twice"), problems.toString());
    }

    @Test
    void noTabSlotsHideTheTabs() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, """
                menu:
                  list:
                    tab-slots: []
                """);

        WarpSettings settings = WarpSettings.load(file, "coins");

        assertEquals(List.of(), settings.problems());
        assertEquals(List.of(), settings.menu().list().tabSlots());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaultsAndIsKept() throws IOException {
        Path file = directory.resolve("warps.yml");
        Files.writeString(file, "show-locked: [true\n  categories: : 4\n");

        WarpSettings settings = WarpSettings.load(file, "coins");

        assertEquals(1, settings.problems().size());
        assertTrue(settings.problems().getFirst().startsWith("warps.yml could not be read"));
        assertFalse(settings.showLocked());
        assertEquals("show-locked: [true\n  categories: : 4\n", Files.readString(file));
    }

    private static boolean contains(List<String> problems, String start) {
        return problems.stream().anyMatch(problem -> problem.startsWith(start));
    }
}
