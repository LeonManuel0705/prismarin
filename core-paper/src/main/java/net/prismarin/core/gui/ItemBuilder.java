// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.gui;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.shared.text.LoreWrap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;

public final class ItemBuilder {

    private static final int MOJANG_UUID_VERSION = 4;

    private final ItemStack item;

    public ItemBuilder(Material material) {
        this.item = new ItemStack(material);
    }

    public static ItemBuilder of(Material material) {
        return new ItemBuilder(material);
    }

    public ItemBuilder amount(int amount) {
        item.setAmount(amount);
        return this;
    }

    public ItemBuilder name(Component name) {
        return meta(meta -> meta.displayName(ItemText.sanitize(name)));
    }

    public ItemBuilder name(MiniMessage miniMessage, String raw) {
        return meta(meta -> meta.displayName(ItemText.name(miniMessage, raw)));
    }

    public ItemBuilder name(LocaleService locale, String key, Locale target, TagResolver... resolvers) {
        return name(locale.render(key, target, resolvers));
    }

    public ItemBuilder lore(List<Component> lines) {
        return exactLore(LoreWrap.fit(lines));
    }

    public ItemBuilder exactLore(List<Component> lines) {
        return meta(meta -> meta.lore(lines.stream().map(ItemText::sanitize).toList()));
    }

    public ItemBuilder lore(Component... lines) {
        return lore(List.of(lines));
    }

    public ItemBuilder lore(MiniMessage miniMessage, List<String> raws) {
        return meta(meta -> meta.lore(ItemText.lore(miniMessage, raws)));
    }

    public ItemBuilder lore(LocaleService locale, Locale target, String... keys) {
        return lore(Arrays.stream(keys).map(key -> locale.render(key, target)).toList());
    }

    public ItemBuilder glow(boolean glow) {
        return meta(meta -> meta.setEnchantmentGlintOverride(glow ? Boolean.TRUE : null));
    }

    // Paper asks Mojang for the skin of a head without one, again for every change of the item. Accounts of an offline
    // mode server do not exist there, so the answer is always empty and many joins at once end in "429" errors.
    public ItemBuilder skullOwner(OfflinePlayer owner) {
        if (!skinnable(owner)) {
            return this;
        }
        return meta(meta -> {
            if (meta instanceof SkullMeta skull) {
                skull.setOwningPlayer(owner);
            }
        });
    }

    public ItemBuilder headTexture(String texture) {
        if (texture == null || texture.isBlank()) {
            return this;
        }
        String hash = texture.strip();
        int slash = hash.lastIndexOf('/');
        if (slash >= 0) {
            hash = hash.substring(slash + 1);
        }
        URL url;
        try {
            url = URI.create("https://textures.minecraft.net/texture/" + hash).toURL();
        } catch (MalformedURLException | IllegalArgumentException e) {
            return this;
        }
        PlayerProfile profile = Bukkit.createPlayerProfile(
                UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8)), "prismarin");
        PlayerTextures textures = profile.getTextures();
        textures.setSkin(url);
        profile.setTextures(textures);
        return meta(meta -> {
            if (meta instanceof SkullMeta skull) {
                skull.setOwnerProfile(profile);
            }
        });
    }

    public ItemStack build() {
        return item.clone();
    }

    static boolean skinnable(OfflinePlayer owner) {
        return owner.getUniqueId().version() == MOJANG_UUID_VERSION
                || owner instanceof Player player && !player.getPlayerProfile().getTextures().isEmpty();
    }

    private ItemBuilder meta(Consumer<ItemMeta> action) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            action.accept(meta);
            item.setItemMeta(meta);
        }
        return this;
    }
}
