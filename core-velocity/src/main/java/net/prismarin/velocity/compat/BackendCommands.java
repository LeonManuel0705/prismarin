package net.prismarin.velocity.compat;

import com.google.gson.JsonObject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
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
    static final long ANSWER_MILLIS = 5_000L;

    private record Report(Set<String> labels, long received) {
    }

    private record Question(UUID carrier, long sent) {
    }

    private final ModerationChannel channel;
    private final LongSupplier clock;
    private final Set<String> watched = ConcurrentHashMap.newKeySet();
    private final Map<String, Report> reports = new ConcurrentHashMap<>();
    private final Map<String, Question> open = new ConcurrentHashMap<>();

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
        Report report = reports.get(server);
        return report != null && !unanswered(server, clock.getAsLong()) && report.labels().contains(label);
    }

    public Map<String, Set<String>> reports() {
        long now = clock.getAsLong();
        Map<String, Set<String>> current = new TreeMap<>();
        reports.forEach((server, report) -> {
            if (!report.labels().isEmpty() && !unanswered(server, now)) {
                current.put(server, new TreeSet<>(report.labels()));
            }
        });
        return current;
    }

    Optional<JsonObject> query(UUID player, String server, boolean firstOnServer) {
        if (watched.isEmpty()) {
            return Optional.empty();
        }
        long now = clock.getAsLong();
        AtomicBoolean due = new AtomicBoolean();
        open.compute(server, (name, question) -> {
            if (question != null && now - question.sent() < ANSWER_MILLIS) {
                return question;
            }
            if (question != null) {
                reports.remove(name);
            }
            Report report = reports.get(name);
            if (report != null && !firstOnServer && now - report.received() < ASK_AGAIN_MILLIS) {
                return null;
            }
            due.set(true);
            return new Question(player, now);
        });
        return due.get() ? Optional.of(CommandReports.query(player, watched)) : Optional.empty();
    }

    void report(String server, JsonObject message) {
        Set<String> labels = new TreeSet<>(CommandReports.labels(message.get("labels")));
        labels.retainAll(watched);
        reports.put(server, new Report(Set.copyOf(labels), clock.getAsLong()));
        open.remove(server);
    }

    private boolean unanswered(String server, long now) {
        Question question = open.get(server);
        return question != null && now - question.sent() >= ANSWER_MILLIS;
    }

    private void forget(UUID carrier) {
        open.values().removeIf(question -> question.carrier().equals(carrier));
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        Player player = event.getPlayer();
        forget(player.getUniqueId());
        player.getCurrentServer().ifPresent(connection -> {
            boolean first = connection.getServer().getPlayersConnected().stream()
                    .allMatch(other -> other.getUniqueId().equals(player.getUniqueId()));
            query(player.getUniqueId(), connection.getServerInfo().getName(), first)
                    .ifPresent(message -> channel.sendCommandQuery(player, message));
        });
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        forget(event.getPlayer().getUniqueId());
    }
}
