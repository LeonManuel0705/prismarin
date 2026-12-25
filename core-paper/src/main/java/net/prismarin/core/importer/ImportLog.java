// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

final class ImportLog implements AutoCloseable {

    static final String FOLDER = "imports";

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");

    private final Path file;
    private final BufferedWriter writer;

    private ImportLog(Path file, BufferedWriter writer) {
        this.file = file;
        this.writer = writer;
    }

    static ImportLog open(Path dataFolder, LocalDateTime now, ImportOptions options) {
        String name = ImportOptions.SOURCE + "-" + STAMP.format(now) + (options.dryRun() ? "-dry-run" : "");
        try {
            Path folder = Files.createDirectories(dataFolder.resolve(FOLDER));
            Path file = folder.resolve(name + ".log");
            for (int number = 2; Files.exists(file); number++) {
                file = folder.resolve(name + "-" + number + ".log");
            }
            return new ImportLog(file, Files.newBufferedWriter(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    Path file() {
        return file;
    }

    void line(String text) {
        try {
            writer.write(text);
            writer.newLine();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    void flush() {
        try {
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            writer.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
