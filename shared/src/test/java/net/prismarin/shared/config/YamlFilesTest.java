// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class YamlFilesTest {

    @TempDir
    Path folder;

    @Test
    void aNewKeyLeavesTheNotesOfTheOwnerAlone() throws IOException {
        Path file = file("""
                # Our network
                #
                # ask before changing

                server-id: lobby # the old one
                economy:
                    # what we sell
                    currencies: [coins, gems]
                # storage: later
                """);
        ConfigurationNode root = load(file);
        root.node("economy", "primary").set("coins");
        YamlFiles.save(file, root);
        String saved = """
                # Our network
                #
                # ask before changing

                server-id: lobby # the old one
                economy:
                  # what we sell
                  currencies:
                  - coins
                  - gems
                  primary: coins
                # storage: later
                """;
        assertEquals(saved, read(file));
        YamlFiles.save(file, load(file));
        assertEquals(saved, read(file), "a second save changes nothing");
        assertEquals(List.of(file), files());
    }

    @Test
    void yamlFilesAreSavedOnlyHere() throws IOException {
        ReleasedFile.assertOnlyYamlFilesWrites();
    }

    @Test
    void aNewFileIsWrittenInANewFolder() throws IOException {
        Path file = folder.resolve("a").resolve("b.yml");
        YamlFiles.save(file, load("a: {b: [1, 2]}\n"));
        assertEquals("a:\n  b:\n  - 1\n  - 2\n", read(file));
    }

    @Test
    void emptyFilesAndFilesWithOnlyNotesTakeTheirFirstKey() throws IOException {
        for (List<String> pair : List.of(List.of("", "a: 1\n"), List.of("\n\n", "\n\na: 1\n"),
                List.of("# mine", "# mine\n\na: 1\n"), List.of("\uFEFF# mine\r\n\r\n", "# mine\n\na: 1\n"))) {
            Path file = file(pair.getFirst());
            ConfigurationNode root = load(file);
            root.node("a").set(1);
            YamlFiles.save(file, root);
            assertEquals(pair.getLast(), read(file));
        }
    }

    @Test
    void windowsLineEndsAreRead() throws IOException {
        Path file = file("# mine\r\na: 1 # one\r\n\r\n# two\r\nb: |-\r\n  # text\r\n  x\r\n");
        YamlFiles.save(file, load(file));
        assertEquals("# mine\na: 1 # one\n\n# two\nb: |-\n  # text\n  x\n", read(file));
    }

    @Test
    void aLinkedFileStaysLinked() throws IOException {
        Path target = Files.createDirectory(folder.resolve("shared")).resolve("real.yml");
        Files.writeString(target, "# mine\na: 1\n");
        Path link = folder.resolve("config.yml");
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException e) {
            abort("This system does not allow links");
        }
        YamlFiles.save(link, load("a: 2\n"));
        assertTrue(Files.isSymbolicLink(link));
        assertEquals("# mine\na: 2\n", read(target));
    }

    @Test
    void aFolderWithoutAtomicMovesIsWrittenInPlace() throws IOException {
        Path file = file("a: 1\n");
        List<Path> tries = new ArrayList<>();
        YamlFiles.write(file, "a: 2\n", (source, target) -> {
            tries.add(source);
            assertEquals("a: 2\n", Files.readString(source));
            assertEquals("a: 1\n", Files.readString(target));
            throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
        });
        assertEquals(1, tries.size(), "another try would not help");
        assertEquals("a: 2\n", Files.readString(file));
        assertEquals(List.of(file), files());
    }

    @Test
    void aFailedSaveLeavesNoTemporaryFile() throws IOException {
        Path file = file("a: 1\n");
        assertThrows(IOException.class, () -> YamlFiles.write(file, "a: 2\n", (source, target) -> {
            Files.delete(target);
            Files.createDirectories(target.resolve("inside"));
            throw new IOException("test");
        }));
        assertEquals(List.of(file), files());
    }

    @Test
    void aFileThatIsHeldForAMomentIsTriedAgain() throws IOException {
        Path file = file("a: 1\n");
        List<Path> tries = new ArrayList<>();
        YamlFiles.write(file, "a: 2\n", (source, target) -> {
            tries.add(source);
            if (tries.size() < 4) {
                throw new FileSystemException(target.toString(), null, "held by another program");
            }
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        });
        assertEquals(4, tries.size());
        assertEquals("a: 2\n", Files.readString(file));
        assertEquals(List.of(file), files());
    }

    @Test
    void aFileThatStaysHeldIsWrittenInPlace() throws IOException {
        Path file = file("a: 1\n");
        YamlFiles.write(file, "a: 2\n", (source, target) -> {
            throw new FileSystemException(target.toString(), null, "held by another program");
        });
        assertEquals("a: 2\n", Files.readString(file));
        assertEquals(List.of(file), files());
    }

    @Test
    void aCopyThatStaysHeldNeverCostsTheFile() throws IOException {
        Path file = file("a: 1\n");
        List<InputStream> scanner = new ArrayList<>();
        try {
            // On Windows an open stream keeps the copy from being moved or deleted, elsewhere the move just works.
            YamlFiles.write(file, "a: 2\n", (source, target) -> {
                if (scanner.isEmpty()) {
                    scanner.add(new FileInputStream(source.toFile()));
                }
                assertEquals("a: 1\n", Files.readString(target));
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            });
            assertEquals("a: 2\n", Files.readString(file));
        } finally {
            for (InputStream stream : scanner) {
                stream.close();
            }
        }
    }

    @Test
    void aFileThatCannotBeReplacedIsWrittenInPlace() throws IOException {
        Path file = file("a: 1\n");
        // On Windows an open stream keeps the file from being replaced, elsewhere the move just works.
        try (InputStream held = new FileInputStream(file.toFile())) {
            assertEquals('a', held.read());
            YamlFiles.save(file, load("a: 2\n"));
            assertEquals("a: 2\n", read(file));
        }
        assertEquals(List.of(file), files());
    }

    @Test
    void aSaveWithoutACompleteCopyLeavesTheFileAlone() throws IOException {
        Path file = Files.writeString(folder.resolve("a".repeat(230) + ".yml"), "a: 1\n");
        assertThrows(IOException.class, () -> YamlFiles.write(file, "a: 2\n"), "the name of the copy is too long");
        assertEquals("a: 1\n", Files.readString(file));
        assertEquals(List.of(file), files());
    }

    @Test
    void anInterruptedSaveIsWrittenInPlace() throws IOException {
        Path file = file("a: 1\n");
        YamlFiles.write(file, "a: 2\n", (source, target) -> {
            Files.delete(source);
            Thread.currentThread().interrupt();
            throw new IOException("held by another program");
        });
        assertTrue(Thread.interrupted());
        assertEquals("a: 2\n", Files.readString(file));
    }

    @Test
    void anEmptySectionCountsAsNoValue() {
        assertTrue(YamlFiles.sameValues("a:\nb: 1\n", "a: {}\nb: 1\n"));
        assertTrue(YamlFiles.sameValues("a:\n  c:\nb: 1\n", "a: []\nb: 1\n"));
        assertFalse(YamlFiles.sameValues("a:\n  c: 1\nb: 1\n", "a: {}\nb: 1\n"));
        assertFalse(YamlFiles.sameValues("a: ['']\n", "a: []\n"));
        assertFalse(YamlFiles.sameValues("a: ''\n", "a:\n"));
    }

    @Test
    void binaryValuesAreComparedByTheirContent() {
        assertTrue(YamlFiles.sameValues("a: !!binary AAEC\n", "# note\na: !!binary AAEC\n"));
        assertFalse(YamlFiles.sameValues("a: !!binary AAEC\n", "a: !!binary AAED\n"));
    }

    @Test
    void aReadOnlyFileKeepsItsOldCommentsAndStillLoads() throws IOException {
        Path file = file("a: 1\n");
        assertTrue(file.toFile().setWritable(false));
        if (Files.isWritable(file)) {
            abort("This user may write every file");
        }
        YamlComments.apply(file, List.of("New header"), Map.of("a", List.of("New comment")));
        assertEquals("a: 1\n", Files.readString(file));
        assertEquals(List.of(file), files());
        assertTrue(file.toFile().setWritable(true));
    }

    @Test
    void aReadOnlyFileFailsAndLeavesNoCopy() throws IOException {
        Path file = file("a: 1\n");
        assertTrue(file.toFile().setWritable(false));
        if (Files.isWritable(file)) {
            abort("This user may write every file");
        }
        AccessDeniedException denied = assertThrows(AccessDeniedException.class, () -> YamlFiles.save(file,
                load("a: 2\n")));
        assertEquals("config.yml", denied.getFile(), "not the name of a copy");
        assertEquals(List.of(file), files());
        assertTrue(file.toFile().setWritable(true));
        assertEquals("a: 1\n", Files.readString(file));
    }

    @Test
    void aFileThatStaysTheSameIsNotWritten() throws IOException {
        Path file = file("# mine" + System.lineSeparator() + "a: 1" + System.lineSeparator());
        FileTime old = FileTime.fromMillis(0);
        Files.setLastModifiedTime(file, old);
        YamlFiles.save(file, load("a: 1\n"));
        assertEquals(old, Files.getLastModifiedTime(file));
        YamlFiles.save(file, load("a: 2\n"));
        assertNotEquals(old, Files.getLastModifiedTime(file));
    }

    @Test
    void notesThatWouldChangeAValueAreLeftOut() {
        Path file = folder.resolve("discord.yml");
        String plain = "a: 1\nurl: secret\n";
        assertEquals(List.of(), warnings(() -> assertEquals("# a\n" + plain,
                YamlFiles.checked(file, plain, () -> "# a\n" + plain))));
        for (String broken : List.of("a: 2\nurl: secret\n", "a: 1\nurl: secret\nb: 1\n", "a: 1\nurl: 'secret\n",
                "a: 1\n\turl: secret\n", "a: '1'\nurl: secret\n")) {
            assertPlain(file, plain, () -> broken);
        }
        assertPlain(file, plain, () -> {
            throw new IllegalStateException(plain);
        });
    }

    private static void assertPlain(Path file, String plain, Supplier<String> noted) {
        List<String> warnings = warnings(() -> assertEquals(plain, YamlFiles.checked(file, plain, noted)));
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("discord.yml"));
        assertFalse(warnings.getFirst().contains("secret"));
    }

    private static String read(Path file) throws IOException {
        String text = Files.readString(file);
        String plain = text.replace("\r\n", "\n");
        assertEquals(plain.replace("\n", System.lineSeparator()), text, "the line ends of the system");
        return plain;
    }

    private Path file(String text) throws IOException {
        return Files.writeString(folder.resolve("config.yml"), text);
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        }
    }

    private static ConfigurationNode load(Path file) throws IOException {
        return YamlConfigurationLoader.builder().path(file).build().load();
    }

    private static ConfigurationNode load(String text) throws IOException {
        return YamlConfigurationLoader.builder().buildAndLoadString(text);
    }

    private static List<String> warnings(Runnable action) {
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                messages.add(entry.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(YamlFiles.class.getName());
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
        }
        return messages;
    }
}
