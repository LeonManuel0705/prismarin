package net.prismarin.velocity.compat;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.velocity.admin.ModerationChannel;

public final class BackendCommands {

    static final long ASK_AGAIN_MILLIS = 60_000L;

    private final ModerationChannel channel;
    private final LongSupplier clock;
    private final Set<String> watched = ConcurrentHashMap.newKeySet();
    private final Map<String, Set<String>> owned = new ConcurrentHashMap<>();
    private final Map<String, Long> asked = new ConcurrentHashMap<>();

    public BackendCommands(ModerationChannel channel, LongSupplier clock) {
        this.channel = channel;
        this.clock = clock;
        channel.handleCommandReports(this::report);
    }

    public void watch(Collection<String> labels) {
        watched.addAll(labels);
    }

    public Set<String> watched() {
        return Set.copyOf(watched);
    }

    public boolean owned(String server, String label) {
        return owned.getOrDefault(server, Set.of()).contains(label);
    }

    public Map<String, Set<String>> reports() {
        Map<String, Set<String>> reports = new TreeMap<>();
        owned.forEach((server, labels) -> {
            if (!labels.isEmpty()) {
                reports.put(server, new TreeSet<>(labels));
            }
        });
        return reports;
    }

    Optional<JsonObject> query(UUID player, String server) {
        if (watched.isEmpty()) {
            return Optional.empty();
        }
        long now = clock.getAsLong();
        AtomicBoolean due = new AtomicBoolean();
        asked.compute(server, (name, last) -> {
            if (last == null || now - last >= ASK_AGAIN_MILLIS) {
                due.set(true);
                return now;
            }
            return last;
        });
        return due.get() ? Optional.of(CommandReports.query(player, watched)) : Optional.empty();
    }

    void report(String server, JsonObject message) {
        Set<String> labels = new TreeSet<>(CommandReports.labels(message.get("labels")));
        labels.retainAll(watched);
        owned.put(server, Set.copyOf(labels));
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        player.getCurrentServer().ifPresent(connection -> query(player.getUniqueId(),
                connection.getServerInfo().getName()).ifPresent(message -> channel.sendCommandQuery(player, message)));
    }
}
