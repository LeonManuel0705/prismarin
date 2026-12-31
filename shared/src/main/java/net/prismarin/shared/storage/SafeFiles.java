// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.logging.Logger;

// Whoever writes a file here does not wait for the disk, so a power cut can leave it empty. The copy next to it is
// always complete on the disk and about a second older at most. One caller at a time per file.
final class SafeFiles implements AutoCloseable {

    @FunctionalInterface
    interface Disk {

        void write(Path file, String text) throws IOException;
    }

    record Kept(Path path, boolean first) {
    }

    private static final class Change {

        private String text;
    }

    private static final Logger LOGGER = Logger.getLogger(SafeFiles.class.getName());
    // The tests set the property, a copy that is written while their folder is deleted would fail them.
    private static final Duration DELAY = Duration.ofSeconds(Long.getLong("prismarin.copy-delay", 1L));
    private static final Duration LAST_ROUND = Duration.ofSeconds(10);
    private static final String COPY = ".bak";
    private static final String BROKEN = ".broken";
    private static final int MAX_GUARDED = 4096;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Predicate<String> readable;
    private final Disk disk;
    private final Duration delay;
    private final Map<Path, Change> changes = new LinkedHashMap<>();
    private final Set<Path> guarded = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Path, Boolean> eldest) {
            return size() > MAX_GUARDED;
        }
    });
    private final ReentrantLock flushing = new ReentrantLock();
    private boolean planned;
    private boolean closed;
    private boolean failing;

    SafeFiles(Predicate<String> readable) {
        this(readable, SafeFiles::force, DELAY);
    }

    SafeFiles(Predicate<String> readable, Disk disk, Duration delay) {
        this.readable = readable;
        this.disk = disk;
        this.delay = delay;
    }

    void write(Path file, String text) throws IOException {
        if (!guarded(file)) {
            guard(file);
        }
        replace(file, text);
        synchronized (this) {
            changes.computeIfAbsent(file, key -> new Change()).text = text;
            if (!planned) {
                planned = true;
                plan();
            }
        }
    }

    void writeThrough(Path file, String text) throws IOException {
        Path next = sibling(file, COPY + ".tmp");
        disk.write(next, text);
        synchronized (this) {
            changes.remove(file);
            move(next, sibling(file, COPY));
            guarded.add(file);
        }
        replace(file, text);
    }

    boolean delete(Path file) throws IOException {
        synchronized (this) {
            changes.remove(file);
            guarded.remove(file);
            Files.deleteIfExists(sibling(file, COPY));
        }
        return Files.deleteIfExists(file);
    }

    Optional<String> copy(Path file) throws IOException {
        synchronized (this) {
            Change change = changes.get(file);
            if (change != null) {
                return Optional.of(change.text);
            }
        }
        Path copy = sibling(file, COPY);
        return Files.exists(copy) ? text(copy) : Optional.empty();
    }

    String copiedAt(Path file) throws IOException {
        Path copy = sibling(file, COPY);
        Instant time = Files.exists(copy) ? Files.getLastModifiedTime(copy).toInstant() : Instant.now();
        return TIME.format(time.atZone(ZoneId.systemDefault()));
    }

    Kept keep(Path file) throws IOException {
        Path kept = sibling(file, BROKEN);
        for (int number = 2; Files.exists(kept); number++) {
            if (Files.mismatch(file, kept) < 0) {
                return new Kept(kept, false);
            }
            kept = sibling(file, BROKEN + "-" + number);
        }
        Files.copy(file, kept);
        return new Kept(kept, true);
    }

    static void replace(Path file, String text) throws IOException {
        Path next = sibling(file, ".tmp");
        Files.write(next, text.getBytes(StandardCharsets.UTF_8));
        move(next, file);
    }

    static void replaceForced(Path file, String text) throws IOException {
        Path next = sibling(file, ".tmp");
        force(next, text);
        move(next, file);
    }

    static Optional<String> text(Path file) throws IOException {
        try {
            return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
        } catch (CharacterCodingException e) {
            return Optional.empty();
        }
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            if (changes.isEmpty() && !flushing.isLocked()) {
                return;
            }
        }
        try {
            thread(this::flush).join(LAST_ROUND);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    synchronized boolean guarded(Path file) {
        return changes.containsKey(file) || guarded.contains(file);
    }

    // Before the first change since the start: the copy may be missing or old, for example after an update.
    private void guard(Path file) throws IOException {
        Path copy = sibling(file, COPY);
        if (Files.notExists(file)) {
            Files.deleteIfExists(copy);
        } else {
            Optional<String> current = text(file).filter(readable);
            if (current.isPresent() && !current.equals(copy(file))) {
                Path next = sibling(file, COPY + ".tmp");
                disk.write(next, current.get());
                move(next, copy);
            }
        }
        synchronized (this) {
            guarded.add(file);
        }
    }

    private void plan() {
        CompletableFuture.delayedExecutor(closed ? 0L : delay.toMillis(), TimeUnit.MILLISECONDS, SafeFiles::thread)
                .execute(() -> {
                    flush();
                    planNext();
                });
    }

    private synchronized void planNext() {
        planned = !changes.isEmpty() && !(closed && failing);
        if (planned) {
            plan();
        }
    }

    private static Thread thread(Runnable task) {
        return Thread.ofPlatform().daemon().name("PRISMARIN files").start(task);
    }

    private void flush() {
        flushing.lock();
        try {
            List<Path> changed;
            synchronized (this) {
                changed = List.copyOf(changes.keySet());
            }
            Exception problem = null;
            for (Path file : changed) {
                try {
                    flush(file);
                } catch (IOException | RuntimeException e) {
                    problem = e;
                }
            }
            report(problem);
        } finally {
            flushing.unlock();
        }
    }

    private synchronized void report(Exception problem) {
        if (problem != null && !failing) {
            LOGGER.warning("The copies that protect the files of the LOCAL storage from a power cut cannot be written ("
                    + problem + "). Check the free space and the rights of the plugin folder, PRISMARIN keeps trying.");
        }
        failing = problem != null;
    }

    private void flush(Path file) throws IOException {
        Change change;
        String text;
        synchronized (this) {
            change = changes.get(file);
            if (change == null) {
                return;
            }
            text = change.text;
        }
        Path next = sibling(file, COPY + ".new");
        boolean gone = Files.notExists(file);
        if (!gone) {
            disk.write(next, text);
        }
        synchronized (this) {
            if (changes.get(file) != change) {
                Files.deleteIfExists(next);
                return;
            }
            if (gone) {
                changes.remove(file);
                guarded.remove(file);
                return;
            }
            move(next, sibling(file, COPY));
            if (change.text.equals(text)) {
                changes.remove(file);
            }
        }
    }

    private static void force(Path file, String text) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer content = StandardCharsets.UTF_8.encode(text);
            while (content.hasRemaining()) {
                channel.write(content);
            }
            channel.force(false);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static Path sibling(Path file, String suffix) {
        return file.resolveSibling(file.getFileName() + suffix);
    }
}
