// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.shared.config.CoreConfig;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class MentionCommand implements TabExecutor {

    public static final String PERMISSION = "prismarin.command.mentions";

    private static final String ON = "on";
    private static final String OFF = "off";
    private static final List<String> STATES = List.of(ON, OFF);

    private final PrismarinCorePlugin plugin;
    private final MentionPreferences preferences;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final CoreConfig config;

    @Inject
    public MentionCommand(PrismarinCorePlugin plugin, MentionPreferences preferences, LocaleService locale,
                          ProfileService profiles, CoreConfig config) {
        this.plugin = plugin;
        this.preferences = preferences;
        this.locale = locale;
        this.profiles = profiles;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(locale.render("general.players-only", Locale.forLanguageTag(config.defaultLocale())));
            return true;
        }
        Locale language = PlayerLocales.of(player, profiles);
        if (!player.hasPermission(PERMISSION)) {
            player.sendMessage(locale.render("general.no-permission", language));
            return true;
        }
        if (args.length > 1 || args.length == 1 && !STATES.contains(args[0].toLowerCase(Locale.ROOT))) {
            player.sendMessage(locale.render("mentions.usage", language));
            return true;
        }
        if (profiles.getCached(player.getUniqueId()).isEmpty()) {
            player.sendMessage(locale.render("general.profile-not-loaded", language));
            return true;
        }
        boolean enabled = args.length == 0 ? !preferences.enabled(player.getUniqueId())
                : args[0].equalsIgnoreCase(ON);
        String name = player.getName();
        preferences.setEnabled(player.getUniqueId(), enabled).whenComplete((unused, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save the mention setting of " + name, error);
            }
            player.sendMessage(locale.render(error != null ? "mentions.failed"
                    : enabled ? "mentions.enabled" : "mentions.disabled", language));
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !sender.hasPermission(PERMISSION)) {
            return List.of();
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return STATES.stream().filter(state -> state.startsWith(typed)).toList();
    }
}
