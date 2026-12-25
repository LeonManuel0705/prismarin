// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.core.locale.PlayerLocales;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.action.ItemAction;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.api.LobbyNpcClick;
import net.prismarin.lobby.util.ConfigText;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.text.Numbers;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

@Singleton
public final class LobbyNpcCommand implements TabExecutor {

    public static final String PERMISSION = "prismarin.lobby.npc";

    private static final Set<String> ID_ACTIONS = Set.of("remove", "move", "skin", "name");

    private final LobbyPlugin plugin;
    private final LobbyNpcs npcs;
    private final NpcSkins skins;
    private final LocaleService locale;
    private final ProfileService profiles;
    private final ConfigText texts;
    private final CoreConfig config;
    private final ServerDirectory directory;

    @Inject
    public LobbyNpcCommand(LobbyPlugin plugin, LobbyNpcs npcs, NpcSkins skins, LocaleService locale,
                           ProfileService profiles, ConfigText texts, CoreConfig config, ServerDirectory directory) {
        this.plugin = plugin;
        this.npcs = npcs;
        this.skins = skins;
        this.locale = locale;
        this.profiles = profiles;
        this.texts = texts;
        this.config = config;
        this.directory = directory;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            send(sender, "general.no-permission");
            return true;
        }
        switch (NpcArguments.parse(args)) {
            case NpcArguments.Invalid invalid -> send(sender, invalid.messageKey(),
                    Placeholder.unparsed("id", invalid.value()), Placeholder.unparsed("player", invalid.value()));
            case NpcArguments.Create create -> create(sender, create);
            case NpcArguments.Remove remove -> remove(sender, remove.id());
            case NpcArguments.Move move -> move(sender, move.id());
            case NpcArguments.Skin skin -> skin(sender, skin);
            case NpcArguments.Name name -> name(sender, name);
            case NpcArguments.Listing listing -> list(sender);
            case NpcArguments.Reload reload -> reload(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(NpcArguments.ACTIONS, args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && ID_ACTIONS.contains(action)) {
            return filter(npcs.npcs().stream().map(LobbyNpc::id).filter(npcs::saved).toList(), args[1]);
        }
        if (args.length == 3 && action.equals("create")) {
            return filter(groups(), args[2]);
        }
        if (args.length == 3 && action.equals("skin")) {
            return filter(plugin.getServer().getOnlinePlayers().stream()
                    .filter(player -> !(sender instanceof Player viewer) || viewer.canSee(player))
                    .map(Player::getName)
                    .toList(), args[2]);
        }
        return List.of();
    }

    private void create(CommandSender sender, NpcArguments.Create create) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        if (!writable(sender)) {
            return;
        }
        if (npcs.npc(create.id()).isPresent() || npcs.file().taken(create.id())) {
            send(sender, "lobby.npc.exists", Placeholder.unparsed("id", create.id()));
            return;
        }
        String group = create.group();
        if (!group.isEmpty() && directory.byGroup(group).isEmpty()) {
            send(sender, "lobby.npc.unknown-group", Placeholder.unparsed("group", group));
            return;
        }
        String action = group.isEmpty() ? ItemAction.Type.MENU.id() + ": " + ItemAction.MENU_NAVIGATOR
                : ItemAction.Type.GROUP.id() + ": " + group;
        LobbyNpc npc = LobbyNpc.at(create.id(), player.getLocation())
                .withGroup(group)
                .withActions(LobbyNpcClick.RIGHT_CLICK, List.of(action));
        npcs.place(npc);
        if (group.isEmpty()) {
            save(sender, "lobby.npc.created", Placeholder.unparsed("id", npc.id()));
        } else {
            save(sender, "lobby.npc.created-group", Placeholder.unparsed("id", npc.id()),
                    Placeholder.component("group", groupName(group)));
        }
    }

    private void remove(CommandSender sender, String id) {
        if (!writable(sender) || external(sender, id)) {
            return;
        }
        if (!npcs.remove(id)) {
            send(sender, "lobby.npc.unknown", Placeholder.unparsed("id", id));
            return;
        }
        save(sender, "lobby.npc.removed", Placeholder.unparsed("id", id));
    }

    private void move(CommandSender sender, String id) {
        if (!(sender instanceof Player player)) {
            send(sender, "general.players-only");
            return;
        }
        Optional<LobbyNpc> found = editable(sender, id);
        if (found.isEmpty()) {
            return;
        }
        npcs.place(found.get().withLocation(player.getLocation()));
        save(sender, "lobby.npc.moved", Placeholder.unparsed("id", id));
    }

    private void skin(CommandSender sender, NpcArguments.Skin request) {
        if (editable(sender, request.id()).isEmpty()) {
            return;
        }
        send(sender, "lobby.npc.skin-loading", Placeholder.unparsed("player", request.player()));
        skins.fetch(request.player()).whenComplete((skin, error) -> later(() -> {
            if (error != null || skin == null || skin.isEmpty()) {
                send(sender, "lobby.npc.skin-unknown", Placeholder.unparsed("player", request.player()));
                return;
            }
            Optional<LobbyNpc> current = editable(sender, request.id());
            if (current.isEmpty()) {
                return;
            }
            npcs.place(current.get().withSkin(skin.get()));
            save(sender, "lobby.npc.skin-set", Placeholder.unparsed("id", request.id()),
                    Placeholder.unparsed("player", skin.get().player()));
        }));
    }

    private void name(CommandSender sender, NpcArguments.Name request) {
        Optional<LobbyNpc> found = editable(sender, request.id());
        if (found.isEmpty()) {
            return;
        }
        npcs.place(found.get().withName(request.text()));
        if (request.text().isEmpty()) {
            save(sender, "lobby.npc.name-cleared", Placeholder.unparsed("id", request.id()));
        } else {
            save(sender, "lobby.npc.named", Placeholder.unparsed("id", request.id()),
                    Placeholder.component("name", texts.render(request.text(), language(sender), null)));
        }
    }

    private void list(CommandSender sender) {
        List<LobbyNpc> all = npcs.npcs();
        if (all.isEmpty()) {
            send(sender, "lobby.npc.list-empty");
            return;
        }
        Locale target = language(sender);
        List<Component> lines = new ArrayList<>();
        lines.add(locale.render("lobby.npc.list-header", target,
                Placeholder.unparsed("count", Numbers.format(all.size(), target))));
        for (LobbyNpc npc : all) {
            LobbyNpc.Position position = npc.position();
            Component group = npc.hasGroup() ? groupName(npc.group()) : locale.render("lobby.npc.no-group", target);
            lines.add(locale.render(npcs.saved(npc.id()) ? "lobby.npc.list-entry" : "lobby.npc.list-plugin", target,
                    Placeholder.unparsed("id", npc.id()),
                    Placeholder.component("group", group),
                    Placeholder.unparsed("world", position.world()),
                    Placeholder.unparsed("x", Long.toString(Math.round(position.x()))),
                    Placeholder.unparsed("y", Long.toString(Math.round(position.y()))),
                    Placeholder.unparsed("z", Long.toString(Math.round(position.z())))));
        }
        lines.forEach(sender::sendMessage);
    }

    private void reload(CommandSender sender) {
        npcs.reload().whenComplete((fresh, error) -> later(() -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not reload " + NpcsFile.FILE_NAME, error);
                send(sender, "lobby.npc.failed");
                return;
            }
            if (!fresh.readable()) {
                send(sender, "lobby.npc.file-broken", Placeholder.unparsed("error", fresh.problem()));
                return;
            }
            Locale target = language(sender);
            send(sender, "lobby.npc.reloaded", Placeholder.unparsed("count",
                    Numbers.format(fresh.npcs().size(), target)));
            if (!fresh.warnings().isEmpty()) {
                send(sender, "lobby.npc.reload-warnings",
                        Placeholder.unparsed("count", Numbers.format(fresh.warnings().size(), target)));
            }
        }));
    }

    private Optional<LobbyNpc> editable(CommandSender sender, String id) {
        if (!writable(sender) || external(sender, id)) {
            return Optional.empty();
        }
        Optional<LobbyNpc> found = npcs.npc(id);
        if (found.isEmpty()) {
            send(sender, "lobby.npc.unknown", Placeholder.unparsed("id", id));
        }
        return found;
    }

    private boolean writable(CommandSender sender) {
        NpcsFile file = npcs.file();
        if (file.readable()) {
            return true;
        }
        send(sender, "lobby.npc.file-broken", Placeholder.unparsed("error", file.problem()));
        return false;
    }

    private boolean external(CommandSender sender, String id) {
        if (!npcs.external(id)) {
            return false;
        }
        send(sender, "lobby.npc.plugin-owned", Placeholder.unparsed("id", id));
        return true;
    }

    private void save(CommandSender sender, String success, TagResolver... resolvers) {
        npcs.save().whenComplete((done, error) -> later(() -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not save " + NpcsFile.FILE_NAME, error);
                send(sender, "lobby.npc.failed");
            } else {
                send(sender, success, resolvers);
            }
        }));
    }

    private void later(Runnable task) {
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    private Component groupName(String group) {
        return locale.format(directory.group(group).map(ServerGroup::displayName).orElse(group));
    }

    private List<String> groups() {
        return Stream.concat(directory.groups().stream().map(ServerGroup::name),
                        directory.servers().stream().map(NetworkServer::group))
                .distinct()
                .sorted()
                .toList();
    }

    private Locale language(CommandSender sender) {
        return sender instanceof Player player ? PlayerLocales.of(player, profiles)
                : Locale.forLanguageTag(config.defaultLocale());
    }

    private void send(CommandSender sender, String key, TagResolver... resolvers) {
        sender.sendMessage(locale.render(key, language(sender), resolvers));
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
