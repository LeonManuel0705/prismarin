// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.prismarin.shared.network.ArrivalWire;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.shared.network.NetworkCalls;
import net.prismarin.shared.player.PlayerWire;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.server.ServerVisits;

public final class ModerationChannel {

    public static final MinecraftChannelIdentifier ID = MinecraftChannelIdentifier.from("prismarin:moderation");
    public static final String PLAYTIME_KICK = "playtime-kick";

    private static final int MAX_REASON = 32_767;

    public interface ReportHandler {

        void submit(Player reporter, UUID target, String reason);
    }

    public interface PunishHandler {

        void choose(Player staff, UUID target, String template);
    }

    public interface PlayerHandler {

        void state(Player carrier, String server, JsonObject message);

        void query(Player carrier, JsonObject message);
    }

    public record PunishMenuEntry(String id, String icon, String name, List<String> lore) {
    }

    public interface MenuHandler {

        void click(Player staff, int session, String action);
    }

    public interface SocialHandler {

        void handle(Player player, JsonObject message);

        default void query(Player carrier, JsonObject message) {
        }
    }

    public interface RemoteHandler {

        void request(Player carrier, String server, JsonObject message);
    }

    public interface ViolationHandler {

        void violation(Player carrier, String server, JsonObject message);
    }

    private final VanishRegistry vanish;
    private final PlayerLocaleRegistry locales;
    private final ServerVisits visits;
    private final ReportedNicks nicks = new ReportedNicks();
    private volatile OperatorRegistry operators;
    private volatile ReportHandler reports;
    private volatile PunishHandler punishments;
    private volatile SocialHandler social;
    private volatile PlayerHandler players;
    private volatile MenuHandler reportsMenu;
    private volatile RemoteHandler remote;
    private volatile ViolationHandler violations;
    private volatile BiConsumer<String, JsonObject> commandReports;
    private volatile Consumer<Player> reloads;
    private volatile String tablistRival = "";

    public ModerationChannel(VanishRegistry vanish, PlayerLocaleRegistry locales) {
        this(vanish, locales, new ServerVisits(uuid -> Optional.empty()));
    }

    public ModerationChannel(VanishRegistry vanish, PlayerLocaleRegistry locales, ServerVisits visits) {
        this.vanish = vanish;
        this.locales = locales;
        this.visits = visits;
    }

    public ServerVisits visits() {
        return visits;
    }

    public ReportedNicks nicks() {
        return nicks;
    }

    public void handleReports(ReportHandler reports) {
        this.reports = reports;
    }

    public void handlePunishments(PunishHandler punishments) {
        this.punishments = punishments;
    }

    public void handleReportsMenu(MenuHandler reportsMenu) {
        this.reportsMenu = reportsMenu;
    }

    public void sendReportsMenu(Player staff, JsonObject menu) {
        menu.addProperty("type", "reports-menu");
        menu.addProperty("uuid", staff.getUniqueId().toString());
        send(staff, menu);
    }

    public void sendPunishMenu(Player staff, UUID target, String targetName, String title, String head,
                               List<String> headLore, List<PunishMenuEntry> templates) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "punish-menu");
        message.addProperty("uuid", staff.getUniqueId().toString());
        message.addProperty("target", target.toString());
        message.addProperty("target-name", targetName);
        message.addProperty("title", title);
        message.addProperty("head", head);
        message.add("head-lore", strings(headLore));
        JsonArray entries = new JsonArray();
        for (PunishMenuEntry template : templates) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", template.id());
            entry.addProperty("icon", template.icon());
            entry.addProperty("name", template.name());
            entry.add("lore", strings(template.lore()));
            entries.add(entry);
        }
        message.add("templates", entries);
        send(staff, message);
    }

    private static JsonArray strings(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    public void handleRemote(RemoteHandler remote) {
        this.remote = remote;
    }

    public void handleViolations(ViolationHandler violations) {
        this.violations = violations;
    }

    public void handleCommandReports(BiConsumer<String, JsonObject> commandReports) {
        this.commandReports = commandReports;
    }

    public void sendCommandQuery(Player player, JsonObject query) {
        send(player, query);
    }

    public void handleReloads(Consumer<Player> reloads) {
        this.reloads = reloads;
    }

    public void handlePlayers(PlayerHandler players) {
        this.players = players;
    }

    public void handleSocial(SocialHandler social) {
        this.social = social;
    }

    public void sendSocial(Player player, JsonObject message) {
        message.addProperty("uuid", player.getUniqueId().toString());
        send(player, message);
    }

    public void sendReportMenu(Player reporter, UUID target, String shownName, List<ReportMenuEntry> reasons) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "report-menu");
        message.addProperty("uuid", reporter.getUniqueId().toString());
        message.addProperty("target", target.toString());
        message.addProperty("target-name", shownName);
        JsonArray entries = new JsonArray();
        for (ReportMenuEntry reason : reasons) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", reason.id());
            entry.addProperty("name", reason.name());
            entry.addProperty("icon", reason.icon());
            entries.add(entry);
        }
        message.add("reasons", entries);
        send(reporter, message);
    }

    public record ReportMenuEntry(String id, String name, String icon) {
    }

    public void tablistRival(String plugin) {
        this.tablistRival = plugin;
    }

    public void trustOperators(OperatorRegistry operators) {
        this.operators = operators;
    }

    public void sendMute(Player player, long until, String reason, String id, String appeal) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "mute");
        message.addProperty("uuid", player.getUniqueId().toString());
        message.addProperty("until", until);
        message.addProperty("reason", reason);
        message.addProperty("id", id);
        message.addProperty("appeal", appeal);
        send(player, message);
    }

    public void sendUnmute(Player player) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "unmute");
        message.addProperty("uuid", player.getUniqueId().toString());
        send(player, message);
    }

    private void send(Player player, JsonObject message) {
        player.getCurrentServer().ifPresent(connection ->
                connection.sendPluginMessage(ID, message.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        sendArrival(event.getPlayer(), visits.from(event));
    }

    private void sendArrival(Player player, String from) {
        JsonObject message = new JsonObject();
        message.addProperty("type", "arrival");
        message.addProperty("uuid", player.getUniqueId().toString());
        message.addProperty("from", from);
        message.addProperty(ArrivalWire.TABLIST_RIVAL, tablistRival);
        send(player, message);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        nicks.forget(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!event.getIdentifier().equals(ID)) {
            return;
        }
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (!(event.getSource() instanceof ServerConnection connection)) {
            return;
        }
        try {
            JsonObject message = JsonParser.parseString(new String(event.getData(), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            String type = message.get("type").getAsString();
            UUID subject = UUID.fromString(message.get("uuid").getAsString());
            Player carrier = connection.getPlayer();
            OperatorRegistry registry = operators;
            if ("operator".equals(type) && registry != null && carrier.getUniqueId().equals(subject)) {
                registry.update(subject, message.get("op").getAsBoolean());
            }
            if ("locale".equals(type) && carrier.getUniqueId().equals(subject)) {
                locales.update(subject, message.get("locale").getAsString(), connection.getServerInfo().getName());
            }
            ReportHandler handler = reports;
            if ("report".equals(type) && handler != null && carrier.getUniqueId().equals(subject)) {
                handler.submit(carrier, UUID.fromString(message.get("target").getAsString()),
                        message.get("reason").getAsString());
            }
            PunishHandler punish = punishments;
            if ("punish".equals(type) && punish != null && carrier.getUniqueId().equals(subject)) {
                punish.choose(carrier, UUID.fromString(message.get("target").getAsString()),
                        message.get("template").getAsString());
            }
            MenuHandler menuHandler = reportsMenu;
            if ("reports-click".equals(type) && menuHandler != null && carrier.getUniqueId().equals(subject)) {
                menuHandler.click(carrier, message.get("session").getAsInt(), message.get("action").getAsString());
            }
            SocialHandler socialHandler = social;
            if ("social".equals(type) && socialHandler != null && carrier.getUniqueId().equals(subject)) {
                socialHandler.handle(carrier, message);
            }
            if ("social-query".equals(type) && socialHandler != null && carrier.getUniqueId().equals(subject)) {
                socialHandler.query(carrier, message);
            }
            RemoteHandler remoteHandler = remote;
            if (NetworkCalls.REQUEST.equals(type) && remoteHandler != null && carrier.getUniqueId().equals(subject)) {
                remoteHandler.request(carrier, connection.getServerInfo().getName(), message);
            }
            ViolationHandler violationHandler = violations;
            if ("chat-violation".equals(type) && violationHandler != null && carrier.getUniqueId().equals(subject)) {
                violationHandler.violation(carrier, connection.getServerInfo().getName(), message);
            }
            BiConsumer<String, JsonObject> reportHandler = commandReports;
            if (CommandReports.REPORT.equals(type) && reportHandler != null && carrier.getUniqueId().equals(subject)) {
                reportHandler.accept(connection.getServerInfo().getName(), message);
            }
            if (ArrivalWire.RELOADED.equals(type) && carrier.getUniqueId().equals(subject)
                    && carrier.getCurrentServer().filter(current -> current == connection).isPresent()) {
                sendArrival(carrier, visits.from(carrier));
                Consumer<Player> reloadHandler = reloads;
                if (reloadHandler != null) {
                    reloadHandler.accept(carrier);
                }
            }
            if (PlayerWire.STATE.equals(type) && carrier.getUniqueId().equals(subject)) {
                nicks.report(subject, PlayerWire.State.fromJson(message).nick());
            }
            PlayerHandler playerHandler = players;
            if (playerHandler != null && carrier.getUniqueId().equals(subject)) {
                if (PlayerWire.STATE.equals(type)) {
                    playerHandler.state(carrier, connection.getServerInfo().getName(), message);
                } else if (PlayerWire.QUERY.equals(type)) {
                    playerHandler.query(carrier, message);
                }
            }
            if (PLAYTIME_KICK.equals(type) && carrier.getUniqueId().equals(subject)) {
                carrier.disconnect(kickReason(message));
            }
            if ("vanish".equals(type) && carrier.getUniqueId().equals(subject)) {
                vanish.update(subject, message.get("vanished").getAsBoolean(), message.has("level")
                        ? message.get("level").getAsInt() : 1);
            }
        } catch (RuntimeException ignored) {
            return;
        }
    }

    static Component kickReason(JsonObject message) {
        String reason = message.has("reason") && message.get("reason").isJsonPrimitive()
                ? message.get("reason").getAsString() : "";
        if (reason.isEmpty() || reason.length() > MAX_REASON) {
            return Component.empty();
        }
        return GsonComponentSerializer.gson().deserialize(reason);
    }
}
