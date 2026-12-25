// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.home.Home;
import net.prismarin.api.warp.Warp;
import net.prismarin.shared.text.TextFormatter;

public final class ImportNames {

    static final String DEFAULT_WARP = "warp";

    private static final int MAX_LENGTH = Math.min(Home.MAX_NAME_LENGTH, Warp.MAX_NAME_LENGTH);
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_ALLOWED = Pattern.compile("[^a-z0-9_-]");
    private static final Pattern LEADING = Pattern.compile("^[_-]+");
    private static final Pattern NUMBERED = Pattern.compile(".+-([1-9][0-9]{0,5})");
    private static final TextFormatter PLAIN = TextFormatter.plain();

    private ImportNames() {
        throw new AssertionError();
    }

    public static String home(String source) {
        return base(source, Home.DEFAULT_NAME);
    }

    public static String warp(String source) {
        String base = base(source, DEFAULT_WARP);
        return Warp.reserved(base) ? base + "_" + DEFAULT_WARP : base;
    }

    public static boolean adjusted(String source, String base) {
        return !source.strip().toLowerCase(Locale.ROOT).equals(base);
    }

    public static String numbered(String base, int number) {
        if (number < 2) {
            return base;
        }
        String suffix = "-" + number;
        return base.substring(0, Math.min(base.length(), MAX_LENGTH - suffix.length())) + suffix;
    }

    public static boolean related(String base, String name) {
        if (name.equals(base)) {
            return true;
        }
        Matcher matcher = NUMBERED.matcher(name);
        return matcher.matches() && numbered(base, Integer.parseInt(matcher.group(1))).equals(name);
    }

    public static String free(String base, Predicate<String> taken) {
        int number = 1;
        while (taken.test(numbered(base, number))) {
            number++;
        }
        return numbered(base, number);
    }

    public static String displayName(String source, String stored) {
        String name = source.strip();
        if (name.equals(stored) || name.indexOf('%') >= 0) {
            return "";
        }
        String escaped = MiniMessage.miniMessage().escapeTags(name);
        boolean readable = PlainTextComponentSerializer.plainText().serialize(PLAIN.format(escaped)).equals(name);
        return readable && escaped.length() <= Warp.MAX_TEXT_LENGTH ? escaped : "";
    }

    private static String base(String source, String fallback) {
        String lower = source.strip().toLowerCase(Locale.ROOT).replace("\u00df", "ss");
        String letters = ACCENTS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFKD)).replaceAll("");
        String allowed = LEADING.matcher(NOT_ALLOWED.matcher(letters).replaceAll("_")).replaceAll("");
        if (allowed.isEmpty()) {
            return fallback;
        }
        return allowed.substring(0, Math.min(allowed.length(), MAX_LENGTH));
    }
}
