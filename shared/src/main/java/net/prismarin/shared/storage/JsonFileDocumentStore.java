// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

    private record Found(String text, boolean damaged) {
    }

    private final Path directory;
    private final SafeFiles files;

    public JsonFileDocumentStore(Path dataDirectory) {
        this(dataDirectory, new SafeFiles(JsonFileDocumentStore::readable));
    }

    JsonFileDocumentStore(Path dataDirectory, SafeFiles files) {
        this.directory = dataDirectory.resolve("documents");
        this.files = files;
    }

    @Override
    public synchronized void save(String collection, String id, String json) {
        Path file = fileFor(collection, id);
        try {
            Files.createDirectories(file.getParent());
            if (hashed(file) && idOf(file).isEmpty()) {
                SafeFiles.replaceForced(idFile(file), id);
            }
            if (!files.guarded(file) && Files.exists(file)) {
                read(file);
            }
            files.write(file, json);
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
        return Optional.of(read(file).text());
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
                    .map(this::read)
                    .filter(found -> !found.damaged())
                    .forEach(found -> documents.add(found.text()));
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
                entries.put(id.get(), read(file).text());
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
            boolean deleted = files.delete(file);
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
        if (Files.notExists(file) || !condition.test(read(file).text())) {
            return false;
        }
        return delete(collection, id);
    }

    @Override
    public synchronized Optional<String> update(String collection, String id, UnaryOperator<String> change) {
        Path file = fileFor(collection, id);
        String current = Files.notExists(file) ? null : read(file).text();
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
        files.close();
    }

    static boolean matches(String json, String field, String value) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            return false;
        }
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
            try {
                return Files.notExists(idFile(file)) ? Optional.empty()
                        : SafeFiles.text(idFile(file)).filter(id -> stem.equals(HASHED + sha256(id)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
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

    private static String sha256(String id) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(id.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // The text of a broken file without a copy is passed on: a warp of that name is still taken, and a maintenance
    // state that cannot be read must not look like an open network.
    private Found read(Path file) {
        try {
            Optional<String> text = SafeFiles.text(file);
            if (text.filter(JsonFileDocumentStore::readable).isPresent()) {
                return new Found(text.get(), false);
            }
            Optional<String> copy = files.copy(file);
            if (text.isPresent() && text.equals(copy)) {
                return new Found(text.get(), false);
            }
            SafeFiles.Kept kept = files.keep(file);
            if (copy.filter(JsonFileDocumentStore::readable).isPresent()) {
                SafeFiles.replace(file, copy.get());
                LOGGER.warning(place(file) + " could not be read, probably after a power cut or a crash. PRISMARIN goes"
                        + " on with its copy from " + files.copiedAt(file) + ". The broken file is kept as "
                        + kept.path().getFileName() + ".");
                return new Found(copy.get(), false);
            }
            if (kept.first()) {
                LOGGER.warning(place(file) + " cannot be read and has no copy, PRISMARIN goes on without it. The broken"
                        + " file is kept as " + kept.path().getFileName() + ". To use it again stop the server, repair"
                        + " it and rename it to " + file.getFileName() + ".");
            }
            return new Found(text.orElseGet(() -> lossy(file)), true);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String lossy(Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String place(Path file) {
        String collection = file.getParent().getFileName().toString();
        return "The document " + idOf(file).map(id -> "\"" + id + "\" ").orElse("") + "of the collection " + collection
                + " (documents/" + collection + "/" + file.getFileName() + ")";
    }

    private static boolean readable(String text) {
        if (text.isBlank() || text.indexOf('\0') >= 0) {
            return false;
        }
        JsonReader reader = new JsonReader(new StringReader(text));
        reader.setLenient(true);
        try {
            reader.skipValue();
            return reader.peek() == JsonToken.END_DOCUMENT;
        } catch (IOException | IllegalStateException e) {
            return false;
        }
    }
}
