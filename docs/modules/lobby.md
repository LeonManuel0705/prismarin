# Module `:lobby-paper` (PrismarinLobby)

## Purpose

- Lobby gameplay on the lobby backends: spawn teleport, a protected world, hotbar items (navigator, lobby selector, profile, premium lobby, player hider, nick tool, silent lobby, cosmetics and own items), the server navigator, the profile menu with the language switch, double jump and the animated sidebar.
- Floating leaderboards with their own file and command.
- No storage and no libraries of its own: everything comes from PrismarinCore at runtime (`depend: [PrismarinCore]`, all project dependencies are `compileOnly`).
- Admins lift the protection for themselves with the build mode and set spawns and void heights in game.

## Architecture

`LobbyPlugin.onEnable` takes the core injector from `CoreApi.get()` and creates a child injector with `LobbyModule`, which binds the lobby services and provides `LobbySettings`, `LocationsFile` and `LeaderboardsFile`. Core and lobby share the same singletons (`ProfileService`, `LocaleService`, `MenuService`, `SidebarManager`, `ExecutorService`). The lobby registers its `LobbySidebarProvider` with `SidebarService.LOBBY_PRIORITY` at the `SidebarManager` of the core and removes it in `onDisable` through the `Subscription`. Its plugin API (`LobbyService`) goes into `LobbyApi` and the `ServicesManager`. Switched off features register no listener; `/leaderboard` is removed while its feature is off or the stats module of PrismarinCore is missing.

Server switches go through `LobbyTravel`, which hands them to the `QueueingConnector` of PrismarinCore (the queue of the proxy first, a direct connect otherwise). Only a `server:` action with a name that is missing from `servers.yml` sends the `Connect` plugin message on the `BungeeCord` channel itself (`ServerConnector`).

All texts are `lobby.*` keys in the message files of PrismarinCore, the module ships no message files of its own.

## Packages

```
net.prismarin.lobby
├── LobbyPlugin      lifecycle on a child injector of the core, features, commands and services
├── LobbyModule      Guice bindings and the providers of the YAML files
├── api              the plugin API, see "Lobby API"
├── action           click actions of own items: ItemAction, ItemClick, ActionRunner, SoundSpec
├── command          LobbyBuildCommand, SetSpawnCommand, SetVoidCommand
├── config           LobbySettings (config.yml), LocationsFile (locations.yml), ProfileLayout, HotbarItem,
│                    CustomItem, WorldLobby, SpawnPoint, SpawnRules
├── cosmetics        CosmeticEntries: the cosmetics menu and its entry in the profile menu
├── extension        PaperLobbyService, LobbyExtensions, EntryRegistry, HotbarSlots
├── item             LobbyItems: the hotbar items, marked in their PersistentDataContainer
├── joinme           JoinMeEntries: the JoinMe entry of the navigator
├── leaderboard      see "Leaderboards"
├── listener         JoinListener, HotbarListener, ProtectionListener, VoidTeleportListener, DoubleJumpListener
├── menu             LobbyMenus (navigator, profile), LobbySelectorMenu, LanguageMenu, NickToolMenu,
│                    SocialMenus (friends, party, clan), MenuKit, MenuLayout, SocialLayout
├── network          LobbyDirectory, LobbyTravel, LobbyTarget, LobbyArrangement, QueueBoard
├── player           BuildModeService, LobbyPlayerSetup, PlayerHiderService, SilentLobbyService,
│                    LobbyVisibility, VisibilityRule
├── profile          ProfileEntries: stats and daily rewards in the profile menu
├── server           ServerConnector
├── sidebar          LobbySidebarProvider
├── util             ConfigText, CurrencyDisplay, CooldownTracker, XpProgressBar, Languages
└── world            LobbyWorlds: lobby worlds, spawns, void heights, weather
```

## Listeners

| Listener | Events |
| --- | --- |
| `JoinListener` | `PlayerJoinEvent` (spawn teleport, adventure mode, health, items, `LobbyEnteredEvent`, the welcome title when the player joins the network), `PlayerChangedWorldEvent` (items in and out of lobby worlds, lobby events), `PlayerQuitEvent` (`LobbyLeftEvent`, player hider and build mode cleanup) |
| `HotbarListener` | `PlayerInteractEvent` (clicks on lobby items), `InventoryClickEvent`, `InventoryDragEvent`, `PlayerSwapHandItemsEvent`, `PlayerDropItemEvent` (lobby items stay in place) |
| `ProtectionListener`, feature `protection` | `BlockBreakEvent`, `BlockPlaceEvent`, `EntityDamageEvent` (players; the void and `/kill` still hurt), `PlayerDeathEvent` (no drops, the inventory stays), `PlayerRespawnEvent` (lobby spawn), `FoodLevelChangeEvent`, `PlayerDropItemEvent`, `EntityPickupItemEvent`, `WeatherChangeEvent`, `ThunderChangeEvent`, `CreatureSpawnEvent` (except the entity types and spawn reasons in `protection.spawning`, and the entities of PRISMARIN cosmetics), `BlockIgniteEvent`, `BlockBurnEvent`, `EntityExplodeEvent`, `BlockExplodeEvent`. Players in build mode may break and place blocks, drop and pick up items |
| `VoidTeleportListener`, feature `void-teleport` | `PlayerMoveEvent` (below the void height of the world back to the spawn) |
| `DoubleJumpListener`, feature `double-jump` | `PlayerToggleFlightEvent` (the jump), `PlayerMoveEvent` (flight back on solid ground); not in creative or spectator mode and not with flight from `/fly` or vanish |
| `PlayerHiderService`, feature `player-hider` | `PlayerJoinEvent` (applies the player hider to a joining player) |
| `SilentLobbyService`, feature `silent-lobby` | `PlayerJoinEvent`, `PlayerQuitEvent`, `AsyncChatEvent` (players in the silent lobby read no chat) |

The leaderboards are described in their section.

## Commands

| Command | Effect | Permission |
| --- | --- | --- |
| `/lobbybuild [player]` (alias `/build`) | toggles the build mode: creative mode, the lobby items are put away and the protection no longer applies to you. Turning it off clears the inventory (armor and hats stay), gives the lobby items back and sets adventure mode. With the name of another player it ends his build mode | `prismarin.lobby.build`, for another player `prismarin.lobby.build.others` |
| `/setspawn [clear]` | saves your position as the spawn of your world, `clear` removes it | `prismarin.lobby.setspawn` |
| `/setvoid <height\|here\|off> [world]` | below this height players go back to the spawn of the world; `here` takes your height, `off` switches it off, without arguments it shows the current height | `prismarin.lobby.setvoid` |

`/leaderboard` is described in [Leaderboards](#leaderboards).

## Permissions

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.lobby.build` | `op` | `/lobbybuild`; the build mode only works while the player has it |
| `prismarin.lobby.build.others` | `op` | `/lobbybuild <player>` |
| `prismarin.lobby.setspawn` | `op` | `/setspawn` |
| `prismarin.lobby.setvoid` | `op` | `/setvoid` |
| `prismarin.lobby.leaderboard` | `op` | `/leaderboard` |
| `prismarin.lobby.premium` | `false` | the permission of the bundled `premium` lobby |
| `prismarin.lobby.silent` | `op` | the default permission of the silent lobby item |

## Configuration

`config.yml` is written with comments on the first start, later starts add missing keys. Restart the server after a change.

| Key | Default | Meaning |
| --- | --- | --- |
| `features.<feature>` | `true` | switches a whole feature: `navigator`, `lobby-selector`, `profile-menu`, `player-hider`, `premium-lobby`, `custom-items`, `double-jump`, `protection`, `void-teleport`, `spawn-on-join`, `lobby-distribution`, `sidebar`, `join-title`, `nick-tool`, `silent-lobby`, `leaderboards`, `navigator-queue`, `cosmetics` |
| `worlds` | the world of the first spawn, else the main world | lobby worlds; the worlds of the enabled lobbies below and every world with a spawn always count |
| `protection.spawning.allow-entities` | `ARMOR_STAND`, `MANNEQUIN` | entity types that spawn in lobby worlds despite the protection, as Bukkit (`IRON_GOLEM`) or Minecraft (`minecraft:iron_golem`) writes them. Names this server does not know are logged on start |
| `protection.spawning.allow-reasons` | `CUSTOM`, `COMMAND` | spawn reasons that pass the protection: `CUSTOM` is a spawn by another plugin through the Bukkit API (NPC plugins such as SimpleCloud NPC or Citizens, pets), `COMMAND` is `/summon`; all names are in Paper's `CreatureSpawnEvent.SpawnReason`. With both lists empty only the entities of PRISMARIN cosmetics spawn |
| `lobbies.distribution` | `least-players` | how joining players are spread over the world lobbies: `least-players`, `fill-first` or `random` |
| `lobbies.premium-auto-join` | `false` | `false` keeps premium lobbies out of the distribution |
| `lobbies.worlds.<id>` | `main` (on), `premium` (off) | `enabled`, `world`, `display-name`, `icon`, `soft-max-players` (0 means no limit), `permission` (makes the lobby premium) |
| `items.<item>` | see below | `enabled`, `slot` (0 to 8), `material`; `player-hider` also has `hidden-material`, `silent-lobby` `active-material` and `permission`, `nick-tool` `permission` and `premium-lobby` `target` (a lobby id or server name, empty picks one) |
| `custom-items.<id>` | a switched off `example` | own hotbar items: `enabled`, `slot`, `material`, `name`, `lore`, `glow`, `custom-model-data`, `permission` and `actions` per click (`player:`, `console:`, `message:`, `actionbar:`, `menu:`, `server:`, `group:`, `lobby:`, `sound:`, with `%player%` (the name on this server, so the nick of a nicked player), `%uuid%` and `%world%`) |
| `profile.head` | `currencies`, `level` | lore of the profile item: `currencies`, `currency: <id>`, `level`, `rank`, `clan`, `empty`, `text: <text>`, `attribute: <key>`, `attributes` |
| `profile.menu.*` | 5 rows | `rows`, `head-slot`, `entry-row`, `action-row`, `back-slot`, `close-slot` (-1 hides), `language-click` (`menu` or `toggle`) and `entries.<entry>` (`auto`, a slot or `off`) |

The section `protection.spawning` is new in 1.1.1; an older `config.yml` gets it on the next start.

The built in items and their default slots: `navigator` 0 (compass), `lobby-selector` 1 (nether star, only with more than one lobby), `nick-tool` 2 (name tag, for players with a nick permission), `profile` 4 (player head), `cosmetics` 5 (chest), `silent-lobby` 6 (amethyst shard), `premium-lobby` 7 (TNT, only when a premium lobby exists) and `player-hider` 8 (lime dye).

Spawns and void heights live in `locations.yml`, written by the commands: `spawns.<world>` (`x`, `y`, `z`, `yaw`, `pitch`) by `/setspawn` and `void-heights.<world>` by `/setvoid`. A file of an older version with a single `spawn` and `void-teleport-y` is moved to this layout on start.

Texts: `lobby.join.*`, `lobby.item.*`, `lobby.navigator.*`, `lobby.profile.*`, `lobby.selector.*`, `lobby.premium.*`, `lobby.hider.*`, `lobby.silent.*`, `lobby.nick-tool.*`, `lobby.build.*`, `lobby.setspawn.*`, `lobby.setvoid.*` and `lobby.sidebar.*` in `core-paper/src/main/resources/messages_de.yml` and `messages_en.yml`, plus the keys named in the sections below.

## Tests

Pure logic is tested with JUnit 5, the classes bound to Bukkit stay thin.

- `LobbySettingsTest` (12) and `SpawnRulesTest` (4): features, worlds, lobbies, items and own items, the profile layout, invalid values, the spawn exceptions and their spellings, hints for typos, completing older files.
- `LocationsFileTest` (6): no file, older files (the spawn older versions seeded is ignored, one set by hand is moved), spawns and void heights per world, removing them.
- `MenuLayoutTest` (6): centred slots with and without gaps, edge cases, validation.
- `CooldownTrackerTest` (6): first use, lock time, remaining time, expiry, clear.
- `XpProgressBarTest` (8): segments including the edges, MiniMessage rendering.
- `EntryRegistryTest` (7): ids, order, unsubscribing, slot checks, the plugin API swallows failures.
- `LobbyModelTest` (3): `LobbyInfo`, the lobby events, `LobbyMenu` matches the menu actions.
- More unit tests: `ProfileLayoutTest`, `ProfileAttributeLinesTest`, `SocialEntriesSettingsTest`, `ItemActionTest`, `SocialMenuActionTest`, `SocialLayoutTest`, `LobbyArrangementTest`, `QueueBoardTest`, `VisibilityRuleTest` and `LanguagesTest`; the leaderboard tests are named in their section.

## Extension points

- Hotbar items and entries of the navigator, the profile menu and the lobby selector from other plugins: `LobbyService`, see "Lobby API".
- A new built in hotbar item: an entry in `LobbySettings.DEFAULT_ITEMS`, the item in `LobbyItems`, a branch in `HotbarListener` and its keys in the message files of the core.
- New menus use the menu framework of the core (`Menu`, `PagedMenu`, `MenuService`); `MenuLayout.centeredRowSlots` keeps rows symmetric.
- `LobbySidebarProvider` runs with priority 0. Another plugin registers its own `SidebarProvider` with a higher priority through `SidebarService`, for example only for its worlds.
- Lines in the profile head from other plugins: register a `PlayerAttribute` with a `profileLine` through `PrismarinProvider.get().players().attributes()` (see the player section in `core-paper.md`). The lines follow the configured `profile.head` lines; `attribute: <key>` places one attribute, `attributes` places all that are not placed elsewhere. Parsing is tested in `ProfileAttributeLinesTest`.

## Queue in the navigator

With `features.navigator-queue` (on by default) and the `queue` module on the proxy, group and server buttons in the navigator show `lobby.navigator.queue` ("3 waiting in the queue") while someone waits, and a group without a free server says `lobby.navigator.group-queue-click` instead of `lobby.navigator.group-none`. Clicking a full group or server puts the player into its queue. `QueueBoard` keeps the sizes from the relayed `QueueJoinedEvent`, `QueueLeftEvent` and `QueueSentEvent` and asks the proxy for all queues at most every 15 seconds when the navigator opens (tested in `QueueBoardTest`). Server and group buttons travel through `QueueingConnector`, see [`core-paper.md`](core-paper.md#server-queue-on-backends).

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
- The items are handed out with the built in ones whenever a player enters a lobby world, and refreshed for everyone in the lobby when an item is added or removed. `refreshHotbar(player)` rebuilds the hotbar of one player, for example after the icon changed.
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
- `open(player, menu)` opens `NAVIGATOR`, `PROFILE`, `LOBBY_SELECTOR`, `LANGUAGES`, `FRIENDS`, `PARTY`, `CLAN` or `NICK_TOOL` and returns `false` when that feature is switched off.

### Clans in the lobby

- `profile.menu.entries.rank` is `auto` by default, so with two currencies the info row (currencies, level, rank, language) has five entries like the action row below it and both rows line up. Rows with six or eight entries leave the middle slot free (`MenuLayout.centeredRowSlots`) so they stay symmetric.
- The profile menu gets a `clan` entry (white banner) next to friends and party, `profile.menu.entries.clan: auto` by default; `off` hides it, a number pins it. Existing configs get the key added once. It only shows when the proxy has the `clans` module on, its lore shows the own clan with tag and role.
- `menu: clan` opens the clan menu from a custom hotbar item, `LobbyService.open(player, LobbyMenu.CLAN)` from code.
- The clan menu shows the clan with members sorted by role (heads, server, role marker), invited players and the buttons for clan settings, leaving and disbanding (with a confirmation). A member click offers promote, demote, hand over the lead, add as friend and kick, only what the proxy allows for the viewer. Without a clan it lists open invites (left click joins, right click declines) and how to found one.
- `clan` is a new line kind for `profile.head`: the head item then shows the clan tag and name. It is not in the default list.
- The friends menu shows the clan of each friend in the tooltip, the party menu the clan of each member (`clans.show-in` in the proxy's `social.yml`).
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

```java
PrismarinProvider.get().events().subscribe(LobbyEnteredEvent.class, event -> {
    Player player = Bukkit.getPlayer(event.player());
    if (player != null) {
        pets.spawn(player);
    }
});
```

Classes: `PaperLobbyService`, `LobbyExtensions` (registries, icons and buttons), `EntryRegistry` and `HotbarSlots` (pure, tested in `EntryRegistryTest`).

## Leaderboards

Feature `leaderboards` in the lobby `config.yml`, needs `modules.stats` of PrismarinCore. Without either there is no `/leaderboard` and no board is shown. Boards are Paper `TextDisplay` entities, no hologram plugin is needed.

| Command | Effect | Permission |
| --- | --- | --- |
| `/leaderboard create <id> <stat> [period] [size]` | places a board where you stand; period `alltime` (default), `weekly` or `monthly` (only enabled periods), size 1 to 20 (default 10), in any order | `prismarin.lobby.leaderboard` (`op`) |
| `/leaderboard move <id>` | moves a board to you | same |
| `/leaderboard remove <id>` | removes a board | same |
| `/leaderboard list` | every board with stat, period, size and position | same |

Aliases `/leaderboards` and `/lb`. Ids match `[a-z0-9][a-z0-9-]{0,31}`. Tab completion offers the actions, the ids, the stat keys of `stats.yml`, plugin definitions, the shared catalog and the featured stats of every game, the enabled periods and sizes.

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

Broken boards are skipped with a warning. The file is saved off the main thread. Classes: `leaderboard/LeaderboardDisplays`, `LeaderboardsFile`, `LeaderboardBoard`, `LeaderboardArguments`, `LeaderboardCommand`. Tests: `LeaderboardsFileTest`, `LeaderboardArgumentsTest`.

## Profile entries for stats and daily rewards

`profile/ProfileEntries` registers two entries in the profile menu through `LobbyExtensions` when `features.profile-menu` is on:

- `prismarin-stats` (only with `modules.stats` and `profile.enabled` in `stats.yml`): a book with up to `profile.limit` stats marked `in-profile`, click runs `/stats`.
- `prismarin-daily` (only with `modules.daily-rewards` and `profile-entry` in `daily-rewards.yml`): a glowing chest while today's reward is open, else an ender chest with the time until the next one, the streak, the best streak and what the next day gives. Click claims and reopens the profile.

Texts `stats.menu.*` and `daily.menu.*` in the PrismarinCore message files.

## JoinMe in the navigator

`joinme/JoinMeEntries` adds the navigator entry `prismarin-joinme` (a firework rocket, glowing while JoinMes are open, with their number) through `LobbyExtensions` when the lobby feature `navigator` is on, PrismarinCore has `modules.joinme` and `lobby.navigator-entry` is true in the server's `joinme.yml`. A click asks the proxy for the open JoinMes the player may see and opens a paged menu with one head per JoinMe (creator, game, server, players, state, time left); clicking a head runs the hidden `/joinme join <id>`. A nicked creator shows a plain head unless the viewer has `prismarin.nick.realname`, so the real skin stays hidden. Texts `joinme.menu.*` in the PrismarinCore message files.


## Cosmetics in the lobby

The cosmetics menu of PrismarinCore (see [`core-paper.md`](core-paper.md#cosmetics)) is reached through its own hotbar item: `items.cosmetics` (slot 5, `CHEST`, texts `lobby.item.cosmetics.name` and `.lore`), shown while the lobby feature `cosmetics` is on and PrismarinCore runs `modules.cosmetics`. Right click opens the same menu as `/cosmetics`. Custom items can open it with `player: cosmetics`. With `lobby.profile-entry: true` in `cosmetics.yml` there is also an entry `prismarin-cosmetics` in the profile menu (off by default, so the profile rows stay balanced), registered by `cosmetics/CosmeticEntries` through `LobbyExtensions`; the menu then has a back button to the profile. Hats and particles in lobby worlds follow `cosmetics.yml`; the player hider and the silent lobby hide the particles of hidden players, because both use `hidePlayer`.
