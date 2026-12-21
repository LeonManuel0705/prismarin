package net.prismarin.core.profile;

import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;

public final class JoinLines {

    private static final Set<String> VANILLA_KEYS = Set.of("multiplayer.player.joined",
            "multiplayer.player.joined.renamed", "multiplayer.player.left");

    private JoinLines() {
        throw new AssertionError();
    }

    public static boolean announce(boolean hidden, Component message) {
        return !hidden && message instanceof TranslatableComponent translatable
                && VANILLA_KEYS.contains(translatable.key());
    }
}
