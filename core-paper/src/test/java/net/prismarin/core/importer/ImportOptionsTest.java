// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ImportOptionsTest {

    @Test
    void theFlagsComeInAnyOrderAndCase() {
        assertEquals(Optional.of(new ImportOptions(false, false)), parse("import", "essentials"));
        assertEquals(Optional.of(new ImportOptions(true, false)), parse("Import", "Essentials", "--Dry-Run"));
        assertEquals(Optional.of(new ImportOptions(false, true)), parse("import", "essentials", "--again"));
        assertEquals(Optional.of(new ImportOptions(true, true)),
                parse("import", "essentials", "--again", "--dry-run"));
    }

    @Test
    void aTypoNeverStartsAnImport() {
        assertEquals(Optional.empty(), parse("import"));
        assertEquals(Optional.empty(), parse("import", "huskhomes"));
        assertEquals(Optional.empty(), parse("import", "essentials", "--dryrun"));
        assertEquals(Optional.empty(), parse("import", "essentials", "dry-run"));
        assertEquals(Optional.empty(), parse("import", "essentials", "--dry-run", "now"));
    }

    @Test
    void onlyTheImportWordAsksForIt() {
        assertTrue(ImportOptions.asked(new String[] {"IMPORT"}));
        assertFalse(ImportOptions.asked(new String[] {"info"}));
        assertFalse(ImportOptions.asked(new String[0]));
    }

    @Test
    void everyFlagIsSuggestedOnce() {
        assertEquals(List.of("essentials"), suggest("import", "e"));
        assertEquals(List.of(), suggest("import", "h"));
        assertEquals(List.of("--dry-run", "--again"), suggest("import", "essentials", ""));
        assertEquals(List.of("--again"), suggest("import", "essentials", "--dry-run", ""));
        assertEquals(List.of("--dry-run"), suggest("import", "essentials", "--d"));
        assertEquals(List.of(), suggest("import", "essentials", "--dry-run", "--again", ""));
        assertEquals(List.of(), suggest("import", "cmi", ""));
        assertEquals(List.of(), suggest("import"));
    }

    private static Optional<ImportOptions> parse(String... args) {
        return ImportOptions.parse(args);
    }

    private static List<String> suggest(String... args) {
        return ImportOptions.suggestions(args);
    }
}
