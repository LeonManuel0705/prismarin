package net.prismarin.lobby.command;

import java.util.List;
import java.util.Locale;

public final class SetSpawnArguments {

    private static final List<String> CLEAR = List.of("clear", "remove");

    private SetSpawnArguments() {
        throw new AssertionError();
    }

    public static boolean clears(String[] args) {
        return args.length > 0 && CLEAR.contains(args[0].toLowerCase(Locale.ROOT));
    }

    public static List<String> suggestions(String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return CLEAR.stream().limit(1).filter(option -> option.startsWith(prefix)).toList();
    }
}
