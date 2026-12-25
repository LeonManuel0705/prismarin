// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.helpers.MessageFormatter;

final class Logs {

    private static final Pattern ADDRESS = Pattern.compile("://\\S");

    private final List<String> lines = new CopyOnWriteArrayList<>();
    private final Logger logger = mock(Logger.class, withSettings().stubOnly().defaultAnswer(call -> {
        Object[] arguments = call.getArguments();
        if (arguments.length > 0 && arguments[0] instanceof String pattern) {
            Object[] values = Arrays.copyOfRange(arguments, 1, arguments.length);
            lines.add(call.getMethod().getName() + " " + MessageFormatter.arrayFormat(pattern, values).getMessage());
            for (Object value : values) {
                if (value instanceof Throwable error) {
                    lines.add("stack trace " + error);
                }
            }
        }
        return null;
    }));

    Logger logger() {
        return logger;
    }

    List<String> lines() {
        return List.copyOf(lines);
    }

    List<String> warnings() {
        return lines.stream().filter(line -> line.startsWith("warn ")).map(line -> line.substring(5)).toList();
    }

    boolean leaked() {
        return lines.stream().anyMatch(line -> line.contains(FakeDiscord.TOKEN)
                || ADDRESS.matcher(line).find());
    }
}
