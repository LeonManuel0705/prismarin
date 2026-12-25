// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Locale;
import java.util.Optional;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.gui.ItemBuilder;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.item.LobbyItems;
import net.prismarin.lobby.util.ConfigText;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

@Singleton
public final class ParkourItems {

    public static final String PREFIX = "parkour:";

    private final LobbyPlugin plugin;
    private final LobbyItems lobbyItems;
    private final LocaleService locale;
    private final ProfileService profiles;

    @Inject
    public ParkourItems(LobbyPlugin plugin, LobbyItems lobbyItems, LocaleService locale, ProfileService profiles) {
        this.plugin = plugin;
        this.lobbyItems = lobbyItems;
        this.locale = locale;
        this.profiles = profiles;
    }

    public void check(ParkourSettings settings) {
        for (ParkourSettings.Item item : settings.items()) {
            if (item.enabled() && ConfigText.material(item.material()).isEmpty()) {
                plugin.getLogger().warning(ParkourFile.FILE_NAME + ": items." + item.id() + ".material: '"
                        + item.material() + "' is no item material, using " + fallback(item.id()).name());
            }
        }
    }

    public void give(Player player, ParkourSettings settings) {
        Locale language = PlayerLocales.of(player, profiles);
        PlayerInventory inventory = player.getInventory();
        for (ParkourSettings.Item item : settings.items()) {
            if (!item.enabled()) {
                continue;
            }
            ItemStack current = inventory.getItem(item.slot());
            if (current != null && !current.isEmpty() && !lobbyItems.isLobbyItem(current)) {
                continue;
            }
            String key = "lobby.parkour.item." + item.id();
            ItemStack stack = ItemBuilder.of(ConfigText.material(item.material()).orElseGet(() -> fallback(item.id())))
                    .name(locale.render(key + ".name", language))
                    .lore(locale.render(key + ".lore", language))
                    .build();
            inventory.setItem(item.slot(), lobbyItems.tag(stack, PREFIX + item.id()));
        }
    }

    public Optional<String> action(ItemStack stack) {
        return lobbyItems.itemId(stack).filter(id -> id.startsWith(PREFIX)).map(id -> id.substring(PREFIX.length()));
    }

    private static Material fallback(String id) {
        return ParkourSettings.DEFAULT_ITEMS.stream()
                .filter(item -> item.id().equals(id))
                .findFirst()
                .flatMap(item -> ConfigText.material(item.material()))
                .orElse(Material.PAPER);
    }
}
