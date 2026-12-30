// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

class StorageExceptionTest {

    @Test
    void anOutageSaysWhyInAFewLines() {
        SQLException cause = new SQLException("Connection is not available", "08000", new IOException("refused"));

        StorageException outage = StorageException.outage("the database is away", cause);

        assertSame(cause, outage.getCause());
        StringWriter text = new StringWriter();
        outage.printStackTrace(new PrintWriter(text, true));
        List<String> lines = text.toString().lines().toList();
        assertEquals(3, lines.size(), text.toString());
        assertTrue(lines.get(2).endsWith("java.io.IOException: refused"));
    }

    @Test
    void otherFailuresKeepTheirCalls() {
        assertTrue(new StorageException("broken", new SQLException("syntax")).getStackTrace().length > 0);
    }
}
