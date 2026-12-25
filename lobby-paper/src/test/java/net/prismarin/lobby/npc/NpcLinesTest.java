// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.prismarin.lobby.api.LobbyNpc;
import org.junit.jupiter.api.Test;

class NpcLinesTest {

    private static final List<String> DEFAULTS = NpcsFile.DEFAULT_LINES;
    private static final LobbyNpc NPC = LobbyNpc.of("bedwars",
            new LobbyNpc.Position("lobby", 0.0, 64.0, 0.0, 0.0f, 0.0f)).withGroup("bedwars");
    private static final List<String> TEMPLATES = List.of(
            "<b>%name%</b>",
            "<color:#22D3EE>%online% Spieler</color> <dark_gray>·</dark_gray> %state%",
            "<color:#FBBF24>%queue% in der Warteschlange</color>",
            "<gray>Rechtsklick zum Spielen</gray>");

    @Test
    void ownLinesFollowTheLanguageOfTheViewer() {
        LobbyNpc npc = NPC.withLines("de", List.of("Hallo"))
                .withLines("en", List.of("Hello"))
                .withLines("pt-br", List.of("Olá"));

        assertEquals(List.of("Hallo"), NpcLines.chosen(npc, DEFAULTS, "de", "en"));
        assertEquals(List.of("Hello"), NpcLines.chosen(npc, DEFAULTS, "en-gb", "de"));
        assertEquals(List.of("Olá"), NpcLines.chosen(npc, DEFAULTS, "pt", "de"));
        assertEquals(List.of("Hello"), NpcLines.chosen(npc, DEFAULTS, "fr", "en"));
        assertEquals(List.of("Hallo"), NpcLines.chosen(npc, DEFAULTS, "fr", "it"));
    }

    @Test
    void linesForEveryLanguageComeBeforeTheServerLanguage() {
        LobbyNpc npc = NPC.withLines(List.of("Every game")).withLines("de", List.of("Alle Spiele"));

        assertEquals(List.of("Alle Spiele"), NpcLines.chosen(npc, DEFAULTS, "de", "de"));
        assertEquals(List.of("Every game"), NpcLines.chosen(npc, DEFAULTS, "fr", "de"));
    }

    @Test
    void npcsWithoutOwnLinesUseTheDefaults() {
        assertEquals(DEFAULTS, NpcLines.chosen(NPC, DEFAULTS, "de", "de"));
        assertEquals(List.of("lobby.npc.line.name", "lobby.npc.line.players", "lobby.npc.line.queue"), DEFAULTS);
    }

    @Test
    void linesWithNothingToShowAreLeftOut() {
        NpcLines.Data waiting = new NpcLines.Data(false, true, 12, 2, 3);
        NpcLines.Data nobodyWaits = new NpcLines.Data(false, true, 12, 2, 0);
        NpcLines.Data plain = new NpcLines.Data(false, false, 0, 0, 0);
        NpcLines.Data named = new NpcLines.Data(true, false, 0, 0, 0);

        assertEquals(TEMPLATES, NpcLines.visible(TEMPLATES, waiting));
        assertEquals(List.of(TEMPLATES.get(0), TEMPLATES.get(1), TEMPLATES.get(3)),
                NpcLines.visible(TEMPLATES, nobodyWaits));
        assertEquals(List.of(TEMPLATES.get(3)), NpcLines.visible(TEMPLATES, plain));
        assertEquals(List.of(TEMPLATES.get(0), TEMPLATES.get(3)), NpcLines.visible(TEMPLATES, named));
        assertEquals(List.of(), NpcLines.visible(List.of("<queue> waiting"), nobodyWaits));
        assertEquals(List.of("%unknown% stays"), NpcLines.visible(List.of("%unknown% stays"), plain));
    }

    @Test
    void numbersAreGroupedInTheLanguageOfTheViewer() {
        NpcLines.Data data = new NpcLines.Data(true, true, 12_345, 3, 1_500);

        assertEquals(Map.of(NpcLines.ONLINE, "12.345", NpcLines.JOINABLE, "3", NpcLines.QUEUE, "1.500"),
                NpcLines.numbers(data, Locale.GERMAN));
        assertEquals(Map.of(NpcLines.ONLINE, "12,345", NpcLines.JOINABLE, "3", NpcLines.QUEUE, "1,500"),
                NpcLines.numbers(data, Locale.ENGLISH));
    }

    @Test
    void placeholdersAreFoundInBothForms() {
        assertEquals(Set.of("name", "online", "gray"),
                NpcLines.placeholders("<gray>%name%</gray> <online>"));
        assertTrue(NpcLines.placeholders("no placeholders").isEmpty());
    }
}
