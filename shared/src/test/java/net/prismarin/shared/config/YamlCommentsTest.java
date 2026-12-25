// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlCommentsTest {

    @TempDir
    Path folder;

    private static final List<String> FILE = List.of(
            "server-id: lobby",
            "storage:",
            "  mode: LOCAL",
            "  mysql:",
            "    host: localhost",
            "economy:",
            "  currencies:",
            "  - coins",
            "  primary: coins");

    @Test
    void writesHeaderAndCommentsAboveNestedKeys() {
        List<String> annotated = YamlComments.annotate(FILE, List.of("Title", ""), Map.of(
                "storage", List.of("Storage settings"),
                "storage.mysql.host", List.of("Database host"),
                "economy.primary", List.of("Main currency")));
        assertEquals(List.of(
                "# Title",
                "#",
                "",
                "server-id: lobby",
                "",
                "# Storage settings",
                "storage:",
                "  mode: LOCAL",
                "  mysql:",
                "    # Database host",
                "    host: localhost",
                "economy:",
                "  currencies:",
                "  - coins",
                "  # Main currency",
                "  primary: coins"), annotated);
    }

    @Test
    void isIdempotent() {
        Map<String, List<String>> comments = Map.of("storage.mode", List.of("Mode"), "economy", List.of("Money"));
        List<String> once = YamlComments.annotate(FILE, List.of("Title"), comments);
        assertEquals(once, YamlComments.annotate(once, List.of("Title"), comments));
    }

    @Test
    void replacesAnOlderHeaderThatStartsWithTheSameLine() {
        List<String> lines = List.of(
                "# Title",
                "# old second line",
                "#",
                "# old note",
                "",
                "server-id: lobby");
        List<String> header = List.of("Title", "new second line", "", "new note");
        List<String> annotated = YamlComments.annotate(lines, header, Map.of(), List.of("old second line", "old note"));
        assertEquals(List.of(
                "# Title",
                "# new second line",
                "#",
                "# new note",
                "",
                "server-id: lobby"), annotated);
        assertEquals(annotated, YamlComments.annotate(annotated, header, Map.of()));
    }

    @Test
    void keepsNotesWrittenDirectlyBelowAnOutdatedHeader() {
        List<String> lines = List.of(
                "# Title",
                "# old second line",
                "# Shared last line",
                "# Our network: ask the owner before changing this",
                "",
                "server-id: lobby");
        List<String> header = List.of("Title", "new second line", "Shared last line");
        List<String> annotated = YamlComments.annotate(lines, header, Map.of(), List.of("old second line"));
        assertEquals(List.of(
                "# Title",
                "# new second line",
                "# Shared last line",
                "# Our network: ask the owner before changing this",
                "",
                "server-id: lobby"), annotated);
        assertEquals(annotated, YamlComments.annotate(annotated, header, Map.of()));
    }

    @Test
    void keepsCommentsOfTheOwnerAboveANewHeader() {
        List<String> lines = List.of("# my own note", "", "server-id: lobby");
        assertEquals(List.of("# Title", "", "# my own note", "", "server-id: lobby"),
                YamlComments.annotate(lines, List.of("Title"), Map.of()));
    }

    @Test
    void handlesQuotedKeysAndIgnoresValuesWithColons() {
        List<String> lines = List.of("servers:", "  \"bw-1\":", "    motd: \"Hello: world\"");
        List<String> annotated = YamlComments.annotate(lines, List.of(), Map.of("servers.bw-1.motd", List.of("Text")));
        assertEquals(List.of("servers:", "  \"bw-1\":", "    # Text", "    motd: \"Hello: world\""), annotated);
    }

    @Test
    void replacesAnOlderVersionOfTheSameCommentButKeepsOwnNotes() {
        List<String> lines = List.of(
                "# my own note",
                "# Templates",
                "# old second line",
                "templates:",
                "  # Unrelated",
                "  chat: 1");
        List<String> annotated = YamlComments.annotate(lines, List.of(), Map.of(
                "templates", List.of("Templates", "new second line", "third line"),
                "templates.chat", List.of("Chat")), List.of("old second line"));
        assertEquals(List.of(
                "# my own note",
                "",
                "# Templates",
                "# new second line",
                "# third line",
                "templates:",
                "  # Unrelated",
                "  # Chat",
                "  chat: 1"), annotated);
        assertEquals(annotated, YamlComments.annotate(annotated, List.of(), Map.of(
                "templates", List.of("Templates", "new second line", "third line"),
                "templates.chat", List.of("Chat"))));
    }

    @Test
    void aNoteBetweenOurCommentAndItsKeyStays() {
        Map<String, List<String>> comments = Map.of("storage", List.of("Storage settings", "", "Ask the host"));
        List<String> header = List.of("Title");
        List<String> current = List.of(
                "# Title",
                "",
                "# Storage settings",
                "#",
                "# Ask the host",
                "# moved in May",
                "#",
                "# mode: MONGODB",
                "",
                "storage:",
                "  mode: LOCAL");
        assertEquals(current, YamlComments.annotate(current, header, comments));
        List<String> outdated = new ArrayList<>(current);
        outdated.set(4, "# Ask your host");
        assertEquals(current, YamlComments.annotate(outdated, header, comments, List.of("Ask your host")));
    }

    @Test
    void anOwnerMayTakeTheBlankLineAway() {
        List<String> lines = List.of("a: 1", "# Storage", "storage: 1");
        assertEquals(lines, YamlComments.annotate(lines, List.of(), Map.of("storage", List.of("Storage"))));
    }

    @Test
    void aFileWithoutKeysGetsTheHeader() {
        assertEquals(List.of("# Title", "", "# mine", "{}"),
                YamlComments.annotate(List.of("# mine", "{}"), List.of("Title"), Map.of()));
    }

    @Test
    void aRetiredFirstLineLeavesWithItsBlock() {
        List<String> lines = List.of(
                "# Old title",
                "# Shared line",
                "",
                "# mine",
                "a: 1",
                "",
                "# Old first line",
                "# shared",
                "# my note",
                "b: 2");
        Map<String, List<String>> comments = Map.of("b", List.of("New first line", "shared"));
        List<String> header = List.of("New title", "Shared line");
        List<String> retired = List.of("Old title", "Old first line");
        List<String> annotated = YamlComments.annotate(lines, header, comments, retired);
        assertEquals(List.of(
                "# New title",
                "# Shared line",
                "",
                "# mine",
                "a: 1",
                "",
                "# New first line",
                "# shared",
                "# my note",
                "b: 2"), annotated);
        assertEquals(annotated, YamlComments.annotate(annotated, header, comments, retired));
    }

    @Test
    void aRetiredLineLeavesAKeyThatHasNoCommentAnyMore() {
        assertEquals(List.of("a: 1", "# mine", "b: 2"), YamlComments.annotate(
                List.of("a: 1", "# Old", "# mine", "b: 2"), List.of(), Map.of(), List.of("Old")));
    }

    @Test
    void theTextOfAValueIsNeitherAKeyNorAComment() {
        List<String> lines = List.of("text: |-", "  # Old", "  storage: x", "storage: 1");
        assertEquals(List.of("text: |-", "  # Old", "  storage: x", "", "# Storage", "storage: 1"),
                YamlComments.annotate(lines, List.of(), Map.of("storage", List.of("Storage"),
                        "text.storage", List.of("Wrong")), List.of("Old")));
    }

    @Test
    void commentsNeverChangeAValue() throws IOException {
        Map<String, List<String>> comments = Map.of("b", List.of("Ours"));
        assertEquals("s: |+\n  x\n# Ours\nb: 1\n", applied("s: |+\n  x\nb: 1\n", comments));
        assertEquals("\n# Ours\nb: |\n  x".substring(1), applied("b: |\n  x", comments));
        assertEquals("s:\n  |\n  x\n\n# Ours\nb: 1\n", applied("s:\n  |\n  x\nb: 1\n", comments));
        for (String text : List.of("? |\n  x\n  b: 1\n: 1\nb: 2\n", "b: 1\nc: 'x\n")) {
            assertEquals(text, applied(text, comments));
        }
    }

    @Test
    void commentsReplaceTheFileAtOnce() throws IOException {
        Path file = Files.writeString(folder.resolve("config.yml"), "b: 1\n");
        Path old = Files.createLink(folder.resolve("old.yml"), file);
        YamlComments.apply(file, List.of(), Map.of("b", List.of("Ours")));
        assertEquals("# Ours" + System.lineSeparator() + "b: 1" + System.lineSeparator(), Files.readString(file));
        assertEquals("b: 1\n", Files.readString(old));
        Path same = Files.createLink(folder.resolve("same.yml"), file);
        YamlComments.apply(file, List.of(), Map.of("b", List.of("Ours")));
        assertTrue(Files.isSameFile(same, file), "nothing changed, so nothing is written");
    }

    @Test
    void aTextWithoutChangesStaysAsItIs() {
        assertEquals("a: 1\r\n# x", YamlComments.annotate("a: 1\r\n# x", List.of(), Map.of(), List.of()));
        assertEquals(YamlFiles.join(List.of("# Title", "")), YamlComments.annotate("", List.of("Title"), Map.of(),
                List.of()));
    }

    @Test
    void keysInsideAListGetNoComments() {
        List<String> lines = List.of("sites:", "- name: a", "  url: b", "- name: c", "last: 1");
        assertEquals(List.of("sites:", "- name: a", "  url: b", "- name: c", "", "# Last", "last: 1"),
                YamlComments.annotate(lines, List.of(), Map.of("sites.name", List.of("Name"), "sites.url",
                        List.of("Url"), "last", List.of("Last"))));
    }

    @Test
    void aNoteAtTheEndOfASectionStaysAboveTheCommentOfTheNextKey() {
        assertEquals(List.of("a:", "  b: 1", "  # mine", "", "# Ours", "c: 1"), YamlComments.annotate(
                List.of("a:", "  b: 1", "  # mine", "# Old", "c: 1"), List.of(), Map.of("c", List.of("Ours")),
                List.of("Old")));
    }

    @Test
    void aCommentLeftBehindByADeletedKeyDoesNotDouble() {
        Map<String, List<String>> comments = Map.of("a.low", List.of("Low", "", "two lines"), "a.next", List.of("Next"),
                "a.same", List.of("Next"), "last", List.of("Last"));
        List<String> wanted = List.of("a:", "  # mine", "  # low: 15", "  # Next", "  next: 1", "  # Next", "  same: 1",
                "  # Low", "  #", "  # two lines", "  low: 20", "", "# Last", "last: 1");
        assertEquals(wanted, YamlComments.annotate(List.of("a:", "  # mine", "  # Low", "  #", "  # two lines",
                "  # low: 15", "  # Next", "  next: 1", "  same: 1", "  low: 20", "last: 1"), List.of(), comments));
        assertEquals(wanted, YamlComments.annotate(wanted, List.of(), comments));
        assertEquals(List.of("# Last", "last: 1", "", "# mine"), YamlComments.annotate(
                List.of("last: 1", "", "# Last", "", "# mine"), List.of(), Map.of("last", List.of("Last"))));
        assertEquals(List.of("# Gone", "b: 1"), YamlComments.annotate(List.of("# Gone", "b: 1"), List.of(),
                Map.of("gone", List.of("Gone"))), "the key is not in the file, so its comment stays");
    }

    @Test
    void aCommentThatWasCopiedWithItsSectionStays() {
        List<String> lines = List.of("items:", "  # mine", "  shop:", "    # 0 means none", "    model: 5",
                "    # Who may", "    # permission: ''", "  example:", "    # 0 means none", "    model: 0",
                "    # Who may", "    permission: ''");
        assertEquals(lines, YamlComments.annotate(lines, List.of(), Map.of("items.example.model",
                List.of("0 means none"), "items.example.permission", List.of("Who may"))));
    }

    @Test
    void aCommentLeftBehindMayShareItsLinesWithOthers() {
        Map<String, List<String>> comments = Map.of("low", List.of("Low", "0 turns it off"), "next",
                List.of("Next", "0 turns it off"), "off", List.of("0 turns it off"), "help", List.of("Help"));
        assertEquals(List.of("# Title", "# Help", "", "# Next", "# 0 turns it off", "next: 1", "# 0 turns it off",
                "off: 1", "x: 1", "", "# Low", "# 0 turns it off", "low: 1", "", "# Help", "help: 1"),
                YamlComments.annotate(List.of("# Title", "# Help", "", "# Low", "# 0 turns it off", "# Next",
                        "# 0 turns it off", "next: 1", "# Low", "# 0 turns it off", "# 0 turns it off", "off: 1",
                        "# Low", "# 0 turns it off", "x: 1", "low: 1", "help: 1"), List.of("Title", "Help"), comments));
    }

    @Test
    void aCommentLeftBehindAtTheEndOfASectionGoesToo() throws IOException {
        Map<String, List<String>> comments = Map.of("a.low", List.of("Low"));
        assertEquals("a:\n  # Low\n  low: 1\n  c:\n    d: 1\nb: 1\n", applied(
                "a:\n  # Low\n  low: 1\n  c:\n    d: 1\n  # Low\nb: 1\n", comments));
        assertEquals("a:\n  # Low\n  low: 1\n", applied("a:\n  low: 1\n  # Low\n", comments));
    }

    @Test
    void emptyLinesAroundACommentLeftBehindStayInOrder() throws IOException {
        Map<String, List<String>> comments = Map.of("low", List.of("Low"));
        assertEquals("b: 1\n\n# Low\nlow: 1\n", applied("# Low\n\nb: 1\n\nlow: 1\n", comments));
        assertEquals("a: 1\n\nb: 1\n\n# Low\nlow: 1\n", applied("a: 1\n# Low\n\nb: 1\n\nlow: 1\n", comments));
        assertEquals("a: 1\n\nb: 1\n\n# Low\nlow: 1\n", applied("a: 1\n\n# Low\n\nb: 1\n\nlow: 1\n", comments));
        assertEquals("a: |+\n  x\nb: 1\n\n# Low\nlow: 1\n", applied("a: |+\n  x\n# Low\n\n\nb: 1\nlow: 1\n",
                comments));
        assertEquals("# Low\nlow: 1\na: |+\n  x\n", applied("low: 1\na: |+\n  x\n# Low\n\n", comments));
        assertEquals("# Low\nlow: |-\n  # Low\n  x\n", applied("low: |-\n  # Low\n  x\n", comments));
    }

    private String applied(String text, Map<String, List<String>> comments) throws IOException {
        Path file = Files.writeString(folder.resolve("config.yml"), text);
        YamlComments.apply(file, List.of(), comments);
        String once = Files.readString(file);
        YamlComments.apply(file, List.of(), comments);
        assertEquals(once, Files.readString(file), "a second start changes nothing");
        return once.replace("\r\n", "\n");
    }
}
