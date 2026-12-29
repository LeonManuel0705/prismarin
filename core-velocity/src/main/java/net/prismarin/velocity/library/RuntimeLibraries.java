// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.library;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import me.lucko.jarrelocator.JarRelocator;
import net.prismarin.shared.platform.StartFailure;
import org.slf4j.Logger;

public final class RuntimeLibraries {

    public static final String INDEX = "prismarin-libraries.txt";
    public static final String DEFAULT_REPOSITORY = "https://repo1.maven.org/maven2/";
    public static final String REPOSITORY_PROPERTY = "prismarin.libraryRepository";
    public static final String REPOSITORY_ENV = "PRISMARIN_LIBRARY_REPOSITORY";
    public static final String REDIS = "REDIS";
    static final String RELOCATED = "relocated";
    static final String RELOCATION_REVISION = "r1";
    private static final int ATTEMPTS = 3;
    private static final Duration PAUSE = Duration.ofSeconds(2);

    public record Library(String mode, String group, String artifact, String version, String sha256) {

        public String fileName() {
            return artifact + "-" + version + ".jar";
        }

        public String path() {
            return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + fileName();
        }
    }

    public interface Downloader {
        void download(URI source, Path target) throws IOException, InterruptedException;
    }

    public interface Relocator {
        void relocate(Path input, Path output) throws IOException;
    }

    private final List<Library> index;
    private final Path folder;
    private final String repository;
    private final Downloader downloader;
    private final Consumer<Path> classpath;
    private final Logger logger;
    private final Set<String> relocatedModes;
    private final Relocator relocator;
    private final Duration pause;
    private final Set<String> loaded = new HashSet<>();

    public RuntimeLibraries(List<Library> index, Path folder, String repository, Downloader downloader,
                            Consumer<Path> classpath, Logger logger) {
        this(index, folder, repository, downloader, classpath, logger, Set.of(), (input, output) -> {
            throw new IOException("No relocator");
        });
    }

    public RuntimeLibraries(List<Library> index, Path folder, String repository, Downloader downloader,
                            Consumer<Path> classpath, Logger logger, Set<String> relocatedModes,
                            Relocator relocator) {
        this(index, folder, repository, downloader, classpath, logger, relocatedModes, relocator, PAUSE);
    }

    RuntimeLibraries(List<Library> index, Path folder, String repository, Downloader downloader,
                     Consumer<Path> classpath, Logger logger, Set<String> relocatedModes, Relocator relocator,
                     Duration pause) {
        this.index = List.copyOf(index);
        this.folder = folder;
        this.repository = repository.endsWith("/") ? repository : repository + "/";
        this.downloader = downloader;
        this.classpath = classpath;
        this.logger = logger;
        this.relocatedModes = Set.copyOf(relocatedModes);
        this.relocator = relocator;
        this.pause = pause;
    }

    public static RuntimeLibraries create(Path folder, Consumer<Path> classpath, Logger logger) {
        List<Library> index;
        try (InputStream stream = RuntimeLibraries.class.getClassLoader().getResourceAsStream(INDEX)) {
            index = stream == null ? List.of() : parse(stream);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Map<String, String> rules = relocations();
        return new RuntimeLibraries(index, folder, repository(), RuntimeLibraries::httpDownload, classpath, logger,
                Set.of(REDIS), (input, output) -> new JarRelocator(input.toFile(), output.toFile(), rules).run());
    }

    public static Map<String, String> relocations() {
        Map<String, String> rules = new LinkedHashMap<>();
        rules.put(dotted("io", "lettuce"), dotted("net", "prismarin", "libs", "lettuce"));
        rules.put(dotted("io", "netty"), dotted("net", "prismarin", "libs", "netty"));
        rules.put(dotted("rea", "ctor").replace(".", ""), dotted("net", "prismarin", "libs", "reactor"));
        rules.put(dotted("org", "reactivestreams"), dotted("net", "prismarin", "libs", "reactivestreams"));
        return Map.copyOf(rules);
    }

    private static String dotted(String... parts) {
        return String.join(".", parts);
    }

    public static String repository() {
        String property = System.getProperty(REPOSITORY_PROPERTY);
        if (property != null && !property.isBlank()) {
            return property.trim();
        }
        String env = System.getenv(REPOSITORY_ENV);
        return env != null && !env.isBlank() ? env.trim() : DEFAULT_REPOSITORY;
    }

    public static List<Library> parse(InputStream stream) throws IOException {
        List<Library> libraries = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length != 3) {
                    continue;
                }
                String[] coordinates = parts[1].split(":");
                if (coordinates.length != 3) {
                    continue;
                }
                libraries.add(new Library(parts[0].toUpperCase(Locale.ROOT), coordinates[0], coordinates[1],
                        coordinates[2], parts[2].toLowerCase(Locale.ROOT)));
            }
        }
        return List.copyOf(libraries);
    }

    public List<Library> needed(Collection<String> modes) {
        Set<String> wanted = new HashSet<>();
        modes.forEach(mode -> wanted.add(mode.toUpperCase(Locale.ROOT)));
        return index.stream().filter(library -> wanted.contains(library.mode())).toList();
    }

    public synchronized void ensure(Collection<String> modes) {
        for (Library library : needed(modes)) {
            if (loaded.contains(library.fileName())) {
                continue;
            }
            Path file = folder.resolve(library.fileName());
            try {
                if (!matches(file, library.sha256())) {
                    fetch(library, file);
                }
                classpath.accept(relocatedModes.contains(library.mode()) ? relocated(library, file) : file);
                loaded.add(library.fileName());
            } catch (IOException e) {
                throw new StartFailure("Could not load " + library.fileName() + " for " + library.mode() + " ("
                        + describe(e) + "). It is downloaded once from " + repository
                        + " and works offline after that. Try again, put the file into " + folder + " by hand or "
                        + (library.mode().equals(REDIS) ? "set redis.enabled to false."
                                : "pick another storage.mode."), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while downloading " + library.fileName(), e);
            }
        }
    }

    private Path relocated(Library library, Path source) throws IOException {
        Path target = folder.resolve(RELOCATED).resolve(library.artifact() + "-" + library.version() + "-"
                + RELOCATION_REVISION + "-" + library.sha256().substring(0, 12) + ".jar");
        if (Files.isRegularFile(target)) {
            return target;
        }
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), library.artifact(), ".part");
        try {
            relocator.relocate(source, temporary);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return target;
    }

    private void fetch(Library library, Path file) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        URI source = URI.create(repository + library.path());
        logger.info("Downloading {} for {} from {}", library.fileName(), library.mode(), repository);
        Path temporary = Files.createTempFile(folder, library.artifact(), ".part");
        try {
            download(source, temporary);
            if (!matches(temporary, library.sha256())) {
                throw new IOException("Checksum of " + library.fileName() + " does not match, refusing to load it");
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void download(URI source, Path target) throws IOException, InterruptedException {
        for (int attempt = 1; ; attempt++) {
            try {
                downloader.download(source, target);
                return;
            } catch (IOException e) {
                if (attempt == ATTEMPTS) {
                    throw e;
                }
                logger.warn("The download did not work ({}), trying again.", describe(e));
                Thread.sleep(pause);
            }
        }
    }

    private static String describe(IOException cause) {
        String message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message.strip();
    }

    static boolean matches(Path file, String sha256) throws IOException {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        return sha256(file).equalsIgnoreCase(sha256);
    }

    static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void httpDownload(URI source, Path target) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(source).timeout(Duration.ofMinutes(2))
                .header("User-Agent", "PRISMARIN").GET().build();
        HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(target));
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " for " + source);
        }
    }
}
