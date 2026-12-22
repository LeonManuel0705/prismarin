package net.prismarin.core.network;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.GameState;
import net.prismarin.api.server.ServerStatus;

public final class GameStateNames {

    private GameStateNames() {
        throw new AssertionError();
    }

    public static Component render(LocaleService locale, ServerStatus status, Locale target) {
        return locale.render(key(status), target);
    }

    static String key(ServerStatus status) {
        if (status.full() && status.state().joinable()) {
            return "game-state.full";
        }
        return status.state() == GameState.UNKNOWN ? "network.card.online"
                : "game-state." + status.state().name().toLowerCase(Locale.ROOT);
    }
}
