// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

public final class StorageException extends RuntimeException {

    private static final int MAX_CAUSES = 16;
    private static final StackTraceElement[] NO_CALLS = {};

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }

    // Every player on the server can meet the same outage at once. Where the code asked the database says nothing about
    // it, so the reasons stay and the long lists of calls go.
    static StorageException outage(String message, Throwable cause) {
        StorageException outage = new StorageException(message, cause);
        Throwable part = outage;
        for (int depth = 0; part != null && depth < MAX_CAUSES; depth++) {
            part.setStackTrace(NO_CALLS);
            part = part.getCause();
        }
        return outage;
    }
}
