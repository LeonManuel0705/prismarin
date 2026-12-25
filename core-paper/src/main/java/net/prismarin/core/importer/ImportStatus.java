// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

public enum ImportStatus {
    CREATED("new"),
    PRESENT("there"),
    KNOWN("imported earlier"),
    MOVED("moved in EssentialsX since"),
    SKIPPED("skipped"),
    FAILED("failed");

    private final String text;

    ImportStatus(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }

    public boolean stored() {
        return this == CREATED || this == PRESENT;
    }
}
