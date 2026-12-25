// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.loader.HeaderMode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class YamlFiles {

    private static final Logger LOGGER = Logger.getLogger(YamlFiles.class.getName());
    private static final String BYTE_ORDER_MARK = "\uFEFF";
    private static final List<Long> PAUSES = List.of(0L, 5L, 10L, 20L, 40L);

    @FunctionalInterface
    interface Move {

        void move(Path source, Path target) throws IOException;
    }

    private YamlFiles() {
        throw new AssertionError();
    }

    public static void save(Path file, ConfigurationNode root) throws IOException {
        write(file, text(file, root));
    }

    static void write(Path file, String text) throws IOException {
        if (Files.notExists(file) || !Files.readString(file).equals(text)) {
            write(file, text, YamlFiles::atomically);
        }
    }

    public static String text(Path file, ConfigurationNode root) throws IOException {
        StringWriter rendered = new StringWriter();
        yaml().sink(() -> new BufferedWriter(rendered)).build().save(root);
        String plain = join(rendered.toString().lines().toList());
        if (Files.notExists(file)) {
            return plain;
        }
        List<String> existing = lines(Files.readString(file));
        return checked(file, plain, () -> join(YamlNotes.carry(existing, lines(plain))));
    }

    static List<String> lines(String text) {
        return (text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text).lines().toList();
    }

    static String join(List<String> lines) {
        return lines.stream().map(line -> line + System.lineSeparator()).collect(Collectors.joining());
    }

    static String checked(Path file, String plain, Supplier<String> noted) {
        try {
            String text = noted.get();
            if (sameValues(text, plain)) {
                return text;
            }
        } catch (RuntimeException ignored) {
            // Its message may quote a line of the file, which may hold a password, so nothing of it is logged.
        }
        LOGGER.warning("The comments in " + file.getFileName() + " could not be kept, its settings are saved without"
                + " them");
        return plain;
    }

    static boolean sameValues(String left, String right) {
        try {
            return Objects.equals(values(left), values(right));
        } catch (ConfigurateException e) {
            return false;
        }
    }

    private static Object values(String text) throws ConfigurateException {
        return filled(yaml().source(() -> new BufferedReader(new StringReader(text))).build().load().raw());
    }

    // `a:`, `a: {}` and `a: []` say the same, which one is written depends on the notes below the key.
    private static Object filled(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> filled = new HashMap<>();
            map.forEach((key, child) -> {
                Object own = filled(child);
                if (own != null) {
                    filled.put(key, own);
                }
            });
            return filled.isEmpty() ? null : filled;
        }
        if (value instanceof List<?> list) {
            return list.isEmpty() ? null : list.stream().map(YamlFiles::filled).toList();
        }
        if (value instanceof byte[] bytes) {
            return ByteBuffer.wrap(bytes);
        }
        return value;
    }

    static void write(Path file, String text, Move move) throws IOException {
        Path target = Files.exists(file) ? file.toRealPath() : file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling("." + UUID.randomUUID() + "." + target.getFileName() + ".tmp");
        boolean complete = false;
        try {
            if (Files.exists(target)) {
                Files.copy(target, temporary, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.writeString(temporary, text);
            complete = true;
            // A plain move may delete the old file first and then fail, so the new text goes into the old file.
            if (!moved(temporary, target, move)) {
                Files.writeString(target, text);
            }
        } catch (IOException e) {
            // A single file mounted into a container cannot be replaced, only written. On a full disk
            // the old file stays as it is.
            if (!complete && !(e instanceof AccessDeniedException)) {
                throw e;
            }
            if (!Files.isWritable(target)) {
                throw new AccessDeniedException(String.valueOf(file.getFileName()));
            }
            Files.writeString(target, text);
        } finally {
            // Windows does not delete a read-only file.
            temporary.toFile().setWritable(true);
            discard(temporary);
        }
    }

    // A copy that somebody still holds must not make a finished save fail.
    public static void discard(Path temporary) {
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException e) {
            temporary.toFile().deleteOnExit();
        }
    }

    // On Windows a virus scanner or a backup may hold the file for a moment.
    private static boolean moved(Path source, Path target, Move move) {
        for (long pause : PAUSES) {
            try {
                Thread.sleep(pause);
                move.move(source, target);
                return true;
            } catch (AtomicMoveNotSupportedException e) {
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (IOException ignored) {
            }
        }
        return false;
    }

    private static void atomically(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static YamlConfigurationLoader.Builder yaml() {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).indent(2).headerMode(HeaderMode.NONE);
    }
}
