// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonFileDocumentStoreTest extends DocumentStoreContract {

    @TempDir
    Path directory;

    private JsonFileDocumentStore store;

    @BeforeEach
    void setUp() {
        store = new JsonFileDocumentStore(directory);
    }

    @Override
    protected DocumentStore store() {
        return store;
    }

    @Test
    void documentsAreFilesNamedAfterTheHexEncodedId() throws IOException {
        store.save("names", "Leon", "{\"name\":\"Leon\"}");

        Path file = directory.resolve("documents").resolve("names")
                .resolve(HexFormat.of().formatHex("Leon".getBytes(StandardCharsets.UTF_8)) + ".json");
        assertTrue(Files.exists(file));
        assertEquals("{\"name\":\"Leon\"}", Files.readString(file));
    }

    @Test
    void foreignFilesInACollectionFolderAreIgnored() throws IOException {
        store.save("names", "leon", "{}");
        Files.writeString(directory.resolve("documents").resolve("names").resolve("notes.txt"), "ignored");

        assertEquals(List.of("{}"), store.findAll("names"));
    }

    @Test
    void filesWithoutAReadableIdAreLeftOutInsteadOfBreakingTheList() throws IOException {
        store.save("names", "short", "{\"a\":3}");
        Path folder = directory.resolve("documents").resolve("names");
        Files.writeString(folder.resolve("notes.json"), "{}");
        Files.writeString(folder.resolve("h" + "ab".repeat(32) + ".json"), "{\"old\":true}");

        assertEquals(Map.of("short", "{\"a\":3}"), store.entries("names"));
    }

    @Test
    void longIdsStayBelowTheFileNameLimit() {
        JsonFileDocumentStore store = new JsonFileDocumentStore(directory);
        String id = "ä".repeat(128);
        store.save("names", id, "{\"a\":1}");
        assertEquals(Optional.of("{\"a\":1}"), store.find("names", id));
    }

    @Test
    void longIdsAreListedWithTheirIdAndDeletedCompletely() throws IOException {
        String id = "ä".repeat(128);
        store.save("names", id, "{\"a\":1}");
        store.save("names", id, "{\"a\":2}");
        store.save("names", "short", "{\"a\":3}");

        assertEquals(Map.of(id, "{\"a\":2}", "short", "{\"a\":3}"), store.entries("names"));
        assertTrue(store.delete("names", id));
        assertEquals(Map.of("short", "{\"a\":3}"), store.entries("names"));
        try (Stream<Path> files = Files.list(directory.resolve("documents").resolve("names"))) {
            assertEquals(1L, files.count());
        }
    }

    private Path file(String id) {
        return directory.resolve("documents").resolve("homes")
                .resolve(HexFormat.of().formatHex(id.getBytes(StandardCharsets.UTF_8)) + ".json");
    }

    private Path sibling(String id, String suffix) {
        return file(id).resolveSibling(file(id).getFileName() + suffix);
    }

    private void damage(String id, byte[] content) throws IOException {
        Files.write(file(id), content);
    }

    private static List<byte[]> damages() {
        return List.of(new byte[0], new byte[40], "{\"homes\":[{\"name\":\"ba".getBytes(StandardCharsets.UTF_8),
                "{\"a\":\"\0\0\"}".getBytes(StandardCharsets.UTF_8), new byte[] {'{', (byte) 0xC3, '}'});
    }

    @Test
    void afterAPowerCutTheCopyCountsForEveryReader() throws IOException {
        String json = "{\"owner\":\"leon\",\"homes\":3}";
        List<Function<DocumentStore, Object>> readers = List.of(
                documents -> documents.find("homes", "leon").orElse(""),
                documents -> documents.findAll("homes").getFirst(),
                documents -> documents.entries("homes").get("leon"),
                documents -> documents.findBy("homes", "owner", "leon").getFirst(),
                documents -> documents.update("homes", "leon", current -> null).orElse(""));
        for (byte[] damage : damages()) {
            for (Function<DocumentStore, Object> reader : readers) {
                store.save("homes", "leon", json);
                store.close();
                damage("leon", damage);

                try (LogLines log = new LogLines(JsonFileDocumentStore.class)) {
                    assertEquals(json, reader.apply(store));
                    assertEquals(json, reader.apply(store));
                    assertEquals(1, log.lines().size());
                    assertTrue(log.lines().getFirst().startsWith("The document \"leon\" of the collection homes"),
                            log.lines().getFirst());
                }
                assertEquals(json, Files.readString(file("leon")));
            }
        }
    }

    @Test
    void withoutACopyABrokenDocumentIsKeptBeforeItIsReplaced() throws IOException {
        Files.createDirectories(file("leon").getParent());
        damage("leon", "{\"homes\":[".getBytes(StandardCharsets.UTF_8));
        damage("anna", new byte[0]);

        try (LogLines log = new LogLines(JsonFileDocumentStore.class)) {
            store.find("homes", "leon");
            store.find("homes", "leon");
            store.update("homes", "leon", current -> "{\"homes\":[1]}");
            assertEquals(1, log.lines().size());
            assertTrue(log.lines().getFirst().contains("collection homes"), log.lines().getFirst());
            assertTrue(log.lines().getFirst().contains(file("leon").getFileName() + ".broken"), log.lines().getFirst());

            store.save("homes", "anna", "{}");
            assertEquals(2, log.lines().size());
        }

        assertEquals("{\"homes\":[", Files.readString(sibling("leon", ".broken")));
        assertEquals("", Files.readString(sibling("anna", ".broken")));
        assertEquals(Optional.of("{\"homes\":[1]}"), store.find("homes", "leon"));
        assertEquals(Map.of("leon", "{\"homes\":[1]}", "anna", "{}"), store.entries("homes"));
    }

    @Test
    void oneBrokenDocumentDoesNotStopTheOthers() throws IOException {
        store.save("homes", "leon", "{\"owner\":\"leon\"}");
        for (byte[] damage : damages()) {
            damage("anna", damage);

            assertEquals(List.of("{\"owner\":\"leon\"}"), store.findAll("homes"));
            assertEquals(List.of("{\"owner\":\"leon\"}"), store.findBy("homes", "owner", "leon"));
            assertEquals("{\"owner\":\"leon\"}", store.entries("homes").get("leon"));
        }
    }

    @Test
    void aTextThatIsNoJsonComesBackAsItWasSaved() {
        store.save("homes", "leon", "{\"a\":1}");
        store.save("homes", "leon", "not json");

        try (LogLines log = new LogLines(JsonFileDocumentStore.class)) {
            assertEquals(Optional.of("not json"), store.find("homes", "leon"));
            store.close();
            assertEquals(Optional.of("not json"), store.find("homes", "leon"));
            assertEquals(List.of("not json"), store.findAll("homes"));
            assertEquals(List.of(), store.findBy("homes", "a", "1"));
            assertEquals(List.of(), log.lines());
        }
    }

    @Test
    void theCopyIsNoDocumentAndGoesWithItsDocument() throws IOException {
        store.save("homes", "leon", "{\"a\":1}");
        store.close();
        Path copy = sibling("leon", ".bak");
        assertEquals("{\"a\":1}", Files.readString(copy));

        assertEquals(List.of("{\"a\":1}"), store.findAll("homes"));
        assertEquals(Map.of("leon", "{\"a\":1}"), store.entries("homes"));
        assertEquals(List.of("homes"), store.collections());

        assertTrue(store.delete("homes", "leon"));
        assertFalse(Files.exists(copy));
        assertEquals(Optional.empty(), store.find("homes", "leon"));
    }

    @Test
    void aBrokenIdOfALongIdHealsWithTheNextSave() throws IOException {
        String id = "x".repeat(120);
        store.save("names", id, "{\"a\":1}");
        try (Stream<Path> files = Files.list(directory.resolve("documents").resolve("names"))) {
            Files.write(files.filter(path -> path.toString().endsWith(".id")).findFirst().orElseThrow(), new byte[120]);
        }
        assertEquals(Map.of(), store.entries("names"));

        store.save("names", id, "{\"a\":2}");

        assertEquals(Map.of(id, "{\"a\":2}"), store.entries("names"));
    }
}
