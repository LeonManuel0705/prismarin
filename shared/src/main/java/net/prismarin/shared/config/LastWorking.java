// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.prismarin.shared.platform.StartFailure;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

// Keeps a copy of every settings file a start could read. After a typo the next start uses that copy instead of
// giving up, and the broken file stays as it is.
public final class LastWorking {

    public static final String FOLDER = ".last-working";

    private static final Logger LOGGER = Logger.getLogger(LastWorking.class.getName());

    public static final String EMPTY = "it is empty, delete it if you want the defaults back";

    public static final Check YAML = file -> YamlConfigurationLoader.builder().path(file).build().load();

    @FunctionalInterface
    public interface Check {

        void read(Path file) throws IOException;
    }

    // Compares the broken file with the copy: null when the copy may stand in, otherwise the reason why not.
    @FunctionalInterface
    interface Veto {

        String against(Path broken, Path copy) throws IOException;
    }

    private LastWorking() {
        throw new AssertionError();
    }

    public static Path choose(Path file, Check check) {
        return choose(file, check, (broken, copy) -> null);
    }

    static Path choose(Path file, Check check, Veto veto) {
        String problem = Files.notExists(file) ? null : emptied(file) ? EMPTY : problem(file, check);
        if (problem == null) {
            return file;
        }
        Path copy = copyOf(file);
        if (Files.notExists(copy) || problem(copy, check) != null) {
            throw new StartFailure(file.getFileName() + " cannot be used: " + problem + ".");
        }
        String against = against(file, copy, veto);
        if (against != null) {
            throw new StartFailure(file.getFileName() + " cannot be used: " + problem + ". " + against);
        }
        LOGGER.warning(file.getFileName() + " cannot be used: " + problem + ". PRISMARIN goes on with the settings of"
                + " the last start. Correct the file and restart, it stays as it is until then.");
        return copy;
    }

    // For files whose defaults do no harm. The loader finds no copy then and writes one with the defaults.
    public static Path chooseOrDefaults(Path file, Check check) {
        try {
            return choose(file, check);
        } catch (StartFailure e) {
            Path copy = copyOf(file);
            try {
                Files.deleteIfExists(copy);
            } catch (IOException unused) {
                throw e;
            }
            LOGGER.warning(e.getMessage() + " PRISMARIN goes on with the defaults. Correct the file and restart, it"
                    + " stays as it is until then.");
            return copy;
        }
    }

    public static void remember(Path file) {
        if (isCopy(file) || Files.notExists(file)) {
            return;
        }
        Path copy = copyOf(file);
        try {
            if (Files.exists(copy) && Arrays.equals(Files.readAllBytes(copy), Files.readAllBytes(file))) {
                return;
            }
            Files.createDirectories(copy.getParent());
            Path temporary = copy.resolveSibling(copy.getFileName() + ".tmp");
            Files.copy(file, temporary, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.move(temporary, copy, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.log(Level.FINE, "No copy of " + file.getFileName(), e);
        }
    }

    // A new file may be blank. One that had settings at the last start lost them, for example on a full disk.
    public static boolean emptied(Path file) {
        Path copy = copyOf(file);
        return Files.exists(copy) && blank(file) && !blank(copy);
    }

    public static boolean isCopy(Path file) {
        Path parent = file.toAbsolutePath().getParent();
        return parent != null && parent.endsWith(FOLDER);
    }

    private static Path copyOf(Path file) {
        return file.toAbsolutePath().resolveSibling(FOLDER).resolve(file.getFileName());
    }

    private static boolean blank(Path file) {
        try {
            return Files.readString(file).isBlank();
        } catch (IOException e) {
            return false;
        }
    }

    private static String against(Path file, Path copy, Veto veto) {
        try {
            return veto.against(file, copy);
        } catch (IOException e) {
            throw new StartFailure(file.getFileName() + " cannot be used: " + YamlProblem.describe(e) + ".", e);
        }
    }

    private static String problem(Path file, Check check) {
        try {
            check.read(file);
            return null;
        } catch (IOException e) {
            return YamlProblem.describe(e);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }
}
