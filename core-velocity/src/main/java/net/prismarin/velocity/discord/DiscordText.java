// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.BitSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DiscordText {

    static final char INVISIBLE = '\u200B';

    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-z_]+)%");
    private static final Pattern RISKY = Pattern.compile("@(?=(everyone|here))|<(?=([@#][!&]?\\d*>?))|\\](?=(\\())",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRET = Pattern.compile("://|webhooks|[A-Za-z0-9_-]{30,}", Pattern.CASE_INSENSITIVE);
    private static final int SHOWN_LENGTH = 40;

    record Rendered(String text, boolean filled) {
    }

    private DiscordText() {
        throw new AssertionError();
    }

    static Matcher placeholders(String template) {
        return PLACEHOLDER.matcher(template);
    }

    static Rendered render(String template, DiscordValues values) {
        StringBuilder text = new StringBuilder();
        BitSet typed = new BitSet();
        Matcher placeholder = PLACEHOLDER.matcher(template);
        boolean used = false;
        boolean filled = false;
        int copied = 0;
        int search = 0;
        while (placeholder.find(search)) {
            String name = placeholder.group(1);
            if (!DiscordEvent.known(name)) {
                search = placeholder.end() - 1;
                continue;
            }
            text.append(template, copied, placeholder.start());
            DiscordValues.Value value = values.get(name);
            int start = text.length();
            text.append(value.text());
            if (value.typed()) {
                typed.set(start, text.length());
            }
            used = true;
            filled |= !value.text().isEmpty();
            copied = placeholder.end();
            search = copied;
        }
        text.append(template, copied, template.length());
        return new Rendered(defuse(text, typed), !used || filled);
    }

    private static String defuse(StringBuilder text, BitSet typed) {
        if (typed.isEmpty()) {
            return text.toString();
        }
        StringBuilder safe = new StringBuilder(text.length());
        Matcher risky = RISKY.matcher(text);
        int copied = 0;
        while (risky.find()) {
            int end = Math.max(risky.end(1), Math.max(risky.end(2), risky.end(3)));
            int firstTyped = typed.nextSetBit(risky.start());
            if (firstTyped >= 0 && firstTyped < end) {
                safe.append(text, copied, risky.end()).append(INVISIBLE);
                copied = risky.end();
            }
        }
        return safe.append(text, copied, text.length()).toString();
    }

    static String cut(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int end = Math.max(0, max);
        return text.substring(0, end > 0 && Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end);
    }

    static String withoutControls(String text) {
        StringBuilder clean = new StringBuilder(text.length());
        text.chars().filter(letter -> letter == '\n' || letter == '\t' || !Character.isISOControl(letter))
                .forEach(letter -> clean.append((char) letter));
        return clean.toString();
    }

    static String shown(Object value) {
        String text = withoutControls(String.valueOf(value)).strip();
        if (SECRET.matcher(text).find()) {
            return "(hidden)";
        }
        return text.length() > SHOWN_LENGTH ? cut(text, SHOWN_LENGTH) + "..." : text;
    }
}
