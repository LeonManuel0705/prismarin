// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlProblemTest {

    @TempDir
    Path folder;

    private String describe(byte[] text) throws IOException {
        Path file = Files.write(folder.resolve("config.yml"), text);
        return YamlProblem.describe(assertThrows(IOException.class, () -> LastWorking.YAML.read(file)));
    }

    private String describe(String text) throws IOException {
        return describe(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void namesTheLineAndTheUsualMistakes() throws IOException {
        assertEquals("line 2 is not valid YAML, use spaces instead of a tab", describe("a: 1\n\tb: 2\n"));
        assertEquals("line 2 is not valid YAML, put a text that begins with a character such as % or @ in quotes",
                describe("a: 1\nb: %player%\n"));
        assertEquals("line 2 is not valid YAML, check the spaces in front of it and put a text with a colon in quotes",
                describe("a: 1\nb: time: 12\n"));
        assertEquals("line 3 is not valid YAML, a quote is not closed", describe("a: 1\nb: \"open\n"));
        assertEquals("line 2 is not valid YAML, a bracket is not closed", describe("a: [1, 2\nb: 3\n"));
        assertEquals("line 3 is not valid YAML, check the spaces in front of it and its quotes",
                describe("a:\n  b: 1\n - c\n"));
        assertEquals("line 1 is not valid YAML", describe("broken: ["));
    }

    @Test
    void namesAWrongEncoding() throws IOException {
        assertEquals("it is not saved as UTF-8", describe("name: Prüfung\n".getBytes(StandardCharsets.ISO_8859_1)));
    }

    @Test
    void neverQuotesTheFile() throws IOException {
        for (String text : new String[]{"password: *hunter2\n", "password: \"hunter2\n", "password: hunter2: x\n",
                "password: !hunter2! [\n", "password: %hunter2\n", "hunter2: [a\nb: 1\n", "password: 'a' hunter2\n"}) {
            assertFalse(describe(text).contains("hunter2"), text);
        }
    }
}
