// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

public record ImportOptions(boolean dryRun, boolean again) {

    public static final String COMMAND = "import";
    public static final String SOURCE = "essentials";
    public static final String DRY_RUN = "--dry-run";
    public static final String AGAIN = "--again";

    public static boolean asked(String[] args) {
        return args.length > 0 && args[0].equalsIgnoreCase(COMMAND);
    }

    public static Optional<ImportOptions> parse(String[] args) {
        if (args.length < 2 || !asked(args) || !args[1].equalsIgnoreCase(SOURCE)) {
            return Optional.empty();
        }
        Set<String> flags = new HashSet<>();
        for (int index = 2; index < args.length; index++) {
            flags.add(args[index].toLowerCase(Locale.ROOT));
        }
        if (!Set.of(DRY_RUN, AGAIN).containsAll(flags)) {
            return Optional.empty();
        }
        return Optional.of(new ImportOptions(flags.contains(DRY_RUN), flags.contains(AGAIN)));
    }

    public static List<String> suggestions(String[] args) {
        if (args.length < 2 || !asked(args)) {
            return List.of();
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return Stream.of(SOURCE).filter(option -> option.startsWith(typed)).toList();
        }
        if (!args[1].equalsIgnoreCase(SOURCE)) {
            return List.of();
        }
        List<String> given = Stream.of(args).skip(2).limit(args.length - 3L).map(String::toLowerCase).toList();
        return Stream.of(DRY_RUN, AGAIN).filter(option -> !given.contains(option) && option.startsWith(typed))
                .toList();
    }
}
