// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.warp.Warp;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.travel.TravelService;
import org.bukkit.entity.Player;

@Singleton
public final class WarpTeleports {

    private final PrismarinCorePlugin plugin;
    private final PaperWarps warps;
    private final WarpTexts texts;

    @Inject
    public WarpTeleports(PrismarinCorePlugin plugin, PaperWarps warps, WarpTexts texts) {
        this.plugin = plugin;
        this.warps = warps;
        this.texts = texts;
    }

    static String retry(WarpSettings settings, Warp warp) {
        return settings.command("warp") ? TravelService.command("warp") + " " + warp.name() + " "
                + TravelService.UNSAFE_FLAG : null;
    }

    public void teleport(Player player, String name, boolean unsafe) {
        warps.warp(name).whenComplete((found, error) -> {
            if (!plugin.isEnabled()) {
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (error != null) {
                    plugin.getLogger().warning("A warp teleport failed: " + error);
                    texts.send(player, "warps.failed");
                    return;
                }
                if (found.isEmpty() || warps.access(player, found.get()) == WarpAccess.HIDDEN) {
                    texts.send(player, "warps.not-found", Placeholder.unparsed("warp", name));
                    return;
                }
                Warp warp = found.get();
                if (!warps.permitted(player, warp)) {
                    texts.send(player, "warps.locked", Placeholder.component("warp", texts.name(warp)));
                    return;
                }
                warps.teleport(player, warp, unsafe, retry(warps.settings(), warp));
            });
        });
    }
}
