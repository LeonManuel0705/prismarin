package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class YamlCommentsTest {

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
        List<String> annotated = YamlComments.annotate(lines, header, Map.of());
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
        List<String> annotated = YamlComments.annotate(lines, header, Map.of());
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
                "templates.chat", List.of("Chat")));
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
}
