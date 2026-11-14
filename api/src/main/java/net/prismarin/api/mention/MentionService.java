package net.prismarin.api.mention;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface MentionService {

    String PERMISSION_EVERYONE = "prismarin.mentions.everyone";

    boolean enabled(UUID player);

    CompletableFuture<Void> setEnabled(UUID player, boolean enabled);

    default CompletableFuture<Boolean> toggle(UUID player) {
        boolean enabled = !enabled(player);
        return setEnabled(player, enabled).thenApply(unused -> enabled);
    }
}
