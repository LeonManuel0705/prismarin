// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreConfigCommentsTest {

    @TempDir
    Path directory;

    @Test
    void commentsWrittenByVersionOneOneAreReplacedInsteadOfStacked() throws IOException {
        Path file = directory.resolve("config.yml");
        Files.write(file, List.of(
                "server-id: lobby",
                "vanish:",
                "  # No damage while vanished, except the void and /kill.",
                "  invincible: true",
                "essentials:",
                "  # How long /pingtest measures. Minecraft reports a new ping",
                "  # about every 15 seconds, so 30 seconds or more give several real readings.",
                "  pingtest-seconds: 30"));

        CoreConfigComments.apply(file);
        CoreConfigComments.apply(file);

        List<String> lines = Files.readAllLines(file);
        assertEquals(List.of(
                "vanish:",
                "  # No damage while vanished, except the void and /kill.",
                "  # The world border still deals damage too.",
                "  invincible: true"), above(lines, "  invincible: true", 3));
        assertEquals(List.of(
                "essentials:",
                "  # How long /pingtest measures. Minecraft reports a new ping",
                "  # about every 15 seconds, so 30 seconds or more give several real readings.",
                "  # 5 to 300 seconds, other values are moved into that range.",
                "  pingtest-seconds: 30"), above(lines, "  pingtest-seconds: 30", 4));
    }

    private static List<String> above(List<String> lines, String key, int count) {
        int index = lines.indexOf(key);
        return lines.subList(index - count, index + 1);
    }
}
