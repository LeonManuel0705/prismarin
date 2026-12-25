// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.CommentedConfigurationNode;

class DiscordFileTest {

    private final List<String> moved = new ArrayList<>();
    private Path file;

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() throws IOException {
        file = folder.resolve(DiscordSettings.FILE_NAME);
        Files.writeString(file, "old");
    }

    @AfterEach
    void noTemporaryFileStaysBehind() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    private void impossible(Path source, Path target) throws IOException {
        moved.add(Files.readString(source));
        throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "mounted");
    }

    @Test
    void aFileThatCannotBeReplacedIsWrittenInPlaceWhenItHasToBe() throws IOException {
        DiscordFile.replace(file, "new", true, this::impossible);

        assertEquals(List.of("new"), moved);
        assertEquals("new", Files.readString(file));
    }

    @Test
    void aMereCommentUpdateLeavesSuchAFileAlone() throws IOException {
        assertThrows(AtomicMoveNotSupportedException.class,
                () -> DiscordFile.replace(file, "new", false, this::impossible));

        assertEquals(List.of("new"), moved);
        assertEquals("old", Files.readString(file));
    }

    @Test
    void aCommentThatWouldChangeAValueIsLeftOut() throws IOException {
        String text = "? |\n  x\n  messages: 1\n: 1\nmessages: 2\n";
        Files.writeString(file, text);

        assertEquals(Optional.empty(), DiscordFile.comment(file, List.of(), Map.of("messages", List.of("Ours"))));

        assertEquals(text, Files.readString(file));
    }

    @Test
    void aFileAnotherProgramHasOpenIsStillWritten() throws IOException {
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        root.node("webhooks", "main").set("address");
        try (RandomAccessFile open = new RandomAccessFile(file.toFile(), "r")) {
            DiscordFile.write(file, root);
            assertTrue(open.length() > 0L);
        }

        assertEquals("address", DiscordFile.read(file).node("webhooks", "main").getString());
    }

    @Test
    void aNewFileArrivesWithItsFolder() throws IOException {
        Path other = folder.resolve("a").resolve("b").resolve(DiscordSettings.FILE_NAME);
        CommentedConfigurationNode root = CommentedConfigurationNode.root();
        root.node("webhooks", "main").set("");
        DiscordFile.write(other, root);

        assertEquals("webhooks:\n  main: ''\n", Files.readString(other).replace("\r\n", "\n"));
        try (Stream<Path> files = Files.list(other.getParent())) {
            assertEquals(List.of(other), files.toList());
        }
        Files.delete(other);
        Files.delete(other.getParent());
        Files.delete(folder.resolve("a"));
    }
}
