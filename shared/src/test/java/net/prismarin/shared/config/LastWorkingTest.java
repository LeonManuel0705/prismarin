// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.prismarin.shared.platform.StartFailure;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LastWorkingTest {

    private static final String BROKEN = "server-id: lobby\n\tstorage: [\n";

    @TempDir
    Path folder;

    private Path file;
    private Path copy;

    @BeforeEach
    void setUp() {
        file = folder.resolve("config.yml");
        copy = folder.resolve(LastWorking.FOLDER).resolve("config.yml");
    }

    private void write(String text) throws IOException {
        Files.writeString(file, text);
    }

    private String serverId() {
        return ConfigLoader.load(ConfigLoader.choose(file), List.of()).serverId();
    }

    @Test
    void aBrokenConfigStartsWithTheSettingsOfTheLastStart() throws IOException {
        write("server-id: bw-1\n");
        assertEquals("bw-1", serverId());
        String broken = "\t" + Files.readString(file);
        write(broken);

        assertEquals("bw-1", serverId());
        assertEquals("bw-1", serverId());
        assertEquals(broken, Files.readString(file));

        write("server-id: bw-2\n");
        assertEquals("bw-2", serverId());
        write("\t" + Files.readString(file));
        assertEquals("bw-2", serverId());
    }

    @Test
    void aTypoWhileChangingTheStorageNeverOpensTheOldOne() throws IOException {
        write("server-id: bw-1\nstorage:\n  mode: LOCAL\n");
        serverId();
        String started = Files.readString(file);

        write(started.replace("mode: LOCAL", "mode: MARIO"));
        StartFailure mode = assertThrows(StartFailure.class, () -> ConfigLoader.choose(file));
        assertEquals("config.yml cannot be used: storage.mode must be LOCAL, MONGO, MYSQL, MARIADB or SQLITE, not"
                + " 'MARIO'. PRISMARIN does not go on with the settings of the last start, because the part storage has"
                + " changed since. Correct the file and restart.", mode.getMessage());

        write(started.replace("mode: LOCAL", "mode: MYSQL\n  mysql:\n    password: %secret"));
        StartFailure password = assertThrows(StartFailure.class, () -> ConfigLoader.choose(file));
        assertTrue(password.getMessage().contains("the part storage has changed"), password.getMessage());
        assertFalse(password.getMessage().contains("secret"));

        write("server-id: %bw-1\n");
        assertThrows(StartFailure.class, () -> ConfigLoader.choose(file));
        assertTrue(Files.readString(copy).contains("mode: LOCAL"));
    }

    @Test
    void aTypoElsewhereKeepsTheStorageOfTheLastStart() throws IOException {
        write("server-id: bw-1\nstorage:\n  mode: SQLITE\n");
        serverId();
        String started = Files.readString(file);

        for (String broken : List.of(started.replace("server-id: bw-1", "server-id: %bw-1"),
                started.replace("\nstorage:", "\n\n# where the data goes\nstorage:  ").replace("bw-1", "@1"),
                started.replace("\n", "\r\n") + "\tmodules: [\r\n")) {
            write(broken);
            assertEquals(copy.toAbsolutePath(), ConfigLoader.choose(file));
            assertEquals("bw-1", serverId());
        }
        Files.write(file, started.replace("server-id: bw-1", "server-id: b\u00e4r").getBytes(
                StandardCharsets.ISO_8859_1));
        assertEquals("bw-1", serverId());
    }

    @Test
    void withoutACopyTheReasonIsNamed() throws IOException {
        write(BROKEN);
        StartFailure broken = assertThrows(StartFailure.class, () -> ConfigLoader.choose(file));
        assertEquals("config.yml cannot be used: line 2 is not valid YAML, use spaces instead of a tab.",
                broken.getMessage());

        write("storage:\n  mode: MARIO\n");
        StartFailure wrong = assertThrows(StartFailure.class, () -> ConfigLoader.choose(file));
        assertEquals("config.yml cannot be used: storage.mode must be LOCAL, MONGO, MYSQL, MARIADB or SQLITE, not"
                + " 'MARIO'.", wrong.getMessage());
        assertFalse(Files.exists(copy));
    }

    @Test
    void aBrokenCopyIsNotUsed() throws IOException {
        write(BROKEN);
        Files.createDirectories(copy.getParent());
        Files.writeString(copy, BROKEN);

        assertThrows(StartFailure.class, () -> LastWorking.choose(file, LastWorking.YAML));
        assertEquals(copy.toAbsolutePath(), LastWorking.chooseOrDefaults(file, LastWorking.YAML));
        assertFalse(Files.exists(copy));
        assertEquals(BROKEN, Files.readString(file));
    }

    @Test
    void anEmptiedConfigStartsWithTheSettingsOfTheLastStart() throws IOException {
        write("server-id: bw-1\nstorage:\n  mode: SQLITE\n");
        serverId();
        String kept = Files.readString(copy);

        for (String blank : List.of("", " \r\n\t\n", "\0\0\0")) {
            write(blank);

            CoreConfig config = ConfigLoader.load(ConfigLoader.choose(file), List.of());
            assertEquals("bw-1", config.serverId());
            assertEquals(CoreConfig.StorageMode.SQLITE, config.storageMode());
            assertEquals(blank, Files.readString(file));
            assertEquals(kept, Files.readString(copy));
        }
    }

    @Test
    void anEmptiedFileOfEveryOtherKindDoesTheSame() throws IOException {
        write("");
        assertEquals(file, LastWorking.chooseOrDefaults(file, LastWorking.YAML));
        LastWorking.remember(file);
        assertEquals(file, LastWorking.chooseOrDefaults(file, LastWorking.YAML));

        write("spawn: here\n");
        LastWorking.remember(file);
        write("\n");
        assertEquals(copy.toAbsolutePath(), LastWorking.chooseOrDefaults(file, LastWorking.YAML));

        Files.writeString(copy, BROKEN);
        StartFailure lost = assertThrows(StartFailure.class, () -> LastWorking.choose(file, LastWorking.YAML));
        assertEquals("config.yml cannot be used: it is empty, delete it if you want the defaults back.",
                lost.getMessage());
    }

    @Test
    void anEmptyFileWithoutACopyIsANewInstallation() throws IOException {
        write(" \n");

        assertEquals("unknown", serverId());
        assertTrue(Files.readString(file).contains("server-id"));
    }

    @Test
    void aDeletedFileComesBackWithTheDefaults() throws IOException {
        write("server-id: bw-1\n");
        serverId();
        Files.delete(file);

        assertEquals("unknown", serverId());
        assertTrue(Files.exists(file));
    }

    @Test
    void theCopyOfACopyIsTheCopy() throws IOException {
        write("server-id: bw-1\n");
        serverId();
        write("\t" + Files.readString(file));
        serverId();

        try (var files = Files.walk(folder)) {
            assertEquals(List.of("config.yml", "config.yml"), files.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString()).toList());
        }
    }
}
