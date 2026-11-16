package net.prismarin.core.api.settings;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.bukkit.entity.Player;

public interface SettingStore {

    CompletableFuture<Optional<String>> load(Player player);

    CompletableFuture<Void> save(Player player, String option);

    static SettingStore of(Function<Player, Optional<String>> read,
                           BiFunction<Player, String, CompletableFuture<Void>> write) {
        Objects.requireNonNull(read, "read");
        Objects.requireNonNull(write, "write");
        return new SettingStore() {
            @Override
            public CompletableFuture<Optional<String>> load(Player player) {
                return CompletableFuture.completedFuture(read.apply(player));
            }

            @Override
            public CompletableFuture<Void> save(Player player, String option) {
                return write.apply(player, option);
            }
        };
    }
}
