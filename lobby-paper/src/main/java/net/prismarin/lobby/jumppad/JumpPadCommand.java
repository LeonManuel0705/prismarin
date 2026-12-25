// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.jumppad;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.util.PressurePlates;
import net.prismarin.lobby.world.LobbyWorlds;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class JumpPadCommand implements TabExecutor {

    public static final String PERMISSION = "prismarin.lobby.jumppad";

    private static final List<String> SPEEDS = List.of("0.5", "1.0", "1.5", "2.0", "2.5", "3.0");

    private final LobbyPlugin plugin;
    private final JumpPads pads;
    private final LobbyWorlds worlds;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final CoreConfig config;

    @Inject
    public JumpPadCommand(LobbyPlugin plugin, JumpPads pads, LobbyWorlds worlds, LocaleService locale,
                          ProfileService profiles, CoreConfig config) {
        this.plugin = plugin;
        this.pads = pads;
        this.worlds = worlds;
        this.locale = locale;
        this.profiles = profiles;
        this.config = config;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            send(sender, "general.no-permission");
            return true;
        }
        switch (JumpPadArguments.parse(args)) {
            case JumpPadArguments.Create create -> create(sender, create);
            case JumpPadArguments.Remove remove -> remove(sender, remove.id());
            case JumpPadArguments.Listing ignored -> list(sender);
            case JumpPadArguments.Reload ignored -> reload(sender);
            case JumpPadArguments.Invalid invalid -> send(sender, invalid.messageKey(),
                    Placeholder.unparsed("id", invalid.value()), Placeholder.unparsed("value", invalid.value()),
                    Placeholder.unparsed("max", decimal(JumpPadMath.MAX_SPEED, language(sender))));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(JumpPadArguments.ACTIONS, args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("remove") && args.length == 2) {
            return filter(pads.file().pads().stream().map(JumpPad::id).toList(), args[1]);
        }
        if (action.equals("create") && (args.length == 3 || args.length == 4)) {
            return filter(SPEEDS, args[args.length - 1]);
        }
        return List.of();
    }

    private void create(CommandSender sender, JumpPadArguments.Create create) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        if (!writable(sender)) {
            return;
        }
        if (pads.file().taken(create.id())) {
            send(sender, "lobby.jump-pad.exists", Placeholder.unparsed("id", create.id()));
            return;
        }
        Optional<Block> plate = PressurePlates.find(player);
        if (plate.isEmpty()) {
            send(sender, "lobby.jump-pad.no-plate");
            return;
        }
        Block block = plate.get();
        Optional<JumpPad> existing = pads.index().at(block.getWorld().getName(), block.getX(), block.getY(),
                block.getZ());
        if (existing.isPresent()) {
            send(sender, "lobby.jump-pad.taken", Placeholder.unparsed("id", existing.get().id()));
            return;
        }
        JumpPadStyle defaults = pads.file().defaults();
        JumpPad pad = new JumpPad(create.id(), block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                player.getLocation().getYaw(), defaults.withLaunch(create.power().orElse(defaults.power()),
                        create.height().orElse(defaults.height())));
        pads.put(pad);
        Locale language = language(sender);
        List<Component> replies = new ArrayList<>();
        replies.add(locale.render("lobby.jump-pad.created", language, Placeholder.unparsed("id", pad.id()),
                Placeholder.unparsed("power", decimal(pad.style().power(), language)),
                Placeholder.unparsed("height", decimal(pad.style().height(), language))));
        if (!worlds.isLobbyWorld(block.getWorld())) {
            replies.add(locale.render("lobby.jump-pad.not-lobby-world", language,
                    Placeholder.unparsed("world", block.getWorld().getName())));
        }
        save(sender, replies);
    }

    private void remove(CommandSender sender, String id) {
        if (!writable(sender)) {
            return;
        }
        if (!pads.file().taken(id)) {
            send(sender, "lobby.jump-pad.unknown", Placeholder.unparsed("id", id));
            return;
        }
        pads.remove(id);
        save(sender, List.of(render(sender, "lobby.jump-pad.removed", Placeholder.unparsed("id", id))));
    }

    private void list(CommandSender sender) {
        List<JumpPad> placed = pads.file().pads();
        List<JumpPadCombination> combinations = pads.file().combinations();
        if (placed.isEmpty() && combinations.isEmpty()) {
            send(sender, "lobby.jump-pad.list-empty");
            return;
        }
        Locale language = language(sender);
        sender.sendMessage(locale.render("lobby.jump-pad.list-header", language,
                Placeholder.unparsed("count", Numbers.format(placed.size(), language)),
                Placeholder.unparsed("combinations", Numbers.format(combinations.size(), language))));
        for (JumpPad pad : placed) {
            sender.sendMessage(locale.render("lobby.jump-pad.list-pad", language, Placeholder.unparsed("id", pad.id()),
                    Placeholder.unparsed("world", pad.world()), Placeholder.unparsed("x", Integer.toString(pad.x())),
                    Placeholder.unparsed("y", Integer.toString(pad.y())),
                    Placeholder.unparsed("z", Integer.toString(pad.z())),
                    Placeholder.unparsed("power", decimal(pad.style().power(), language)),
                    Placeholder.unparsed("height", decimal(pad.style().height(), language))));
        }
        for (JumpPadCombination combination : combinations) {
            sender.sendMessage(locale.render("lobby.jump-pad.list-combination", language,
                    Placeholder.unparsed("id", combination.id()), Placeholder.unparsed("plate", combination.plate()),
                    Placeholder.unparsed("block", combination.block()),
                    Placeholder.unparsed("power", decimal(combination.style().power(), language)),
                    Placeholder.unparsed("height", decimal(combination.style().height(), language)),
                    Placeholder.component("state", locale.render(combination.enabled() ? "lobby.jump-pad.state-on"
                            : "lobby.jump-pad.state-off", language))));
        }
    }

    private void reload(CommandSender sender) {
        pads.reload().whenComplete((fresh, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not reload " + JumpPadsFile.FILE_NAME, error);
                send(sender, "lobby.jump-pad.reload-failed");
                return;
            }
            pads.use(fresh);
            if (!fresh.readable()) {
                send(sender, "lobby.jump-pad.unreadable");
                return;
            }
            Locale language = language(sender);
            sender.sendMessage(locale.render("lobby.jump-pad.reloaded", language,
                    Placeholder.unparsed("count", Numbers.format(fresh.pads().size(), language)),
                    Placeholder.unparsed("combinations", Numbers.format(fresh.combinations().stream()
                            .filter(JumpPadCombination::enabled).count(), language))));
            if (!fresh.warnings().isEmpty()) {
                sender.sendMessage(locale.render("lobby.jump-pad.reload-problems", language,
                        Placeholder.unparsed("count", Numbers.format(fresh.warnings().size(), language))));
            }
        }));
    }

    private boolean writable(CommandSender sender) {
        if (pads.file().readable()) {
            return true;
        }
        send(sender, "lobby.jump-pad.unreadable");
        return false;
    }

    private void save(CommandSender sender, List<Component> replies) {
        pads.save().whenComplete((done, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save " + JumpPadsFile.FILE_NAME, error);
                send(sender, "lobby.jump-pad.failed");
                return;
            }
            replies.forEach(sender::sendMessage);
        }));
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    private Component render(CommandSender sender, String key, TagResolver... resolvers) {
        return locale.render(key, language(sender), resolvers);
    }

    private void send(CommandSender sender, String key, TagResolver... resolvers) {
        sender.sendMessage(render(sender, key, resolvers));
    }

    private static String decimal(double value, Locale language) {
        NumberFormat format = NumberFormat.getNumberInstance(language);
        format.setMinimumFractionDigits(1);
        format.setMaximumFractionDigits(2);
        return format.format(value);
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
