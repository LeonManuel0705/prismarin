// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api.settings;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.prismarin.api.event.Subscription;
import org.bukkit.entity.Player;

public interface PlayerSettingsService {

    String GROUP_SOCIAL = "social";
    String GROUP_CHAT = "chat";
    String GROUP_GAME = "game";

    Subscription register(PlayerSetting setting);

    Subscription registerGroup(SettingGroup group);

    Optional<PlayerSetting> setting(String key);

    List<PlayerSetting> settings();

    List<SettingGroup> groups();

    boolean visible(Player player, String key);

    CompletableFuture<String> value(Player player, String key);

    CompletableFuture<String> set(Player player, String key, String option);

    CompletableFuture<String> cycle(Player player, String key);

    void open(Player player);

    void open(Player player, Consumer<Player> back);
}
