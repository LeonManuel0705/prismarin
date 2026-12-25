// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.spongepowered.configurate.loader.HeaderMode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

public final class ReleasedFile {

    private static final String RELEASE = "/1.1.2/";
    private static final String ABOVE = "# note above ";
    private static final String BEHIND = " # note behind ";
    private static final String BELOW = "# note below ";
    private static final String END = "# note at the end";
    private static final Pattern WRITE = Pattern.compile("(loader|loader\\(\\w*\\)|build\\(\\))\\.save\\("
            + "|(YamlComments|configurate)[\\s\\S]*\\bFiles\\.(write|writeString|newBufferedWriter|newOutput\\w+)\\(");
    private static final Set<String> OWN_WAY = Set.of("YamlFiles.java", "DiscordFile.java", "YamlLocaleService.java");

    private final Path folder;
    private final String name;
    private final Consumer<Path> loader;
    private final List<String> lines;

    public ReleasedFile(Path folder, String name, Consumer<Path> loader) throws IOException {
        this.folder = folder;
        this.name = name;
        this.loader = loader;
        try (InputStream in = Objects.requireNonNull(ReleasedFile.class.getResourceAsStream(RELEASE + name), name)) {
            this.lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    public void assertNoOldCommentStays() throws IOException {
        Path bare = write("bare", lines);
        YamlConfigurationLoader plain = YamlConfigurationLoader.builder().path(bare).nodeStyle(NodeStyle.BLOCK)
                .indent(2).headerMode(HeaderMode.NONE).build();
        plain.save(plain.load());
        assertEquals(filled(loaded(bare)), filled(loaded(write("full", lines))));
    }

    public void assertNotesStay(String removedKey) throws IOException {
        List<String> noted = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (!isValue(line)) {
                noted.add(line);
                continue;
            }
            String pad = " ".repeat(indent(line));
            noted.add(pad + ABOVE + key(line));
            noted.add(line.matches(".*: \\w+") ? line + BEHIND + key(line) : line);
            int next = lines.stream().skip(index + 1).filter(ReleasedFile::isValue).findFirst()
                    .map(ReleasedFile::indent).orElse(0);
            if (next < indent(line)) {
                noted.add(pad + BELOW + key(line));
            }
        }
        noted.add(END);
        List<String> saved = loaded(write("noted", noted));
        noted.removeIf(line -> line.endsWith(" " + removedKey) && !line.contains(BELOW));
        assertEquals(notes(noted), notes(saved));
        assertEquals(END, saved.getLast());
    }

    public static void assertRetired(Path file, Consumer<Path> loader, String key, String comment) throws IOException {
        loader.accept(file);
        List<String> current = Files.readAllLines(file);
        List<String> old = new ArrayList<>(current);
        old.add(current.stream().map(ReleasedFile::key).toList().indexOf(key), "# " + comment);
        Files.write(file, old);
        loader.accept(file);
        assertEquals(current, Files.readAllLines(file));
    }

    // DiscordFile has its own way to replace a file, YamlLocaleService copies bundled files.
    public static void assertOnlyYamlFilesWrites() throws IOException {
        List<String> others = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src", "main", "java"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (WRITE.matcher(Files.readString(file)).find() && !OWN_WAY.contains(name)) {
                    others.add(name);
                }
            }
        }
        assertEquals(List.of(), others);
    }

    private Path write(String kind, List<String> text) throws IOException {
        return Files.write(Files.createDirectories(folder.resolve(kind)).resolve(name), text);
    }

    private List<String> loaded(Path file) throws IOException {
        loader.accept(file);
        List<String> once = Files.readAllLines(file);
        loader.accept(file);
        assertEquals(once, Files.readAllLines(file), "a second start changes nothing");
        return once;
    }

    private static String notes(List<String> text) {
        List<String> notes = new ArrayList<>();
        for (int index = 0; index < text.size(); index++) {
            String line = text.get(index);
            if (line.contains(ABOVE)) {
                String next = text.subList(index, text.size()).stream().filter(ReleasedFile::isValue).findFirst().get();
                notes.add(line.strip() + " | " + key(next));
            } else if (line.contains(BEHIND)) {
                notes.add(key(line) + " | " + line.substring(line.indexOf(BEHIND)));
            } else if (line.contains(BELOW)) {
                notes.add(line.strip() + " | " + section(text, index));
            }
        }
        return String.join("\n", notes);
    }

    private static String section(List<String> text, int note) {
        StringBuilder section = new StringBuilder();
        int indent = indent(text.get(note));
        for (int index = note; index >= 0; index--) {
            String line = text.get(index);
            if (isValue(line) && indent(line) < indent) {
                indent = indent(line);
                section.append(" < ").append(key(line));
            }
        }
        return section.toString();
    }

    private static int indent(String line) {
        return line.length() - line.stripLeading().length();
    }

    private static List<String> filled(List<String> text) {
        return text.stream().filter(line -> !line.isBlank()).toList();
    }

    private static boolean isValue(String line) {
        return !line.isBlank() && !line.stripLeading().startsWith("#");
    }

    private static String key(String line) {
        return line.strip().split(":( |$)", 2)[0];
    }
}
