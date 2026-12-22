package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
        assertEquals(saved, Files.readString(file));
        YamlFiles.save(file, load(file));
        assertEquals(saved, Files.readString(file), "a second save changes nothing");
        assertEquals(List.of(file), files());
    }

    @Test
    void yamlFilesAreSavedOnlyHere() throws IOException {
        ReleasedFile.assertOnlyYamlFilesSaves();
    }

    @Test
    void aNewFileIsWrittenInANewFolder() throws IOException {
        Path file = folder.resolve("a").resolve("b.yml");
        YamlFiles.save(file, load("a: {b: [1, 2]}\n"));
        assertEquals("a:\n  b:\n  - 1\n  - 2\n", Files.readString(file));
    }

    @Test
    void emptyFilesAndFilesWithOnlyNotesTakeTheirFirstKey() throws IOException {
        for (List<String> pair : List.of(List.of("", "a: 1\n"), List.of("\n\n", "\n\na: 1\n"),
                List.of("# mine", "# mine\n\na: 1\n"), List.of("\uFEFF# mine\r\n\r\n", "# mine\n\na: 1\n"))) {
            Path file = file(pair.getFirst());
            ConfigurationNode root = load(file);
            root.node("a").set(1);
            YamlFiles.save(file, root);
            assertEquals(pair.getLast(), Files.readString(file));
        }
    }

    @Test
    void windowsLineEndsAreRead() throws IOException {
        Path file = file("# mine\r\na: 1 # one\r\n\r\n# two\r\nb: |-\r\n  # text\r\n  x\r\n");
        YamlFiles.save(file, load(file));
        assertEquals("# mine\na: 1 # one\n\n# two\nb: |-\n  # text\n  x\n", Files.readString(file));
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
        assertEquals("# mine\na: 2\n", Files.readString(target));
    }

    @Test
    void aFolderWithoutAtomicMovesGetsANormalMove() throws IOException {
        Path file = file("a: 1\n");
        YamlFiles.write(file, "a: 2\n", (source, target) -> {
            assertEquals("a: 2\n", Files.readString(source));
            assertEquals("a: 1\n", Files.readString(target));
            throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
        });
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
