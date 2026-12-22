package net.prismarin.shared.config;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.loader.HeaderMode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class YamlFiles {

    private static final Logger LOGGER = Logger.getLogger(YamlFiles.class.getName());
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    @FunctionalInterface
    interface Move {

        void move(Path source, Path target) throws IOException;
    }

    private YamlFiles() {
        throw new AssertionError();
    }

    public static void save(Path file, ConfigurationNode root) throws IOException {
        write(file, text(file, root), YamlFiles::atomically);
    }

    public static String text(Path file, ConfigurationNode root) throws IOException {
        StringWriter rendered = new StringWriter();
        yaml().sink(() -> new BufferedWriter(rendered)).build().save(root);
        String plain = rendered.toString();
        if (Files.notExists(file)) {
            return plain;
        }
        List<String> existing = lines(Files.readString(file));
        return checked(file, plain, () -> String.join("\n", YamlNotes.carry(existing, lines(plain))) + "\n");
    }

    private static List<String> lines(String text) {
        return (text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text).lines().toList();
    }

    static String checked(Path file, String plain, Supplier<String> noted) {
        try {
            String text = noted.get();
            if (Objects.equals(values(text), values(plain))) {
                return text;
            }
        } catch (ConfigurateException | RuntimeException ignored) {
            // The parser quotes the broken line, which may hold a password, so nothing of it is logged.
        }
        LOGGER.warning("The comments in " + file.getFileName() + " could not be kept, its settings are saved without"
                + " them");
        return plain;
    }

    private static Object values(String text) throws ConfigurateException {
        return yaml().source(() -> new BufferedReader(new StringReader(text))).build().load().raw();
    }

    static void write(Path file, String text, Move move) throws IOException {
        Path target = Files.exists(file) ? file.toRealPath() : file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling("." + UUID.randomUUID() + "." + target.getFileName() + ".tmp");
        try {
            if (Files.exists(target)) {
                Files.copy(target, temporary, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.writeString(temporary, text);
            try {
                move.move(temporary, target);
            } catch (IOException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void atomically(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static YamlConfigurationLoader.Builder yaml() {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).indent(2).headerMode(HeaderMode.NONE);
    }
}
