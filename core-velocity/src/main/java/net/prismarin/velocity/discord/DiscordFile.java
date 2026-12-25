// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.prismarin.shared.config.YamlComments;
import net.prismarin.shared.config.YamlFiles;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class DiscordFile {

    private static final Pattern LINE = Pattern.compile("line (\\d{1,6})");

    @FunctionalInterface
    interface Move {

        void move(Path source, Path target) throws IOException;
    }

    private DiscordFile() {
        throw new AssertionError();
    }

    static CommentedConfigurationNode read(Path file) {
        CommentedConfigurationNode root;
        try {
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder().path(file).build();
            root = Files.exists(file) ? loader.load() : loader.createNode();
        } catch (IOException e) {
            throw unreadable(file, e);
        }
        if (root.raw() != null && !root.isMap()) {
            throw new IllegalStateException(file.getFileName() + " could not be read, it has no settings such as"
                    + " webhooks and messages");
        }
        return root;
    }

    static void write(Path file, CommentedConfigurationNode root) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            replace(file, YamlFiles.text(file, root), true, DiscordFile::atomically);
        } catch (IOException e) {
            throw new IllegalStateException(file.getFileName() + " could not be written ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    static boolean blank(Path file) {
        try {
            return Files.notExists(file) || Files.readString(file).isBlank();
        } catch (IOException e) {
            throw unreadable(file, e);
        }
    }

    static Optional<String> comment(Path file, List<String> header, Map<String, List<String>> comments) {
        try {
            String text = Files.readString(file);
            String commented = YamlComments.annotate(text, header, comments, List.of());
            if (!commented.equals(text)) {
                replace(file, commented, false, DiscordFile::atomically);
            }
            return Optional.empty();
        } catch (IOException e) {
            return Optional.of("the comments could not be updated (" + e.getClass().getSimpleName()
                    + "), the settings work all the same");
        }
    }

    // The temporary file holds the webhook URL and must never stay behind. Some files cannot be replaced, for example
    // a single file mounted into a container. A plain write can lose the file in a crash, so only a needed one does it.
    static void replace(Path file, String text, boolean needed, Move move) throws IOException {
        Path target = writable(file);
        Path temporary = target.resolveSibling("." + UUID.randomUUID() + "." + target.getFileName() + ".tmp");
        boolean complete = false;
        try {
            if (Files.exists(target)) {
                Files.copy(target, temporary, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.writeString(temporary, text);
            complete = true;
            move.move(temporary, target);
        } catch (IOException e) {
            if (!needed || !complete && !(e instanceof AccessDeniedException)) {
                throw e;
            }
            Files.writeString(target, text);
        } finally {
            YamlFiles.discard(temporary);
        }
    }

    private static void atomically(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static Path writable(Path file) throws IOException {
        if (Files.notExists(file)) {
            return file.toAbsolutePath();
        }
        if (!Files.isWritable(file)) {
            throw new AccessDeniedException(String.valueOf(file.getFileName()));
        }
        return file.toRealPath();
    }

    // The parser quotes the broken line, which may hold a webhook URL, so neither its text nor the cause is passed on.
    public static IllegalStateException unreadable(Path file, IOException error) {
        String line = "";
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            Matcher matcher = LINE.matcher(String.valueOf(cause.getMessage()));
            while (matcher.find()) {
                line = ", see line " + matcher.group(1);
            }
        }
        return new IllegalStateException(file.getFileName() + " could not be read" + line);
    }
}
