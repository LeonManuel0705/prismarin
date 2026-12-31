// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SafeFilesTest {

    private static final Duration NEVER = Duration.ofHours(1);

    @TempDir
    Path folder;

    private final List<String> forced = new CopyOnWriteArrayList<>();
    private final List<Thread> threads = new CopyOnWriteArrayList<>();
    private Path file;
    private Path copy;
    private SafeFiles files;

    @BeforeEach
    void setUp() {
        file = folder.resolve("a.json");
        copy = folder.resolve("a.json.bak");
        files = files(NEVER);
    }

    @AfterEach
    void tearDown() {
        files.close();
    }

    private SafeFiles files(Duration delay) {
        return new SafeFiles(text -> text.startsWith("good"), this::force, delay);
    }

    private void force(Path target, String text) throws IOException {
        forced.add(text);
        threads.add(Thread.currentThread());
        Files.writeString(target, text);
    }

    private List<String> names() throws IOException {
        try (var found = Files.list(folder)) {
            return found.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void aWriterNeverWaitsForTheDiskAndRepeatedWritesAreForcedOnce() throws IOException {
        for (int i = 0; i < 50; i++) {
            files.write(file, "good " + i);
        }

        assertEquals("good 49", Files.readString(file));
        assertEquals(List.of(), forced);

        files.close();

        assertEquals(List.of("good 49"), forced);
        assertFalse(threads.contains(Thread.currentThread()));
        assertEquals("good 49", Files.readString(copy));
        assertEquals(List.of("a.json", "a.json.bak"), names());
    }

    @Test
    void theCopyFollowsShortlyAfterwards() throws Exception {
        files = files(Duration.ofMillis(20));
        files.write(file, "good");

        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (Files.notExists(copy) && System.nanoTime() < limit) {
            Thread.sleep(5);
        }
        assertEquals(Optional.of("good"), files.copy(file));
        assertEquals("good", Files.readString(copy));
    }

    @Test
    void aSaveIsOnTheDiskWhenItReturns() throws IOException {
        files.writeThrough(file, "good");

        assertEquals(List.of("good"), forced);
        assertEquals(List.of(Thread.currentThread()), threads);
        assertEquals("good", Files.readString(copy));
        assertEquals("good", Files.readString(file));

        files.write(file, "good 2");
        assertEquals(List.of("good"), forced);
    }

    @Test
    void aFileOfAnOlderVersionIsSecuredBeforeItsFirstChange() throws IOException {
        Files.writeString(file, "good old");
        Files.writeString(copy, "good ancient");

        files.write(file, "good new");
        files.write(file, "good newer");

        assertEquals(List.of("good old"), forced);
        assertEquals("good old", Files.readString(copy));
    }

    @Test
    void aBrokenFileNeverReplacesItsCopy() throws IOException {
        Files.writeString(file, "");
        Files.writeString(copy, "good");

        files.write(file, "good new");

        assertEquals("good", Files.readString(copy));
    }

    @Test
    void aSaveWinsAgainstAnOlderCopyThatIsStillOnItsWay() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        files = new SafeFiles(text -> true, (target, text) -> {
            if (text.equals("booking")) {
                started.countDown();
                await(release);
            }
            Files.writeString(target, text);
        }, Duration.ofMillis(1));
        files.write(file, "booking");
        assertTrue(started.await(10, TimeUnit.SECONDS));

        files.writeThrough(file, "save");
        release.countDown();
        files.close();

        assertEquals("save", Files.readString(copy));
        assertEquals(List.of("a.json", "a.json.bak"), names());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void aDeletedFileTakesItsCopyWithIt() throws IOException {
        files.writeThrough(file, "good");
        files.write(file, "good 2");
        assertTrue(files.delete(file));
        assertFalse(files.delete(file));
        files.close();
        assertEquals(List.of(), names());

        files.write(file, "good again");
        Files.delete(file);
        files.close();
        assertFalse(Files.exists(copy));
    }

    @Test
    void theCopyOfAFileDeletedByHandDoesNotComeBack() throws IOException {
        Files.writeString(copy, "good old");

        files.write(file, "good new");

        assertEquals(Optional.of("good new"), files.copy(file));
        assertFalse(Files.exists(copy));
    }

    @Test
    void aCopyThatFailedIsTriedAgain() throws Exception {
        AtomicBoolean full = new AtomicBoolean(true);
        CountDownLatch failed = new CountDownLatch(2);
        files = new SafeFiles(text -> true, (target, text) -> {
            if (full.get()) {
                failed.countDown();
                throw new IOException("no space left");
            }
            Files.writeString(target, text);
        }, Duration.ofMillis(1));

        files.write(file, "good");
        assertTrue(failed.await(10, TimeUnit.SECONDS));
        full.set(false);
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (Files.notExists(copy) && System.nanoTime() < limit) {
            Thread.sleep(5);
        }

        assertEquals("good", Files.readString(copy));
    }

    @Test
    void aCopyThatCannotBeWrittenCostsNoSaveAndNoBooking() throws IOException {
        AtomicBoolean blocked = new AtomicBoolean(true);
        files = new SafeFiles(text -> true, (target, text) -> {
            if (blocked.get()) {
                throw new IOException("held by a virus scanner");
            }
            Files.writeString(target, text);
        }, NEVER);
        Path other = folder.resolve("b.json");
        Files.writeString(file, "old");
        Files.writeString(other, "old");

        files.writeThrough(file, "save");
        files.write(other, "booking");

        assertEquals("save", Files.readString(file));
        assertEquals("booking", Files.readString(other));
        assertEquals(List.of("a.json", "b.json"), names());

        blocked.set(false);
        files.close();
        assertEquals("save", Files.readString(copy));
        assertEquals("booking", Files.readString(folder.resolve("b.json.bak")));
    }

    // Only Windows refuses to replace a file that is open.
    @Test
    void aCopyThatSomebodyHoldsCostsNoSave() throws IOException {
        files.writeThrough(file, "good");
        try (FileInputStream held = new FileInputStream(copy.toFile())) {
            files.writeThrough(file, "good 2");
            assertEquals("good 2", Files.readString(file));
            assertEquals('g', held.read());
        }

        files.close();
        assertEquals("good 2", Files.readString(copy));
    }

    @Test
    void theSameBrokenFileIsKeptOnce() throws IOException {
        Files.writeString(file, "x");
        assertEquals(new SafeFiles.Kept(folder.resolve("a.json.broken"), true), files.keep(file));
        assertEquals(new SafeFiles.Kept(folder.resolve("a.json.broken"), false), files.keep(file));
        Files.writeString(file, "y");
        assertEquals(new SafeFiles.Kept(folder.resolve("a.json.broken-2"), true), files.keep(file));
        assertEquals("x", Files.readString(folder.resolve("a.json.broken")));
    }
}
