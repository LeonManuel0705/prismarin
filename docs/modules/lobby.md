# Module `:lobby-paper` (PrismarinLobby)

## Purpose

- Lobby gameplay on the lobby backends: spawn teleport, a protected world, hotbar items (navigator, lobby selector, profile, premium lobby, player hider, nick tool, silent lobby, cosmetics and own items), the server navigator, the profile menu with the language switch, double jump and the animated sidebar.
- Floating leaderboards, clickable NPCs, parkour courses and jump pads, each with its own file and command.
- No storage and no libraries of its own: everything comes from PrismarinCore at runtime (`depend: [PrismarinCore]`, all project dependencies are `compileOnly`).
- Admins lift the protection for themselves with the build mode and set spawns and void heights in game.

## Architecture

`LobbyPlugin.onEnable` takes the core injector from `CoreApi.get()` and creates a child injector with `LobbyModule`, which binds the lobby services and provides `LobbySettings`, `LocationsFile`, `LeaderboardsFile`, `ParkourFile`, `JumpPadsFile`, `ParkourTracker` and `ParkourRewardLedger`. Core and lobby share the same singletons (`ProfileService`, `LocaleService`, `MenuService`, `SidebarManager`, `ExecutorService`). The lobby registers its `LobbySidebarProvider` with `SidebarService.LOBBY_PRIORITY` at the `SidebarManager` of the core and removes it in `onDisable` through the `Subscription`. In the same way `LobbySpawns` goes to `CoreApi.get().lobbySpawns()`, so the spawn module of the core knows the lobby spawns (see [`/setspawn` and `/spawn` with the core spawn module](#setspawn-and-spawn-with-the-core-spawn-module)). Its plugin API (`LobbyService`) goes into `LobbyApi` and the `ServicesManager`, and so do `ParkourService` and `LobbyNpcService` while their features are on. Switched off features register no listener; the commands of leaderboards, NPCs, parkour and jump pads are removed while their feature is off.

Server switches go through `LobbyTravel`, which hands them to the `QueueingConnector` of PrismarinCore (the queue of the proxy first, a direct connect otherwise). Only a `server:` action with a name that is missing from `servers.yml` sends the `Connect` plugin message on the `BungeeCord` channel itself (`ServerConnector`). A server or group under maintenance is always asked for at the proxy, also when it looks offline or full from here: the proxy lets players with access in and tells everybody else the reason and the end, so the lobby adds no message of its own. What the menus show is described in [Maintenance](#maintenance).

All texts are `lobby.*` keys in the message files of PrismarinCore, the module ships no message files of its own.

## Packages

```
net.prismarin.lobby
├── LobbyPlugin      lifecycle on a child injector of the core, features, commands and services
├── LobbyModule      Guice bindings and the providers of the YAML files
├── api              the plugin API, see "Lobby API"
├── action           click actions of own items and NPCs: ItemAction, ItemClick, ActionRunner, SoundSpec
├── command          LobbyBuildCommand, SetSpawnCommand, SetVoidCommand, SetSpawnArguments
├── config           LobbySettings (config.yml), LocationsFile (locations.yml), ProfileLayout, HotbarItem,
│                    CustomItem, WorldLobby, SpawnPoint, SpawnRules
├── cosmetics        CosmeticEntries: the cosmetics menu and its entry in the profile menu
├── extension        PaperLobbyService, LobbyExtensions, EntryRegistry, HotbarSlots
├── item             LobbyItems: the hotbar items, marked in their PersistentDataContainer
├── joinme           JoinMeEntries: the JoinMe entry of the navigator
├── jumppad          see "Jump pads"
├── leaderboard      see "Leaderboards"
├── listener         JoinListener, HotbarListener, ProtectionListener, VoidTeleportListener, DoubleJumpListener
├── menu             LobbyMenus (navigator, profile), LobbySelectorMenu, LanguageMenu, NickToolMenu,
│                    SocialMenus (friends, party, clan), MenuKit, MenuLayout, SocialLayout, ClickHints
├── network          LobbyDirectory, LobbyTravel, LobbyTarget, LobbyArrangement, QueueBoard
├── npc              see "NPCs"
├── parkour          see "Parkour"
├── player           BuildModeService, LobbyPlayerSetup, PlayerHiderService, SilentLobbyService,
│                    LobbyVisibility, VisibilityRule
├── profile          ProfileEntries: stats and daily rewards in the profile menu
├── server           ServerConnector
├── sidebar          LobbySidebarProvider
├── util             ConfigText, CurrencyDisplay, CooldownTracker, XpProgressBar, Languages, PressurePlates,
│                    BlockKeys
└── world            LobbyWorlds: lobby worlds, spawns, void heights, weather; LobbySpawns (the lobby spawn
                     for the core spawn module), SpawnFallback
```

## Listeners

| Listener | Events |
| --- | --- |
| `JoinListener` | `PlayerJoinEvent` (spawn teleport, adventure mode, health, items, `LobbyEnteredEvent`, the welcome title when the player joins the network), `PlayerChangedWorldEvent` (items in and out of lobby worlds, lobby events), `PlayerDeathEvent` and `PlayerPostRespawnEvent` (without the protection the lobby items do not drop and come back after the respawn), `PlayerQuitEvent` (`LobbyLeftEvent`, player hider and build mode cleanup) |
| `HotbarListener` | `PlayerInteractEvent` (clicks on lobby items), `InventoryClickEvent`, `InventoryDragEvent`, `PlayerSwapHandItemsEvent`, `PlayerDropItemEvent` (lobby items stay in place) |
| `ProtectionListener`, feature `protection` | `BlockBreakEvent`, `BlockPlaceEvent`, `EntityDamageEvent` (players; the void and `/kill` still hurt), `PlayerDeathEvent` (no drops, the inventory stays), `PlayerRespawnEvent` (lobby spawn), `FoodLevelChangeEvent`, `PlayerDropItemEvent`, `EntityPickupItemEvent`, `PlayerArmorStandManipulateEvent`, `PlayerItemFrameChangeEvent` and `HangingBreakByEntityEvent` (nobody takes, puts in or turns items on armor stands and in item frames or knocks frames and paintings off; the click itself still reaches plugins that use them as buttons), `WeatherChangeEvent`, `ThunderChangeEvent`, `CreatureSpawnEvent` (except the entity types and spawn reasons in `protection.spawning`, and PRISMARIN NPCs and cosmetics), `BlockIgniteEvent`, `BlockBurnEvent`, `EntityExplodeEvent`, `BlockExplodeEvent`. Players in build mode may break and place blocks, drop and pick up items and change armor stands, item frames and paintings |
| `VoidTeleportListener`, feature `void-teleport` | `PlayerMoveEvent` (below the void height of the world back to the spawn) |
| `DoubleJumpListener`, feature `double-jump` | `PlayerToggleFlightEvent` (the jump), `PlayerMoveEvent` (flight back on solid ground); not in creative or spectator mode, not with flight from `/fly` or vanish and not during a parkour run. It only turns on and takes back the flight it gave itself (`JumpFlight`), see [Compatibility](#compatibility) |
| `PlayerHiderService`, feature `player-hider` | `PlayerJoinEvent` (applies the player hider to a joining player) |
| `SilentLobbyService`, feature `silent-lobby` | `PlayerJoinEvent`, `PlayerQuitEvent`, `AsyncChatEvent` (players in the silent lobby read no chat) |

The listeners of leaderboards, NPCs, parkour and jump pads are described in their sections.

## Commands

| Command | Effect | Permission |
| --- | --- | --- |
| `/lobbybuild [player]` (alias `/build`) | toggles the build mode: creative mode, the lobby items are put away and the protection no longer applies to you. Turning it off clears the inventory (armor and hats stay), gives the lobby items back and sets adventure mode. With the name of another player it ends his build mode | `prismarin.lobby.build`, for another player `prismarin.lobby.build.others` |
| `/setspawn [clear]` | saves your position as the spawn of your world, `clear` removes it. With the core spawn module only in lobby worlds, see below | `prismarin.lobby.setspawn` |
| `/setvoid <height\|here\|off> [world]` | below this height players go back to the spawn of the world; `here` takes your height, `off` switches it off, without arguments it shows the current height | `prismarin.lobby.setvoid` |

`/leaderboard`, `/lobbynpc`, `/parkour` and `/jumppad` are described in their sections.

### `/setspawn` and `/spawn` with the core spawn module

PrismarinCore has a module `spawn` with its own `/spawn` and `/setspawn` (see [`core-paper.md`](core-paper.md#spawn)). There is always only one `/setspawn`:

- **Core module `spawn` on** (the default): the core owns `/setspawn` and `/spawn`, the lobby removes its own `/setspawn` on start. In a lobby world, that is a world the lobby counts as a lobby world (its `worlds`, its world lobbies, every world with a lobby spawn) or a world listed in `lobby-worlds` of the core's `spawn.yml` (default `[lobby, world]`), `/setspawn` runs the lobby command as before: it writes `locations.yml`, needs `prismarin.lobby.setspawn` and answers with `lobby.setspawn.*`. In every other world it sets the spawn of the core module. `/spawn` in such a lobby world leads to the spawn of that world, else to the default spawn of the lobby, with warmup, cooldown and cost from `spawn.yml`. In the lobby's own lobby worlds the join stays with the lobby while `spawn-on-join` is on and the respawn while `protection` is on (the protection sets the respawn); `LobbySpawns` tells the core so through `handlesJoin` and `handlesRespawn`. With `protection` off, or in a world that is only listed in `lobby-worlds`, `respawn-at-spawn` of `spawn.yml` applies and leads to the lobby spawn like `/spawn`; the same goes for its join options (`teleport-on-join`, `teleport-on-first-join`) when `spawn-on-join` is off. The core shows `/setspawn` to players with `prismarin.spawn.set` or `prismarin.lobby.setspawn`.
- **Core module `spawn` off**, or `commands.setspawn: false` in `spawn.yml`: the lobby's `/setspawn` works in every world as in 1.1, and a world gets a lobby spawn and becomes a lobby world wherever it is set. Without the module there is no `/spawn`.

A new world lobby that the lobby does not know yet (no world lobby, no spawn) can be added to `lobby-worlds` of `spawn.yml`, then `/setspawn` there writes the lobby spawn. Worlds the lobby already knows need no entry.

## Permissions

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.lobby.build` | `op` | `/lobbybuild`; the build mode only works while the player has it |
| `prismarin.lobby.build.others` | `op` | `/lobbybuild <player>` |
| `prismarin.lobby.setspawn` | `op` | `/setspawn`; with the core spawn module only in lobby worlds |
| `prismarin.lobby.setvoid` | `op` | `/setvoid` |
| `prismarin.lobby.leaderboard` | `op` | `/leaderboard` |
| `prismarin.lobby.npc` | `op` | `/lobbynpc` |
| `prismarin.lobby.parkour.admin` | `op` | the commands of `/parkour` that build courses |
| `prismarin.lobby.jumppad` | `op` | `/jumppad` |
| `prismarin.lobby.premium` | `false` | the permission of the bundled `premium` lobby |
| `prismarin.lobby.silent` | `op` | the default permission of the silent lobby item |

## Configuration

`config.yml` is written with comments on the first start, later starts add missing keys. Restart the server after a change.

| Key | Default | Meaning |
| --- | --- | --- |
| `features.<feature>` | `true` | switches a whole feature: `navigator`, `lobby-selector`, `profile-menu`, `player-hider`, `premium-lobby`, `custom-items`, `double-jump`, `protection`, `void-teleport`, `spawn-on-join`, `lobby-distribution`, `sidebar`, `join-title`, `nick-tool`, `silent-lobby`, `leaderboards`, `navigator-queue`, `cosmetics`, `npcs`, `parkour`, `jump-pads` |
| `worlds` | the world of the first spawn, else the main world | lobby worlds; the worlds of the enabled lobbies below and every world with a spawn always count |
| `protection.spawning.allow-entities` | `ARMOR_STAND`, `MANNEQUIN` | entity types that spawn in lobby worlds despite the protection, as Bukkit (`IRON_GOLEM`) or Minecraft (`minecraft:iron_golem`) writes them. Names this server does not know are logged on start |
| `protection.spawning.allow-reasons` | `CUSTOM`, `COMMAND` | spawn reasons that pass the protection: `CUSTOM` is a spawn by another plugin through the Bukkit API (NPC plugins such as SimpleCloud NPC or Citizens, pets), `COMMAND` is `/summon`; all names are in Paper's `CreatureSpawnEvent.SpawnReason`. With both lists empty only PRISMARIN's own NPCs and cosmetics spawn |
| `lobbies.distribution` | `least-players` | how joining players are spread over the world lobbies: `least-players`, `fill-first` or `random` |
| `lobbies.premium-auto-join` | `false` | `false` keeps premium lobbies out of the distribution |
| `lobbies.worlds.<id>` | `main` (on), `premium` (off) | `enabled`, `world`, `display-name`, `icon`, `soft-max-players` (0 means no limit), `permission` (makes the lobby premium) |
| `items.<item>` | see below | `enabled`, `slot` (0 to 8), `material`; `player-hider` also has `hidden-material`, `silent-lobby` `active-material` and `permission`, `nick-tool` `permission` and `premium-lobby` `target` (a lobby id or server name, empty picks one) |
| `custom-items.<id>` | a switched off `example` | own hotbar items: `enabled`, `slot`, `material`, `name`, `lore`, `glow`, `custom-model-data`, `permission` and `actions` per click (`player:`, `console:`, `message:`, `actionbar:`, `menu:`, `server:`, `group:`, `lobby:`, `sound:`, with `%player%` (the name on this server, so the nick of a nicked player), `%uuid%` and `%world%`) |
| `profile.head` | `currencies`, `level` | lore of the profile item: `currencies`, `currency: <id>`, `level`, `rank`, `clan`, `empty`, `text: <text>`, `attribute: <key>`, `attributes` |
| `compatibility` | `auto` | `auto` gives a command name of the lobby to another plugin that registers it too, the lobby command stays reachable as `/prismarinlobby:<command>`; `keep` keeps the names, also those another plugin registered first. Any other value logs a warning and counts as `auto`. A `config.yml` from 1.1 can start with `keep`, see [Compatibility](#compatibility) |
| `profile.menu.*` | 5 rows | `rows`, `head-slot`, `entry-row`, `action-row`, `back-slot`, `close-slot` (-1 hides), `language-click` (`menu` or `toggle`) and `entries.<entry>` (`auto`, a slot or `off`) |

The section `protection.spawning` is new in 1.1.1; an older `config.yml` gets it on the next start.

The built in items and their default slots: `navigator` 0 (compass), `lobby-selector` 1 (nether star, only with more than one lobby), `nick-tool` 2 (name tag, for players with a nick permission), `profile` 4 (player head), `cosmetics` 5 (chest), `silent-lobby` 6 (amethyst shard), `premium-lobby` 7 (TNT, only when a premium lobby exists) and `player-hider` 8 (lime dye).

Spawns and void heights live in `locations.yml`, written by the commands: `spawns.<world>` (`x`, `y`, `z`, `yaw`, `pitch`) by `/setspawn` and `void-heights.<world>` by `/setvoid`. A file of an older version with a single `spawn` and `void-teleport-y` is moved to this layout on start. A value that is no number, such as `x: 12,5`, is logged on start: the spawn uses the default for it, a void height counts as not set, and the file keeps what is written until `/setspawn` or `/setvoid` changes that world.

Texts: `lobby.join.*`, `lobby.item.*`, `lobby.navigator.*`, `lobby.profile.*`, `lobby.selector.*`, `lobby.premium.*`, `lobby.hider.*`, `lobby.silent.*`, `lobby.nick-tool.*`, `lobby.build.*`, `lobby.setspawn.*`, `lobby.setvoid.*` and `lobby.sidebar.*` in `core-paper/src/main/resources/messages_de.yml` and `messages_en.yml`, plus the keys named in the sections below. The last line of the sidebar, `lobby.sidebar.footer`, shows `%server%`: the display name of this server in `servers.yml`, or its `server-id` when it is not listed there.

## Compatibility

The lobby follows the same rule as the core (see [`core-paper.md`](core-paper.md#compatibility)): it steps back where another plugin already does the same.

- **Command names**: with `compatibility: auto` in the lobby `config.yml` (the default) a command of the lobby, for example `/parkour` or `/build`, whose name another plugin registers too goes to that plugin after all plugins are enabled. The lobby command stays reachable as `/prismarinlobby:<command>`, the console of the core lists it under "Commands left to". `compatibility: keep` keeps every name and takes back a name another plugin registered first; a name it cannot take back is listed under "Not kept". When EssentialsSpawn or another plugin of EssentialsX gets a name, the core makes sure EssentialsX runs its own command under it and does not hand it on to the lobby (see [`core-paper.md`](core-paper.md#command-names)). When the lobby removes a command of its own (its `/setspawn` next to the core spawn module, a switched off feature), the name goes back to the plugin command it hid.
- **Upgrade from 1.1**: a lobby `config.yml` written by 1.1 has `features` but no `compatibility` and none of the features added in 1.2 (`npcs`, `parkour`, `jump-pads`). On the first start of 1.2 the lobby checks the commands it had in 1.1 (`/lobbybuild` with `/build`, `/setspawn` unless the core spawn module owns it, `/setvoid`, and `/leaderboard` with its aliases while leaderboards are on and the stats module runs) against the `plugin.yml` of every other installed plugin; EssentialsSpawn, CMI, HuskHomes, zEssentials and AdvancedTeleport count for `/setspawn` in any case, because some of them register it only at runtime. When another plugin registers one of these names, the lobby writes `compatibility: keep`, so it keeps its names, also where another plugin registered one first, and the console names each such command and plugin in one warning together with the way back (`compatibility: auto` and a restart). Otherwise it writes `auto`. New lobbies always start with `auto`. `keep` counts for every lobby command, also for those that are new in 1.2.
- **Hints**: the console hints of the lobby (no spawn set yet, void teleport still off) come once the core has settled the command names and name the label that reaches the lobby, for example `/prismarinlobby:setspawn` when the plain `/setspawn` went to EssentialsSpawn, or `/prismarincore:setspawn` when the core spawn module owns it and the name went elsewhere. Texts in game, such as the tips after `/setspawn` and `/setvoid`, do the same through the core (see [`core-paper.md`](core-paper.md#command-names)).
- **Double jump**: the lobby only manages flight it turned on itself. A player who already may fly when entering a lobby world or standing on the ground (`/fly` of EssentialsX or CMI, vanish of another plugin such as SuperVanish or PremiumVanish, recognized by the `vanished` metadata, a game mode plugin) keeps that flight, a jump with it is a normal flight and leaving the lobby does not take it away. When another plugin takes the flight away, the lobby gives it back on solid ground as a double jump only. Flight the lobby turned on itself stays a double jump and is taken back when the player leaves the lobby. While another plugin hides the player, that flight works normally and stays the lobby's: a double jump again once the player is visible, and taken back on leaving the lobby; only `/fly` of PrismarinCore and the flight of its own vanish turn it into normal flight and keep it. One case stays: EssentialsX and CMI switch `/fly` by the current state, so `/fly` typed while the lobby holds the double jump flight on the ground switches it off instead of on; typed in the air or before entering a lobby world it works as expected.
- **Load order**: `plugin.yml` has `loadbefore: [EssentialsSpawn, CMI, HuskHomes]`, so these plugins enable after the lobby and their `/spawn` and similar names win.
- **Clickable texts**: the stats and JoinMe entries of the profile menu run `/prismarincore:stats` and `/prismarincore:joinme join <id>`, so they reach PRISMARIN's view when another plugin holds `/stats` or `/joinme`.

## Tests

Pure logic is tested with JUnit 5, the classes bound to Bukkit stay thin. Besides the tests named in the sections below: `ReleasedFilesTest` (9, a file of 1.1.2 gets no outdated comment and keeps every note of its owner (see [`shared.md`](shared.md#saving-yaml-files))), `LobbySettingsTest`, `SpawnRulesTest`, `LocationsFileTest`, `ProfileLayoutTest`, `ProfileAttributeLinesTest`, `SocialEntriesSettingsTest`, `ItemActionTest`, `SocialMenuActionTest`, `EntryRegistryTest`, `LobbyModelTest`, `MenuLayoutTest`, `SocialLayoutTest`, `ClickHintsTest`, `LobbyArrangementTest`, `QueueBoardTest`, `VisibilityRuleTest`, `CooldownTrackerTest`, `LanguagesTest`, `XpProgressBarTest`, `SetSpawnArgumentsTest` (also the `/setspawn` entry of `plugin.yml`), `SpawnFallbackTest`, `JumpFlightTest` (11: flight another plugin gave is never touched, a double jump uses up only the lobby's own flight, vanish of another plugin keeps the lobby from giving flight but does not turn the flight it gave into normal flight, leaving takes it back unless PrismarinCore's `/fly` or vanish flight holds it) and `LobbyUpgradeTest` (5: a `config.yml` from 1.1 gets `keep` where another plugin registers one of its 1.1 commands, commands new in 1.2 and switched off leaderboards do not count, new lobbies and lobbies that already ran 1.2 stay `auto`, the rival is the first plugin by name, `plugin.yml` aliases count as a list or a single name). `LobbySettingsTest` also covers `compatibility`.

## Extension points

- Hotbar items and entries of the navigator, the profile menu and the lobby selector from other plugins: `LobbyService`, see "Lobby API".
- A new built in hotbar item: an entry in `LobbySettings.DEFAULT_ITEMS`, the item in `LobbyItems`, a branch in `HotbarListener` and its keys in the message files of the core.
- New menus use the menu framework of the core (`Menu`, `PagedMenu`, `MenuService`); `MenuLayout.centeredRowSlots` (internal, only for menus of the lobby itself) keeps rows symmetric.
- `LobbySidebarProvider` runs with priority 0. Another plugin registers its own `SidebarProvider` with a higher priority through `SidebarService`, for example only for its worlds.
- Lines in the profile head from other plugins: register a `PlayerAttribute` with a `profileLine` through `PrismarinProvider.get().players().attributes()` (see the player section in `core-paper.md`). The lines follow the configured `profile.head` lines; `attribute: <key>` places one attribute, `attributes` places all that are not placed elsewhere. Parsing is tested in `ProfileAttributeLinesTest`.

## Queue in the navigator

With `features.navigator-queue` (on by default) and the `queue` module on the proxy, group and server buttons in the navigator show `lobby.navigator.queue` ("3 waiting in the queue") while someone waits, and a group without a free server says `lobby.navigator.group-queue-click` instead of `lobby.navigator.group-none`. Clicking a full group or server puts the player into its queue. `QueueBoard` keeps the sizes from the relayed `QueueJoinedEvent`, `QueueLeftEvent` and `QueueSentEvent` and asks the proxy for all queues at most every 15 seconds when the navigator opens (tested in `QueueBoardTest`). Server and group buttons travel through `QueueingConnector`, see [`core-paper.md`](core-paper.md#server-queue-on-backends).

## Maintenance

While a server or group is under maintenance, the navigator, the lobby selector and the NPCs show `In maintenance, 1 h 20 min left`, or `In maintenance` when it has no end, in the place of the state and the players. Everybody sees the same text. The hint to click is left out, except on entries that open the lobby selector, but the entry can still be clicked: the proxy lets players with access in and tells the others the reason and the end.

A group shows it only when the group itself, the network or every one of its servers is under maintenance, then with the time until the first of them opens. A planned maintenance and a closure by a plugin, for example a game that resets between two rounds, are not shown. The texts are `maintenance.active`, `maintenance.active-left` and `maintenance.time.*` of PrismarinCore, see [`core-paper.md`](core-paper.md#maintenance-on-backends). `ClickHints` picks the hint of an entry (tested in `ClickHintsTest`, 3).

## Lobby API

Game and network plugins extend the lobby through `net.prismarin.lobby.api.LobbyService` instead of shipping their own hotbar or menus. It is available while PrismarinLobby runs: `LobbyApi.service()` (empty otherwise), `LobbyApi.get()` (throws otherwise) and `Bukkit.getServicesManager().load(LobbyService.class)`. Add `PrismarinLobby` to `depend` or `softdepend` in the `plugin.yml`. Everything here runs on the main thread. Registrations return a `Subscription`, call `unsubscribe()` in `onDisable`.

### Hotbar items

```java
LobbyService lobby = LobbyApi.get();
Subscription stats = lobby.addHotbarItem(LobbyHotbarItem.of("bedwars-stats", 6,
        player -> ItemBuilder.of(Material.RED_BED).name(Component.text("BedWars stats")).build(),
        click -> statsMenu.open(click.player())));

Subscription shop = lobby.addHotbarItem(new LobbyHotbarItem() {
    @Override
    public String id() {
        return "cosmetics";
    }

    @Override
    public int slot() {
        return 2;
    }

    @Override
    public ItemStack icon(Player player) {
        return cosmetics.icon(player);
    }

    @Override
    public void click(HotbarClick click) {
        if (click.left() && click.sneaking()) {
            cosmetics.clear(click.player());
        } else {
            cosmetics.open(click.player());
        }
    }

    @Override
    public boolean visible(Player player) {
        return player.hasPermission("cosmetics.use");
    }
});
```

- Ids are lower case `[a-z0-9_-]`, at most 48 characters and unique, slots 0 to 8; `addHotbarItem` throws otherwise.
- The items are handed out with the built in ones whenever a player enters a lobby world, and refreshed for everyone in the lobby when an item is added or removed, and for a player whose nick changes, so that his profile head shows the right skin and name. `refreshHotbar(player)` rebuilds the hotbar of one player, for example after the icon changed.
- They are protected like the built in items (no moving, dropping or swapping). An added item takes its slot over from a built in item; pick a free slot or move the built in item in the lobby config.
- `click` gets left and right clicks with the sneak state, with the same 200 ms debounce as the built in items.

### Menu entries and built in menus

```java
Subscription arena = lobby.addNavigatorEntry(LobbyMenuEntry.of("arena",
        viewer -> ItemBuilder.of(Material.DIAMOND_SWORD).name(Component.text("Arena")).build(),
        context -> queue.join(context.player())));
Subscription quests = lobby.addProfileEntry(LobbyMenuEntry.of("quests", quests::icon,
        context -> quests.open(context.player())));
Subscription event = lobby.addSelectorEntry(LobbyMenuEntry.of("event-lobby", events::icon,
        context -> events.teleport(context.player())));

lobby.open(player, LobbyMenu.PROFILE);
```

- Navigator entries follow the servers and groups of `servers.yml`, lobby selector entries follow the lobbies, profile entries join the action row of the profile menu. All are placed automatically and sorted by `order()` (default 0), then by registration.
- `visible(viewer)` hides an entry per player, `icon` is called every time the menu opens. The `ClickContext` gives the player, the menu and the `MenuService` (close it with `context.menus().close(player)`).
- `open(player, menu)` opens `NAVIGATOR`, `PROFILE`, `LOBBY_SELECTOR`, `LANGUAGES`, `FRIENDS`, `PARTY`, `CLAN`, `SETTINGS` or `NICK_TOOL`. It returns `false` when the navigator, the profile menu or the lobby selector is switched off, for `SETTINGS` while `modules.settings` of PrismarinCore is off, and for `LANGUAGES` while there are fewer than two languages.

### Clans in the lobby

- `profile.menu.entries.rank` is `auto` by default, so with two currencies the info row (currencies, level, rank, language) has five entries like the action row below it and both rows line up. Rows with six or eight entries leave the middle slot free (`MenuLayout.centeredRowSlots`) so they stay symmetric.
- The profile menu gets a `clan` entry (white banner) next to friends and party, `profile.menu.entries.clan: auto` by default; `off` hides it, a number pins it. Existing configs get the key added once. It only shows when the proxy has the `clans` module on, its lore shows the own clan with tag and role.
- `menu: clan` opens the clan menu from a custom hotbar item, `LobbyService.open(player, LobbyMenu.CLAN)` from code.
- The clan menu shows the clan with members sorted by role (heads, server, role marker), invited players and the buttons for clan settings, leaving and disbanding (with a confirmation). A member click offers promote, demote, hand over the lead, add as friend and kick, only what the proxy allows for the viewer. Without a clan it lists open invites (left click joins, right click declines) and how to found one.
- `clan` is a new line kind for `profile.head`: the head item then shows the clan tag and name. It is not in the default list.
- The friends menu shows the clan of each friend in the tooltip, the party menu the clan of each member (`clans.show-in` in the proxy's `social.yml`).
- The settings buttons of the friends and the party menu open the settings menu of PrismarinCore (`/settings`, see [`core-paper.md`](core-paper.md#player-settings)) with a back button to the menu they came from. It shows the personal settings of the proxy next to mentions, announcements and the settings of other plugins; the old menu with only the personal settings is gone, and with it the text `friends.menu.settings.title`.
- Buttons of switched off commands are gone: requests, jump, personal settings in the friends menu, party settings, warp, disband and member actions in the party menu, settings and disband in the clan menu.

### Worlds, spawns and lobbies

| Method | Answer |
| --- | --- |
| `worlds()`, `isLobbyWorld(world)`, `inLobby(player)` | the lobby worlds of this server (configured worlds, world lobbies and worlds with a spawn) |
| `spawn(world)` | the spawn set with `/setspawn` in that world |
| `spawnFor(player)` | where a join would put the player (lobby distribution, then the default spawn) |
| `sendToSpawn(player)` | teleports there, `false` without a spawn |
| `lobbies()` | the entries of the lobby selector as `LobbyInfo` (id, display name, `WORLD` or `SERVER`, world or server name, permission, soft player limit, `premium()`) |
| `lobbyServers()` | the servers of the group `lobby` from `servers.yml` |
| `travel(player, lobbyId)` | sends the player there with the checks of the selector (permission, reachable), `false` for an unknown id |

```java
if (lobby.inLobby(player)) {
    lobby.sendToSpawn(player);
}
lobby.lobbies().stream().filter(LobbyInfo::premium).findFirst()
        .ifPresent(premium -> lobby.travel(player, premium.id()));
```

### Events

On the PRISMARIN `EventBus`, on the main thread:

| Event | When |
| --- | --- |
| `LobbyEnteredEvent(player, world, previousWorld, cause)` | `JOIN`: the player joined into a lobby world (after the spawn teleport and the hotbar). `WORLD_CHANGE`: he changed into a lobby world, also from another lobby world |
| `LobbyLeftEvent(player, world, nextWorld, cause)` | `WORLD_CHANGE`: he left a lobby world. `QUIT`: he quit while in a lobby world |
| `LobbyNpcClickEvent(player, npc, click)` | a player clicked an NPC, before its actions run; cancellable, see [NPCs](#npcs) |
| `ParkourStartEvent(player, course, restart)` (cancellable) | before a run starts, and before a run starts again with `restart()` true (restart item, `/parkour restart`, the start plate after a checkpoint). The restart item and `/parkour restart` first bring the player to the start plate, so a cancelled restart leaves him there with his run going on, like a restart on the plate; when another plugin refuses that teleport, no event comes and the run goes on where he is |
| `ParkourCheckpointEvent(player, course, checkpoint, checkpoints, elapsedMillis)` | a checkpoint was reached in the right order |
| `ParkourFinishEvent` | the finish was reached: `timeMillis()`, `previousBest()`, `personalBest()`, `courseRecord()`, `firstCompletion()`, `bestRewarded()` (the best time reward is part of the payout), `reachedGoals()` (goal times reached for the first time); `reward(Reward)` replaces what is paid, see [Rewards](#rewards) |
| `ParkourCancelEvent(player, course, reason, elapsedMillis)` | a run ended without a finish, `reason` is one of `LEFT`, `FLIGHT`, `RIPTIDE`, `EFFECT`, `GAMEMODE`, `TELEPORT`, `WORLD`, `DEATH`, `QUIT`, `OTHER_COURSE`, `COURSE_CHANGED`, `SHUTDOWN`, `PLUGIN` |
| `JumpPadLaunchEvent(player, pad, kind, velocity)` (cancellable) | before a jump pad launches a player; `velocity(Vector)` changes the launch, `kind()` is `PLACED` or `BLOCKS` |

```java
PrismarinProvider.get().events().subscribe(LobbyEnteredEvent.class, event -> {
    Player player = Bukkit.getPlayer(event.player());
    if (player != null) {
        pets.spawn(player);
    }
});
```

`npcs()` gives the `LobbyNpcService` while the feature `npcs` is on: list the NPCs, spawn your own for as long as your plugin runs and look up their entities. The calls and an example are in [`api.md`](../api.md#lobby-npcs).

Classes: `PaperLobbyService`, `LobbyExtensions` (registries, icons and buttons), `EntryRegistry` and `HotbarSlots` (pure, tested in `EntryRegistryTest`).

### Parkour service

`lobby.parkour()` is the `ParkourService` while the feature `parkour` is on (empty otherwise), also in the `ServicesManager`. The reads work from any thread, `cancel` belongs on the main thread.

| Method | Answer |
| --- | --- |
| `courses()`, `course(id)` | `ParkourCourseInfo`: id, name (`NoticeText`), world, number of checkpoints, `ready()` (start and finish set), floating text on or off, fall height, `firstReward()`, `bestReward()`, `bestCooldown()`, `goals()` (`ParkourGoal(timeMillis, reward)`, fastest first) and the stat keys |
| `run(player)`, `running(player)` | `ParkourRunInfo` of an active run: course, checkpoints reached and in total, elapsed time, `atStart()` while the player still stands on the start plate |
| `cancel(player)` | ends a run with the reason `PLUGIN`, `false` without one |
| `bestTime(player, course)` | `CompletableFuture<OptionalLong>` from the stats, empty without a finish or without the stats module |
| `bestTimes(course, period, size)` | the fastest times as `LeaderboardEntry` list (`alltime`, `weekly`, `monthly`) |
| `record(course)` | the course record this server knows, from the top list of the stats and every finish here |

```java
lobby.parkour().ifPresent(parkour -> parkour.bestTimes("jungle", StatPeriod.WEEKLY, 3)
        .thenAccept(top -> top.forEach(entry -> log(entry.rank() + ". " + entry.name()))));
PrismarinProvider.get().events().subscribe(ParkourFinishEvent.class, event -> {
    if (event.courseRecord()) {
        event.reward(event.reward().plus(Reward.currency("gems", 5L)));
    }
});
```

## Leaderboards

Feature `leaderboards` in the lobby `config.yml`, needs `modules.stats` of PrismarinCore. Without either there is no `/leaderboard` and no board is shown. Boards are Paper `TextDisplay` entities, no hologram plugin is needed.

| Command | Effect | Permission |
| --- | --- | --- |
| `/leaderboard create <id> <stat> [period] [size]` | places a board where you stand; period `alltime` (default), `weekly` or `monthly` (only enabled periods), size 1 to 20 (default 10), in any order | `prismarin.lobby.leaderboard` (`op`) |
| `/leaderboard move <id>` | moves a board to you | same |
| `/leaderboard remove <id>` | removes a board | same |
| `/leaderboard list` | every board with stat, period, size and position | same |

Aliases `/leaderboards` and `/lb`. Ids match `[a-z0-9][a-z0-9-]{0,31}`. The playtime of PrismarinCore is a stat as well: `/leaderboard create most-played playtime.total weekly` shows who played most this week, `playtime.<group>` one server group (see [`core-paper.md`](core-paper.md#playtime)). Tab completion offers the actions, the ids, the stat keys of `stats.yml`, plugin definitions, the shared catalog and the featured stats of every game, the enabled periods and sizes.

### How a board is shown

- One entity per board and language in use: each player sees only the entity of his language (`setVisibleByDefault(false)`, `showEntity`), so stat names, periods and number formats follow the player's language. Entities of languages nobody uses anymore are removed.
- Entities are not persistent. They are spawned when the chunk loads (`ChunkLoadEvent`), when a player joins and on every refresh, and removed on disable.
- Every `refresh-seconds` the board asks `StatsService.top(stat, period, size)` (served from the core cache) and updates the text on the main thread. Stats of other plugins work the same: pushed and placeholder stats come from the store, a pull source with its own top lists answers the list itself, the values of a source without top lists are mirrored into the store whenever they are read (players the source was read for at least once).
- Names come from the stats service: a nicked player who is online and visible appears with his nick, everyone else with the real name, vanished players never with a nick.
- Lines: `lobby.leaderboard.title` (`%stat%`, `%period%`), `lobby.leaderboard.period`, an empty line, then one `lobby.leaderboard.line` per place (`%rank%`, `%player%`, `%value%`, `%stat%`, `%period%`) or `lobby.leaderboard.empty` for places nobody holds yet. `%rank%` is `lobby.leaderboard.rank.1` to `.3` or `.other`. A board's own `title` or `line` in `leaderboards.yml` replaces the text for that board (a text or a message key).

### `leaderboards.yml`

| Key | Default | Meaning |
| --- | --- | --- |
| `refresh-seconds` | `30` | 5 to 3600 |
| `display.billboard` | `center` | `center`, `fixed` (faces the direction it was placed in), `vertical`, `horizontal` |
| `display.background` | `#80101826` | `#AARRGGBB`, `#RRGGBB`, `default` or `none` |
| `display.shadow`, `display.line-width`, `display.scale` | `true`, `250`, `1.0` | text shadow, wrap width in pixels, size |
| `boards.<id>` | written by the command | `stat`, `period`, `size`, `world`, `x`, `y`, `z`, `yaw`, `title`, `line` |

Broken boards, also boards whose `x`, `y`, `z` or `yaw` is no number or whose `size` is no whole number, are skipped with a warning and stay in the file as they are, and `/leaderboard create` refuses their id until they are fixed. A setting that is no number, such as `refresh-seconds: 10s`, is logged and the default is used, while the file keeps what is written. A file that cannot be read is left alone, and the commands refuse to change boards until it is fixed and the server restarts. The file is saved off the main thread. Classes: `leaderboard/LeaderboardDisplays`, `LeaderboardsFile`, `LeaderboardBoard`, `LeaderboardArguments`, `LeaderboardCommand`. Tests: `LeaderboardsFileTest`, `LeaderboardArgumentsTest`.

## NPCs

Feature `npcs` in the lobby `config.yml`, on by default. Nothing appears until an NPC is placed. With the feature off there is no `/lobbynpc`, no NPC is spawned and `LobbyService.npcs()` is empty. No NPC plugin is needed.

An NPC is a player figure with a floating text above it: the name of a server group, how many play there and the state of its servers. A click sends the player there.

| Command | Effect | Permission |
| --- | --- | --- |
| `/lobbynpc create <id> [group]` | places an NPC where you stand, looking where you look. With a group it shows the numbers of that group and a right click runs `group: <group>`; without one a right click opens the navigator | `prismarin.lobby.npc` (`op`) |
| `/lobbynpc move <id>` | moves an NPC to you | same |
| `/lobbynpc remove <id>` | removes an NPC | same |
| `/lobbynpc skin <id> <player>` | gives the NPC the skin of a player: the current skin when he is online, otherwise looked up at Mojang off the main thread | same |
| `/lobbynpc name <id> [text]` | sets `%name%` (a text or a message key); without text the NPC shows the display name of its group again | same |
| `/lobbynpc list` | every NPC with group and position, NPCs of plugins are marked | same |
| `/lobbynpc reload` | reads `npcs.yml` again and spawns every NPC anew | same |

Alias `/lnpc`; `/npc` stays free for Citizens and FancyNpcs. Ids match `[a-z0-9][a-z0-9-]{0,31}`, the group must have a server in `servers.yml`. Tab completion offers the actions, the ids, the server groups and the online players. Actions, own lines, equipment, pose and entity type are edited in `npcs.yml` and applied with `/lobbynpc reload`. NPCs that a plugin spawned through the API cannot be changed with the command.

### Mannequins and older servers

- On Minecraft 1.21.9 and newer an NPC is a mannequin: a player figure with the skin and every skin layer, no name tag, no "NPC" line below it and immovable. `pose` lets it stand, crouch, swim, glide (`fall_flying`) or sleep.
- Paper 1.21.7 and 1.21.8 have no mannequins. The lobby looks the entity type `minecraft:mannequin` up in the registry at runtime and only touches mannequin classes after that check (`MannequinLook` is the only class that uses them). There NPCs use `fallback-entity`, by default an armor stand with arms and without base plate that wears the skin as a player head. Any living entity works, `villager` or `zombie` for example. The log names the entity once at start. A Paper build of 1.21.9 that is older than the final mannequin API is treated the same way.
- `entity` of one NPC picks another living entity on every version, empty means a mannequin (or the fallback). An unknown type is logged once and ignored.

### How an NPC behaves

- The entities are not persistent and carry a marker. They are spawned when their chunk or world loads, when a player joins and on every refresh, and removed on disable and reload. Marked entities nobody owns, for example after a crash, are removed when they load.
- NPCs are invulnerable, silent, without AI, gravity, collisions or pushing. Damage (`/kill` excepted), fire, targeting, leashing, fishing rods, shearing, transformations, drops, riding, portals, trading and other interaction menus and taking items from armor stands are cancelled. An NPC removed by `/kill` or a clean up plugin, or moved away by water, a piston or `/tp`, is back in place after the next refresh. NPC spawns pass the spawn protection of the lobby.
- `look-at-players`: the head turns to the nearest player within `look-at-players.radius` blocks, spectators and vanished players do not count. The task runs every 2 ticks and only while at least one NPC has it on; for each NPC it asks the world for players near that NPC, skips worlds without players and only turns when the angle changes by a degree or more. When nobody is near the NPC turns back.
- Clicks: a right click runs `actions.right-click`, a left click `actions.left-click`, shift clicks fall back to the plain click. The actions are the ones of `custom-items` (`player:`, `console:`, `message:`, `actionbar:`, `menu:`, `server:`, `group:`, `lobby:`, `sound:`, with `%player%`, `%uuid%` and `%world%`). `LobbyNpcClickEvent` comes first and can cancel them. A player runs NPC actions at most once per `click-cooldown-millis`, and a click on an NPC never also uses the lobby item in their hand.

### Floating text

- One `TextDisplay` per NPC and language in use, like the leaderboards: every player sees only the one of his language (`setVisibleByDefault(false)` and `showEntity`), so texts and number formats follow his language. Entities of languages nobody uses anymore are removed. An NPC whose lines are all left out has no text.
- Every `refresh-seconds` the text is rendered again and only sent when it changed.
- Lines: `hologram.lines` (message keys or texts) for every NPC, unless the NPC has its own `lines`: one list for every language, or one list per language with `default` for all other languages. The bundled keys are `lobby.npc.line.name`, `lobby.npc.line.players` and `lobby.npc.line.queue` in the PrismarinCore messages files.
- Placeholders: `%name%` (the name of the NPC, else the display name of the group), `%group%` (display name of the group in `servers.yml`), `%online%` (players on its online servers), `%joinable%` (free servers), `%state%` and `%queue%` (players waiting in the queue of the group, with the queue module). Numbers are grouped in the language of the player.
- `%state%` is the state of the server a click would pick (the one `/play` picks): `lobby.npc.state.open` for servers without game state, otherwise `game-state.waiting`, `starting` and so on. When no server is free it is the state of the first online server (`game-state.full`, `running`, ...), `lobby.npc.state.offline` when none is online. While the group is under [maintenance](#maintenance) it is `In maintenance` with the time left.
- A line is left out while a placeholder in it has nothing to show: `%queue%` while nobody waits, the group placeholders on an NPC without group, `%name%` on an NPC without name and group.
- The text is the same for every player of a language, so PlaceholderAPI placeholders of a player do not work in it.

### `npcs.yml`

| Key | Default | Meaning |
| --- | --- | --- |
| `refresh-seconds` | `5` | 1 to 300 |
| `click-cooldown-millis` | `500` | 200 to 10000 |
| `fallback-entity` | `armor_stand` | living entity on servers without mannequins |
| `look-at-players.enabled` | `true` | `false` keeps every NPC still |
| `look-at-players.radius` | `8.0` | 1 to 32 blocks |
| `hologram.lines` | `lobby.npc.line.name`, `lobby.npc.line.players`, `lobby.npc.line.queue` | lines of NPCs without own lines |
| `hologram.offset` | `0.3` | gap in blocks between the head and the lowest line |
| `hologram.billboard`, `background`, `shadow`, `line-width`, `scale` | `center`, `default`, `true`, `200`, `1.0` | look of the text, the same values as `display.*` in `leaderboards.yml` |
| `npcs.<id>` | written by the command | `world`, `x`, `y`, `z`, `yaw`, `pitch`, `group`, `name`, `skin` (`player`, `value`, `signature`), `entity`, `pose`, `look-at-players`, `equipment` (`head`, `chest`, `legs`, `feet`, `hand`, `off-hand` with an item name), `lines`, `actions` |

```yaml
npcs:
  bedwars:
    world: lobby
    x: 12.5
    y: 65.0
    z: -3.5
    yaw: 90.0
    pitch: 0.0
    group: bedwars
    name: "&#EF4444BedWars"
    skin:
      player: Notch
      value: ""
      signature: ""
    entity: ""
    pose: standing
    look-at-players: true
    equipment:
      hand: RED_BED
    lines:
      de:
        - "<b>%name%</b>"
        - "<gray>%online% Spieler</gray> <dark_gray>·</dark_gray> %state%"
        - "<color:#FBBF24>%queue% in der Warteschlange</color>"
      default:
        - "<b>%name%</b>"
        - "<gray>%online% players</gray> <dark_gray>·</dark_gray> %state%"
    actions:
      right-click:
        - "group: bedwars"
      left-click:
        - "message: &7Two teams of four, protect your bed."
```

A player name in `skin.player` without `value` is looked up after the next start or `/lobbynpc reload` and written into the file. Broken NPCs, also NPCs whose `x`, `y`, `z`, `yaw` or `pitch` is no number, are skipped with a warning and stay in the file, as do actions that cannot be read, and `/lobbynpc create` refuses their id until they are fixed. A setting that is no number, such as `refresh-seconds: 10s`, is logged and the default is used, while the file keeps what is written. While `npcs.yml` cannot be read at all, also after a `/lobbynpc reload`, its NPCs are not shown, nothing is written and the commands say so until the file is fixed and reloaded. The file is saved off the main thread.

### Next to Citizens or FancyNpcs

Both can stay installed, and so can other NPC plugins such as SimpleCloud NPC. PRISMARIN only reacts to its own entities (known by entity id and marker) and uses `/lobbynpc` instead of `/npc`. By default the spawn protection of the lobby lets mannequins and every spawn by a plugin through (`protection.spawning`); an NPC plugin that spawns another entity type without the Bukkit API needs that type in `allow-entities`. FancyNpcs shows its NPCs with packets, so there are no entities to clash with. Plugins that remove entities, such as clean up plugins, can remove PRISMARIN NPCs; they are back after `refresh-seconds`.

Classes: `npc/LobbyNpcs` (spawning, texts, look task), `NpcBodies` (entity type, setup, skin head), `MannequinLook` (the only class that touches mannequins), `NpcListener` (protection and clicks), `NpcSkins`, `LobbyNpcCommand`, `PaperLobbyNpcService`; pure and tested: `NpcsFile`, `NpcArguments`, `NpcLines`, `NpcGroupStats`, `NpcBodyType`, `LookAt`, `NpcClicks`, `NpcChecks`. Tests: `NpcsFileTest`, `NpcArgumentsTest`, `NpcLinesTest`, `NpcGroupStatsTest`, `NpcBodyTypeTest`, `LookAtTest`, `NpcClicksTest`, `LobbyNpcModelTest` and `LobbyNpcMessagesTest` in PrismarinCore. The API is described in [`api.md`](../api.md#lobby-npcs).

## Parkour

Feature `parkour` in the lobby `config.yml`, on by default. Nothing happens until a course has a start and a finish, and runs only start in lobby worlds. Best times, the course record, `/parkour top`, the record announcement and the rewards for the first finish and a new best time need `modules.stats` of PrismarinCore; without it a run still works, shows the time and pays the time goals. With the feature off there is no `/parkour`, no listener and no `parkour.yml`; switch it off when another parkour plugin should own `/parkour`.

### Building a course

1. `/parkour create jungle` in the lobby world that holds the course.
2. Stand on the start plate and run `/parkour setstart jungle`. Every command that sets a plate takes the pressure plate under your feet, or the one you look at up to five blocks away when you do not stand on one. The direction you face is the direction players face when they are sent back to that plate.
3. Walk the course and run `/parkour addcheckpoint jungle` on every checkpoint plate, in the order players have to reach them. `/parkour removecheckpoint jungle 2` removes one, the later ones move up.
4. `/parkour setfinish jungle` on the finish plate. Start and finish make the course ready, players can run it now.
5. Optional: `/parkour setfall jungle 52` sets the height below which players go back to their last checkpoint, `off` leaves only the void.
6. Optional: `/leaderboard create jungle-best parkour.jungle` places a board with the fastest times, see [Best times as stats](#best-times-as-stats).

Every kind of pressure plate works. A plate has one role per course, two courses may share one (the finish of one course can be the start of the next). Course plates never go down: the press is cancelled, so every player on a plate counts, also when several stand on it at once. Changing a course ends the runs on it (`COURSE_CHANGED`).

### A run

| Moment | What happens |
| --- | --- |
| Start | Stepping on the start plate starts a run when the player is in survival or adventure mode, not in build mode, not flying, gliding or riding and has none of the `blocked-effects` (the action bar names the effect) (`ParkourStartEvent`, cancellable). The lobby items go away and the parkour items take their place, flight and double jump are off. |
| Clock | Runs from the moment the player steps off the start plate. The action bar shows the course, the time in tenths and `checkpoint x/y` every `timer-ticks`. |
| Checkpoints | Count only in order. A later checkpoint says which one is missing. |
| Falling | Below `fall-y`, below the `/setvoid` height of the world (with `void-teleport` on) or below the bottom of the world the player goes back to his last checkpoint and the clock keeps running, or to the start plate, where it starts again from zero. The fall height never lies above the lowest plate of the course, so a checkpoint below `fall-y` cannot trap anyone. |
| Start plate again | After a checkpoint it is a new attempt: checkpoints and clock start over. Before the first checkpoint it only resets the clock. |
| Finish | Needs every checkpoint. The chat shows the time, the personal best or the difference to it and the course record; the run pays what it earned from [Rewards](#rewards) (in the summary style of the daily rewards). A new course record is announced to every player in the lobby worlds in his own language (`announce-records`, never for vanished players) and updates the floating text. The lobby items come back. |

### Rules during a run

| Action | Result |
| --- | --- |
| Starting to fly | blocked; a player another plugin makes fly ends the run (`FLIGHT`) |
| Double jump | off |
| Game mode change, also `/lobbybuild` | ends the run (`GAMEMODE`) |
| Teleport by command, plugin or portal | ends the run (`TELEPORT`). Teleports of the parkour itself and small position corrections of the server (cause `UNKNOWN`, up to 8 blocks, the same world) do not count |
| Ender pearl, chorus fruit | blocked |
| Elytra, riding an entity | blocked |
| Riptide trident | a launch ends the run (`RIPTIDE`); the launch itself is not stopped |
| Getting one of the `blocked-effects` (default `jump_boost`, `levitation`, `slow_falling`) | ends the run (`EFFECT`), the message names the effect. Speed is allowed, many lobbies give it to everyone |
| Changing the world | ends the run (`WORLD`) |
| Death | ends the run (`DEATH`) |
| Quitting | ends the run (`QUIT`), the parkour items are taken away first |
| Jump pads | do nothing |

The parkour items are protected like the lobby items (no moving, dropping or swapping) and come back with every lobby item, the same way `/lobbybuild` puts them away and gives them back. Hotbar refreshes of other plugins wait until the run ended.

| Item | Default | Right click |
| --- | --- | --- |
| `checkpoint` | slot 3, `HEAVY_WEIGHTED_PRESSURE_PLATE` | back to the last checkpoint or the start, the clock keeps running |
| `restart` | slot 4, `OAK_DOOR` | back to the start, a new attempt |
| `leave` | slot 5, `RED_BED` | ends the run (`LEFT`) |

### Commands

| Command | Effect | Permission |
| --- | --- | --- |
| `/parkour leave` | ends your run | none |
| `/parkour checkpoint` | back to your last checkpoint or the start | none |
| `/parkour restart` | back to the start, the clock begins again | none |
| `/parkour top <course>` | the ten fastest times and your own best | none |
| `/parkour create <course>` | new course in your world | `prismarin.lobby.parkour.admin` (`op`) |
| `/parkour setstart <course>` | sets the start plate | same |
| `/parkour addcheckpoint <course>` | adds the next checkpoint plate | same |
| `/parkour removecheckpoint <course> <number>` | removes one checkpoint | same |
| `/parkour setfinish <course>` | sets the finish plate | same |
| `/parkour setfall <course> <y\|off>` | fall height of the course | same |
| `/parkour remove <course>` | removes the course, its best times stay in the stats | same |
| `/parkour list` | every course with name, checkpoints, state and world | same |
| `/parkour info <course>` | plates, fall height, floating text, stat keys, record and rewards | same |
| `/parkour reload` | reads `parkour.yml` again and ends every run | same |

Course ids match `[a-z0-9][a-z0-9-]{0,31}`. Tab completion offers the actions you may use, the courses, the checkpoint numbers and `off` or your height for `setfall`. Players without the permission only see the four player actions.

### Best times as stats

| Stat key | Format | Order | Value |
| --- | --- | --- | --- |
| `parkour.<course>` | `millis` (`1:23.456`) | `lowest` | best time of the player, also per week and month |
| `parkour.<course>.completions` | `number` | `highest` | finishes of the player |

They belong to the game `parkour` (icon `HEAVY_WEIGHTED_PRESSURE_PLATE`, colour `#34d399`, order 15, the best times featured). The names come from `lobby.parkour.stat.game`, `.best` and `.completions` with the course name in every language; `stats.yml` can still rename or reorder them. `/stats` and the floating leaderboards show them without anything else:

```
/leaderboard create jungle-best parkour.jungle
/leaderboard create jungle-week parkour.jungle weekly 5
/leaderboard create jungle-runs parkour.jungle.completions monthly
```

A finish first reads the top list of the course, then records the time and counts the finish, all off the main thread. The record is the better one of that list and every finish on this server; a record set on another lobby reaches this one with the next list (`leaderboards.refresh-seconds` in `stats.yml`) or the next minute, when the floating texts are refreshed.

### Floating text at the start

With `hologram: true` (the default for new courses) a `TextDisplay` shows the course name, the record holder with the time and a hint above the start plate, one entity per language in use like the [leaderboards](#how-a-board-is-shown). Height and background are `hologram.height` and `hologram.background`. The texts are `lobby.parkour.hologram.title`, `.record`, `.no-record` and `.hint`.

### `parkour.yml`

Written on the first start and by every command, saved off the main thread. A course with a mistake, also a plate whose `yaw` is no number, is skipped with a warning and stays in the file as it is. A setting that is no number, such as `timer-ticks` or an item `slot`, is logged and the default is used, while the file keeps what is written. A file that cannot be read is left alone, no course runs and the commands that change courses refuse until it is fixed and reloaded.

```yaml
timer-ticks: 4
announce-records: true
hologram:
  height: 2.0
  background: '#80101826'
items:
  checkpoint:
    enabled: true
    slot: 3
    material: HEAVY_WEIGHTED_PRESSURE_PLATE
  restart:
    enabled: true
    slot: 4
    material: OAK_DOOR
  leave:
    enabled: true
    slot: 5
    material: RED_BED
sounds:
  start: block.note_block.pling 0.8 1.4
  checkpoint: entity.experience_orb.pickup 0.7 1.2
  finish: ui.toast.challenge_complete 0.6 1.0
  record: entity.player.levelup 0.8 1.0
  fall: entity.enderman.teleport 0.6 1.2
  cancel: block.note_block.bass 0.8 0.8
blocked-effects:
- jump_boost
- levitation
- slow_falling
courses:
  jungle:
    name:
      en: <green>Jungle Run
      de: <green>Dschungellauf
    world: lobby
    hologram: true
    fall-y: 52.0
    start:
      x: 120
      y: 65
      z: -34
      yaw: 90.0
    checkpoints:
    - x: 131
      y: 68
      z: -34
      yaw: 90.0
    - x: 142
      y: 71
      z: -27
      yaw: 0.0
    finish:
      x: 150
      y: 74
      z: -20
    rewards:
      first:
        currencies:
          coins: 250
        message:
          en: "%success_prefix%Your first finish on the Jungle Run, here are 250 coins.</gray>"
          de: "%success_prefix%Dein erster Lauf durch den Dschungel, dafür gibt es 250 Coins.</gray>"
      best:
        xp: 20
      best-cooldown-hours: 24
      goals:
        1m30s:
          currencies:
            coins: 100
        1m:
          currencies:
            gems: 5
          message: "%success_prefix%The Jungle Run in under a minute.</gray>"
```

| Key | Default | Meaning |
| --- | --- | --- |
| `timer-ticks` | `4` | 1 to 20, how often the action bar clock updates (20 ticks are one second) |
| `announce-records` | `true` | tells the lobby about a new course record |
| `hologram.height`, `hologram.background` | `2.0`, `#80101826` | floating text height above the start plate (0 to 10) and background (`#AARRGGBB`, `#RRGGBB`, `default` or `none`) |
| `items.<checkpoint\|restart\|leave>` | see above | `enabled`, `slot` (0 to 8), `material`; names and lore are `lobby.parkour.item.*` |
| `sounds.<start\|checkpoint\|finish\|record\|fall\|cancel>` | see above | `<key> [volume] [pitch]`, an empty text plays nothing |
| `blocked-effects` | `jump_boost`, `levitation`, `slow_falling` | effect names; no run starts while one is active and getting one ends a run. An empty list allows every effect |
| `courses.<id>.name` | the id | one text or one text per language, also a message key |
| `courses.<id>.world` | where `create` ran | world of every plate |
| `courses.<id>.hologram` | `true` | floating text at the start |
| `courses.<id>.fall-y` | none | height below which players go back to their last checkpoint |
| `courses.<id>.start`, `.checkpoints`, `.finish` | written by the commands | block position of the plate, `yaw` is the facing after a fall back |
| `courses.<id>.rewards.first`, `.rewards.best`, `.rewards.goals.<time>` | none | rewards in the format of `daily-rewards.yml` (`currencies`, `xp`, `levels`, `commands`, `message`/`messages`, `custom`), see below; commands and messages also know `%course%` and `%time%`, and `%player%` is the real name, also while the player is nicked |
| `courses.<id>.rewards.best-cooldown-hours` | `24` | 1 to 8760, how long `rewards.best` waits before it pays the same player on the same course again |

### Rewards

Rewards are written by hand into `parkour.yml` and kept as they are when a command saves the file.

| Reward | Paid |
| --- | --- |
| `rewards.first` | once per player and course, for his first finish. Needs `modules.stats`, which counts the finishes |
| `rewards.best` | for a later new best time, at most once per player and course within `best-cooldown-hours`. Running slowly first and then improving in small steps therefore pays once a day at most. A best time inside the cooldown pays nothing and the chat says when the reward comes again. Needs `modules.stats` |
| `rewards.goals` | each goal once per player and course, for the first run at or under its time. Times are written as `1m30s`, `45s`, `45.5s`, `500ms`, `1h2m` or a number of milliseconds; write `1m30s` instead of `1:30`, because YAML reads `1:30` as a number. One fast run pays every goal it reached, and the chat names them. Goals need no stats module |

Which best rewards and goals a player got is stored in the collection `parkour-rewards` of the PrismarinCore storage, one document per player. Every claim is one atomic `DocumentStore.update` like the playtime milestones, so with `MONGO` or `MYSQL` two lobbies can never pay the same goal or cooldown twice; with `LOCAL` or `SQLITE` every server keeps its own. A plugin can change or remove the whole payout in `ParkourFinishEvent` (`bestRewarded()` and `reachedGoals()` say which parts it holds). Custom reward handlers get the source `parkour` and the course id as detail.

### Texts

Everything under `lobby.parkour.*` in the PrismarinCore message files: `started`, `restarted`, `checkpoint`, `skipped`, `incomplete`, `back-checkpoint`, `back-start`, `timer`, `timer-direct` (courses without checkpoints), `finished`, `first`, `best`, `slower`, `record-line`, `record-new`, `record-broadcast`, `goal`, `best-wait`, `wait.*`, `effect-start`, `cancelled.<reason>`, `blocked.*`, `item.*`, `hologram.*`, `top.*`, the command texts and `stat.*`. Times look like `1:23.456`, the live clock like `1:23.4`, numbers follow the player's language.

Classes: `parkour/PaperParkour` (runs, hotbar, stats, rewards, events, the clock), `ParkourListener`, `ParkourCommand`, `ParkourHolograms`, `ParkourItems`, `ParkourStats`, and the pure `ParkourFile`, `ParkourSettings`, `ParkourCourse`, `ParkourPoint`, `ParkourPlates` (plates by block position), `ParkourRun` (the state of a run), `ParkourTracker`, `ParkourResult` (best time, record, first finish), `ParkourRewards` (what a run asks for and what it pays), `ParkourGoalTimes`, `ParkourRewardLedger` (`parkour-rewards`), `ParkourEffects`, `ParkourGuard` (teleport rules, fall height), `ParkourTimes`, `ParkourArguments`. Tests: `ParkourFileTest`, `ParkourRunTest` (fake clock: start, clock, checkpoints in order, skipping, falls, finish, restart, cancel reasons), `ParkourResultTest`, `ParkourRewardsTest` (goal times, payout, cooldown and goals with a fake clock, a second server losing the claim), `ParkourEffectsTest`, `ParkourTimesTest`, `ParkourArgumentsTest`, `ParkourCourseTest`, `ParkourGuardTest`, `ParkourEventsTest`; `LobbyParkourMessagesTest` in `:core-paper` checks both languages.

## Jump pads

Feature `jump-pads` in the lobby `config.yml`, on by default. A jump pad is a pressure plate that launches players forward and up when they step on it. There are two kinds:

- Placed pads: `/jumppad create <id> [power] [height]` on the plate you stand on or look at (up to five blocks away). The pad always launches in the direction you looked when you placed it.
- Combinations: every plate of one material on one block material, for example a light weighted pressure plate on a slime block. They launch in the direction the player looks. The bundled `slime` combination ships switched off, so an update never starts launching players on its own.

Pads only work in lobby worlds, never during a parkour run, not for players in build mode or spectator mode, and wait `cooldown-millis` between two launches of the same player. The landing after a launch does no fall damage, also with the lobby protection off. Sound and particles play for the launched player; the particles only show to players who can see him, so the player hider and the silent lobby keep working. `JumpPadLaunchEvent` is cancellable and its velocity can be changed. Like course plates, pad plates never go down.

The pads live in their own `jumppads.yml` instead of the lobby `config.yml`: `/jumppad` writes the placed pads into it, like `leaderboards.yml` and `parkour.yml`, so `config.yml` stays a file only the owner edits, and `/jumppad reload` applies changes without a restart.

| Command | Effect | Permission |
| --- | --- | --- |
| `/jumppad create <id> [power] [height]` | places a pad, power and height from 0 to 3.9, the defaults of `jumppads.yml` when left out | `prismarin.lobby.jumppad` (`op`) |
| `/jumppad remove <id>` | removes a placed pad | same |
| `/jumppad list` | placed pads and combinations | same |
| `/jumppad reload` | reads `jumppads.yml` again | same |

Alias `/jumppads`. Ids match `[a-z0-9][a-z0-9-]{0,31}`.

### `jumppads.yml`

```yaml
cooldown-millis: 800
fall-protection-seconds: 10
defaults:
  power: 1.6
  height: 1.0
  sound: entity.firework_rocket.launch 1.0 1.2
  particle: cloud 20
combinations:
  slime:
    enabled: false
    plate: LIGHT_WEIGHTED_PRESSURE_PLATE
    block: SLIME_BLOCK
    power: 1.6
    height: 1.2
    sound: entity.firework_rocket.launch 1.0 1.2
    particle: cloud 20
pads:
  spawn-north:
    world: lobby
    x: 4
    y: 65
    z: -12
    yaw: 180.0
    power: 2.5
    height: 1.2
    sound: entity.firework_rocket.launch 1.0 1.2
    particle: end_rod 30
```

| Key | Default | Meaning |
| --- | --- | --- |
| `cooldown-millis` | `800` | 0 to 60000 between two launches of one player |
| `fall-protection-seconds` | `10` | 0 to 120, how long after a launch the landing is free |
| `defaults.power`, `defaults.height` | `1.6`, `1.0` | forward and upward speed of new pads and of combinations without own values, 0 to 3.9; height 1.0 lifts about six blocks |
| `defaults.sound`, `defaults.particle` | firework launch, `cloud 20` | `<key> [volume] [pitch]` or empty; `<particle> [count]` (particles without extra data, such as `cloud`, `end_rod`, `happy_villager`) or `none` |
| `combinations.<id>` | `slime`, off | `enabled`, `plate` (a pressure plate material), `block` (the block under it), `power`, `height`, `sound`, `particle` |
| `pads.<id>` | written by the command | `world`, `x`, `y`, `z` (the plate), `yaw` (launch direction), `power`, `height`, `sound`, `particle` |

Mistakes are logged and replaced by the default; a `cooldown-millis` or `fall-protection-seconds` that is no number keeps what is written in the file, a pad without position or with a `yaw` that is no number stays in the file as it is and is skipped, an unreadable file is left alone until it is fixed and reloaded. Texts under `lobby.jump-pad.*`.

Classes: `jumppad/JumpPads` (listener, launch, fall protection), `JumpPadCommand`, and the pure `JumpPadsFile`, `JumpPad`, `JumpPadCombination`, `JumpPadStyle`, `JumpPadIndex`, `JumpPadMath` (direction from the yaw, speed limits), `JumpPadCooldowns`, `ParticleSpec`, `JumpPadArguments`. Tests: `JumpPadMathTest` (vector math, cooldown, fall protection, particles), `JumpPadsFileTest`, `JumpPadArgumentsTest`.

## Settings in the profile menu

`profile.menu.entries.settings` is `auto` by default and puts a comparator at the end of the action row, after friends, party and clan; a number pins it, `off` hides it, existing configs get the key added once. It shows while PrismarinCore runs `modules.settings` and the player has something to set (a registered setting he may see, or the personal settings of the proxy), and opens the menu of `/settings` with a back button to the profile. Custom items open it with `menu: settings` (or `menu: options`), `LobbyService.open(player, LobbyMenu.SETTINGS)` from code; both have the back button while the profile menu is on. Texts `lobby.profile.settings.name`, `.lore` and `.click` in the PrismarinCore message files.

## Profile entries for stats and daily rewards

`profile/ProfileEntries` registers two entries in the profile menu through `LobbyExtensions` when `features.profile-menu` is on:

- `prismarin-stats` (only with `modules.stats` and `profile.enabled` in `stats.yml`): a book with up to `profile.limit` stats marked `in-profile`, click runs `/stats`.
- `prismarin-daily` (only with `modules.daily-rewards` and `profile-entry` in `daily-rewards.yml`): a glowing chest while today's reward is open, else an ender chest with the time until the next one, the streak, the best streak and what the next day gives. Click claims and reopens the profile.

Texts `stats.menu.*` and `daily.menu.*` in the PrismarinCore message files.

## JoinMe in the navigator

`joinme/JoinMeEntries` adds the navigator entry `prismarin-joinme` (a firework rocket, glowing while JoinMes are open, with their number) through `LobbyExtensions` when the lobby feature `navigator` is on, PrismarinCore has `modules.joinme` and `lobby.navigator-entry` is true in the server's `joinme.yml`. A click asks the proxy for the open JoinMes the player may see and opens a paged menu with one head per JoinMe (creator, game, server, players, state, time left); clicking a head runs the hidden `/joinme join <id>`. A nicked creator shows a plain head unless the viewer has `prismarin.nick.realname`, so the real skin stays hidden. Texts `joinme.menu.*` in the PrismarinCore message files.


## Cosmetics in the lobby

The cosmetics menu of PrismarinCore (see [`core-paper.md`](core-paper.md#cosmetics)) is reached through its own hotbar item: `items.cosmetics` (slot 5, `CHEST`, texts `lobby.item.cosmetics.name` and `.lore`), shown while the lobby feature `cosmetics` is on and PrismarinCore runs `modules.cosmetics`. Right click opens the same menu as `/cosmetics`. Custom items can open it with `player: cosmetics`. With `lobby.profile-entry: true` in `cosmetics.yml` there is also an entry `prismarin-cosmetics` in the profile menu (off by default, so the profile rows stay balanced), registered by `cosmetics/CosmeticEntries` through `LobbyExtensions`; the menu then has a back button to the profile. Hats and particles in lobby worlds follow `cosmetics.yml`; the player hider and the silent lobby hide the particles of hidden players, because both use `hidePlayer`.
