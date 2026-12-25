// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.remote;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.moderation.ModerationChannel;
import net.prismarin.shared.network.CommandReports;
import net.prismarin.shared.network.NetworkCalls;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;

@Singleton
public final class CommandOwnerReporter implements PluginMessageListener, Listener {

    private static final int TRIES = 10;
    private static final long RETRY_TICKS = 10L;
    private static final long RESEND_TICKS = 2L;

    private final PrismarinCorePlugin plugin;
    private volatile boolean loaded;
    private Set<String> reported;

    @Inject
    public CommandOwnerReporter(PrismarinCorePlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, ModerationChannel.ID, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTask(plugin, () -> loaded = true);
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        loaded = true;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player carrier, byte[] data) {
        if (!ModerationChannel.ID.equals(channel) || !ModerationChannel.comesFromProxy(plugin.getServer())) {
            return;
        }
        Set<String> labels;
        try {
            JsonObject message = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!CommandReports.QUERY.equals(NetworkCalls.text(message.get("type")))
                    || !carrier.getUniqueId().toString().equals(NetworkCalls.text(message.get("uuid")))) {
                return;
            }
            labels = CommandReports.labels(message.get("labels"));
        } catch (RuntimeException e) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> answer(carrier, labels, TRIES));
    }

    private void answer(Player carrier, Set<String> labels, int tries) {
        if (!carrier.isOnline()) {
            return;
        }
        if (!loaded || !PaperProxyLink.canCarry(carrier)) {
            if (tries > 1) {
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> answer(carrier, labels, tries - 1),
                        RETRY_TICKS);
            }
            return;
        }
        Set<String> owned = CommandOwners.owned(labels, label -> CommandOwners.owner(
                plugin.getServer().getCommandMap().getCommand(label), CommandOwners::prismarin));
        carrier.sendPluginMessage(plugin, ModerationChannel.ID, CommandReports.report(carrier.getUniqueId(), owned)
                .toString().getBytes(StandardCharsets.UTF_8));
        boolean changed = !owned.equals(reported);
        reported = owned;
        if (!changed && owned.isEmpty()) {
            return;
        }
        // Velocity already merged its commands into the client's tree and reads this answer on an async thread.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (changed) {
                plugin.getServer().getOnlinePlayers().forEach(Player::updateCommands);
            } else if (carrier.isOnline()) {
                carrier.updateCommands();
            }
        }, RESEND_TICKS);
    }
}
