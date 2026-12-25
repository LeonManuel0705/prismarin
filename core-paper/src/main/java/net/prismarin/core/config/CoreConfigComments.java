// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.prismarin.shared.config.ConfigComments;

public final class CoreConfigComments {

    private static final Map<String, List<String>> PAPER = Map.ofEntries(
            Map.entry("menu", List.of("Sound played when a player clicks a button in a PRISMARIN menu.")),
            Map.entry("compatibility", List.of("What a module does when another plugin already does the same.",
                    "auto: it steps back when a known plugin for it is installed (EssentialsX, CMI, SuperVanish,",
                    "TAB, HuskHomes and others) and leaves a command name to any plugin that registers it too.",
                    "PRISMARIN's command then stays reachable as /prismarincore:<command>.",
                    "keep: the module and its command names stay PRISMARIN's. off: the module is off on this server.",
                    "The console shows on every start what was left to which plugin, so does /prismarin compat.")),
            Map.entry("game-state", List.of("Tells lobbies whether this game server is waiting, running or full.",
                    "Game plugins can set it through the API, otherwise it is read from a placeholder.")),
            Map.entry("game-state.placeholder", List.of("PlaceholderAPI placeholder of your game plugin that shows the",
                    "state, for example %bedwars_state%. Leave empty when a plugin sets the state through the API.")),
            Map.entry("game-state.write-motd", List.of("Puts the state into the server list MOTD so lobbies see it",
                    "without Redis.")),
            Map.entry("game-state.mapping", List.of("Words in the placeholder text that mean each state, compared",
                    "without case and only as whole words, so \"wait\" does not match \"waiting\".")),
            Map.entry("rank-display", List.of(
                    "How the rank appears. %prefix% is the prefix as LuckPerms or a rank plugin sets it,",
                    "%rank% the rank on its own: the LuckPerms meta below, else the prefix without its separator.",
                    "Nicked players run through the same lines, so their fake rank looks exactly like a real one.")),
            Map.entry("rank-display.before-name", List.of(
                    "In front of the name in the tab list, the name tag and chat. Minecraft uses one prefix for tab",
                    "list and name tag. With plain ranks in LuckPerms (\"&cAdmin\") this line adds the separator for",
                    "every rank at once, for example \"%rank% <dark_gray>\u2503</dark_gray>\".")),
            Map.entry("rank-display.alone", List.of(
                    "Where the rank stands alone: sidebar, lobby profile, menus and %prismarin_rank_label%.")),
            Map.entry("rank-display.trim", List.of(
                    "Characters cut off the end of the prefix for %rank%, so \"&cAdmin &8\u2503\" becomes \"Admin\".")),
            Map.entry("rank-display.luckperms-meta", List.of(
                    "LuckPerms meta key that sets %rank% directly, for example",
                    "/lp group admin meta set rank-label \"&cAdmin\". Empty: always the trimmed prefix.")),
            Map.entry("modules.mentions", List.of("Chat mentions: a player whose name is written in chat hears a",
                    "sound, sees who wrote it and sees the name highlighted, see mentions.yml.",
                    "/mentions turns it off for a single player.")),
            Map.entry("modules.settings", List.of("/settings (also /options): one menu with every choice a player",
                    "makes for himself, see settings.yml. Off removes the command and the lobby profile entry,",
                    "the menu stays reachable from the friends and party menus.")),
            Map.entry("modules.stats", List.of("Stats and leaderboards for game plugins, /stats and the",
                    "%prismarin_stat_...% placeholders, see stats.yml.")),
            Map.entry("modules.daily-rewards", List.of("/daily with a login streak, see daily-rewards.yml.")),
            Map.entry("modules.playtime", List.of("Playtime with AFK detection, /playtime, break reminders, an",
                    "auto-kick players can choose and milestone rewards, counted into the stats, see playtime.yml.",
                    "Needs the stats module.")),
            Map.entry("modules.vote-rewards", List.of("Hands out the vote rewards the proxy queued,",
                    "see votes.yml on the proxy.")),
            Map.entry("modules.cosmetics", List.of("Trails, auras, hats and game effects with /cosmetics,",
                    "see cosmetics.yml. Steps aside when another cosmetics plugin is installed.")),
            Map.entry("modules.staff-mode", List.of("/mod for staff, see staff-mode below.")),
            Map.entry("modules.homes", List.of("/home, /sethome, /delhome and /homes with a menu, across the network,",
                    "see homes.yml. Steps aside when EssentialsX, CMI, HuskHomes, zEssentials or AdvancedTeleport",
                    "is installed.")),
            Map.entry("modules.warps", List.of("/warp, /setwarp, /delwarp and /warps with a menu and categories,",
                    "shared by the whole network, see warps.yml. Steps aside when EssentialsX, CMI, HuskHomes,",
                    "zEssentials or AdvancedTeleport is installed.")),
            Map.entry("modules.spawn", List.of("/spawn and /setspawn with one spawn per world, join and respawn at",
                    "the spawn, see spawn.yml. Steps aside when EssentialsSpawn, CMI, HuskHomes, zEssentials or",
                    "AdvancedTeleport is installed.")),
            Map.entry("vanish", List.of("Vanish hides staff completely, like SuperVanish, instead of an invisibility effect.")),
            Map.entry("vanish.silent-containers", List.of("Open chests and other containers without animation or sound.")),
            Map.entry("vanish.silent-blocks", List.of("Break blocks without sound and particles for other players.")),
            Map.entry("vanish.flight", List.of("Allow flying while vanished. It is taken away again on unvanish.")),
            Map.entry("vanish.invincible", List.of("No damage while vanished, except the void and /kill.",
                    "The world border still deals damage too.")),
            Map.entry("vanish.no-hunger", List.of("Food does not drop while vanished.")),
            Map.entry("essentials.pingtest-seconds", List.of("How long /pingtest measures. Minecraft reports a new ping",
                    "about every 15 seconds, so 30 seconds or more give several real readings.",
                    "5 to 300 seconds, other values are moved into that range.")),
            Map.entry("vanish.inspect-inventories", List.of("Right click a player while vanished to watch his inventory,",
                    "armour and off hand live. Needs prismarin.vanish.inspect.")),
            Map.entry("staff-mode", List.of("/mod (or /staff) turns the staff mode on and off. It stays on across servers.")),
            Map.entry("staff-mode.nick", List.of("Staff are nicked while in staff mode and get nicked again after every",
                    "server switch, even when they unnick in between.")),
            Map.entry("staff-mode.vanish", List.of("Staff are vanished while in staff mode. Both options can be on.")),
            Map.entry("vanish.mobs-ignore", List.of("Mobs neither attack nor look at vanished players.")),
            Map.entry("essentials", List.of("Basic admin commands of the essentials module. The whole module steps aside",
                    "when EssentialsX, CMI or zEssentials is installed. Every command has its permission",
                    "prismarin.essentials.<name>, acting on another player needs .others. Vanished players are never",
                    "listed or targeted by players who cannot see them.")),
            Map.entry("essentials.commands", List.of("false removes a single command.")),
            Map.entry("essentials.commands.tpall", List.of("/tpall brings every visible, not vanished player to you.")),
            Map.entry("essentials.commands.tphere", List.of("/tphere <player>")),
            Map.entry("essentials.commands.heal", List.of("/heal [player]: health, hunger, fire and harmful effects.")),
            Map.entry("essentials.commands.feed", List.of("/feed [player]")),
            Map.entry("essentials.commands.fly", List.of("/fly [player] toggles flying. Flight given by vanish stays",
                    "after unvanish once it was toggled with /fly.")),
            Map.entry("essentials.commands.gamemode", List.of("/gm <0-3|s|c|a|sp> [player] plus /gms, /gmc, /gma, /gmsp.")),
            Map.entry("essentials.commands.speed", List.of("/speed <1-10|reset> [player], the fly speed while flying.")),
            Map.entry("essentials.commands.clearinventory", List.of("/clearinventory [player], also /ci. The vanilla",
                    "/clear stays untouched for command blocks and data packs.")),
            Map.entry("essentials.commands.invsee", List.of("/invsee <player>. Changing items needs",
                    "prismarin.essentials.invsee.modify, otherwise it is view only.")),
            Map.entry("essentials.commands.enderchest", List.of("/enderchest [player], also /ec. Other players need",
                    ".others, changing their items .modify.")),
            Map.entry("essentials.commands.time", List.of("/day and /night [world]")),
            Map.entry("essentials.commands.weather", List.of("/sun, /rain and /thunder [world]")),
            Map.entry("essentials.commands.ping", List.of("/ping [player], allowed for everyone by default.")),
            Map.entry("essentials.commands.pingtest", List.of("/pingtest [player] measures the ping for a while,",
                    "allowed for everyone by default.")),
            Map.entry("essentials.commands.list", List.of("/list, also /online and /who. Vanished players only show",
                    "to those who may see them.")),
            Map.entry("essentials.commands.hat", List.of("/hat puts the item in your hand on your head.")),
            Map.entry("essentials.commands.skull", List.of("/skull [name] gives you a player head.")));

    private static final List<String> RETIRED = List.of(
            "when EssentialsX or CMI is installed. Every command has its permission prismarin.essentials.<name>,",
            "acting on another player needs .others. Vanished players are never listed or targeted",
            "by players who cannot see them.",
            "without case.");

    private CoreConfigComments() {
        throw new AssertionError();
    }

    public static void apply(Path file) {
        ConfigComments.apply(file, PAPER, RETIRED);
    }
}
