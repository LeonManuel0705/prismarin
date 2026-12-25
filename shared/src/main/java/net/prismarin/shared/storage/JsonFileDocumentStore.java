// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class JsonFileDocumentStore implements DocumentStore {

    private static final Pattern COLLECTION = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final String SUFFIX = ".json";
    private static final String ID_SUFFIX = ".id";
    private static final String HASHED = "h";
    private static final Logger LOGGER = Logger.getLogger(JsonFileDocumentStore.class.getName());
    private static final int MAX_HEX_NAME = 200;

    private final Path directory;

    public JsonFileDocumentStore(Path dataDirectory) {
        this.directory = dataDirectory.resolve("documents");
    }

    @Override
    public synchronized void save(String collection, String id, String json) {
        Path file = fileFor(collection, id);
        try {
            Files.createDirectories(file.getParent());
            if (hashed(file) && Files.notExists(idFile(file))) {
                write(idFile(file), id);
            }
            write(file, json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized Optional<String> find(String collection, String id) {
        Path file = fileFor(collection, id);
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        return Optional.of(read(file));
    }

    @Override
    public synchronized List<String> findAll(String collection) {
        Path folder = folderFor(collection);
        if (Files.notExists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            List<String> documents = new ArrayList<>();
            files.filter(file -> file.getFileName().toString().endsWith(SUFFIX))
                    .sorted()
                    .forEach(file -> documents.add(read(file)));
            return documents;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized Map<String, String> entries(String collection) {
        Path folder = folderFor(collection);
        if (Files.notExists(folder)) {
            return Map.of();
        }
        List<Path> found;
        try (Stream<Path> files = Files.list(folder)) {
            found = files.filter(file -> file.getFileName().toString().endsWith(SUFFIX)).sorted().toList();
        } catch (IOException e) {
            throw new IllegalStateException("could not list documents in " + collection, e);
        }
        Map<String, String> entries = new LinkedHashMap<>();
        int unlisted = 0;
        for (Path file : found) {
            Optional<String> id = idOf(file);
            if (id.isPresent()) {
                entries.put(id.get(), read(file));
            } else {
                unlisted++;
            }
        }
        if (unlisted > 0) {
            LOGGER.warning(unlisted + " file(s) in documents/" + collection + " are left out of the list, for example"
                    + " of /prismarin migrate, because their document id cannot be read. A document whose id is"
                    + " longer than 100 bytes and was written before 1.2.0 is listed again once it is saved.");
        }
        return entries;
    }

    @Override
    public synchronized List<String> findBy(String collection, String field, String value) {
        return findAll(collection).stream().filter(json -> matches(json, field, value)).toList();
    }

    @Override
    public synchronized boolean delete(String collection, String id) {
        Path file = fileFor(collection, id);
        try {
            boolean deleted = Files.deleteIfExists(file);
            if (hashed(file)) {
                Files.deleteIfExists(idFile(file));
            }
            return deleted;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized boolean deleteIf(String collection, String id, Predicate<String> condition) {
        Objects.requireNonNull(condition, "condition");
        Path file = fileFor(collection, id);
        if (Files.notExists(file) || !condition.test(read(file))) {
            return false;
        }
        return delete(collection, id);
    }

    @Override
    public synchronized Optional<String> update(String collection, String id, UnaryOperator<String> change) {
        Path file = fileFor(collection, id);
        String current = Files.notExists(file) ? null : read(file);
        String updated = change.apply(current);
        if (updated == null || updated.equals(current)) {
            return Optional.ofNullable(current);
        }
        save(collection, id, updated);
        return Optional.of(updated);
    }

    @Override
    public synchronized List<String> collections() {
        if (Files.notExists(directory)) {
            return List.of();
        }
        try (Stream<Path> folders = Files.list(directory)) {
            return folders.filter(Files::isDirectory)
                    .map(folder -> folder.getFileName().toString())
                    .filter(name -> COLLECTION.matcher(name).matches())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
    }

    static boolean matches(String json, String field, String value) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) {
            return false;
        }
        JsonObject object = root.getAsJsonObject();
        JsonElement element = object.get(field);
        return element != null && element.isJsonPrimitive() && element.getAsString().equals(value);
    }

    private Path folderFor(String collection) {
        if (collection == null || !COLLECTION.matcher(collection).matches()) {
            throw new IllegalArgumentException("invalid collection name: " + collection);
        }
        return directory.resolve(collection);
    }

    private Path fileFor(String collection, String id) {
        if (id == null || id.isEmpty() || id.length() > 128) {
            throw new IllegalArgumentException("invalid document id");
        }
        String hex = HexFormat.of().formatHex(id.getBytes(StandardCharsets.UTF_8));
        return folderFor(collection).resolve((hex.length() > MAX_HEX_NAME ? HASHED + sha256(id) : hex) + SUFFIX);
    }

    private static Optional<String> idOf(Path file) {
        String name = file.getFileName().toString();
        String stem = name.substring(0, name.length() - SUFFIX.length());
        if (hashed(file)) {
            return Files.exists(idFile(file)) ? Optional.of(read(idFile(file))) : Optional.empty();
        }
        try {
            return Optional.of(new String(HexFormat.of().parseHex(stem), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static boolean hashed(Path file) {
        return file.getFileName().toString().startsWith(HASHED);
    }

    private static Path idFile(Path file) {
        String name = file.getFileName().toString();
        return file.resolveSibling(name.substring(0, name.length() - SUFFIX.length()) + ID_SUFFIX);
    }

    private static void write(Path file, String content) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, content, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String sha256(String id) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(id.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
