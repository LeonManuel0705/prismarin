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
    private static final String END = "# note at the end";
    private static final Pattern SAVE = Pattern.compile("(loader|loader\\(\\w*\\)|build\\(\\))\\.save\\(");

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
        for (String line : lines) {
            if (isValue(line)) {
                noted.add(" ".repeat(line.length() - line.stripLeading().length()) + ABOVE + key(line));
                noted.add(line.matches(".*: \\w+") ? line + BEHIND + key(line) : line);
            } else {
                noted.add(line);
            }
        }
        noted.add(END);
        List<String> saved = loaded(write("noted", noted));
        assertEquals(notes(noted.stream().filter(line -> !line.endsWith(" " + removedKey)).toList()), notes(saved));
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

    public static void assertOnlyYamlFilesSaves() throws IOException {
        List<String> others = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src", "main", "java"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (SAVE.matcher(Files.readString(file)).find() && !file.endsWith("YamlFiles.java")) {
                    others.add(file.getFileName().toString());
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
            }
        }
        return String.join("\n", notes);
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
