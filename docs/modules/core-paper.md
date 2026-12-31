# Module `:core-paper`: PrismarinCore (Paper)

## Requirements

- One core plugin on every Paper backend: profiles, economy, chat format, tab list, sidebar, menu framework, server directory.
- Library host for every dependent Paper plugin: it embeds `:api` and `:shared` and loads Guice, MongoDB, Lettuce, Configurate, HikariCP, MariaDB and SQLite through the `libraries:` list of `plugin.yml`.
- No I/O on the main thread; loading a profile only blocks the auth thread in the pre-login.
- LuckPerms is optional (`softdepend`): with LuckPerms, prefix, weight and name colour come from its meta data, without it a fallback with two steps applies (admin permission or default).

## Architecture

`PrismarinCorePlugin.onEnable` builds a Guice injector from `CoreModule` (every service as a `@Singleton` provider), registers listeners and commands, starts the sidebar and tab list tickers and the save task every five minutes, and publishes the injector through `CoreApi.register`. `onDisable` cleans up in reverse order and saves every online profile with a timeout of 15 seconds. Dependent plugins create child injectors through `CoreApi.get().injector()`.

The Shadow plugin builds the jar from the `includedProjects` configuration: `:api`, `:shared` and bStats (relocated to `net.prismarin.libs.bstats`) go into the jar, Paper loads the other libraries through `libraries:`. The build expands `plugin.yml` with the project version and the versions of these libraries.

## Class structure

```
net.prismarin.core
├── PrismarinCorePlugin        lifecycle, command registration, saving the profiles on shutdown
├── CoreApi                    static service locator (the only one allowed), sidebar(), tablist(), chat(), menus(),
│                              menuStyle(), settings(), lobbySpawns()
├── PaperApis                  registers vanish, staff mode, levels, sidebar, tab list, chat, chat filter, mentions,
│                              stats, daily rewards, playtime, homes, warps, spawn, menus and player settings as API
├── api                        stable Paper API: SidebarService/SidebarProvider, TablistService/TablistContributor,
│                              ChatService/ChatDecorator; api.settings: PlayerSettingsService, PlayerSetting,
│                              SettingGroup, SettingStore, SettingText, SettingLabel, SettingIcon,
│                              PlayerSettingChangedEvent, SettingUnavailableException; LobbySpawnService/
│                              LobbySpawnProvider (the lobby spawn for the spawn module)
├── CoreModule                 Guice bindings: CoreConfig, CoreServices, ModuleState, MenuSettings, LocaleService,
│                              ProfileRepository, ProfileService, EconomyService, MessageBus, EventBus,
│                              ServerDirectory, MiniMessage, ExecutorService (virtual threads),
│                              RankFormatProvider (LuckPerms detection)
├── chat
│   ├── AsyncChatListener      MiniMessage in chat only with the permission, renderer per viewer language
│   └── ChatDecorations        ChatService: prefixes, suffixes, message and placeholders of other plugins
├── command
│   ├── BalanceCommand         /balance (/bal) and one command per currency (/coins, /gems)
│   ├── EconomyCommand         /economy give|take|set, offline lookup off the main thread, answers on the main thread
│   ├── EconomyCommandParser   pure parsing (sealed Result: Parsed | Invalid)
│   └── LevelCommand           /level, parsing in LevelCommandParser
├── config
│   └── MenuSettings           menu.click-sound/-volume/-pitch from config.yml, writes missing defaults
├── importer
│   ├── EssentialsImport       /prismarin import essentials: checks, background run, summary and closing texts
│   ├── EssentialsFiles        reads userdata, warps, spawn.yml and config.yml of EssentialsX, never writes there
│   ├── ImportNames / ImportWorlds  valid names, name families (home, home-2) / worlds by UUID or name
│   ├── ImportRun              warps, spawn, then homes; HomePlan and WarpPlan decide, a dry run stops there
│   ├── ImportLedger           collection "essentials-import": what this server imported under which name
│   └── ImportReport / ImportLog  counts for the summary / the full list under imports/
├── gui
│   ├── Menu / PagedMenu       button grid of 1 to 6 rows; PagedMenu with a navigation row
│   ├── MenuButton / ClickContext / MenuHolder / MenuService (listener, click sound, open/refresh/close)
│   ├── MenuStyle              one look: glass filler, accent, back and close buttons
│   ├── ChatPrompt             one line of chat input for a menu (rename), cancel word, 30 s timeout
│   └── ItemBuilder / ItemText fluent item API, names never turn italic
├── display
│   ├── PriorityRegistry       registrations with a priority, failures are logged once
│   ├── DisplayParts           joins prefix and suffix parts, extra lines and placeholders
│   ├── Turns                  spreads the players over the ticks of a timer, each keeps his turn
│   └── TickMemo               a value worked out once per tick, for example the number of players online
├── maintenance               MaintenanceClient, StopCommandRunner: events and stop commands of the proxy's maintenance,
│                             MaintenanceLabels: what menus and placeholders show of it
├── level
│   └── PaperLevels            LevelService while systems.levels is on
├── profile
│   ├── ConnectionListener     loads the profile in the pre-login (10 s) and after a reload, join and quit messages
│   └── FirstJoins             whether a join gets join.first-message, through the profile setting first-join
├── rank
│   ├── RankFormatProvider     prefix/weight/nameColor
│   ├── DefaultRankFormatProvider   fallback through prismarin.rank.admin
│   └── LuckPermsRankFormatProvider meta prefix, group weight, meta key "name-color"
├── scoreboard
│   ├── SidebarManager         SidebarService, every player once in 10 ticks, one tick after a join, at most 15 lines,
│   │                          NumberFormat.blank()
│   ├── AnimatedTitle          gradient frames for the brand name
│   └── PlayerBoards           one scoreboard per player
├── tablist
│   ├── TablistManager         header, footer and teams of every player once in 100 ticks, sorted by rank weight, a team
│   │                          at once when he joins, changes his nick, vanishes or reappears
│   ├── ProxyTablist           waits for the word of the proxy and steps back for TAB or Velocitab there
│   ├── TeamLooks              prefix, suffix, color and team name of every player, worked out once per run
│   ├── NameTeams              changes a team only when something is different
│   └── TeamSortKeys           "psm" + order from the weight (4 digits) + name
└── task
    └── PeriodicSaveTask       saves every online profile every 5 minutes, off the main thread
```

`YamlServerDirectory` in `:shared` reads `servers.yml`, `ProfileStorage` in `:shared/storage` picks the storage. The other packages (`nick`, `vanish`, `staff`, `essentials`, `mention`, `settings`, `chatfilter`, `moderation`, `network`, `player`, `remote`, `travel`, `home`, `warp` and the modules) are described in the sections below.

## Events

Listeners of the core (the module sections below list their own):

| Listener | Events |
| --- | --- |
| `AsyncChatListener` | `AsyncChatEvent` (Paper): line `chat.line`, MiniMessage parsing only with `prismarin.chat.format` |
| `ConnectionListener` | `AsyncPlayerPreLoginEvent` (loads the profile, kicks on failure), `PlayerJoinEvent` (join message, tab list), `PlayerClientOptionsChangeEvent` (client language into the profile), `PlayerQuitEvent` (quit message, cleanup, unloads the profile) |
| `MenuService` | `InventoryClickEvent`, `InventoryDragEvent`, `InventoryCloseEvent`, only for `MenuHolder` inventories; `PlayerQuitEvent` (forgets the last click) |

`join.first-message` replaces `join.message` once per player. A new profile gets the setting `first-join: pending`, saved right away. The first join on any server removes it, and only that join shows `join.first-message`, provided the player has never been on that server either. A first login refused by the whitelist, a full server or another plugin keeps the setting, so the player is greeted on the server he reaches next, for example the lobby the proxy falls back to. Profiles stored by PRISMARIN 1.1.0 and older have no such setting, so their players are never greeted as new. With `MONGO` or `MYSQL` that is the first visit to the whole network, not the first visit to every new server. Tested in `FirstJoinsTest`.

The event types are part of `:api` (see the table under Events in [`docs/api.md`](../api.md#events-3)), this module fires them on Paper.

## Commands

Commands of the core. The modules (essentials, mentions, stats, cosmetics and the others) describe their commands in their own sections. A command whose module is off (`economy-commands`, `level-commands`, `rank-commands`, `vanish`, `staff-mode`, `nick`, `network-menu`, `play-command`) is removed and does not show up in suggestions. A command name that another plugin registers too goes to that plugin, see [Compatibility](#compatibility).

| Command | Effect | Permission |
| --- | --- | --- |
| `/balance [player]` (`/bal`) | all balances, with a player those of another one (also offline) | `prismarin.command.coins`, others `prismarin.command.balance.others` |
| `/<currency> [player]`, for example `/coins` or `/gems` | one balance; when another plugin owns the name, it stays available as `/prismarincore:<currency>` | like `/balance` |
| `/economy give\|take\|set <player> <currency> <amount>` | manages balances, also of offline players | `prismarin.admin.economy` |
| `/level <player> [set\|add\|remove\|addxp] [<amount>]` | shows or changes level and XP | `prismarin.admin.level` |
| `/rank <player> [set\|add\|remove] [<rank>] [<duration>]`, `/rank list` (`/ranks`) | shows and gives LuckPerms ranks, also for a limited time | `prismarin.admin.rank` |
| `/vanish [player]` (`/v`) | vanishes yourself or another player | `prismarin.vanish.use`, others `prismarin.vanish.others` |
| `/mod` (`/staff`, `/staffmode`) | staff mode on or off, with nick and or vanish as `staff-mode` in `config.yml` says | `prismarin.staff.mode` |
| `/nick [<name>\|auto]` | a random nick, a chosen name, or auto nick on and off | `prismarin.nick.use`, `.custom`, `.auto` |
| `/unnick [player]` | removes your nick, with a player the nick of another one | one of the three nick permissions, others `prismarin.nick.others` |
| `/realname [<nick>]` | who is behind a nick, without an argument every nick on this server | `prismarin.nick.realname` |
| `/network` (`/servers`) | live overview of every server, with [maintenance](#maintenance-on-backends) | `prismarin.admin.network` |
| `/play <group>` | a free server of a group, through the queue of the proxy | `prismarin.command.play` |
| `/home [name]`, `/home <player>:<name>` | teleports to a home, without a name to the only one or into the menu (see [Homes](#homes)) | `prismarin.homes.use`, others `prismarin.homes.others` |
| `/sethome [name]`, `/delhome <name>` | sets or moves a home here, deletes one; `/delhome <player>:<name>` for staff | `prismarin.homes.use`, others `prismarin.homes.others` |
| `/homes [player]` | the homes menu, with a player his homes | `prismarin.homes.use`, others `prismarin.homes.others` |
| `/warp [name]`, `/warps` | teleports to a warp, without a name or with `/warps` the menu (see [Warps](#warps)) | `prismarin.warps.use` |
| `/setwarp <name>`, `/delwarp <name>`, `/warp edit [name] ...` | sets or moves a warp here, deletes one after a question, changes icon, category, permission, price, rules, name or description | `prismarin.warps.manage` |
| `/spawn` | to the spawn of your world, else of the default world, or to the server of `target` (see [Spawn](#spawn)) | `prismarin.spawn.use` |
| `/setspawn [clear]` | sets or clears the spawn of your world; in lobby worlds the lobby spawn | `prismarin.spawn.set`, in lobby worlds `prismarin.lobby.setspawn` |
| `/prismarin [info]`, `/prismarin compat`, `/prismarin migrate <from> <to>`, `/prismarin reload` | status, what PRISMARIN left to other plugins (see [Compatibility](#compatibility)), moving data between storages (console only), reload | `prismarin.admin.info`, reload `prismarin.admin.reload` |
| `/prismarin import essentials [--dry-run] [--again]` | takes over homes, warps and the spawn of EssentialsX on this server (see [EssentialsX import](#essentialsx-import)) | `prismarin.admin.import` |

## Permissions

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.command.coins` | `true` | `/balance` and the currency commands |
| `prismarin.command.balance.others` | `op` | balances of other players |
| `prismarin.admin.economy` | `op` | `/economy` |
| `prismarin.admin.level` | `op` | `/level` |
| `prismarin.admin.rank` | `op` | `/rank` |
| `prismarin.admin.network` | `op` | `/network` |
| `prismarin.command.play` | `true` | `/play` |
| `prismarin.homes.use` | `true` | `/home`, `/sethome`, `/delhome`, `/homes` |
| `prismarin.homes.others` | `op` | homes of other players, also offline |
| `prismarin.homes.bypass-rules` | `op` | sets and uses homes where the `use` and `set` rules of `homes.yml` forbid it |
| `prismarin.homes.limit.<n>`, `prismarin.homes.limit.unlimited` | not declared | another home limit, the highest wins, or none |
| `prismarin.warps.use` | `true` | `/warp`, `/warps` |
| `prismarin.warps.manage` | `op` | `/setwarp`, `/delwarp`, `/warp edit`; sees and uses every warp |
| `prismarin.warps.bypass-rules` | `op` | uses warps where the general or the warp's own rules forbid it |
| `prismarin.spawn.use` | `true` | `/spawn` |
| `prismarin.spawn.set` | `op` | `/setspawn` outside the lobby worlds |
| `prismarin.teleport.instant` | `op` | no warmup for homes, warps and spawn |
| `prismarin.teleport.bypass-cooldown` | `op` | no teleport cooldown |
| `prismarin.admin.info` | `op` | `/prismarin` and `/prismarin migrate` |
| `prismarin.admin.reload` | `op` | `/prismarin reload` |
| `prismarin.admin.import` | `op` | `/prismarin import essentials` |
| `prismarin.admin.update` | `op` | a note about a new version on join |
| `prismarin.chat.format` | `op` | own MiniMessage tags in chat |
| `prismarin.rank.admin` | `op` | admin prefix and colour of the fallback rank system |
| `prismarin.staff.mode` | `op` | `/mod` |
| `prismarin.vanish.use` | `op` | `/vanish`, the vanish stays on across server switches |
| `prismarin.vanish.others` | `op` | `/vanish <player>` |
| `prismarin.vanish.see` | `op` | sees vanished players whose level is not above the own |
| `prismarin.vanish.level.<n>` | not declared | vanish level, 1 without such a permission |
| `prismarin.vanish.inspect` | `op` | opens an inventory with a right click while vanished |
| `prismarin.nick.use`, `.custom`, `.auto` | `op` | `/nick`, `/nick <name>`, `/nick auto`. Every server asks for them itself: where a nicked player has none of them his real name shows, and he reads `nick.not-here` once |
| `prismarin.nick.others` | `op` | `/unnick <player>` |
| `prismarin.nick.realname` | `op` | `/realname` and real names behind nicks |

## Configuration

- `config.yml`: every `CoreConfig` key (see `docs/modules/shared.md`), plus `menu.click-sound` (`minecraft:ui.button.click`), `menu.click-volume` (`0.6`), `menu.click-pitch` (`1.2`), `game-state.*` (the game state from a placeholder, the MOTD; the `mapping` words are compared without case and only as whole words, so `wait` does not match `waiting`), `rank-display.*` (see [How the rank appears](#how-the-rank-appears)), `vanish.*`, `staff-mode.nick` and `.vanish`, `essentials.*` and `compatibility.<module>` (see [Compatibility](#compatibility)). Every section is commented in the file.
- `servers.yml`: `servers.<name>.display-name` (MiniMessage or `&` codes), `.host`, `.port`, `.group`, `.icon` and any further key as a property; optionally `groups.<group>` with an own name and icon. Older files with `.category` (`LOBBY`, `GAME`, `BUILD`) are read as the groups `lobby`, `game` and `build`. Default seed: `lobby` (25566, group `lobby`), `creative` (25567, `build`), `minigame` (25568, `game`).
- `settings.yml`: sound, group order and hidden entries of the settings menu, see [Player settings](#player-settings).
- `homes.yml`: scope, limit, teleport settings, rules, icons and command switches of the homes, see [Homes](#homes).
- `warps.yml`: teleport settings, rules, categories, menus and command switches of the warps, see [Warps](#warps).
- `spawn.yml`: teleport settings, `target`, `default-world`, join, first join and respawn, lobby worlds and command switches of the spawn, see [Spawn](#spawn).
- `imports/`: one list per run of `/prismarin import essentials`, see [EssentialsX import](#essentialsx-import). Nothing reads these files, they can be deleted.
- `messages_de.yml` and `messages_en.yml`: complete language files with the same keys, including every `lobby.*` key, because the lobby reads its texts through the `LocaleService` of the core.

## Compatibility

PRISMARIN steps back wherever another plugin already does the same. `compatibility` in `config.yml` holds one switch per module that has known rivals:

| Value | Effect |
| --- | --- |
| `auto` (default) | the module switches off when one of its known plugins is installed, and its command names go to any plugin that registers them too |
| `keep` | the module stays on and keeps its command names, also those another plugin registered first; the console still names the plugin it competes with |
| `off` | the module is off on this server, whatever is installed (`modules.<name>: false` does the same for every server that shares the file) |

Missing switches are added as `auto`, so a new installation steps back. An unknown value logs a warning and counts as `auto`; an unquoted `off` is read as the YAML boolean and still means `off`.

A network that updates from 1.1 keeps the modules it ran. Every `config.yml` of 1.1 has `compatibility.auto-detect`; on the first start of 1.2 PRISMARIN turns it into switches once and removes the key:

- `auto-detect: false` sets `keep` for every module.
- `auto-detect: true` compares what 1.1 did with the plugins installed now (its own, shorter list of known plugins; the Vault economy always registered at `High`) to what 1.2 would do. Every module 1.1 kept but 1.2 would leave to another plugin gets `keep`: for example `economy-commands`, `vanish` and `nick` next to EssentialsX, `tablist` next to TAB-Bridge, `join-messages` next to CMI. `vault` gets `keep` whenever Vault or VaultUnlocked is installed, because 1.1 stayed the Vault economy next to any other. Where 1.1 stepped back too (`essentials` next to EssentialsX, `tablist` next to TAB, `nick` next to EazyNick) the switch stays `auto`. Modules that 1.1 did not have (`playtime`, `homes`, `warps`, `spawn`, `mentions`, `settings`) start as `auto`. Switches already in the file stay as they are.

The console shows one warning block with every module set to `keep` and the way back: set `compatibility.<module>` to `auto` and restart. The upgrade keeps modules, not every command name as it was: a name that another plugin also registers follows the 1.2 rules (see [Command names](#command-names)). A module on `keep` keeps the name, also where the other plugin registered it first, which 1.1 never did, and a module on `auto` leaves it to that plugin. The block says so, and `/prismarin compat` lists where each name went. The lobby applies the same rule to its own `compatibility` switch, see [`lobby.md`](lobby.md#compatibility).

### Known plugins per module

The plugin names are the names in their `plugin.yml`, so `/plugins` shows them the same way.

| Module | Steps back for |
| --- | --- |
| `tablist` | TAB, TAB-Bridge, and TAB or Velocitab on the proxy, see [Tab list plugins on the proxy](#tab-list-plugins-on-the-proxy) |
| `sidebar` | FeatherBoard, AnimatedScoreboard, SimpleScore |
| `chat` | EssentialsChat, ChatControl, ChatControlRed, VentureChat, LPC, DeluxeChat, CarbonChat, ChatManager |
| `join-messages` | CMI, CustomJoinMessages, RocketJoin |
| `economy-commands` | Essentials, CMI, and any other Vault economy once PRISMARIN is no longer the top provider |
| `vault` | any other plugin registered as a Vault or VaultUnlocked economy |
| `vanish` | SuperVanish, PremiumVanish, Essentials, CMI, zEssentials |
| `nick` | EazyNick, NickNamer, BetterNick, Essentials, CMI |
| `essentials` | Essentials, CMI, zEssentials |
| `chat-filter` | ChatSentry, ChatControl, ChatControlRed |
| `daily-rewards` | DailyRewards, DailyRewardsPlus |
| `vote-rewards` | VotingPlugin, SuperbVote |
| `cosmetics` | UltraCosmetics, ProCosmetics, GadgetsMenu, HMCCosmetics |
| `playtime` | Essentials, CMI, zEssentials |
| `homes`, `warps` | Essentials, CMI, HuskHomes, zEssentials, AdvancedTeleport |
| `spawn` | EssentialsSpawn, CMI, HuskHomes, zEssentials, AdvancedTeleport |

The other modules (`network-menu`, `play-command`, `level-commands`, `rank-commands`, `staff-mode`, `mentions`, `stats`, `joinme`, `settings`) have no known rival, their switch only matters for command names and for `off`. `mute-enforcement`, `netexec`, `placeholderapi` and `queue` have no switch.

### Tab list plugins on the proxy

TAB and Velocitab usually run on the proxy, where no server sees them. From 1.2.1 on the PRISMARIN proxy names the installed one to a server with every player who arrives there (`tablist-rival` in the message `arrival`). With `compatibility.tablist: auto` the server then switches its module `tablist` off completely: no header, no footer and no name teams, as if the plugin was installed on the server itself. The console says so once, and `/prismarin compat` lists `tablist` under `TAB on the proxy`. With `keep` both plugins send their texts and the player sees them in turn, so only use it when the tab list features of the other plugin are off.

PRISMARIN also steps back completely when only some features of TAB are on, for example only its boss bar. It cannot see which ones. Set `compatibility.tablist: keep` on every server in that case.

- When the plugin is gone after a restart of the proxy, the next player who arrives brings the tab list of PRISMARIN back on his server.
- Until the first player after a start has arrived through the proxy, the server does not know what the proxy runs. The tab list waits for that message, at most two seconds after the first join. A server that players join directly does not wait.
- After a `/reload` the server sends `reloaded` for every player who is online, and the proxy answers with a new `arrival` and with the mute of that player if there is one. A proxy with 1.2.0 or older does not answer, there a mute counts again from the next server switch on.
- A proxy with 1.2.0 or older names no plugin. Its servers keep the tab list as before, and a server with 1.2.0 ignores the new field.
- `CoreApi.tablist()` stays available while the plugin on the proxy has the tab list. Contributors stay registered and show up again when the tab list comes back.

`tablist/ProxyTablist` holds this, tested in `ProxyTablistTest` (7).

### Command names

After every plugin is enabled (`ServerLoadEvent`, at startup and after `/reload`, and once more one tick later for plugins that register their commands late) and one tick after every data pack reload (`/minecraft:reload` or `Bukkit.reloadData()`, seen through `ServerResourcesReloadedEvent`; Paper registers the Brigadier commands of plugins again then, and they would otherwise win back names PRISMARIN took) PRISMARIN walks through every plain command name it holds, its own and those of PrismarinLobby. When another enabled plugin registers the same name, as its command name, as an alias or only under its own namespace because PRISMARIN was first, and the module of the command is on `auto`, the plain name goes to that plugin. A command name beats an alias; between two plugins with the same rank the alphabetically first one wins. A plugin that failed to enable never gets a name. PRISMARIN's command stays reachable as `/prismarincore:<command>` (lobby commands as `/prismarinlobby:<command>`), and online players get the new command list right away. Commands of Minecraft, Bukkit and Paper themselves do not count, so `/list` stays PRISMARIN's. `/prismarin` itself is never given away.

With `keep` the same pass also takes back every name of the module (command names and aliases) that another plugin holds because it registered first, for example `/nick` of EazyNick or a command of a plugin built on Paper's command API, which wins plain names on its own. Whether a name stayed is checked one tick after each pass by looking at who holds it then, because Paper's command map always accepts the change and only later events can undo it. A name another plugin holds again at that point is listed under "Not kept" in the console and in `/prismarin compat` (after a data pack reload the console repeats the block only in that case).

When PRISMARIN removes one of its commands, because a module or a single essentials command is off or the plugin shuts down, it removes exactly its own entries and gives the plain name back to the plugin command it hid, so another plugin never loses a name to PRISMARIN. When no plugin has that name, a command of Minecraft with it comes back, so switching off PRISMARIN's `/list` brings back the vanilla `/list`. Clickable texts of the server (the `/stats` pages, the daily reward hint, JoinMe invites drawn on the server, the stats and JoinMe entries of the lobby profile) run the namespaced form, so they keep opening PRISMARIN's view when another plugin holds the plain name. Texts that tell players or admins to type a command name the label that still reaches PRISMARIN: once `/setspawn` went to another plugin, every `/setspawn` in the language files (tips, usage lines, lore) reads `/prismarinlobby:setspawn`, also right after a colour code (`&b/setspawn`) and in `<click:run_command:/setspawn>` with or without quotes, also in language files written by an older version, and the console hints of the lobby do the same. Names PRISMARIN kept stay as they are. The listener sets this on `YamlLocaleService.textFilter` after every pass (`CommandLabels.router`); console texts use `Compatibility.typed`.

`plugin.yml` has `loadbefore: [Essentials, EssentialsSpawn, CMI, HuskHomes, SuperVanish, PremiumVanish]`, so these plugins enable after PRISMARIN and win plain names through Bukkit's own rules even before the pass runs.

EssentialsX hands its own commands to any other plugin's command of the same name, even one that only exists under that plugin's namespace (its "alternative commands"), unless the name is listed under `overridden-commands` in its `config.yml`. Because PRISMARIN enables first, its commands would become those alternatives: `/setspawn` left to EssentialsSpawn would still run the lobby's command. So after every pass that left a name to a plugin of the EssentialsX family (main class in `com.earth2me.essentials` or `net.essentialsx`), PRISMARIN removes PrismarinCore and PrismarinLobby from the alternatives of EssentialsX through its public `getAlternativeCommandsHandler().removePlugin(Plugin)`, called by reflection, without a dependency on EssentialsX. When that fails (another EssentialsX version), the console says so; listing the names under `overridden-commands` in the EssentialsX `config.yml` does the same by hand.

A name given back to a plugin that registered it through Paper's command API (Brigadier) comes back as a plain Bukkit command when PRISMARIN had replaced its node: the arguments arrive as one string, so the client shows no argument hints for it, and the node's own requirement is no longer checked before the command runs. The plugin's command itself still checks what it checks, and its namespaced form (`/<plugin>:<command>`) keeps the original node. Bukkit's command map cannot add the original node back under another name; set the module to `keep`, or switch the module or the single command off, when that matters.

### Vault

PRISMARIN registers as Vault economy (legacy Vault and VaultUnlocked) at priority `Lowest`, so any other economy wins the moment it registers, also for plugins that look the economy up while they enable. As soon as another economy registers on either API (`ServiceRegisterEvent`, checked again when all plugins are enabled), PRISMARIN unregisters from both APIs and logs which plugin is the Vault economy now, so a server never runs two economies side by side. EssentialsX, for example, registers only on the legacy API; PRISMARIN then leaves VaultUnlocked too instead of staying its only economy. VaultUnlocked does not pass a legacy economy on, so plugins that only use the VaultUnlocked API find no economy then, and the log warns about it one tick later, once the other economy had the chance to register on both. `/prismarin compat` lists `vault` under the plugin it was left to. With `compatibility.vault: keep` it registers at `High` on both APIs and stays, listed as kept.

Vault wants its answer at once, so a booking waits up to three seconds for the storage. After that the other plugin hears that it failed, and a deposit or withdrawal that still goes through later is taken back (`VaultBookingTest`). From then on every call that needs the storage fails at once without starting anything, because each one would stop the server for three seconds and a row of them would reach the watchdog. After ten seconds one call may try again: an answer ends the pause, no answer starts the next one. The console gets one line when the pause starts and one when it ends. Balances of online players come from the cache all the time (`VaultCalls`, `VaultCallsTest`).

The balance commands (`/balance`, `/<currency>`, `/economy`) step back only when PRISMARIN is no longer the top provider on one of the APIs, so with `vault: keep` they stay next to another economy that registered lower. An economy that registers after the start takes them as well, the players' command lists are updated and texts stop pointing to the removed balance commands. `compatibility.economy-commands: keep` keeps them in any case.

### Vanish of other plugins

While a player is vanished through PRISMARIN, the player carries the Bukkit metadata `vanished` with `true`, the convention of SuperVanish, PremiumVanish, EssentialsX and CMI; it is removed when the player reappears, quits or the plugin shuts down. The other way round, a player whose `vanished` metadata from another plugin is `true` counts as hidden for PRISMARIN's join and quit lines, for the player count in the server list, the counts in the tab list and the lobby sidebar and the count this server reports to the network. PRISMARIN writes its join and quit lines at `MONITOR` and only in place of the vanilla message (`multiplayer.player.joined`, `multiplayer.player.joined.renamed`, `multiplayer.player.left`): when another plugin already removed it (a silent join) or wrote its own text (`custom-join-message` of EssentialsX), PRISMARIN leaves the event as it is. The message of a hidden player is always removed.

### Console and `/prismarin compat`

The start ends with one block in the console:

```text
Compatibility: PRISMARIN steps back where another plugin already does the same
  Modules left to Essentials: economy-commands, essentials, homes, nick, playtime, vanish, warps
  Commands left to Parkour: /parkour (PRISMARIN: /prismarinlobby:parkour)
  Kept although TAB does the same: tablist
  Not kept, EazyNick holds the name: /nick (PRISMARIN: /prismarincore:nick)
  compatibility.<module> in config.yml: auto steps back, keep keeps PRISMARIN, off turns the module off.
```

`/prismarin compat` (permission `prismarin.admin.info`) shows the same in the language of the player, texts under `admin.compat-*`.

## Tests

- `EconomyCommandParserTest` (14): every parse branch including the error keys.
- `ItemTextTest` (7): names never turn italic, name and lore parsing.
- `AnimatedTitleTest` (9): frames, cycle, validation.
- `TeamSortKeysTest` (10): sorting by weight, clamping, unique keys for long names, foreign teams.
- `PriorityRegistryTest` (9): priority, order on a tie, unsubscribing, failing plugins.
- `DisplayPartsTest` (7): prefix and suffix parts, extra lines, chat placeholders.
- `VanishRulesTest` (6): visibility by level and permission, the level from permissions.
- `ModuleStateTest` (16): switches, conflicting plugins, systems and the modules that depend on them (playtime on stats), reward, cosmetic, home and spawn plugins that take over (homes, warps and spawn), staff mode, `keep` and `off` per module, the old `auto-detect: false`, every known rival.
- Compatibility: `CommandLabelsTest` (22, against a command map that follows Paper's registration rules: a freed label goes back to the command it hid or to Minecraft, names beat aliases, aliases that failed to register still count, built-in and PRISMARIN commands are no rivals, disabled plugins get no name, `keep` keeps and takes back names, the check after the fact reports names another plugin holds again, the lobby namespace, texts that name the label still reaching PRISMARIN, also after colour codes and in click commands, but not inside words such as `Q&A` or in links), `CompatibilityListenerTest` (8, against a mocked server: another economy on the legacy API alone makes PRISMARIN leave both APIs, at once when it registers, with the VaultUnlocked warning only when it stays on legacy Vault, also taking the balance commands and the texts pointing to them when it registers after the start, `keep` stays on both, a data pack reload gets a taken back name back one tick later, a name taken again right after is reported as not kept and texts and hints name `/prismarincore:<command>`, names that stay leave texts alone), `CompatibilitySettingsTest` (11: defaults written, the 1.1 switch migrated with `false` and with `true` against the installed plugins, the upgrade notice and that it promises the modules but not the old names, YAML booleans, unknown values), `CompatibilityTest` (12: when to step back, which module a command belongs to, the console summary with names not kept, names left to a plugin, the labels texts and hints use, hints that wait until the names are settled, the Vault priority), `EssentialsAlternativesTest` (3: EssentialsX stops forwarding, a different EssentialsX only logs, the family by main class), `VaultProvidersTest` (5: who outranks PRISMARIN as Vault economy), `VanishMarksTest` (4) and `JoinLinesTest` (4: only the vanilla join and quit messages are replaced).
- Nicks: `NickStoreTest` (17, also two servers claiming the same nick at once and a login that must not take back a nick another server claimed after its check), `NickSettingsTest`, `NickPolicyTest`, `NickNamesTest`, `NickWorldsTest`, `NickPlaceholdersTest`, `FakeRankResolverTest`, `NickMessagesTest`.
- `LoginPermissionsTest` (6) and `QueueBypassListenerTest` (5): permissions before a `Player` exists, an explicit denial beating operator status, the bypass nodes for server and group, a full server opened only for them.
- `NetExecListenerTest` (6): a command runs with clocks that differ, one older than 60 seconds is ignored with one warning, also after a hang of the server.
- `MuteListenerTest` (10: the old chat event and the commands that carry a text), `ModerationChannelTest` (7): a server that players join directly (online mode, no proxy in `paper-global.yml` or `spigot.yml`) ignores `prismarin:moderation`, because there only a client can send it; an `arrival` hands on the tab list plugin of the proxy, an older proxy names none; after a `/reload` the server asks about every player who is online, and only behind a proxy.
- `LoginSessionsTest` (5): when a second login of the same account keeps or unloads the profile.
- `PaperProxyLinkTest` (5): a player who listens on `prismarin:moderation` carries his own call, a joining player the proxy has not registered yet and a quitting player leave it to another player, without anyone else the call takes the bus or has no route, and it fails at once while Redis is not connected.
- `ReleasedFilesTest` (18): a file of 1.1.2 gets no outdated comment and keeps every note of its owner (see [`shared.md`](shared.md#saving-yaml-files)), also `config.yml`, which nine settings classes write one after another.
- `ProxyPlayerQueriesTest` (2): a `player-query` goes through the first player who can carry it (not one who is joining or quitting), and through nobody when no online player can.
- `AccountProfilesTest`, `RankDisplayProviderTest`, `RankDisplaysTest`, `ReportsViewTest`, `NetworkLayoutTest`, `GameStateNamesTest`, `UptimeFormatTest`, `PrismarinPlaceholdersTest`, `VaultAmountsTest`, `VaultCallsTest`, `SocialViewTest`, `SocialTextsTest`, `AdminResourcesTest` (permissions of `/prismarin`, `/economy` and `/network` in `plugin.yml`), `PrismarinCommandTest` (4: the import permission alone runs and completes the import and nothing else, a typo never starts it).

Classes bound to Bukkit (listeners, managers) are kept thin on purpose and are not unit tested.

## Extension points

- **`CoreApi`**: the entry point for Paper plugins, with `sidebar()`, `tablist()`, `chat()`, `menus()`, `menuStyle()`, `settings()` and `lobbySpawns()`. The child injector in `docs/conventions.md` is for modules inside this repository.
- **`SidebarProvider`**: any number of plugins register providers with a priority (`SidebarService.register`); for each player the highest one that applies wins and the core renders it (see [Plugin APIs on Paper](#plugin-apis-on-paper)).
- **`TablistContributor` and `ChatDecorator`**: lines and name decorations in the tab list and in chat, without replacing the core.
- **Rank sources**: `PlayerService.ranks().register(...)` supplies the rank instead of LuckPerms (see [Extension point: rank sources](#extension-point-rank-sources)).
- **Player settings**: `PlayerSettingsService.register` adds a setting with its options, texts, visibility and store to `/settings` (see [Player settings](#player-settings)).
- **Menu framework**: subclass or compose `Menu` and `PagedMenu`; `MenuService.open` does the thread hop and the click handling, `MenuStyle` gives the common look.
- **`MessageBus`**: can be injected for cross server features of your own; channel names are free.

## Essentials module

Switch `modules.essentials`; it steps aside when `Essentials` (EssentialsX), `CMI` or `zEssentials` is installed (`compatibility.essentials`). With the module on, a single command such as `/hat` still goes to another plugin that registers the same name, see [Compatibility](#compatibility). `EssentialsCommands.install` registers the commands from `plugin.yml` or removes them, each one can be switched off under `essentials.commands.<name>` in `config.yml`. Vanished players show up neither in suggestions nor as a target for players who cannot see them; `/tpall` never pulls vanished players. Acting on another player needs `.others`; a note to the target only names who did it when the target can see him.

| Switch | Commands | Permissions (default op, except ping, pingtest and list) |
| --- | --- | --- |
| `tpall` | `/tpall` | `prismarin.essentials.tpall` |
| `tphere` | `/tphere <player>` | `prismarin.essentials.tphere` |
| `heal` | `/heal [player]` (health, hunger, fire, freezing, harmful effects) | `prismarin.essentials.heal`, `.others` |
| `feed` | `/feed [player]` | `prismarin.essentials.feed`, `.others` |
| `fly` | `/fly [player]` | `prismarin.essentials.fly`, `.others` |
| `gamemode` | `/gm <0-3\|s\|c\|a\|sp> [player]`, `/gms`, `/gmc`, `/gma`, `/gmsp` | `prismarin.essentials.gamemode`, `.others` |
| `speed` | `/speed <1-10\|reset> [player]`, the fly speed while flying | `prismarin.essentials.speed`, `.others` |
| `clearinventory` | `/clearinventory [player]`, `/ci`, `/clearinv` | `prismarin.essentials.clearinventory`, `.others` |
| `invsee` | `/invsee <player>` | `prismarin.essentials.invsee`, changing items `.modify` |
| `enderchest` | `/enderchest [player]`, `/ec`, `/echest` | `prismarin.essentials.enderchest`, `.others`, `.modify` |
| `time` | `/day`, `/night [world]` | `prismarin.essentials.time` |
| `weather` | `/sun`, `/rain`, `/thunder [world]` | `prismarin.essentials.weather` |
| `ping` | `/ping [player]` | `prismarin.essentials.ping`, `.others` (both default true) |
| `pingtest` | `/pingtest [player]` measures for `essentials.pingtest-seconds` (default 30, 5 to 300 seconds) and shows average, lowest and peak | `prismarin.essentials.pingtest` (default true), `.others` |
| `list` | `/list`, `/online`, `/who`: the players of this server and the number in the network, vanished ones only for those who may see them | `prismarin.essentials.list` (default true) |
| `hat` | `/hat` | `prismarin.essentials.hat` |
| `skull` | `/skull [name]`, heads of other players are looked up at Mojang off the main thread, also with online mode off (`AccountProfiles`, shared with the skin pool of `nick.yml` and the lobby NPCs) | `prismarin.essentials.skull` |

The vanilla `/clear` stays untouched, so command blocks and data packs keep working. `/fly` takes the flight over from vanish (`VanishService.releaseFlight`), so lifting vanish no longer takes away a flight set with `/fly`. When a player quits, `InventoryWatch` closes the inventory and the ender chest for everyone who has them open through `/invsee` or `/enderchest`, before the player is saved. Texts under `essentials` in the language files. Tests: `EssentialsLogicTest`, `EssentialsSettingsTest`, `EssentialsResourcesTest` (both languages, `plugin.yml`), `InventoryWatchTest`, `PingStatsTest`.

## Plugin APIs on Paper

Everything PRISMARIN shows or switches on a backend can be used by other plugins without replacing it. Plugins declare `depend: [PrismarinCore]` (or `softdepend` and check `PrismarinProvider.isAvailable()` / `CoreApi.isAvailable()`). The packages `net.prismarin.api.*`, `net.prismarin.core.api` (with `net.prismarin.core.api.settings`), `net.prismarin.core.gui`, the class `net.prismarin.core.CoreApi` and `net.prismarin.lobby.api` of PrismarinLobby are the stable API; all other `net.prismarin.core.*` packages are internal and may change.

| Feature | Type | Entry point | Empty or missing when |
| --- | --- | --- | --- |
| Vanish | `net.prismarin.api.vanish.VanishService` | `PrismarinProvider.get().vanish()` | module `vanish` is off |
| Staff mode | `net.prismarin.api.staff.StaffModeService` | `PrismarinProvider.get().staffMode()` | module `staff-mode` is off |
| Levels | `net.prismarin.api.level.LevelService` | `PrismarinProvider.get().levels()` | `systems.levels: false` |
| Sidebar | `net.prismarin.core.api.SidebarService` | `CoreApi.get().sidebar()` | module `sidebar` is off |
| Tab list | `net.prismarin.core.api.TablistService` | `CoreApi.get().tablist()` | module `tablist` is off |
| Chat line | `net.prismarin.core.api.ChatService` | `CoreApi.get().chat()` | module `chat` is off |
| Chat mentions | `net.prismarin.api.mention.MentionService` | `PrismarinProvider.get().mentions()` | module `mentions` is off |
| Menus | `net.prismarin.core.gui.MenuService`, `MenuStyle` | `CoreApi.get().menus()`, `CoreApi.get().menuStyle()` | never |
| Player settings | `net.prismarin.core.api.settings.PlayerSettingsService` | `CoreApi.get().settings()` (see [Player settings](#player-settings)) | never |
| Homes | `net.prismarin.api.home.HomeService` | `PrismarinProvider.get().homes()` (see [Homes](#homes)) | module `homes` is off |
| Warps | `net.prismarin.api.warp.WarpService` | `PrismarinProvider.get().warps()` (see [Warps](#warps)) | module `warps` is off |
| Spawn | `net.prismarin.api.spawn.SpawnService` | `PrismarinProvider.get().spawn()` (see [Spawn](#spawn)) | module `spawn` is off |
| Lobby spawn | `net.prismarin.core.api.LobbySpawnService` | `CoreApi.get().lobbySpawns()` (see [With PrismarinLobby](#with-prismarinlobby)) | never |
| Lobby | `net.prismarin.lobby.api.LobbyService` | `LobbyApi.service()` (see `lobby.md`) | PrismarinLobby is not installed |

Every type is also registered in the Bukkit `ServicesManager` while it is available, for example `Bukkit.getServicesManager().load(SidebarService.class)`. Registrations return a `Subscription`; call `unsubscribe()` in `onDisable`. A provider, contributor or decorator that throws is skipped and logged once, it never breaks the PRISMARIN output. Without registrations everything looks and behaves exactly as before.

### Vanish

```java
Prismarin prismarin = PrismarinProvider.get();
boolean hidden = prismarin.vanish().map(vanish -> !vanish.canSee(viewer.getUniqueId(), target.getUniqueId()))
        .orElse(false);
prismarin.vanish().ifPresent(vanish -> vanish.vanish(spectator.getUniqueId()));
prismarin.events().subscribe(VanishChangedEvent.class, event -> spectators.update(event.player(), event.vanished()));
```

| Method | Meaning |
| --- | --- |
| `vanished(uuid)`, `vanishedPlayers()` | vanish state of players on this server, any thread |
| `level(uuid)` | the level a vanished player hides at, for a visible online player the level he would vanish at (`prismarin.vanish.level.<n>`, at least 1), 0 when offline |
| `canSee(viewer, target)` | the player himself, or `prismarin.vanish.see` plus a level at least as high as the target's. A `null` viewer (console, everyone) never sees vanished players |
| `vanish(uuid)`, `reveal(uuid)`, `toggle(uuid)` | main thread only, same effect as `/vanish` (hidden, silent, flight, remembered across server switches, the proxy is told). `vanish` and `reveal` return `false` for offline players and when nothing changed, `toggle` returns the new state |

Vanished players carry the Bukkit metadata `vanished` (`true`) like with SuperVanish or EssentialsX, and a `true` from another vanish plugin hides the player in PRISMARIN's join lines and counts too, see [Vanish of other plugins](#vanish-of-other-plugins).

A container a vanished player opens is a copy, so nobody sees the lid move. Every tick, before every inventory click or drag, before a block breaks, at every dropped item and on closing, `SilentContainer.settle` matches the copy with the block: what the vanished player moved goes into the block, what others changed shows up in the copy. When both change it in between all the same, for example with a hopper, or when it is gone, only what the vanished player moved is carried over: items that are no longer there are taken back, items that do not fit are handed back. The window closes when the container is gone, becomes another kind of container or changes its size, for example half of a double chest. A chest whose loot is not generated yet keeps it (`SilentContainerTest`). A shulker box opens in the window type of a shulker box, so it refuses other shulker boxes like the real one.

A block a vanished player breaks goes without sound and particles (`silent-blocks`). In creative only the items inside it drop like for a visible player, a filled shulker box and a beehive with bees or honey as a whole (`SilentBreakTest`).

`VanishChangedEvent(player, vanished, level, cause)` fires on the main thread for every real change with the cause `COMMAND`, `STAFF_MODE`, `PLUGIN` or `JOIN` (vanish restored after a server switch). A vanished player who quits fires no event.

### Staff mode

```java
prismarin.staffMode().ifPresent(staff -> {
    if (!staff.active(player.getUniqueId())) {
        staff.enter(player.getUniqueId());
    }
});
prismarin.events().subscribe(StaffModeChangedEvent.class, event -> hud.staff(event.player(), event.enabled()));
```

`active(uuid)` reads the state, `enter`, `leave` and `toggle` switch it on the main thread exactly like `/mod` (nick and or vanish as configured, stays on after a server switch). `enter` needs `prismarin.staff.mode` and returns `false` without it, for offline players and when already active. `nickIncluded()` and `vanishIncluded()` tell what the staff mode does on this server. `StaffModeChangedEvent(player, enabled, nicked, vanished)` fires on the main thread.

### Levels

The `LevelService` described in `api.md` is registered on Paper as well. `/level` runs through the same profile methods, so `XpGainedEvent` and `LevelChangedEvent` (reason `command`) fire for it too.

```java
prismarin.levels().ifPresent(levels -> levels.addXp(player.getUniqueId(), 25, "skywars-kill"));
```

### Sidebar

Several plugins can offer a sidebar. For each player the provider with the highest priority whose `appliesTo(player)` is true is shown, ties go to the one registered first. The lobby registers its sidebar with `SidebarService.LOBBY_PRIORITY` (0), so a game plugin uses a higher priority for its worlds and the lobby sidebar stays everywhere else.

```java
Subscription board = CoreApi.get().sidebar().map(sidebar -> sidebar.register(new SidebarProvider() {
    @Override
    public boolean appliesTo(Player player) {
        return arenas.playing(player);
    }

    @Override
    public Component title(Player player) {
        return Component.text("BedWars", NamedTextColor.RED);
    }

    @Override
    public List<Component> lines(Player player) {
        return arenas.scoreboard(player);
    }
}, 100)).orElse(null);
```

- Updated every 10 ticks on the main thread, at most 15 lines. The players are spread over the 10 ticks, whoever joins sees his sidebar one tick later. `refresh(player)` updates at once, `active(player)` returns the chosen provider.
- `title` may return `null` for the default title (`sidebar.title`). An empty line list hides the sidebar for that player.
- `appliesTo`, `title` and `lines` run on the main thread often, answer from memory.

### Tab list

A `TablistContributor` adds lines below the PRISMARIN header and footer and decorations around the names. Name decorations are part of the scoreboard team, so they show in the tab list and above the head, and they may differ per viewer.

```java
Subscription tab = CoreApi.get().tablist().map(tablist -> tablist.register(new TablistContributor() {
    @Override
    public List<Component> footer(Player viewer) {
        return List.of(Component.text("Season 3 ends on Friday", NamedTextColor.GRAY));
    }

    @Override
    public Component suffix(Player viewer, Player target) {
        return clans.tag(target.getUniqueId());
    }
}, 10)).orElse(null);
```

- Header lines follow `tablist.header`, footer lines follow `tablist.footer`, in priority order. Both texts know `%online%` (players on this server without vanished staff, digits grouped in the viewer's language) and `%ping%` (the viewer's ping in ms), the header also `%title%` (the animated brand name).
- `prefix` goes before the rank prefix, `afterRank` between the rank prefix and the name, `suffix` after the rank suffix, each separated by a space; empty components are skipped.
- Refreshed every 100 ticks, the players spread over ten turns. `refresh()` renders half a second later, several calls in a row end in one run. When a player joins, he and the others see each other's teams at once and the header and footer of the others follow within a second. Only teams that changed are sent. When a player vanishes or reappears (`VanishChangedEvent`), his team is updated for every viewer at once: viewers who may not see him lose the entry, and after `/vanish` off his rank shows again right away.

### Chat line

A `ChatDecorator` adds badges before the rank (`prefix`), between the rank and the name (`afterRank`), text after the name (`suffix`), rewrites the message per viewer or fills extra placeholders that operators can put into `chat.line` of the language files.

```java
Subscription chatHook = CoreApi.get().chat().map(chat -> chat.register(new ChatDecorator() {
    @Override
    public Component prefix(Player source, Audience viewer) {
        return teams.badge(source.getUniqueId());
    }

    @Override
    public Component message(Player source, Audience viewer, Component message) {
        return viewer instanceof Player target && spoilers.hidden(target) ? spoilers.blur(message) : message;
    }

    @Override
    public Map<String, Component> placeholders(Player source, Audience viewer) {
        return Map.of("team", teams.name(source.getUniqueId()));
    }
}, 0)).orElse(null);
```

```yaml
chat:
  line: "%prefix%%name%%suffix% <dark_gray>[%team%]</dark_gray> <dark_gray>»</dark_gray> %message%"
```

- Decorators run on the async chat thread once per viewer: never touch worlds or entities there and answer from memory.
- Placeholder keys are lower case `[a-z0-9_-]`; `prefix`, `name`, `suffix`, `message` and the brand tags are reserved. With several decorators the higher priority wins a key. Unknown `%key%` stay for PlaceholderAPI.
- Message rewrites run one after another in priority order. The mention highlight of PRISMARIN itself is a decorator with priority 1000, so it sees the message before rewrites with a lower priority (see [Chat mentions](#chat-mentions)).

### Menus

`net.prismarin.core.gui` is the menu toolkit PRISMARIN uses itself, so menus of other plugins look and sound the same.

| Type | Use |
| --- | --- |
| `Menu(title, rows)` | 1 to 6 rows; `button(slot, button)`, `fill(pane)` for all empty slots, `onClose(player -> ...)` runs when the player closes the menu or opens another inventory, not when the same menu is opened again; `clickPause(false)` turns off the click pause of `MenuService` for this menu, so every click runs its button, `DOUBLE_CLICK` included (on by default, PRISMARIN's own menus keep it) |
| `PagedMenu(title, rows, items, (context, item) -> ..., previous, next)` | pages through a list with arrows in the last row |
| `MenuButton` | `MenuButton.of(icon, player -> ...)`, `MenuButton.display(icon)` without action, or `new MenuButton(icon, context -> ...)` |
| `ClickContext` | `player()`, `slot()`, `clickType()`, `menu()`, `menus()` |
| `MenuService` | `open(player, menu)` from any thread (opens on the next tick, subclasses build in `prepare(viewer)`), `refresh(player)`, `close(player)`, `openMenu(player)`. A click on a button less than 300 ms after the last click of the same player that ran a button is ignored, and so is every `DOUBLE_CLICK` (Minecraft sends it after the two clicks of a double click), so a fast double click runs a button only once. The pause is measured on a monotonic clock, so a system clock that is set back does not block clicks, and a menu with `clickPause(false)` gets every click; tested in `MenuServiceTest` |
| `MenuStyle` | the PRISMARIN look: `fill(menu)` black panes, `accent(menu, slots)` cyan panes, `back(locale, action)` and `close(locale)` with the texts `menu.back` and `menu.close` |
| `ItemBuilder` | `of(material)`, `name`, `lore`, `amount`, `glow`, `skullOwner`, `headTexture`, `build()`; names never turn italic, and `lore` breaks lines of more than 45 characters so that they fit on every screen (`exactLore` keeps them as they are); `skullOwner` leaves the head plain for accounts without a skin on a server in offline mode, because Paper would ask Mojang for them again and again (`ItemBuilderTest`) |

Every click in a PRISMARIN menu is cancelled, items cannot be taken out, clicks play `menu.click-sound`.

```java
MenuStyle style = CoreApi.get().menuStyle();
Locale language = PrismarinProvider.get().players().locale(player.getUniqueId());
Menu menu = new Menu(Component.text("Choose a kit"), 3);
style.fill(menu);
menu.button(13, MenuButton.of(ItemBuilder.of(Material.IRON_SWORD).name(Component.text("Warrior")).build(),
        clicked -> kits.select(clicked, "warrior")));
menu.button(26, style.close(language));
menu.onClose(kits::save);
CoreApi.get().menus().open(player, menu);
```

Classes: `PaperApis` (registration), `PaperVanishService`, `PaperStaffModeService`, `PaperLevels`, `ChatDecorations`, `SidebarManager`, `TablistManager`; pure and tested: `PriorityRegistry` (`PriorityRegistryTest`), `DisplayParts` (`DisplayPartsTest`), `Turns` (`TurnsTest`), `NameTeams` (`NameTeamsTest`), `VanishRules` (`VanishRulesTest`).

## Friends and parties for backend plugins

`PrismarinCore` registers `net.prismarin.api.social.FriendService` and `PartyService` in the Bukkit `ServicesManager` and behind `PrismarinProvider.get().friends()` / `.parties()`. Everything works without Redis.

- Parties: the proxy pushes a `party-sync` message for every change and when a member joins this server. `BackendPartyService.partyOf` and `party(id)` read this mirror without waiting, it holds every party with at least one member online on this server, including the roles of all members. `lookup(player)` asks the proxy through an online player when the mirror does not know the player.
- Friends: with `storage.mode` `MONGO` or `MYSQL` the friend lists are read from the shared document store (collections `friends` and `presence`). With `LOCAL` or `SQLITE` the server asks the proxy through an online player instead, the list then holds at most 250 friends.
- Actions (`invite`, `kick`, `promote`, `sendRequest`, ...) go to the proxy as the acting player, who has to be online on this server, otherwise the result is `UNAVAILABLE`. The proxy checks the role and answers with a `SocialResult`; without an answer within four seconds the result is `UNAVAILABLE`.
- The same party events as on the proxy fire on the main thread for parties with a member or invitee on this server, the first sync after a server switch fires none.

```java
PartyService parties = Bukkit.getServicesManager().load(PartyService.class);
parties.partyOf(player.getUniqueId()).ifPresent(party -> {
    boolean moderator = party.role(player.getUniqueId()).orElse(PartyRole.MEMBER).atLeast(PartyRole.MODERATOR);
    player.sendMessage(party.size() + " players, you may kick: " + moderator);
});
parties.invite(player.getUniqueId(), target.getUniqueId()).thenAccept(result ->
        Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage("Invite: " + result.id())));

FriendService friends = PrismarinProvider.get().friends().orElseThrow();
friends.areFriends(player.getUniqueId(), target.getUniqueId()).thenAccept(together -> { });
prismarin.events().subscribe(PartyLeftEvent.class, event -> teams.remove(event.player()));
```

Futures complete on any thread. Answers of the proxy arrive on the main thread, so never `join()` such a future there (it would wait for the timeout), and switch back with the scheduler before touching Bukkit. Classes: `BackendFriendService`, `BackendPartyService`, `BackendSocial` (registration), `PartyMirror` (pure, tested in `PartyMirrorTest`), `SocialClient` (requests, queries, quit cleanup). The lobby party menu shows roles, a party settings menu and only the buttons the proxy allows (`SocialView.Permissions`).

## Clans on backends

`PrismarinCore` registers `net.prismarin.api.social.ClanService` in the Bukkit `ServicesManager` and behind `PrismarinProvider.get().clans()`. It is `BackendClanService`:

- `clanOf(player)` and `clan(id)` read the `ClanMirror` without waiting. The proxy fills it with a `clan-sync` message for every change and when a member reaches this server, so it knows the clan of every player online here, with all members and their roles. `rights()` and the tag format come with the same message (and with every `social-view`).
- `lookup`, `byId`, `find`, `list` and every write call (`createClan`, `addMember`, `setData`, `broadcast`, `invite`, `chat`, ...) go to the proxy as a `network-request` through any online player, or over Redis when nobody is online. Without a route the result is `UNAVAILABLE` (or an empty `Optional`).
- Every clan event of the proxy arrives here as well (relayed as `network-event`), so a backend plugin sees `ClanMemberJoinedEvent`, `ClanDataChangedEvent` and the rest even when no member plays on this server.

### How the tag shows up

`ClanTags` registers a tab list contributor and a chat decorator, so the tag sits next to the name without touching the rank system:

- Chat: before the rank prefix or after the rank suffix (`clans.tag.position` in the proxy's `social.yml`), when `clans.tag.chat` is on. `%clan_tag%` is also available in `chat.line` of `messages_<language>.yml` for an own placement; set `clans.tag.chat: false` then.
- Tab list and name tag: as team prefix or suffix, when `clans.tag.tablist` is on. Minecraft uses one team for both, so they come together. The tab list updates half a second after a clan change, not only on the next refresh.
- Nicked players show no clan tag, the tag would give the real player away.
- Other tab plugins (TAB, ...) use the PlaceholderAPI placeholders below.

### PlaceholderAPI

| Placeholder | Value |
| --- | --- |
| `%prismarin_has_clan%` | `true` or `false` |
| `%prismarin_clan_tag%` | the formatted tag with `§` colours, empty without clan |
| `%prismarin_clan_tag_raw%`, `%prismarin_clan_name%`, `%prismarin_clan_color%` | tag, name and colour id (`gold`, `#ff8800`, empty) |
| `%prismarin_clan_role%`, `%prismarin_clan_role_id%` | role in the player's language (`Co-Leiter`) and as id (`co-leader`) |
| `%prismarin_clan_members%`, `%prismarin_clan_leader%` | member count, name of the leader |
| `%prismarin_clan_data_<key>%` | a value from the clan data, for example `%prismarin_clan_data_wars:points%` |

While a player is nicked these placeholders answer as if he had no clan, like the tag in chat and the tab list.

Classes: `BackendClanService`, `ClanMirror` (tested in `ClanMirrorTest`), `ClanTags`; `SocialView` carries `ClanView`, `ClanBadge` and the visible sub-commands for the lobby menus.

## Players: names, nicks, language, server and world

Only PRISMARIN knows whether a name is real or a nick, which language a player chose and where he is. `net.prismarin.api.player.PlayerService` hands all of it to other plugins, so a game plugin never rebuilds nick, vanish or locale logic. It is registered in the Bukkit `ServicesManager` (`Bukkit.getServicesManager().load(PlayerService.class)`), behind `PrismarinProvider.get().players()` and bound in the core injector, so Paper modules on a child injector can `@Inject PlayerService`. The proxy has its own instance with the same interface (see `core-velocity.md`).

### Read model

`NetworkPlayer` is an immutable snapshot:

| Field | Meaning |
| --- | --- |
| `uuid`, `realName` | the account |
| `nick`, `nicked()`, `shownName()` | the name everyone else sees right now. Only online players can be nicked |
| `locale` | the chosen language, same rule as `PlayerLocales.of` (menu choice first, then the client language) |
| `server`, `world`, `currentServer()`, `currentWorld()`, `onServer(name)` | where the player is, empty when offline or unknown |
| `online`, `vanished` | vanished is only true while online |
| `rank` | rank as everyone sees it (the disguise of a nicked player), `RankDisplay` with `label`, `prefix`, `suffix`, `nameColor`, `chatColor`, `weight` |
| `realRank` | the real rank, meant for the player himself and staff. Equal to `rank` unless nicked |
| `level`, `lastSeen` | from the profile |
| `source` | `LOCAL` (this server, exact), `PROXY` (live answer of the proxy) or `STORAGE` (profile and presence documents, may lag) |

Ranks are only known for players on this server. For players elsewhere `rank` is `RankDisplay.NONE` (`known()` is false). The real rank of a nicked player is read from his LuckPerms primary group, because the nick disguise overrides his own prefix; user specific prefixes are therefore not part of it.

Nicked players sort in the tab list by the weight of the fake rank: `fake-rank.weight` in `nick.yml`, otherwise the weight of `fake-rank.group`, or, when `fake-rank.prefix` is set, the weight of the LuckPerms group whose prefix shows the same text. They stand between the real members of the rank they show, so the position gives nothing away. TAB sorts by the real LuckPerms group; set its `sorting-types` to `PLACEHOLDER_HIGH_TO_LOW:%prismarin_rank_weight%` so nicked players sort by the fake rank there as well. PRISMARIN logs this hint on start when TAB is installed.

### Lookups

```java
PlayerService players = PrismarinProvider.get().players();

players.online(uuid).ifPresent(player -> scoreboard.line(player.shownName() + " in " + player.world()));
Locale language = players.locale(uuid);

players.find(friendUuid).thenAccept(found -> found.ifPresent(friend ->
        Bukkit.getScheduler().runTask(plugin, () -> viewer.sendMessage(
                players.displayName(viewer.getUniqueId(), friend) + " is on " + friend.server()))));

players.findAll(party.memberIds()).thenAccept(members -> { });
players.findByRealName("Leon").thenAccept(found -> { });
```

- `online`, `onlinePlayers`, `locale`, `displayName(viewer, uuid)`, `rank(viewer, uuid)`, `resolveOnline` and `suggestions` are synchronous and only know players on this server.
- `find`, `findAll`, `findByRealName` and `resolve` look network wide and return a `CompletableFuture` that completes off the main thread. The server asks the proxy through an online player (message `player-query`, three seconds timeout, the proxy is skipped for a minute after a timeout); like the calls of `PaperProxyLink` it picks a player who can carry the message. When nobody can (only players who are joining or quitting are online), the query fails at once without skipping the proxy for a minute. Without a player online or an answer it falls back to the document store: the `presence` collection (written by the proxy while friends, party or private messages are on, vanished players count as offline there), the nick owner and the profile. With `LOCAL` or `SQLITE` storage only this server's own documents exist.
- Never `join()` such a future on the main thread: the proxy answer arrives on the main thread, the lookup would wait for its timeout. Hop back with the scheduler instead.
- `findByRealName` ignores nicks on purpose and returns the full truth, use it for staff tools only.
- Social links without a second lookup: `players.party(uuid)`, `players.areFriends(first, second)`, `players.friendIds(uuid)`, `players.friends()` and `players.parties()` delegate to the friend and party API described above.

### Names the viewer may see

Nicks depend on who looks. The player himself, the console (`viewer` is `null`) and players with `prismarin.nick.realname` see the real name, everyone else the nick.

```java
String name = players.displayName(viewer.getUniqueId(), target.getUniqueId());
RankDisplay rank = players.rank(viewer.getUniqueId(), target.getUniqueId());
Component line = rank.prefix().append(Component.space()).append(rank.name(name));
boolean visible = players.canSee(viewer.getUniqueId(), snapshot);
```

`resolve(viewer, typed)` turns what a player typed into the right player without leaking anyone:

1. A visible online player whose shown name matches (nick or not nicked name).
2. For the player himself and staff also the real name of a nicked player.
3. Otherwise a matching real name returns the player as if he were offline (no nick, no server, no world). That is the same answer as for someone who really is offline, so typing the real name of a nicked or vanished player reveals nothing.
4. The nick of a vanished player the viewer cannot see finds nobody.

```java
players.resolve(sender.getUniqueId(), args[0]).thenAccept(found -> Bukkit.getScheduler().runTask(plugin, () -> {
    if (found.isEmpty() || !found.get().online()) {
        sender.sendMessage("Not online");
        return;
    }
    duel(sender, found.get().uuid());
}));
List<String> completions = players.suggestions(sender.getUniqueId(), args[0]);
```

`suggestions` lists nicks instead of real names and hides players the viewer cannot see. The rules live in `ViewerRules` (pure, tested in `ViewerRulesTest`) and can be used directly on any snapshot. Data keyed by UUID (stats, levels) can still connect a nick to the real player, show such data of a nicked player only to himself.

### Events

All on the `EventBus`, synchronous on the thread that saw the change:

| Event | When on Paper |
| --- | --- |
| `ServerChangedEvent(player, previousServer, currentServer)` | about 15 ticks after a player joined this server, once the proxy told where he came from. `joinedNetwork()` is true for a fresh login, not when the proxy brought the player back to a lobby after a refused connect (the proxy then names the last server he was on). Leaving is a normal `PlayerQuitEvent` |
| `LocaleChangedEvent(player, previous, current)` | the effective language changed (client setting or the lobby language menu) |
| `NickChangedEvent` (package `nick`) | nick applied or removed |

```java
prismarin.events().subscribe(LocaleChangedEvent.class, event -> boards.rebuild(event.player()));
prismarin.events().subscribe(ServerChangedEvent.class, event -> {
    if (event.joinedNetwork()) {
        welcome(event.player());
    }
});
```

### Extension point: player attributes

Plugins add their own per player data through `players.attributes()`, a `PlayerAttributes` registry. Every attribute becomes a PlaceholderAPI placeholder next to PRISMARIN's own and can add a line to the lobby profile head, without touching PRISMARIN.

```java
Subscription wins = players.attributes().register(PlayerAttribute.of("bedwars_wins",
        player -> String.valueOf(stats.wins(player.uuid()))));

Subscription rank = players.attributes().register(new PlayerAttribute() {
    @Override
    public String key() {
        return "bedwars_rank";
    }

    @Override
    public Optional<String> value(UUID viewer, NetworkPlayer target) {
        return stats.cachedRank(target.uuid());
    }

    @Override
    public Optional<Component> profileLine(UUID viewer, NetworkPlayer target, Locale locale) {
        return stats.cachedRank(target.uuid()).map(value -> Component.text("BedWars rank: " + value));
    }

    @Override
    public int order() {
        return 10;
    }
});

@Override
public void onDisable() {
    wins.unsubscribe();
    rank.unsubscribe();
}
```

- Keys are lower case `[a-z0-9_]`, at most 48 characters, and unique; `register` throws otherwise.
- `value` and `profileLine` may run on any thread and very often (scoreboards), so answer from memory and never do I/O there. `viewer` is the player looking, the target himself in his own profile, or `null` when no viewer is known (non relational placeholders). A provider that throws is skipped and logged once.
- Lines appear at the end of the lobby profile head. Operators can place them in `profile.head` of the lobby config with `attribute: <key>` (one) and `attributes` (all not placed yet).
- Read all of them with `attributes().values(viewer, target)` or one with `attributes().value(key, viewer, target)`.

### Extension point: rank sources

### How the rank appears

`rank-display` in `config.yml` decides how the rank is shown. Two placeholders exist: `%prefix%` is the prefix as LuckPerms (prefix, otherwise the group display name), a `RankSource` or the fake rank of a nick sets it; `%rank%` is the rank on its own, the LuckPerms meta named in `rank-display.luckperms-meta` (default `rank-label`) or the prefix with every character from `rank-display.trim` and all spaces cut off its end, colours and gradients kept.

| Key | Default | Used for |
|:---|:---|:---|
| `before-name` | `%prefix%` | tab list, name tag and chat (`%prefix%` in `chat.line`). Minecraft has one team prefix for tab list and name tag |
| `alone` | `%rank%` | sidebar, lobby profile, menus, `%prismarin_rank_label%` and `RankDisplay#label` |

With an existing setup like `&cAdmin &8┃` nothing has to change: the tab list keeps the separator, the sidebar shows `Admin`. For one style across all ranks, store plain ranks in LuckPerms (`&cAdmin`) and set `before-name: "%rank% <dark_gray>┃</dark_gray>"`. A nicked player's fake rank goes through the same lines, so it looks exactly like a real rank. `RankFormatProvider#prefix`, `#ownPrefix`, `#label` and `#ownLabel` return the results.

A rank plugin can supply the rank PRISMARIN shows in chat, tab list, name tag, sidebar and profile, instead of LuckPerms or the built in default rank. The source with the highest priority that returns a rank wins; a nicked player still shows the fake rank to others.

```java
Subscription ranks = PrismarinProvider.get().players().ranks().register(uuid -> myRanks.of(uuid)
        .map(rank -> new RankDisplay(rank.name(), rank.prefixComponent(), Component.empty(),
                rank.colour(), rank.chatColour(), rank.weight())), 100);

ranks.unsubscribe();
```

### PlaceholderAPI

New on top of the existing placeholders (`%prismarin_nick%`, `%prismarin_realname%`, `%prismarin_nicked%`, ...):

| Placeholder | Value |
| --- | --- |
| `%prismarin_locale%` | language tag of the chosen language, for example `de` |
| `%prismarin_language%` | name of that language in itself, for example `Deutsch` |
| `%prismarin_server_name%` | display name of this server from `servers.yml` |
| `%prismarin_world%` | current world |
| `%prismarin_vanished%` | `true` or `false` |
| `%prismarin_maintenance%` | maintenance of the whole network in the player's language, `In maintenance, 1 h 20 min left` or `Maintenance in 8 min`, empty without one |
| `%prismarin_maintenance_<server or group>%` | the same for a server or group of `servers.yml`, also a group without servers, with everything that covers it, a server first when both have the name; unknown names stay as they are |
| `%prismarin_rank_label%`, `_prefix`, `_suffix`, `_color`, `_weight` | rank as everyone sees it, prefix and suffix with `§` codes, colour as a `§` code |
| `%prismarin_realrank_label%`, `_prefix`, `_suffix`, `_color`, `_weight` | the real rank, only show it to the player himself |
| `%prismarin_data_<key>%` | value of a registered attribute, empty when it has none, unknown keys stay as they are |
| `%prismarin_<placeholder>_formatted%` | any numeric placeholder with digit grouping in the player's language, for example `%prismarin_balance_formatted%` gives `12.480` in German and `12,480` in English; text values stay as they are |
| `%rel_prismarin_rank_label%`, `_prefix`, `_suffix`, `_color`, `_weight` | real rank for the viewer himself and staff, otherwise the disguise |
| `%rel_prismarin_world%` | world of the target, empty when the viewer cannot see him |
| `%rel_prismarin_visible%` | whether the viewer can see the target (vanish) |
| `%rel_prismarin_data_<key>%` | attribute value for this viewer |

`%prismarin_nick%` and `%prismarin_realname%` now read the same snapshot, `%prismarin_locale%` follows the chosen language instead of the stored profile value.

### Channel `prismarin:moderation`

| Type | Direction | Content |
| --- | --- | --- |
| `player-state` | server to proxy, 20 ticks after join, on world change and on nick changes | `world`, `nick` (shown nick or empty) |
| `player-query` | server to proxy | `id`, `players[]` (UUIDs, at most 100), `names[]` (typed names, at most 10) |
| `player-answer` | proxy to server | `id`, `players[]` with `uuid`, `name`, `nick`, `server`, `world`, `locale`, `vanished` for every requested player that is online and every online player whose real name or nick matches a requested name |

Classes: `PaperPlayerService`, `PlayerTracker` (events, state reports), `ProxyPlayerQueries` (queries through a carrier), `RealRanks`, `LuckPermsGroupRank`, `RankDisplays`, `PaperPlayers` (registration); shared: `PlayerWire` (JSON, tested in `PlayerWireTest`), `PlayerSnapshots` (tested in `PlayerSnapshotsTest`). Placeholders are tested in `PlayerPlaceholdersTest` and `LegacyCodesTest`.

## Proxy services for backend plugins

`BackendApis.register` (after `BackendSocial`) makes the proxy's services usable on every backend and registers them behind `Prismarin` and in the Bukkit `ServicesManager`:

| Service | Backend implementation |
| --- | --- |
| `DataStorage` | `PluginDataStorage` on this server's document store |
| `AuditService` | `RemoteAudit`: writes directly with `MONGO` or `MYSQL`, otherwise sends the entry to the proxy and keeps it locally only without a route |
| `MaintenanceService` | `RemoteMaintenance`, every call goes to the proxy, also `overview`, `schedule`, `extend`, `cancel` and `end` |
| `NotificationService` | `RemoteNotifications`, `Delivery.NO_ROUTE` without a route |
| `ReportService`, `PunishmentTemplates` | `RemoteReports`, `RemoteTemplates` with a `ModerationCatalog` for `reasons()`, `templates()` and `claimTimeout()`, refreshed at most once a minute and 40 ticks after a join |
| `NickService` | the `NickManager`, now also behind `Prismarin.nicks()` |
| `AltService` | `RemoteAlts`, every call goes to the proxy (`alts-find`) |
| `QueueService` | `QueueCalls`, every call goes to the proxy (`queue-*`), see the server queue below |

`PaperProxyLink` carries the calls: it picks an online player other than the one to avoid (a punished player could be kicked before the answer arrives), falls back to the Redis bus while it is connected and only then to the avoided player, and counts only players who can carry a message: Paper drops a plugin message to a player who does not listen on `prismarin:moderation` (the proxy registers the channel for a player only after his `PlayerJoinEvent`), and one to a player who is quitting goes nowhere (`isConnected()` is already `false` during `PlayerQuitEvent`). It sends `network-request` with that player as carrier, and completes the call when `network-answer` arrives through the same player, after five seconds with a `TimeoutException`, or with a `CarrierLeftException` when the carrier quits. A call made for one player (`ProxyLink.callAs`: joining, leaving and listing queues, the vote stats, pending votes and votes cast for a player, clan lookups and actions, filing a report (through the reporter), creating, joining and cancelling JoinMes, the announcement choice) travels through that player himself while he can carry it here, so another player who switches servers in the meantime cannot take the call and its answer with him; a player who is joining or quitting leaves it to another player or the bus, so such calls also work from join and quit handlers while someone else is online or Redis runs. A vote claim (`vote-claim`) avoids the claimer, because the proxy marks the votes claimed before it answers and a claimer who switches servers or quits before the answer would lose them. Over the bus only the proxy the player is connected to answers a call that needs him there (queue joins, leaves and positions, the vote claim, clan actions, JoinMe checks, creations, previews and joins, the announcement choice; a queue leave or positions call also the proxy he disconnected from while it keeps his place for `reconnect-grace-seconds`, even when he is on another proxy by then; without such a place the call can run into the time limit), so with several proxies a claim is never run twice; see [`shared.md`](shared.md#calls-from-game-servers-to-the-proxy). `network-event` messages from the proxy are published on the local `EventBus`: reports, votes, JoinMes, the queue, clans and profile settings changed on the proxy. `ModerationChannel` hands both message types to the link through `handleRemote`.

### Every proxy needs PRISMARIN

The servers and the proxy talk on the channel `prismarin:moderation`. PRISMARIN on the proxy makes sure that only the proxy and your servers are heard there, also when it could not start because of a broken config or a missing database. A server without a proxy in front ignores the channel.

- Install PRISMARIN on every proxy that leads to a server with PRISMARIN.
- When a proxy has to run without it, set `modules.vote-rewards: false` on the servers behind it.

## Maintenance on backends

The proxy decides about maintenance (see [`core-velocity.md`](core-velocity.md#maintenance)). A backend learns about it and shows it, and it runs the stop commands meant for it. There is no switch, `MaintenanceClient` starts with the plugin.

- **Events:** every change arrives as `MaintenancePhaseEvent` on the local `EventBus`, once per change, on the main thread and in the order of the changes. Nothing is sent for what was already planned or active when the server or the proxy started. With Redis every backend gets it. Without Redis it travels through a player on this server, so an empty server misses it.
- **Current state:** `MaintenanceMirror` (an internal singleton of `CoreModule`, other plugins use `MaintenanceService.overview()`) keeps what is planned and active. `current()` answers at once from memory and is the source for menus: `closing(server, group)`, `closingGroup(group, servers)`, `next(server, group)`, and per window `startsIn(now)` and `left(now)`. The reason is plain text of the staff, show it with `Placeholder.unparsed`. `MaintenanceService.overview()` asks the proxy instead and is for plugins that need the answer of this moment.
- **Menus:** `MaintenanceLabels` turns it into text, `maintenance.*` in the message files. `maintenance.time.in.*` are the units after the word `in` (`in 2 Tagen`), `maintenance.time.*` all others (`noch 2 Tage`). What a plugin closed or 1.1 left behind (`blockOnly`) is left out everywhere, the server shows its normal state. Without a proxy that sends the state (1.1) nothing changes. Times are rounded up to whole minutes, from one day on to the nearest hour. The text is made when a menu is built, so an open menu shows a new time with its next refresh.

| Place | Planned | Running |
| --- | --- | --- |
| `/network`, on every server it covers | `Maintenance in 8 min` | `In maintenance, 1 h 20 min left`, without an end `In maintenance` |
| Lobby navigator, selector and NPCs, see [`lobby.md`](lobby.md#maintenance) | nothing | the same, a group only when it is closed itself or all its servers are |

- **`/network`** also shows the reason as plain text, wrapped at 34 characters. Staff who may join read `You have access` (`maintenance.access`) below. A game server can only check permissions: `prismarin.maintenance.bypass` and `prismarin.maintenance.join.<kind>` with its variants. The access list is on the proxy, so players on it do not see that line, and operator status alone does not count, because the proxy does not know it.
- **Connecting:** a direct connect to a group (module `queue` off) leaves out servers under maintenance. When all of them are, the proxy gets the request and tells the player why. The server is chosen here without knowing the player's access, so a player who may join only one server of a closed group reaches it with `/server`, with its button in the navigator or with the module on.
- **Stop commands** of `maintenance.yml` run on the main thread as the console, in their order, each with a line in the log. This needs the module `netexec`, which also stands for `/netexec`; without it the backend refuses and the proxy logs that. With `MYSQL` or `MONGO` the backend takes its job from the storage, when the proxy tells it to look and every 10 seconds anyway, and runs it only when the maintenance state in the same storage says that this maintenance is active and claimed for this server. The text never comes from a plugin message or from Redis then. With `LOCAL` or `SQLITE` and Redis it comes over the channel `prismarin:maintenance-stop`, like `/netexec` over its own; what arrives more than 30 seconds after the proxy sent it is refused with a warning in the log, so the clocks of proxy and game server have to agree to less than that. Without either nothing arrives. A restart while they run does not run them again.

Classes (`maintenance`): `MaintenanceClient` (wiring, console), `StopCommandRunner` (when to look, what to believe, what to answer) and `MaintenanceLabels`. `MaintenanceLabelsTest` (14): every phase in both languages, German days after `in`, what runs before what is planned, no state from the proxy, the reason with tags and long, access per node, with several closures and for operators, a group with one open server, closures of plugins, the placeholders. `MaintenanceMessagesTest` (1). The stop commands are tested in `StopCommandRunnerTest` (11: the signal and the 10 seconds, only once, an ended or unknown maintenance, the module switched off, unknown commands, the job of another server, a storage that fails, the way over Redis, a job that came too late). The wire format is in [`shared.md`](shared.md#maintenance-on-the-game-servers).

## Command owners for the proxy

The proxy lets its social commands step back on a server where another plugin owns the same name (see [`core-velocity.md`](core-velocity.md#commands-per-server)). `CommandOwnerReporter` (package `remote`, always on) answers its question: on a `command-owners-query` carried by the player it names, it looks up every asked name in the command map and answers `command-owners` through the same player with the names a plugin other than PRISMARIN owns here. Vanilla commands and commands of PRISMARIN's own plugins (classes under `net.prismarin`) are left out, as are commands of disabled plugins. The answer waits until the server finished loading (`ServerLoadEvent`, or the first tick after PRISMARIN enabled, so plugins enabled later count) and until the player can carry it, retrying every 10 ticks for 5 seconds. At most 64 names are asked and answered. The proxy decides per server, so when an answer differs from the last one this server sent (the first answer after a start always counts), every player online on this server gets the command list again 2 ticks later, also when a name is no longer owned by another plugin. When the answer is the same and names at least one command, only the carrying player gets the list again: on the first visit after a proxy start Velocity has already put its own commands into the list before the answer arrives, so without the resend the client would suggest PRISMARIN's `/f` instead of the `/f` of Factions until the next resend. The same empty answer again resends nothing. An immediate resend could overtake the answer, because Velocity handles plugin messages on its async event threads. `CommandOwners` holds the pure rules (`CommandOwnersTest`, 5), `CommandOwnerReporterTest` (5) covers the resend; the wire format is `CommandReports` in `:shared`.

## Server queue on backends

The queue itself runs on the proxy (see [`core-velocity.md`](core-velocity.md#server-queue)). Module `queue` in this server's `config.yml` (on by default) decides how the backend takes part:

- `/play <group>` and the group and server buttons of the lobby navigator go through `QueueingConnector.travel`, which calls `QueueService.join` on the proxy. `SENT` shows `play.connecting` or `lobby.navigator.connecting`, a queued player hears from the proxy (`queue.joined` and the action bar), `NO_SERVER` shows `play.no-server`, for `MAINTENANCE` the proxy has already told the player the reason and the end. When the proxy has no queue (`DISABLED`), the old direct connect runs instead. The call travels through the player himself; when he leaves this server before the proxy answers, nothing else is tried. With the module off here, `/play` and the navigator connect directly as before, and the proxy still queues connections to full servers.
- `prismarin.connector()` is the same `QueueingConnector`: `connect(player, server)` sends `Connect` as before (the proxy queues it when the server is full), `connectToGroup(player, group)` joins the group queue and returns the server only when the player was sent right away, an empty `Optional` while he waits. Use `prismarin.queue().join(...)` for the details.
- `QueueBypassListener` lets players with `prismarin.queue.bypass`, `prismarin.queue.bypass.<server-id>` or `prismarin.queue.bypass.<group>` join although the server is full (`PlayerServerFullCheckEvent`), so staff the proxy lets through are not turned away here. At that moment there is no `Player` yet: LuckPerms answers for the permission when it is installed, otherwise operators and the permission's default decide.
- Game plugins hold the queue with `prismarin.gameState().state(GameState.RUNNING)` (the proxy reads the state from the ping) or with `prismarin.queue().orElseThrow().joinable(prismarin.serverId(), false)` and open it again with `true`.

`QueueService` is always registered on Paper, in `Prismarin.queue()`, `QueueApi` and the `ServicesManager`; while the proxy has no queue, `join` answers `DISABLED` and the other calls fail with the proxy's reason. The queue events arrive from the proxy as `network-event` and fire on the local `EventBus`.

## Reload, update check and metrics

`/prismarin reload` (permission `prismarin.admin.reload`) reloads the language files and the rank display plus every part another plugin registered through `prismarin.reloads()`, and lists what failed. Storage, Redis and module switches need a restart.

`update-check` in `config.yml` asks `api.github.com/repos/LeonManuel0705/prismarin/releases/latest` on start and every `interval-hours` (default 6). A newer release is logged once, fires `UpdateAvailableEvent` and, with `notify-staff`, shows staff with `prismarin.admin.update` a clickable note on join.

`metrics.enabled` sends anonymous bStats data (bstats.org): the standard charts plus `storage_mode`, `redis`, `default_language` and `lobby`. bStats is shaded and relocated to `net.prismarin.libs.bstats`, `plugins/bStats/config.yml` switches it off for every plugin.

## Chat filter

`PaperChatFilter` (module `chat-filter`) checks every chat message before it is sent. It listens to `AsyncChatEvent` at priority `LOW` with `ignoreCancelled`: muted players are already stopped by `MuteListener` (`LOWEST`, also in the old `AsyncPlayerChatEvent`, which Paper calls first and which plugins for a chat in Discord may read), and the filter runs before PRISMARIN's chat format (`NORMAL`) and before most chat plugins. It works the same when `modules.chat` is off and another plugin formats the chat. A blocked message is cancelled, a changed one continues with the new text. With `compatibility.chat-filter: auto` (the default) the module steps aside when ChatSentry, ChatControl or ChatControlRed is installed.

The rules come from the shared engine (`net.prismarin.shared.chatfilter`, see [`shared.md`](shared.md#chat-filter-engine)) in this order: `flood`, `repeat`, `words`, `links`, `caps`, then plugin rules. A `flood` block stops the check, every other rule is checked so staff see all hits. Flood and repeat are counted per player and channel and forgotten on quit.

### `chat-filter.yml`

Written with comments on the first start, missing keys are added on every start. Every rule has `enabled`, `action`, `notify-staff`, `audit`, `skip-channels` and an `escalation` block.

| Key | Default | Meaning |
| --- | --- | --- |
| `replacement` | `***` | replaces a word or a link when the action is `replace` |
| `<rule>.action` | `words` block, `caps` replace, `links` block, `repeat` block, `flood` block | `block` (not sent, the writer is told why), `replace` (only `words`, `links` and `caps`; caps are written small), `warn` (sent, the writer gets a warning), `log` (sent unchanged, only staff and the audit log see it) |
| `<rule>.notify-staff` | `true` for `words` and `links` | alert on the proxy for `prismarin.staff.chatfilter` |
| `<rule>.audit` | `true` for `words` and `links` | audit entry `chat-filter.<action>` on the proxy |
| `<rule>.skip-channels` | `repeat: [private]`, otherwise `[]` | channels the rule ignores (`public`, `private`, `party` or a plugin's channel) |
| `<rule>.escalation.enabled` | `true` except for `caps` | count hits on the proxy |
| `<rule>.escalation.violations`, `.within` | `words` 3 in `10m`, `links` 3 in `30m`, `repeat` 5 in `5m`, `flood` 6 in `2m`, `caps` 10 in `10m` | threshold and window |
| `<rule>.escalation.template` | `chat` for `words`, `spam` otherwise | template from `punishments.yml`, empty for none |
| `<rule>.escalation.report`, `.report-reason` | `true` for `words` (`chat`) and `links` (`spam`) | automatic report with the counted messages as chat evidence |
| `words.list` | 29 common German and English insults and slurs | a plain entry matches whole words only, `word*` words that start with it, `*word` words that end with it, `*word*` any word containing it; entries with spaces match words in a row |
| `words.patterns` | `[]` | regular expressions on the original text, without case; `^`, `$` and `\b` see the real start and end of the text; a pattern is stopped for the rest of a text and named once in the log when it runs longer than 50 ms on it, and a lookaround that reads further than 512 characters past a part of a long text only skips that part; on long texts such as books every `.*` costs time for each part, so keep patterns short and anchored to words; from the 17th combining mark in a row patterns see U+20DD, so count marks with `\p{M}` |
| `words.allowed` | `[]` | words that never count |
| `caps.percent`, `caps.min-letters` | `70`, `8` | share of capitals; shorter messages such as OK, GG or LOL are never checked |
| `links.block-ips` | `true` | IPv4 addresses with or without port |
| `links.allowed-domains` | `[]` | allowed domains including their subdomains, for example your own |
| `links.top-level-domains` | 67 common endings | endings that count without `http://`; addresses with `http://` or `https://` always count |
| `repeat.similarity`, `.within`, `.history`, `.min-length` | `85`, `30s`, `3`, `4` | similarity in percent (edit distance on the simplified text) to one of the last messages |
| `flood.messages`, `flood.within` | `4`, `5s` | messages allowed in the window; blocked attempts count too |
| `custom.<id>` | `{}` | settings for plugin rules by id; an empty `action` keeps the plugin's choice |

How lenient the word match is: case, accents and full width letters are folded (NFKD, `ß` as `ss`), look-alike Cyrillic and Greek letters count as Latin ones, leetspeak is read (`0 o`, `1 i`, `3 e`, `4 a`, `5 s`, `7 t`, `8 b`, `9 g`, `@ a`, `$ s`, `! i`, `| i`, `€ e`, `£ l`), every letter may repeat (`fuuuck`) while doubled letters of an entry stay required (`niger` never matches `nigger`), dots, dashes and zero width spaces inside a word are ignored (`f.u.c.k`), single letters with spaces between them are joined (`f u c k`) and punctuation splits words (`you,idiot`). Replacements keep the punctuation around a word (`idiot!` becomes `***!`). Links are also found as `example dot com`, `example (.) com`, `example [dot] net`, `example . com` and with the ideographic full stop; e-mail addresses do not count.

### Permissions and texts

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.chatfilter.bypass` | `op` | skips the whole filter |
| `prismarin.chatfilter.bypass.<rule>` | not declared, so `op` | skips one rule, for example `prismarin.chatfilter.bypass.caps` |

Texts under `chat-filter` in `messages_de.yml` and `messages_en.yml`: `blocked`, `changed`, `warned` with `%reason%` from `reason.<rule>`; plugin rules use `reason.custom` unless the operator adds `reason.<id>`. Only the strongest action is told: block, then warn, then replace.

### What goes to the proxy

When a hit needs the proxy (alert, audit or escalation), the filter sends `chat-violation` on `prismarin:moderation` through the writing player, on the main thread:

| Field | Content |
| --- | --- |
| `uuid`, `name`, `channel` | the writer and the channel |
| `message`, `shown`, `blocked` | the original text (at most 512 characters), the shown text (empty when blocked) |
| `entries[]` | per rule `rule`, `action`, `detail` (word, domain, percentage), `alert`, `audit`, `escalation` (`enabled`, `violations`, `window` in ms, `template`, `report`, `report-reason`) |

The proxy takes it only from a `ServerConnection` whose player is `uuid`, checks every field again (rule ids, actions, lengths, ids of templates and reasons, at most 16 entries, windows between one second and seven days) and does the rest, see [`core-velocity.md`](core-velocity.md#chat-filter-on-the-proxy). Without a PRISMARIN proxy, or with its module off, the backend still blocks, changes and warns.

### API

`PaperChatFilter` is the `ChatFilterService` behind `Prismarin.chatFilter()` and in the `ServicesManager` while the module is on (see [`api.md`](../api.md#chat-filter)). `filter` uses the online player for bypass permissions and the text to the writer, `check` never touches player state. `ChatFilteredEvent` is fired on the local `EventBus`, on the chat thread.

Classes: `chatfilter/PaperChatFilter`; `ModerationChannel.sendChatViolation`; `CoreModule` provides `ChatFilterSettings`. Tests: `ChatFilterMessagesTest` (both languages, placeholders, a reason per rule) and the engine tests in `:shared`.

## Chat mentions

Module `mentions` in `config.yml`, on by default. When a chat message contains the name of a player, that player hears a sound, sees in the action bar who wrote it and, with PRISMARIN's chat format, sees the name highlighted in his own view of the line. `PaperMentions` listens to `AsyncChatEvent` at priority `MONITOR` with `ignoreCancelled`. It therefore only reads messages that are really sent: a message stopped by a mute (`MuteListener`), by the chat filter or by another plugin never mentions anyone, and a name the chat filter replaced is gone. It also sees the final list of receivers, so a player who does not get the message (for example in the silent lobby) is not mentioned. For every mentioned player it fires `MentionEvent`, then plays the sound and shows the action bar on the main thread.

### How names are found

- Only players who get the message count, the writer never does.
- A name counts as a whole word: letters, digits and `_` may not touch it, punctuation may (`Leon!`, `(Leon)`, `Leon's`, `gg,Leon`). `Leonardo`, `Leon2` and `Leons` do not mention `Leon`. Case does not matter.
- `@Leon` works as well, the `@` is highlighted together with the name. An `@` right after a word (`mail@Leon`) is no mention. With `require-at: true` only `@Leon` counts.
- Names shorter than `min-length` only count with `@` in front, so short names do not fire on normal words.
- When names overlap, the longest name wins: in `.Leon` the Bedrock player `.Leon` is mentioned, not `Leon`.
- Each player is mentioned once per message, every place of his name is highlighted. At most `max-targets` players are mentioned by name, the first ones in the message.
- Players are found by the name everyone sees: the nick of a nicked player, never his real name. Typing the real name of a nicked player mentions nobody, so a mention never shows who is behind a nick.
- `@everyone` (the word from `everyone.word`, the `@` is always needed) pings every player who gets the message and has mentions on. It needs `prismarin.mentions.everyone`, without it the word stays plain text. `max-targets` does not limit it.
- A cooldown per writer and player (`cooldown-seconds`) keeps the sound and the action bar from repeating. The highlight still shows during the cooldown.

### Vanished players

The writer is never told anything about a mention: no message, no sound and no highlight on his side, whoever he mentions. A vanished player the writer cannot see is mentioned like everyone else, because the highlight, the sound and the action bar only reach the vanished player, and staff in vanish usually want to know when somebody asks for them. So that nothing changes for players the writer can see, vanished players are matched after them: they never take a place under `max-targets` from a visible player, and their name never takes a place in the text from a visible player's name. For every visible player the result is the same as if the vanished player were offline. `MentionEvent.hidden()` is `true` for such a mention, so plugins that pass mentions on somewhere else can leave them out. Vanished players get `@everyone` like everyone who receives the message.

### Other chat plugins

When a chat plugin formats the chat, PRISMARIN's chat module steps aside (`modules.chat`, `compatibility.chat`). Mentions keep working: the sound, the action bar, the cooldown, `/mentions` and `MentionEvent` only need the chat event. Only the highlight needs PRISMARIN's chat format, because it is drawn into PRISMARIN's chat line as a `ChatDecorator` with priority 1000; with another chat plugin the line keeps that plugin's look. Chat plugins that cancel the chat event and send the lines themselves, as some channel plugins do, leave no message to react to, so their chat mentions nobody. If another plugin already pings on mentions, switch `modules.mentions` off.

### `mentions.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default. A file that is no valid YAML stays as it is, the problem is logged and the defaults apply until it is fixed. `/prismarin reload` reads the file again.

| Key | Default | Meaning |
| --- | --- | --- |
| `require-at` | `false` | `true`: only `@Name` mentions a player |
| `min-length` | `3` | 1 to 16, names shorter than this only count with `@` |
| `max-targets` | `5` | 1 to 100, players one message can mention by name |
| `cooldown-seconds` | `3` | 0 to 3600, per writer and mentioned player; `0` turns the cooldown off |
| `highlight` | `<brand_accent><b>%mention%</b></brand_accent>` | MiniMessage, `%mention%` is the name as written, with its `@`; empty turns the highlight off, a text without `%mention%` is refused |
| `sound.key`, `sound.volume`, `sound.pitch` | `minecraft:block.note_block.pling`, `0.8`, `1.6` | any sound key, also one of a resource pack; volume 0 to 1, pitch 0.5 to 2; an empty key or `sound: false` plays nothing |
| `action-bar` | `true` | shows the mentioned player who wrote the name |
| `everyone.enabled`, `everyone.word` | `true`, `everyone` | `@everyone`; the word is letters, digits or `_`, a leading `@` is dropped; `everyone: false` turns it off |

### Command, permissions and texts

| Command | Effect | Permission |
| --- | --- | --- |
| `/mentions [on\|off]` | without an argument it switches mentions for yourself, `on` and `off` set them. The choice is stored in the profile (setting `mentions`) and counts on every server | `prismarin.command.mentions` (`true`) |

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.command.mentions` | `true` | `/mentions` |
| `prismarin.mentions.everyone` | `op` | `@everyone` pings |

The settings menu (`/settings`) switches the same profile setting through the setting `mentions`, see [Player settings](#player-settings). With the module off `/mentions` is removed, it neither runs nor shows up in suggestions, and the menu has no mentions entry. Players with mentions off get no highlight, sound or action bar; they can still mention others. Texts under `mentions` in `messages_de.yml` and `messages_en.yml`: `actionbar` and `actionbar-everyone` with `%player%` (the writer's name as everyone sees it), `enabled`, `disabled`, `failed`, `usage`. An empty action bar text sends nothing.

### API

`MentionPreferences` is the `MentionService` behind `Prismarin.mentions()` and in the `ServicesManager` while the module is on (see [`api.md`](../api.md#chat-mentions)). `MentionEvent` is fired on the local `EventBus` on the thread of the chat event (the async chat thread for everything players type), once per mentioned player and message, before any effect.

Classes: `mention/PaperMentions` (listener, effects, decorator), `MentionPreferences`, `MentionCommand`, `MentionSettings`; pure and tested: `MentionMatcher` (`MentionMatcherTest`), `MentionCooldowns` (`MentionCooldownsTest`), `MentionHighlighter` (`MentionHighlighterTest`), `MentionSettingsTest`, `MentionPreferencesTest`, and `MentionMessagesTest` for both languages and `plugin.yml`.

## Player settings

Module `settings` in `config.yml`, on by default. `/settings` (alias `/options`) opens one menu with every choice a player makes for himself: the personal settings of the proxy's friends module, chat mentions, the automatic announcements and every setting another plugin registers. The same menu opens from the settings button of the friends and party menus in the lobby and from the lobby profile entry `settings`. With the module off `/settings` is removed and the lobby entry is hidden; the friends and party buttons and `PlayerSettingsService.open` still open the menu.

### The menu

- Every group starts a new row with its header item in the first column, the settings follow centred in the seven columns after it. A group with more than seven settings takes more rows, spread evenly. Built in groups: `social` (friends and contacts), `chat`, `game`; plugins add their own. `group-order` in `settings.yml` decides the order, groups it leaves out follow by their `order()`.
- At most four rows of settings fit, the menu grows from three to six rows. With more, arrows in the last row turn the pages, and a group that does not fit on the current page starts on the next one. The info item at the top shows the page.
- Each setting shows its options in the lore, the chosen one marked. A click switches to the next option, a right click to the one before (the hint for it only shows with three or more options). After the change the menu redraws and plays `sound` from `settings.yml`.
- The `social` group holds what the proxy reports for the player (`requests`, `notifications`, `jump`, `party-invites`, `messages`, `clan-invites`), only when the proxy has the friends module with personal settings (`friends.sub-commands.settings`) on and at least one of friends, party, messages or clans runs. A click sends the change to the proxy, which also confirms it in chat as before.
- `mentions` (module `mentions`, permission `prismarin.command.mentions`) and `announcements` sit in `chat`. `announcements` only shows behind a PRISMARIN proxy that runs the announcements module and lets this player switch them (`toggle.enabled` and `toggle.permission` in the proxy's `announcements.yml`); a click goes to the proxy as `announcement-choose`, the proxy stores it and tells the server, exactly as `/announcements toggle` does.
- A setting is left out when its permission or module is missing, when its condition says no, when `hidden` lists it, when it has no option for the player or when its value cannot be read within three seconds. Nothing to show at all gives a small menu with a note.

The menu waits for the proxy (one round trip for the social settings and one for the announcement choice, both in parallel) before it opens. Without a PRISMARIN proxy in front of the server, which the core sees from the missing `arrival` message, it does not wait.

### `settings.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced. A file that is no valid YAML stays as it is and the defaults apply. `/prismarin reload` reads it again (part `settings`).

| Key | Default | Meaning |
| --- | --- | --- |
| `sound.key`, `sound.volume`, `sound.pitch` | `minecraft:block.note_block.pling`, `0.5`, `1.6` | played after a change; an empty key or `sound: false` plays nothing |
| `group-order` | `[social, chat, game]` | order of the groups, unknown names are ignored, groups left out follow in their own order |
| `hidden` | `[]` | setting keys left out of the menu, for example `mentions` or `announcements`; settings of the proxy as `social.<key>`, for example `social.jump`. A hidden setting keeps its stored value |

### Command, permission and texts

| Command | Effect | Permission |
| --- | --- | --- |
| `/settings` (`/options`) | opens the settings menu | `prismarin.command.settings` (`true`) |

Texts under `settings` in `messages_de.yml` and `messages_en.yml`: `menu.title`, `menu.info.name`, `menu.info.lore`, `menu.info.page` (`%page%`, `%pages%`), `menu.empty.name`, `menu.empty.lore`, `menu.selected`, `menu.option` and `menu.click`, `menu.click-back` (each with `%value%`), `menu.failed`, `group.<group>`, `value.on`, `value.off` and `entry.<setting>.name` and `.lore` for every setting. The social settings use the existing `friends.menu.setting.<key>` and `friends.value.<value>`, a proxy that does not answer shows `friends.menu.unavailable`.

### API

`PlayerSettingsService` in `net.prismarin.core.api.settings` is behind `CoreApi.get().settings()` and in the `ServicesManager`, whether the module is on or not.

```java
PlayerSettingsService settings = CoreApi.get().settings();
Subscription hints = settings.register(PlayerSetting.builder("arena-hints")
        .group(PlayerSettingsService.GROUP_GAME)
        .icon(SettingIcon.of(Material.LANTERN, Map.of(PlayerSetting.OFF, Material.GRAY_DYE)))
        .options(PlayerSetting.ON_OFF)
        .defaultOption(PlayerSetting.ON)
        .name(SettingText.of(Component.text("Arena hints", NamedTextColor.AQUA)))
        .build());
Subscription reminder = settings.register(PlayerSetting.builder("arena-reminder")
        .group(PlayerSettingsService.GROUP_GAME)
        .order(10)
        .icon(Material.CLOCK)
        .options(player -> Stream.concat(Stream.of(PlayerSetting.OFF),
                config.reminderMinutes().stream().map(String::valueOf)).toList())
        .defaultOption(PlayerSetting.OFF)
        .label((viewer, locale, option, texts) -> option.equals(PlayerSetting.OFF)
                ? texts.render("settings.value.off", locale)
                : Component.text(durations.format(Long.parseLong(option), locale)))
        .name(SettingText.of((viewer, locale) -> arenaTexts.render("reminder", locale)))
        .build());
settings.open(player, back -> lobby.open(back, LobbyMenu.PROFILE));
prismarin.events().subscribe(PlayerSettingChangedEvent.class, event -> {
    if (event.key().equals("arena-reminder")) {
        reminders.plan(event.player(), event.value());
    }
});
```

| Method | Meaning |
| --- | --- |
| `register(setting)`, `registerGroup(group)` | adds a setting or a group, `unsubscribe()` removes it again; a key that is already taken throws `IllegalArgumentException` |
| `setting(key)`, `settings()`, `groups()` | what is registered, sorted by `order()`, then by registration |
| `visible(player, key)` | whether the menu would offer the setting to the player: permission, module, condition and `hidden` |
| `value(player, key)` | the current option, the default while nothing is stored or the stored value is no option any more |
| `set(player, key, option)`, `cycle(player, key)` | stores an option of the player's list, or the next one; they do not look at the visibility. Call them on the main thread, the answer is the stored option |
| `open(player)`, `open(player, back)` | opens the menu, with a back button that runs `back` |

`PlayerSetting.builder(key)` (key like a profile setting, `[a-z0-9][a-z0-9._-]{0,63}`):

| Builder method | Default | Meaning |
| --- | --- | --- |
| `group(key)`, `order(n)` | `game`, `0` | where it shows; a group that is not registered falls back to `game` |
| `icon(material)`, `icon(SettingIcon)` | `COMPARATOR` | `SettingIcon.of(material, Map.of(option, material))` changes the icon per option, a `SettingIcon` may return any item |
| `options(...)` | `on`, `off` | a fixed list or `options(player -> list)`, computed every time the menu opens; options match `[a-z0-9][a-z0-9._-]{0,31}`, invalid ones and doubles of a computed list are dropped |
| `defaultOption(option)`, `defaultOption(player -> option)` | the first option | used while nothing is stored; one that is not in the list means the first option |
| `label(SettingLabel)` | `SettingLabel.keys("settings.value.")` | the text of an option; `keys(prefix)` renders `prefix + option` and shows the option itself when the key is missing, `SettingLabel.of((locale, option) -> component)` or the full interface compute it per player and language |
| `name(key)`, `name(SettingText)` | `settings.entry.<key>.name` | the item name |
| `description(keys...)`, `description(text, more...)` | `settings.entry.<key>.lore` when it exists | lore lines above the options, `description()` for none |
| `permission(permission)`, `module(module)`, `visibleWhen(player -> boolean)` | none | when the menu offers it; `module` is a module of PrismarinCore's `config.yml` |
| `profileKey(key)` | the setting key | profile setting the value lives in; the default option removes it |
| `store(SettingStore)` | the profile | `load(player)` and `save(player, option)` for values that live elsewhere, for example in `MentionService` or on the proxy; `SettingStore.of(read, write)` for a synchronous read |

`SettingText` (`key`, `optionalKey`, `of(component)`, `of((player, locale) -> component)`) and `SettingLabel` let plugins bring their own texts, since they cannot add keys to PRISMARIN's language files. A store that cannot answer completes with `SettingUnavailableException`; the menu then leaves the setting out without a warning. Other failures of a plugin's lambdas or store are logged once per setting and never break the menu. `SettingGroup(key, order, icon, name)` or `SettingGroup.of(key, order, icon)` with the text `settings.group.<key>` adds a group.

`PlayerSettingChangedEvent(player, key, previous, value, source)` fires on the local `EventBus` on the main thread after the new value is stored, with `source` `MENU` or `API`, only when the value really changed. The proxy's social settings fire no such event, `/mentions` and `/announcements toggle` neither.

Classes: `settings/PaperPlayerSettings` (service, profile store, event), `SettingsMenu`, `SettingsCommand`, `CoreSettings` (mentions and announcements), `SettingsFile`; pure and tested: `KeyedRegistry` (`KeyedRegistryTest`), `SettingValues` (`SettingValuesTest`, cycling, defaults, computed lists), `SettingRules` (`SettingRulesTest`, visibility and group order), `ProfileSettingMapping` (`ProfileSettingMappingTest`), `SettingsLayout` (`SettingsLayoutTest`), `SettingsFileTest` and `SettingsMessagesTest` for both languages and `plugin.yml`. The proxy side of the announcement choice is `AnnouncementCalls` in `:shared` (`AnnouncementCallsTest`).

## Stats and leaderboards

Module `stats` in `config.yml`. `PaperStats` builds the shared `DocumentStatsService` (see [`shared.md`](shared.md#stats-storage)) with the settings of `stats.yml`, tracks every player on this server (loaded on join together with the pull sources, forgotten on quit), rebuilds the top lists that are in use every `leaderboards.refresh-seconds` on an async task, reads the shared `stat-catalog` (names, formats and games other servers registered through the API) on start and every five minutes, and runs the placeholder sync below. Stats of other plugins come in three ways: pushed through the API, pulled from a registered `StatSource`, or read through PlaceholderAPI (see [`api.md`](../api.md#stats-of-other-plugins)). It is the `StatsService` behind `Prismarin.stats()` and in the `ServicesManager`. With the module off there is no `/stats`, no placeholder, no profile entry and no leaderboard in the lobby.

### `stats.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default.

| Key | Default | Meaning |
| --- | --- | --- |
| `periods.time-zone` | `server` | zone of the weekly and monthly reset, for example `Europe/Berlin` |
| `periods.reset-time` | `00:00` | wall clock time the new week and month begin |
| `periods.week-starts` | `monday` | first day of the week (English or German names, `mon`, `sun`, ...) |
| `periods.weekly`, `periods.monthly` | `true` | `false` turns the totals and their top lists off |
| `leaderboards.refresh-seconds` | `60` | 5 to 3600, how often a top list in use is rebuilt |
| `leaderboards.cache-size` | `100` | entries kept per top list, ranks below are counted from the values |
| `leaderboards.shared-ranks` | `false` | `true`: equal values share the rank (1, 1, 3); `false`: who reached the value first ranks higher |
| `show-unlisted` | `true` | stats that are not listed under `stats` still show in `/stats` with a name made from the key (`bedwars.final-kills` as "Final kills") and a format guessed from the unit (`-millis`, `-ms`, `-seconds`) |
| `sources.timeout-millis` | `3000` | 250 to 30000, longest wait for a pull source; a slower or failing source is skipped and the stored values show (a warning at most every five minutes per source) |
| `placeholder-sync-minutes` | `5` | 0 to 1440, how often the placeholder stats of the players on this server are read and written; the same run reads their pull sources again for the cached placeholders. `0` reads only on join and on leave |
| `placeholder-join-delay-seconds` | `10` | 0 to 300, wait after a join before the placeholders are read, so the other plugin can load its data first |
| `placeholder-decimal-separator` | `auto` | `auto`, `.` or `,`: how numbers from placeholders are read, see below |
| `command.page-size` | `10` | 3 to 30 stat lines (or games) per page of `/stats` |
| `command.game-list-above` | `3` | with more games than this, `/stats` first shows the clickable list of games |
| `profile.enabled`, `profile.limit` | `true`, `6` | stats entry in the lobby profile, at most `limit` stats with `in-profile: true` |
| `built-in.votes`, `built-in.daily-claims`, `built-in.daily-streak` | `votes`, `daily.claims`, `daily.streak` | stats PRISMARIN counts itself: one per vote reward, one per daily claim, the best login streak (`record`); empty turns one off |
| `games.<game>.name` | `general`, `daily`, `example` | game names in `/stats`: a text, a message key or one text per language |
| `games.<game>.icon`, `.color`, `.order`, `.featured` | `NETHER_STAR`/`#22D3EE`/`0`/`[votes]`, `CHEST`/`#FBBF24`/`10`/`[streak]`, `DIAMOND_SWORD`/`#F472B6`/`20`/`[wins]` | material for menus, colour (`#RRGGBB` or a name such as `gold`), order (lower first, default `100`), stats shown first; every value set here wins over `defineGame`, missing ones come from the plugin |
| `stats.<key>.name` | seeded for `votes`, `daily.streak`, `daily.claims`, `example.wins`, `example.games` | a text, a message key or `en`/`de`/... |
| `stats.<key>.format` | `number` | `number` (1,234), `plain`, `duration` (seconds as 1:02:03), `millis` (1:02.345), `decimal` (value / 100) |
| `stats.<key>.order` | `highest` | `highest` or `lowest` (fastest time first) |
| `stats.<key>.in-stats`, `.in-profile` | `true`, `false` | shown in `/stats`, shown in the lobby profile |
| `stats.<key>.placeholder` | none | a PlaceholderAPI placeholder such as `"%bedwars_stats_wins%"` (or a text with one, `"Level %bedwars_level%"`) that holds the value |

### PlaceholderAPI stats

For plugins without an API: `stats.bedwars.wins.placeholder: "%bedwars_stats_wins%"`. On every server with PlaceholderAPI, `PaperStats` reads these placeholders on the main thread for the players there: `placeholder-join-delay-seconds` after a join, every `placeholder-sync-minutes` after that (spread by join time, `StatSyncSchedule`), when the player leaves, when `/stats` is opened for a player on this server and once more on shutdown. The values go into the shared stats store (one update per player, only when something changed), so `/stats`, `%prismarin_stat_...%`, ranks and the lobby leaderboards work on every server, with `MONGO` or `MYSQL` network wide.

A value is only written by a server where it resolves: the expansion (the part between `%` and the first `_`) must be registered in PlaceholderAPI, the result must not contain the placeholder any more and must hold a number. A lobby without the BedWars plugin, a server without PlaceholderAPI, an empty answer or a text such as `N/A` or `Loading...` write nothing, so they never overwrite the value with 0. The first value of a key does not count into the running week and month, later changes count by their difference.

Numbers are read tolerantly (`StatNumbers`): colour codes, MiniMessage tags and text around the number are dropped (`Wins: 1,234` is 1234), spaces, non breaking spaces and apostrophes between digits are thousands separators, `k`, `M` and `B` multiply (`1.5k` is 1500). With `placeholder-decimal-separator: auto` two separators mean the last one is the decimal point (`1.234,5`, `1,234.5`), one separator with exactly three digits after it is a thousands separator (`1.234`), otherwise a decimal point (`1.5`, rounded for whole number stats); `.` or `,` fix the decimal separator. The format of the stat changes how a value is stored: `decimal` keeps two decimals (`1.25` is 125), `duration` reads `1:02:03` or `1h 2m 3s` as seconds, `millis` reads `1:02.345` as milliseconds.
### `/stats`

| Command | Effect | Permission |
| --- | --- | --- |
| `/stats [game] [page]` (`/statistics`) | your own stats, grouped by game in the game's name and colour, with the all time value and the rank where a top list exists; hover shows this week and this month | `prismarin.command.stats` (`true`) |
| `/stats <player> [game] [page]` | stats of another player, only one game with the second argument | `prismarin.command.stats.others` (`true`) |

`StatsArguments` reads the arguments: a first argument that is a known game (and no player on this server with that name) means the own stats of that game; a number in place of the game is a page. Games come from `stats.yml`, `defineGame`, the shared catalog, definitions and sources, sorted by `order`; inside a game the `featured` stats come first, then the order of `stats.yml`, then the rest by key. With more games than `command.game-list-above`, `/stats` without a game shows the list of games instead (`stats.games-header`, one `stats.game-entry` per game with the number of stats and the first featured value, a hover with up to six values, a click opens `/stats <player> <game>`). Long lists are paged by `command.page-size` with clickable `« Back` and `Next »` links (`stats.page`); a single game shows `« All games` back to the list. Ranks are only looked up for the lines on the page.

The typed name resolves like every PRISMARIN command (`PlayerService.resolve`). A nicked player that the viewer may not unmask shows as "has no stats yet" under the nick, so `/stats` never links a nick to the real numbers. Texts under `stats.*` (`header`, `header-game`, `game`, `line`, `rank`, `hover`, `games-header`, `game-entry`, `game-first`, `game-hover-line`, `game-hover-more`, `game-hover-click`, `page`, `page-previous`, `page-next`, `page-previous-none`, `page-next-none`, `page-hover`, `back`, `back-hover`, `none`, `none-game`, `failed`, `usage`, `usage-self`, `period.alltime|weekly|monthly`, `menu.*` for the lobby profile).

### PlaceholderAPI

| Placeholder | Value |
| --- | --- |
| `%prismarin_stat_<key>%` | formatted all time value of the player (players on this server, `0` otherwise) |
| `%prismarin_stat_<key>_<period>%` | `alltime`, `weekly` or `monthly` |
| `%prismarin_stat_<key>[_<period>]_raw%` | the plain number |
| `%prismarin_stat_<key>[_<period>]_rank%` | rank of the player, empty until the list is built |
| `%prismarin_top_<key>[_<period>]_<n>_name%` | name on place `n` (1 to 100), with the nick of a nicked player who is online and visible |
| `%prismarin_top_<key>[_<period>]_<n>_value%`, `_raw`, `_uuid` | formatted value, plain value, UUID |
| `%prismarin_daily_streak%`, `_best`, `_claims`, `_next`, `_available` | daily reward state of the player |

Values of pull sources and placeholder stats show up here too: tracked players are loaded with their sources on join and refreshed by the sync, top lists come from the source or from the mirrored values. Top placeholders read the cache; the first request for a list starts its build, so it shows up a moment later. A switched off period answers with an empty text. Parsing is in `StatPlaceholder` (tested in `StatPlaceholderTest`), resolving in `StatPlaceholders` (`StatPlaceholdersTest`).

Classes: `stats/PaperStats`, `StatsSettings`, `StatsCommand`, `StatsArguments`, `StatsView` (grouping, featured stats, game list and pages), `StatTexts` (game name and colour, a fixed palette for games without one), `StatPlaceholder`, `StatPlaceholders`, `PlaceholderStats` (reading placeholder stats), `StatSyncSchedule`; `bridge/PlaceholderApiStatResolver` (only loaded with PlaceholderAPI); `locale/ConfiguredText` renders a text that may be a message key or MiniMessage. Tests: `StatsSettingsTest`, `StatsViewTest` (grouping, order, featured, paging, game list), `StatsArgumentsTest`, `StatPlaceholderTest`, `StatPlaceholdersTest` (also pull sources), `PlaceholderStatsTest` (parsing, missing plugins, no overwrite from servers without the plugin), `StatSyncScheduleTest`, `StatsMessagesTest`.

## Playtime

Module `playtime` in `config.yml`, on by default. It needs the `stats` module: with stats off it is off as well and the log says `Module playtime is off because it needs the stats module, which is off`. With the module off there is no `/playtime`, no playtime placeholder, no `playtime.yml` and `Prismarin.playtime()` is empty.

`PaperPlaytime` counts the time the players on this server actually play and adds it to the stats every `interval-seconds`: `playtime.total` and, with `per-group`, `playtime.<group>` for the group of this server in `servers.yml` (`playtime.lobby`, `playtime.bedwars`; a server missing from `servers.yml` counts as `default`). Both are ordinary stats in seconds with the format `duration`, so `/stats`, the weekly and monthly totals, ranks, the `%prismarin_stat_...%` and `%prismarin_top_...%` placeholders, the lobby profile (`playtime.total` has `in-profile`) and the lobby leaderboards show playtime without any setup. The game `playtime` (icon `CLOCK`, order 5) features `playtime.total`. Names come from the language files: `playtime.stat.game` and `playtime.stat.total` as message keys, the group stats as `playtime.stat.group` with the group's `display-name` (or its id) filled in for every language; `stats.yml` can override all of them like any other stat. A group id is turned into a key part with lower case letters, digits and dashes (`Bed_Wars` becomes `playtime.bed-wars`); groups called `total` or `afk` get no stat of their own and count into `playtime.total` only. The time a player is AFK goes into a third stat, `playtime.afk` (name `playtime.stat.afk`), so the AFK timer has weekly and monthly totals, ranks and leaderboards too.

### How the time is counted

- A session starts when a player joins this server and ends when he leaves it. A server switch ends the session on the old server and starts a new one on the next.
- Every server counts only the players on it, so nobody is counted twice. The counted time is kept in milliseconds; every `interval-seconds` the whole seconds go out as one `increment` per key on the virtual thread executor, the rest waits for the next write. A player who leaves is written at once. A write that fails is kept and written with the next interval. On shutdown every open session is written and the plugin waits up to 10 seconds for it, before the storage closes.
- There are five kinds of activity: `keys` (the movement keys, jump, sneak and sprint as the client reports them through Paper's `PlayerInputEvent`), `look` (the head turned by at least `activity.look-degrees` since the last counted turn, so mouse jigglers do not count), `chat`, `commands` and `clicks` (blocks, entities, items, inventories, swinging and the hotbar slot). Water streams, pistons, minecarts and being pushed send no keys and do not count; moving while a movement key is held keeps counting, because a client reports a key only when it is pressed or let go. ViaBackwards makes up the keys of old versions from their movement each tick, so for them being pushed counts as well. A client that never reported a movement key counts real movement (not while riding) and sneaking as `keys` instead; once it reported one, that is kept in `playtime-days` and every server skips the fallback for him for the rest of the day. Teleports and pressure plates never count.
- A player is active while at least `activity.required` different kinds happened within the last `afk-minutes` (2 of 5 within 5 minutes by default), and for the first `afk-minutes` after he joined. After a change of server the window goes on from his last activity on the old server, so a player who is moved while AFK stays AFK and does not get new minutes of playtime. Repeating one kind does not help: a player who only clicks (an auto clicker) or only turns the head becomes AFK. Coming back needs the same, two different kinds within the window. While a player is AFK his time runs into the AFK timer `playtime.afk` instead of the playtime; the minutes before the rule stopped holding still count as playtime. `markActive(uuid)` counts as enough activity at once, `markActive(uuid, kind)` adds one kind.
- The time of today is kept apart in the document `playtime-days/<uuid>` (`DocumentStore.update`, one atomic add per write) with the day of the reset clock of `stats.yml` (`periods.time-zone`, `periods.reset-time`). A new day starts at zero; yesterday is not kept. It is written and retried on its own, so a failed stat write never counts today twice.
- With `MONGO` or `MYSQL` storage every server increments the same documents, so `playtime.total` is the playtime in the whole network and `playtime.<group>` the time per group. With `LOCAL` or `SQLITE` each server has its own stats, the numbers then only cover this server.

### Breaks and the auto-kick

The time "without a break" counts over the whole network: the same document keeps when the current stretch started and when the player was last active (the last moment the activity rule held), so a server switch carries it over. `breaks.pause-minutes` (15) without activity, offline or AFK, counts as a break, measured from the last activity, so the minutes until AFK is noticed belong to it. While a player is AFK for that long the time without a break shows zero. `interval-seconds` should stay well below the break, otherwise a change of server can look like a break; the log says so when it is not.

- **Reminders** come in the chat only, never as a title or sound. By default a short line after 2 hours (`playtime.break.gentle`), a clear block after 3 and 4 hours (`playtime.break.strong`) and after that every `repeat-minutes` (30). Each stage comes once per stretch, also across servers (the last one shown is kept in the same document), and never while the player is AFK. A player who joins after several stages sees only the newest one. Stages are `minutes: message`, the message is a key of the language files or a text; `reminders: {}` turns them off. `PlaytimeBreakEvent` (cancellable, `message(...)` replaces the key or text) fires before a reminder is shown.
- **Players turn reminders off** in `/settings` (profile setting `playtime-breaks`) or through `setBreakReminders`.
- **The auto-kick** is off for everyone until a player picks one of `auto-kick.options` (60, 120, 180 or 240 minutes) in `/settings` (profile setting `playtime-kick`). `counts: streak` measures the time without a break, `counts: today` the playtime of today. `warning-minutes` (5) before the end the player reads `playtime.kick.warning`, once per stretch or day and across servers. A player who picks a time that is already over gets the warning first and is sent off one minute later. With `counts: streak` nothing happens while the player is AFK. Only the listed options count; a value no longer in `auto-kick.options` turns the auto-kick off for that player. When the time is up and the game state of this server is `RUNNING` (with `wait-for-round: true`), he reads `playtime.kick.after-round` once and is sent off as soon as the round is over. `PlaytimeKickEvent` (cancellable, `moment()` is `LIMIT` or `REJOIN`) fires before, a game plugin can cancel it to hold the kick back; it is asked again every 10 seconds. The player is disconnected from the whole network: the backend asks the PRISMARIN proxy on `prismarin:moderation` (`playtime-kick`). A server without the PRISMARIN proxy in front (no arrival message) and in online mode kicks him itself after two seconds; behind a PRISMARIN proxy that did not take him off, or behind another proxy, it only logs a warning, because a backend kick would send him to a lobby that kicks him again. The screen shows `playtime.kick.screen` with the time until he may play again (the rest of the break or the time until the reset of the day). The kick is stored for the stretch or the day: who comes back earlier is sent off again at once with `playtime.kick.again`, and such a short visit writes no activity, so the break goes on. A player who only changes servers is never treated like that.

### `playtime.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default. A file that cannot be read at all stays as it is and the defaults are used (`playtime.yml could not be read, using the defaults: ...` in the log). `/prismarin reload` reloads it (the part `playtime`), a changed interval restarts the timer. Files of earlier versions are taken over once: `activity.move` becomes `activity.keys`, `activity.interact` becomes `activity.clicks` and `count-afk` is removed, because AFK time has its own timer now (with `count-afk: true` the log says so once).

| Key | Default | Meaning |
| --- | --- | --- |
| `interval-seconds` | `60` | 10 to 3600, how often the counted time of the players on this server is written |
| `afk-minutes` | `5` | 0 to 1440, the window in which `activity.required` kinds have to happen; `0` never marks anyone |
| `per-group` | `true` | one stat per server group next to the total; `false` writes `playtime.total` only |
| `activity.required` | `2` | 1 to the number of kinds that are on |
| `activity.look-degrees` | `15` | 0 to 180, how far the head has to turn before it counts |
| `activity.keys`, `.look`, `.chat`, `.commands`, `.clicks` | `true` | which kinds count |
| `breaks.enabled` | `true` | break reminders at all |
| `breaks.pause-minutes` | `15` | 1 to 10080, minutes without activity (offline or AFK) that count as a break |
| `breaks.reminders.<minutes>` | `120`: `playtime.break.gentle`, `180` and `240`: `playtime.break.strong` | message key or text after this many minutes without a break |
| `breaks.repeat-minutes` | `30` | 0 to 10080, repeat of the last stage, `0` shows it once |
| `auto-kick.enabled` | `true` | offers the auto-kick in `/settings` |
| `auto-kick.counts` | `streak` | `streak` (time without a break) or `today` |
| `auto-kick.options` | `[60, 120, 180, 240]` | at most 8 choices in minutes, `[]` hides the setting |
| `auto-kick.warning-minutes` | `5` | warning before the end, `0` sends none |
| `auto-kick.wait-for-round` | `true` | waits while the game state is `RUNNING` |
| `command.top-groups` | `3` | 0 to 20 groups under "Most played" in `/playtime`, `0` hides the list |
| `milestones.<hours>` | `1`: 100, `10`: 500, `50`: 1500, `100`: 3000 of `economy.primary` | reward when the total playtime reaches this many whole hours; `milestones: {}` turns them off |

A milestone reward is written exactly like in `daily-rewards.yml`: `currencies`, `xp`, `levels`, `commands` (run by the console, `%player%`, `%uuid%`, `%hours%` and `%source%` replaced), `message` or `messages` and `custom`. `RewardGranter` pays it, so currencies need `systems.economy` and XP and levels `systems.levels`, like the daily rewards; commands, messages and custom rewards always run. The player reads `playtime.milestone` with the reward lines of `reward.*`.

### Milestones

Milestones are checked after every write and once on join: every milestone the total has reached and that is not stored for the player yet is due, several crossed at once are given lowest first, and a milestone added later is given to everyone past it the next time they play. They are only handed out while the player is on a server, leaving never pays one. Each milestone is given once per player: the reached hours are stored in the document `playtime-milestones/<uuid>` (hours and when) and claimed with one atomic `DocumentStore.update`, the same locking as the daily rewards, so two servers that cross the same milestone at the same moment pay it once. With `LOCAL` or `SQLITE` every server keeps its own list. The marks are not kept in the profile settings: a profile is saved as a whole and a server switch can load it on the new server before the old one saved it, so a mark written there could get lost and the reward paid again. A stat key would show up in `/stats` and the leaderboards. `/prismarin migrate` moves the collection along.

### `/playtime`

| Command | Effect | Permission |
| --- | --- | --- |
| `/playtime` | your playtime: all time with the rank, today (with the AFK time of today), this week, this month, the AFK time in total, the time without a break, the next milestone and the most played groups | `prismarin.command.playtime` (`true`) |
| `/playtime <player>` | the same for another player; the time without a break only while he is on this server and you can see him | `prismarin.command.playtime.others` (`true`, like `/stats <player>`, which shows the same numbers) |

Durations read like `12 Std. 5 Min.` or `12h 5m` (`playtime.time.hours`, `.minutes`, `.seconds`, numbers grouped in the viewer's language). The weekly and monthly lines only show while the period is on in `stats.yml`, the AFK line only when there is AFK time. The values include the seconds of players on this server that are not written yet. The typed name resolves like every PRISMARIN command; a nicked player the viewer may not unmask shows as "has no playtime yet" under the nick, as in `/stats`. Texts under `playtime.*` (`usage`, `header`, `total`, `rank`, `today`, `today-afk`, `weekly`, `monthly`, `afk`, `streak`, `streak-afk`, `next`, `groups`, `group`, `none`, `failed`, `milestone`, `break.*`, `kick.*`, `time.*`, `stat.*`).

### Leaderboards

The playtime stats work with every leaderboard of the lobby. A floating "most played this week" board for the top 10:

```
/leaderboard create most-played playtime.total weekly 10
```

Leave out `weekly` for all time, use `monthly` for the month or `playtime.bedwars` for one group. The title is the stat name (`playtime.stat.total`, "Spielzeit" or "Playtime"), the values use the `duration` format (`152:30:12`); a custom `title` in `leaderboards.yml` replaces the title. The same lists are available as `%prismarin_top_playtime.total_weekly_1_name%` and `%prismarin_top_playtime.total_weekly_1_value%`.

### PlaceholderAPI

| Placeholder | Value |
| --- | --- |
| `%prismarin_playtime%` | total playtime in the player's language, `12 Std. 5 Min.`, including the seconds not written yet |
| `%prismarin_playtime_seconds%` | the same total in seconds (`%prismarin_playtime_seconds_formatted%` groups the digits) |
| `%prismarin_playtime_today%` | playtime of today in the player's language (`%prismarin_playtime_today_seconds%` in seconds) |
| `%prismarin_playtime_afk%` | AFK time in total, `%prismarin_playtime_afk_today%` the AFK time of today |
| `%prismarin_playtime_streak%` | time without a break, over the whole network |
| `%prismarin_playtime_session%` | playtime of the current session on this server, in the player's language |
| `%prismarin_afk%` | `true` while the player is AFK, otherwise `false` |

They answer for players on this server and are unknown while the module is off. Everything else comes from the stat placeholders: `%prismarin_stat_playtime.total%` (stored value as `152:30:12`), `..._weekly`, `..._monthly`, `..._raw` (seconds), `..._rank`, `%prismarin_stat_playtime.afk%` and `%prismarin_stat_playtime.<group>%`.

### API and events

`PaperPlaytime` is the `PlaytimeService` behind `Prismarin.playtime()` and in the `ServicesManager` (see [`api.md`](../api.md#playtime)). `AfkChangedEvent(player, afk, idleMillis)` fires on the main thread when a player becomes AFK and when he is active again, not when he leaves; `idleMillis` is the time since the activity rule last held. `PlaytimeMilestoneEvent` fires on the main thread once per player and milestone, after the milestone was stored and before it is paid; cancelling it pays nothing (the milestone still counts as reached), `reward(...)` replaces the reward. `PlaytimeBreakEvent` and `PlaytimeKickEvent` fire on the main thread as described above. Nothing visible changes for AFK players, no tab list tag and no message.

Classes: `playtime/PaperPlaytime` (listener, timers, service), `BreakWatcher` (reminders and the auto-kick), `BreakSchedule` (which stage is due, warn or kick), `PlaytimeDays` (today and the stretch without a break), `PlaytimeCommand`, `PlaytimeSettings`, `ActivityTracker` (sessions, the activity rule, both timers and the stretch, with an injectable clock), `PlaytimeMilestones`, `MilestoneLedger`, `PlaytimeKeys`, `PlaytimeDuration`, `PlaytimePlaceholders`; `CoreModule` provides `PlaytimeSettings`, `ModuleState` ties the module to `stats`. The proxy handles `playtime-kick` in `admin/ModerationChannel`. Tests: `ActivityTrackerTest` (the two-kinds rule, both timers, interval accounting, quit, rejoin, failed writes, clock jumps, the stretch), `BreakScheduleTest`, `PlaytimeDaysTest`, `PlaytimeMilestonesTest`, `MilestoneLedgerTest`, `PlaytimeSettingsTest` (defaults, own values, mistakes, the takeover of old keys, a broken file), `PlaytimeKeysTest`, `PlaytimeDurationTest`, `PlaytimePlaceholdersTest`, `PlaytimeMessagesTest`, `ModuleStateTest`, `PrismarinPlaceholdersTest`.

## Daily rewards

Module `daily-rewards` in `config.yml`; it steps aside when DailyRewards or DailyRewardsPlus is installed (`compatibility.daily-rewards`). `PaperDailyRewards` is the `DailyRewardService` behind `Prismarin.dailyRewards()`.

| Command | Effect | Permission |
| --- | --- | --- |
| `/daily` (`/dailyreward`) | claims today's reward or says when the next one is ready | `prismarin.command.daily` (`true`) |

On join the status is loaded; with `reminder.on-join` a player with an open reward gets `daily.reminder` after `reminder.delay-seconds`, click runs `/daily`. The reminder only comes when the player joins the network (`ArrivalTracker` knows no previous server), not after every server switch and not when the proxy brought him back to a lobby after a refused connect. The lobby profile shows the reward when `profile-entry` is on (see [`lobby.md`](lobby.md#profile-entries-for-stats-and-daily-rewards)).

### `daily-rewards.yml`

| Key | Default | Meaning |
| --- | --- | --- |
| `time-zone`, `reset-time` | `server`, `00:00` | when a new day begins |
| `grace-days` | `0` | days a player may miss without losing the streak; `0` means a missed day starts again at day 1 |
| `reminder.on-join`, `reminder.delay-seconds` | `true`, `5` | reminder on join |
| `profile-entry` | `true` | entry in the lobby profile menu |
| `cycle` | `7` | length of the cycle; day 8 gives the reward of day 1 again |
| `days.<n>` | days 1 to 7: 50, 75, 100, 125, 150, 200, 300 coins and 25 XP per day, day 7 also 5 gems and a message | reward per day of the cycle |
| `default` | 50 coins | reward for days without an entry |
| `milestones.<n>` | 30: 25 gems, a message and the `streak-flame` trail, 100: 100 gems | extra reward when the streak reaches exactly `n`, on top of the day |

A reward is `currencies` (any id of `economy.currencies`, unknown ones are logged), `xp`, `levels`, `commands` (run by the console on the main thread, `%player%`, `%uuid%`, `%streak%`, `%day%`, `%source%` replaced, a leading `/` is dropped), `message` or `messages` (a text, a message key or one text per language, the same placeholders) and `custom` (ids registered through `RewardApi.handlers()`). `%player%` is the real name, also while the player is nicked; a nicked player is online under the nick, so a vanilla command such as `give %player% diamond` does not find them, while `give %uuid% diamond` does.

### Claims, streaks and double claims

The state of a player is one document `daily-rewards/<uuid>` (`streak`, `best`, `claims`, `lastDay` as epoch day in the configured zone, `lastAt`). `claim` runs a single `DocumentStore.update`: it reads the document, computes the next streak with `Streaks.next` and writes only when today was not claimed yet. JSON files lock in the process, SQLite runs `BEGIN IMMEDIATE`, MySQL and MariaDB lock the row with `SELECT ... FOR UPDATE` and retry a first insert that collides, MongoDB replaces only when the body is still the one it read. Two servers that claim at the same moment therefore see `CLAIMED` once and `ALREADY_CLAIMED` once, and only the winner pays. A streak continues when the gap is at most `1 + grace-days` days, otherwise it starts at 1 and `DailyStreakBrokenEvent(player, lostStreak, missedDays)` fires. After paying, `DailyRewardClaimedEvent(player, claim)` fires. With the stats module on, `built-in.daily-claims` counts up and `built-in.daily-streak` records the best streak.

Texts under `daily.*` and `reward.*` (`reward.currency`, `reward.xp`, `reward.level(s)`, `reward.extra`, `reward.line` build the reward lines). Classes: `reward/PaperDailyRewards`, `DailyRewardSettings`, `DailyCommand`, `RewardGranter` (pays any `Reward`), `RewardSummary`, `RemainingTime`; shared `DailyLedger`, `DailySchedule`, `Streaks`, `DayClock`. Tests: `DailyRewardSettingsTest`, `RemainingTimeTest`, `RewardMessagesTest` and the shared ledger tests.

## Vote rewards

Module `vote-rewards` in `config.yml`; it steps aside when VotingPlugin or SuperbVote is installed. Votes are counted and queued on the proxy (see [`core-velocity.md`](core-velocity.md#votes)); this module hands them out:

1. 3 seconds after a join, and 1 second after a relayed `VoteReceivedEvent` for a player on this server, `VoteRewards` asks the proxy with `vote-claim` (`player`, `name`, `limit` at most 10 per call, repeated until the queue is empty).
2. The proxy deletes every vote it returns, so a vote reaches exactly one server even when two ask at once.
3. Each vote's reward is paid through `RewardGranter` (`%service%` is the vote site), `VoteRewardGivenEvent(player, vote)` fires, `built-in.votes` counts up and the player reads `vote.rewarded` or `vote.rewarded-many`.

`Prismarin.votes()` on a backend forwards every call to the proxy (`RemoteVotes`) and is registered whether this module is on or not.

## JoinMe

Module `joinme` in `config.yml` (on by default). The proxy keeps the JoinMes, the cooldowns and the audience (see [`core-velocity.md`](core-velocity.md#joinme)); this module owns the command, the cost and what happens when a player arrives. `PaperJoinMe` is the `JoinMeService` behind `Prismarin.joinMe()` and in the `ServicesManager`, and it registers `prismarin.skinFaces()`. Keep the module on on every server whose players are in the audience: the click runs `/joinme join <id>` there.

| Command | Effect | Permission |
| --- | --- | --- |
| `/joinme` | starts a JoinMe for your game; without `prismarin.joinme` it lists the open ones | `prismarin.joinme` (`op`) |
| `/joinme preview` | sends the JoinMe message only to you, exactly as `/joinme` would (handler, placeholders, face rows, your skin face, a nick's skin with a nick), on every server including lobbies and blocked groups, without cooldown or cost; nothing is created, the click does nothing | `prismarin.joinme` |
| `/joinme list` | open JoinMes you may see (audience filter of friends, party, clan), each line clickable | `prismarin.command.joinme` (`true`) |
| `/joinme cancel` | ends your own JoinMe | `prismarin.joinme` |
| `/joinme cancel <id\|player>` | ends any JoinMe, by id or nick, by the real name only with `prismarin.nick.realname` | `prismarin.joinme.cancel` (`op`) |
| `/joinme help` | the parts you may use | `prismarin.command.joinme` |
| `/joinme join <id>` | the click of the message; never in help, tab completion or menus | `prismarin.command.joinme` |

The cooldown, cost, lifetime and join tiers (`prismarin.joinme.cooldown.<tier>`, `.cost.<tier>`, `.lifetime.<tier>`, `.joins.<tier>`) are checked by the proxy. `JoinMeSubCommands` decides what is visible (tested in `JoinMeSubCommandsTest`): a switched off or not permitted part disappears from help and tab completion, typing it shows the help.

### Creating a JoinMe

On the main thread `PaperJoinMe` refuses vanished players, builds the `JoinMeSpot` (creator, `server-id`, its group, world, the game state of this server), picks a handler (see below), refuses when its `allows(spot)` is false, and collects the placeholders `players`, `max_players`, `world_players` (vanished players are not counted), the handler's `placeholders(spot)`, the request's own values, the handler's `lines(spot)` and the value of the `textures` property of the creator's profile (with a nick exactly the skin the others see). Then `joinme-check` goes to the proxy, `JoinMeCreateEvent` fires here (cancellable, change placeholders, face rows, lifetime, max joins, audience), the cost is withdrawn through `Prismarin.economy()` (an unknown currency logs a warning and stays free), and `joinme-create` follows. When the proxy refuses at this point the money is paid back. Results come back as `JoinMeResult` and the command shows `JoinMeTexts.created(status)`.

### Arriving players

The proxy sends `joinme-arrival` when the player is on this server. After `arrival.delay-ticks` (so join plugins finish first):

1. The handler is chosen: the one that took the JoinMe (`JoinMe.handler()`) if it is still registered, otherwise the best one for the creator's current spot. Its `arrive(arrival)` decides: `HANDLED` (the plugin placed the player), `FALLBACK` (go on with the fallback) or `REFUSED`. An exception counts as `FALLBACK` and is logged.
2. Without handler or on `FALLBACK`, with `fallback.same-world` the player is put into the creator's current world: next to the creator with `fallback.position: creator` when the creator is in that world, else to the world spawn (nothing happens when he already is in that world). Without it he stays where the server put him.
3. On `REFUSED` the player reads `joinme.arrival-refused` and with `arrival.send-back-when-refused` goes back to the server he came from.
4. `joinme.arrived` (or `joinme.arrived-party` for party members who followed) tells the player whom he joined, then `JoinMeArrivedEvent(player, joinMe, placement, handler, party)` fires with `HANDLER`, `NEAR_CREATOR`, `WORLD_SPAWN`, `SERVER` or `REFUSED`.

The decision is `ArrivalPlan` in `:shared` (tested in `JoinMeFallbackTest`); `JoinMeRoute` decides on the proxy whether a click connects, only arrives (same server, other world) or is refused (`ALREADY_THERE`, `OTHER_SERVER`).

### Preview

`/joinme preview` (and `JoinMeService.preview`) runs the same steps as a creation on the main thread, with three differences: vanish and the handler's `allows(spot)` do not refuse, `JoinMePreviewEvent` fires instead of `JoinMeCreateEvent` (placeholders and face rows can be changed the same way), and the draft goes to the proxy as `joinme-preview`, carried by the creator. The proxy renders it with its `joinme.yml` (face, rows, texts, title and sound) and sends it only to the creator, see [`core-velocity.md`](core-velocity.md#preview). The game server then shows `joinme.preview-sent`; problems show `joinme.disabled`, `joinme.unavailable` or `joinme.failed` (`JoinMeTexts.previewed`). No JoinMe is stored, no cooldown starts, nothing is charged.

### Handlers

```java
prismarin.joinMe().ifPresent(joinMe -> joinMe.registerHandler(JoinMeScope.worlds("arena-1", "arena-2"), handler));
```

Scopes: `JoinMeScope.server()` (everything on this server, the default of `registerHandler(handler)`), `groups(...)`, `worlds(...)` and `when(spot -> ...)` for anything else, such as "the creator is in one of my arenas". The best handler is the one with the highest `priority()`, then the most specific scope (`when` 3, `worlds` 2, `groups` 1, `server` 0), then the earliest registration (`JoinMeHandlerRegistry`, tested in `JoinMeHandlerRegistryTest`). A failing scope is skipped. Ids match `[a-z0-9][a-z0-9_.:-]{0,47}`.

### `joinme.yml` on the game server

| Key | Default | Meaning |
| --- | --- | --- |
| `fallback.same-world` | `true` | put players into the creator's world when no handler places them |
| `fallback.position` | `spawn` | `spawn` (world spawn) or `creator` (next to the creator) |
| `arrival.delay-ticks` | `10` | wait after the join, 0 to 200 |
| `arrival.send-back-when-refused` | `true` | back to the previous server when a handler refuses |
| `arrival.message` | `true` | `joinme.arrived` |
| `sub-commands.list`, `sub-commands.cancel`, `sub-commands.preview` | `true` | `false` hides that part everywhere (help, tab completion); `preview` also needs `prismarin.joinme` to show |
| `lobby.navigator-entry` | `true` | the JoinMe entry in the lobby navigator |
| `face.cache-size`, `face.disk-cache`, `face.download-timeout-millis` | `512`, `true`, `3000` | the `prismarin.skinFaces()` cache of this server |

The world fallback is per server, so a multi world server can use `creator` while others use `spawn`. Without a handler, `fallback.same-world: false` here and `join.same-server: false` on the proxy, `/joinme` answers `joinme.nothing-to-join`. `/prismarin reload` reloads this file (the part `joinme`), `/prismarinproxy reload` the proxy's `joinme.yml`; the face cache sizes need a restart.

### Texts

Under `joinme.*` in the PrismarinCore message files: `created`, `cooldown` (`%time%`), `disabled`, `group-blocked`, `game-state`, `vanished`, `refused`, `nothing-to-join`, `not-enough-money`, `cancelled`, `unavailable`, `failed`, `joining`, `join-not-found`, `join-expired`, `join-used-up`, `join-own`, `join-already-there`, `join-other-server`, `join-server-offline`, `join-game-state`, `join-cancelled`, `arrived`, `arrived-party`, `arrival-refused`, `list-header`, `list-entry`, `list-hover`, `list-empty`, `cancel-usage`, `cancel-own`, `cancel-none`, `cancel-done`, `cancel-unknown`, `preview-sent`, `help-*` (also `help-preview`), `state.<state>` and `menu.*` for the lobby. The placeholders are the ones of the broadcast (see `core-velocity.md`). Classes: `joinme/PaperJoinMe`, `JoinMeCommand`, `JoinMeSubCommands`, `JoinMeTexts`, `JoinMeView`, `BackendJoinMeSettings`. Tests: `JoinMeSubCommandsTest`, `BackendJoinMeSettingsTest`, `JoinMeMessagesTest`.

## Cosmetics

Module `cosmetics` in `config.yml` (on by default); it steps aside when UltraCosmetics, ProCosmetics, GadgetsMenu or HMCCosmetics is installed (`compatibility.cosmetics`). `PaperCosmetics` is the `CosmeticService` behind `Prismarin.cosmetics()` and in the `ServicesManager` (API in [`docs/api.md`](../api.md#cosmetics)). With the module off there is no `/cosmetics`, no placeholder, no lobby item, no `cosmetic` reward type, no listener and no task.

Categories are slots, a player wears one cosmetic per slot: `trail` (particles that follow while walking), `aura` (particles around a standing player, also while walking when no trail is worn), `hat` (any item or block or a player head by texture on the head slot), `projectile-trail` (follows the arrows, tridents, snowballs and other projectiles the player shoots), `kill-effect` (plays where the victim fell), `win-effect` (plays through `/cosmetics play` or the API) and `tag` (a title next to the name in chat, the tab list and the name tag, see [Tags](#tags)). Projectile trails and kill effects play by themselves, no game plugin needed (see [Automatic triggers](#automatic-triggers)). Plugins can add slots of their own.

### Where they show

A category is active on a server when it is `enabled` and the server's group in `servers.yml` (or its `server-id`) is in the category's `groups`, or in `active-groups` when the category lists none. `"*"` means every server. The defaults: `active-groups: [lobby]`, the three effect categories `["*"]`, because they only play in the moments that call for them, and `tag` `["*"]`, because a title belongs to the name on every server. A server that is missing from `servers.yml` but runs PrismarinLobby counts as `lobby`. Game plugins switch a category for this server with `enable(slot)`, `disable(slot)` and `reset(slot)` (`ActiveSlots`, tested in `ActiveSlotsTest`); a category that is off in `cosmetics.yml` stays off. Ownership is network wide, so a hat bought in the lobby is also worn on a game server as soon as the game switches hats on, and a kill effect bought in the lobby plays on every game server.

### Automatic triggers

PrismarinCore runs on every Paper server, so most game plugins never have to call the API:

- **Projectile trails.** When a player shoots or throws a projectile (`ProjectileLaunchEvent`, bows, crossbows and throwing alike) whose type is in `triggers.projectile-trail.projectiles` (default `arrow`, `spectral_arrow`, `trident`, `snowball`, `egg`, `ender_pearl`; `fishing_bobber`, `wind_charge`, `splash_potion`, `lingering_potion` and `experience_bottle` can be added), his worn projectile trail follows it every `interval-ticks` until it hits a block, sticks in the ground, is removed, leaves through an unloaded chunk or flew `max-ticks`. At most `max-tracked` projectiles have a trail at once. One task draws all of them and only exists while at least one projectile is tracked (`ProjectileTrails`, tested in `ProjectileTrailsTest`). Trails leave when the shooter quits.
- **Kill effects.** When a player kills another player (`PlayerDeathEvent` with a killer), the killer's kill effect plays where the victim fell. `triggers.kill-effect.mob-kills: true` also plays it for mobs he kills. Self kills, armor stands and effect entities never count. `KillTrigger` decides (tested in `KillTriggerTest`): automatic trigger on, a killer, not himself, not an effect entity, a player victim or mob kills on, the category active here, the killer not vanished and not spectating.
- **Win effects.** There is no common win event in Bukkit, so they play through `/cosmetics play` (below) or `playEffect`.

A game plugin that wants to decide itself, for example only final kills, sets `triggers.kill-effect.auto: false` (or `triggers.projectile-trail.auto: false`) in `cosmetics.yml`, or calls `setAutomatic(CosmeticSlot.KILL_EFFECT, false)` for this server at runtime (`resetAutomatic` goes back to the file) and then plays effects through `playEffect` or `/cosmetics play`. Every trigger also fires the cancellable `CosmeticEffectEvent` with its `Trigger` (`KILL`, `PROJECTILE`, `COMMAND`, `API`), so a plugin can also veto single cases.

### `/cosmetics`

| Command | Effect | Permission |
| --- | --- | --- |
| `/cosmetics` (`/cosmetic`) | opens the menu | `prismarin.command.cosmetics` (`true`) |
| `/cosmetics <category>` | opens one category, for example `/cosmetics hat` | same |
| `/cosmetics hide` | switches the particles of other players off and on (`sub-commands.hide`) | same |
| `/cosmetics give <player> <cosmetic>` | gives a cosmetic (source `STAFF`), also to offline players | `prismarin.command.cosmetics.give` (`op`) |
| `/cosmetics take <player> <cosmetic>` | takes one away and off | `prismarin.command.cosmetics.take` (`op`) |
| `/cosmetics play <player> <category> [<x> <y> <z>\|here]` | plays the effect the player wears in that category, hidden | `prismarin.command.cosmetics.play` (`op`, the console may) |
| `/cosmetics help` | the parts you may use | everyone who sees the command |

`CosmeticSubCommands` decides what is visible (tested in `CosmeticSubCommandsTest` and `PlayArgumentsTest`): a part that is switched off or not permitted is missing from help, tab completion and the menu, typing it shows the help. `play` is a tool for consoles and game plugins, so it is never listed in the help or offered as the first word; once typed by someone with the permission, tab completion offers the players on this server, the effect categories, `here` and `~`. Names of `give` and `take` resolve like every PRISMARIN command (`PlayerService.resolve`), tab completion offers categories, parts, players and cosmetic ids.

`/cosmetics play` takes a player on this server (name or UUID) and an effect category of the catalogue (`kill-effect`, `win-effect` or one of a plugin). Without a spot the effect plays at the player and runs effects follow him; `here` plays where the sender stands (a player or a command block, from the console at the player); `x y z` are coordinates in the player's world, `~` and `~2` count from the player. It plays only what he wears there, with the usual rules (category active on this server, not vanished, viewers who hide others or cannot see him see nothing) and fires `CosmeticEffectEvent` with `COMMAND`. Replies: `cosmetics.played`, `cosmetics.play-none`, `cosmetics.play-offline`, `cosmetics.play-slot`, `cosmetics.usage-play`.

#### Win effects without code

Most minigame plugins can run commands when a game ends or a player wins, usually as console commands in their config or a rewards file. Point them at `/cosmetics play` with that plugin's player placeholder:

```yaml
# The keys differ per plugin, look for "commands", "rewards" or "on win" in its config
win-commands:
  - "cosmetics play {player} win-effect"
  - "cosmetics play %player% win-effect ~ ~3 ~"
final-kill-commands:
  - "cosmetics play {player} kill-effect"
```

Use the form the plugin expects (with or without `/`, with a `console:` prefix and so on) and its own placeholder (`{player}`, `%player%`, `<player>`, `%winner%`). A kill effect through a command plays at the killer, because plugins rarely hand out the victim's position; switch the automatic kill trigger off when the plugin plays kill effects itself. Command blocks can use `here`, for example `cosmetics play Steve win-effect here` on a podium.

### The menu

`CosmeticMenus`, built on `MenuService` and `MenuStyle`. The main menu shows the collection (owned of all, a progress bar), one button per category with stained glass in the category's `pane` colour above and below it (the seven built in categories fill one row), the balance of every currency the catalogue uses, "take everything off", close, back (when opened from the lobby profile) and the viewer setting. A category opens paged, 28 cosmetics per page with as many pages as needed and previous and next arrows, with the category colour on the top and bottom row. Each item shows its name in the rarity colour, the rarity, the description, for tags a preview of the viewer's own chat line with the tag, the state (worn, owned, unlocked with the rank, price in the currency's colour and what is missing, only with a rank, only as a reward) and what a click does. Worn cosmetics glow. Left click puts on, takes off or opens the purchase confirmation (lime buy panes, red cancel panes, the balance); with `equip-after-purchase` a bought cosmetic is put on right away. Right click on a particle cosmetic shows a preview for `preview-seconds` in front of the player, only to him: trails and auras draw where he looks, projectile trails fly along an arc, kill and win effects play in full with their entities (only he sees them) and again after a short pause. Cosmetics with `hidden: true` show up only once owned.

### Particles, visibility and performance

- `ParticleTicker` runs one main thread task every `performance.interval-ticks`, and only while at least one player on this server wears a trail or an aura of an active category or a preview runs. Nothing equipped means no task.
- Per frame it sends at most `performance.max-particles` particles (points times viewers) for all players together. The player who did not get his turn goes first next frame, so a full lobby slows the frames down instead of the server. Projectile trails, kill and win effects share one budget of `max-particles` per tick (`ParticleBudget`); a full tick skips the particles of a frame, not the effect, and the one that waited goes first next tick.
- Particles go only to players within `performance.view-distance` blocks who may see the wearer (`ViewRules`, tested in `ViewRulesTest`): `Player.canSee` covers vanish, the lobby player hider and the silent lobby; viewers with "hide others" on see only their own particles and no effects of others; filters of plugins can hide more. Vanished, invisible, dead and spectating wearers send nothing, vanished and spectating ones play no effects and start no trails.
- `ParticleSpawner` maps `dust` (with colour and size), `dust_color_transition`, `entity_effect`, block particles (`block`, `falling_dust`, `block_marker`, `dust_pillar`, with `variant` as the block) and `item` (with `variant` as the item) and every particle without data. Particles that need other data are reported at start. The shapes are pure functions in `:shared` (`CosmeticShapes`, tested in `CosmeticShapesTest` and `EffectShapesTest`).

### Effects

Kill and win effects (and every effect slot of a plugin) are runs of `PaperEffects`: they start in the tick they are played, get one frame per tick for `duration` ticks and end on their own. `EffectScheduler` in `:shared` (tested in `EffectSchedulerTest`) holds at most `performance.max-effects` runs at once, refuses more, rotates the order every tick, ends a failing run and only has a task while a run is going; an effect of one frame never starts a task. Runs end and clean up when the server or the module stops, their player quits, their world unloads or their effect kind is unregistered; `stopEffects(player)` ends the runs of one player.

`kind` decides what a run does besides its particles:

| Kind | What it does | Parameters |
| --- | --- | --- |
| `particles` (default) | draws the shape, every second tick while it runs | `duration` |
| `lightning` | a visual lightning bolt (`strikeLightningEffect`) where the effect plays, plus the shape | at least 10 ticks |
| `lightning-storm` | `points` bolts within `radius` blocks over the duration | `points` (6), `radius` (5) |
| `squid` | a squid rockets up and pops into the particle burst of the shape | at least 20 ticks |
| `fountain` | `points` items of `variant` (default `cookie`) jump out and fall | `points` (20), `variant` |
| `tombstone` | a block display of `variant` (default `chiseled_stone_bricks`) on a dirt mound rises and sinks back | at least 40 ticks |
| `firework` | `points` (1 to 5) fireworks of type `variant` (`ball`, `ball_large`, `star`, `burst`, `creeper`) burst at once in `colors` | |
| `fireworks` | `points` rockets of random types and two of `colors` each launch within `radius` over the duration | `points` (8), `radius` (3) |
| `totem` | the totem animation of the player (`sendEntityEffect`), on his own screen too, plus the shape | |
| `sheep` | `points` (up to 16) coloured sheep hop around the spot to note block notes, change colour and vanish in a puff | `points` (6), `radius` (2.4) |

The new shapes for effects: `wave` (a ring that grows and starts again every second), `rings` (three rings rising in turn, one colour each), `meteor` (`points` meteors with a tail falling towards the middle, first colour head, second tail), `rain` (confetti or rain falling in a cylinder of `radius`), `swirl` (three arms turning flat on the ground), `ghost` (a small ghost that leaves the body and floats up, second colour for the eyes) and `none` (only the kind). For auras: `crown` (spikes in the first colour over the head), `gyro` (two tilted rings orbiting the body) and `rain-cloud` (a cloud in the first colour over the head with drops in the second). Effects played without a spot (`playEffect(player, slot)`, `/cosmetics play` without coordinates) follow the player while they run, effects at a spot stay there.

Effects never change the game:

- Entities of effects (squids, sheep, items, fireworks, block displays, lightning) are spawned invisible for everyone (`setVisibleByDefault(false)`) and shown only to the players who may see the effect, not persistent, invulnerable, silent (the kind plays its own sounds to the viewers), mobs without AI (`setAware(false)`), not collidable and unable to pick anything up. They carry the PDC key `prismarincore:cosmetic-effect`, sit in `EffectEntityRegistry` (tested in `EffectEntityRegistryTest`, at most `performance.max-effect-entities` at once) and are removed when their run ends, their chunk unloads or the server stops; one that is ever loaded from a chunk again is removed at once.
- `EffectEntities` cancels for them: all damage to them (but void and `/kill`) and all damage they deal (so real fireworks hurt and push nobody), burning, being targeted by mobs and targeting, block changes (sheep eating grass), trampling farmland and pressure plates, vibrations for sculk sensors (also of the lightning), pickups by players, mobs and hoppers, merging items, dropping items, shearing, leashing, right clicks, vehicles and portals. A death drops nothing. A spawn that another plugin or the lobby protection cancelled is allowed again for them.
- Game plugins that count mobs or entities skip them with `CosmeticApi.effectEntity(uuid)` or `cosmetics.effectEntity(uuid)`, or by the PDC key.
- Lightning is visual only and starts in the air block at the victim's feet, so it never hits a lightning rod or copper; where that block is not free a particle bolt with thunder is drawn instead.

### Hats

`HatService` puts the hat on the head slot when the category is active and remembers the real helmet, also inside the hat item (`cosmetic-real-helmet`), so a crash cannot lose it. The real helmet comes back when the hat is taken off, the player leaves or the server stops; a hat left over after a crash is replaced by the stored helmet on the next join. The hat cannot be clicked, moved, swapped, dropped or placed and is never dropped on death (the real helmet is). When a game plugin or `/hat` puts something else on the head, that wins and the stored helmet goes into the inventory. Damageable hat items are unbreakable.

Hats never change the game (`HatSafety`, tested in `HatSafetyTest`): every hat item gets a single zero armor modifier, which replaces all default attribute modifiers of the item (armor, toughness, knockback resistance), the attribute lines are hidden and enchantments removed. `turtle_helmet` is refused because it gives water breathing; `carved_pumpkin` is worn as `jack_o_lantern` because it blurs the screen and calms endermen; golden armor is worn as a neutral item with the golden helmet's model and equipment look, so piglins do not turn friendly. `zombie_head`, `skeleton_skull`, `creeper_head` and `piglin_head` are reported at start, they make those mobs notice the wearer later; the default catalogue uses none of them. The dragon head's jaw moves while the wearer walks, it plays no sound when worn.

### Tags

A tag is a short title next to the name, for example `[Pro]`, in chat, in the tab list and in the name tag above the head. Tags are the category `tag`, so buying with the network's currencies, unlocking by permission, rewards, `/cosmetics give` or the API, rarities, the menu, network wide ownership and the events are the same as for every other cosmetic. A player wears one tag at a time.

```yaml
tags:
  position: after-name
  chat: true
  tablist: true
categories:
  tag:
    enabled: true
    groups: ["*"]
cosmetics:
  pro-tag:
    category: tag
    rarity: rare
    icon: diamond_sword
    name:
      en: Pro
      de: Profi
    price: 3000
    currency: coins
    text:
      en: "<dark_gray>[</dark_gray><color:#22D3EE>Pro</color><dark_gray>]</dark_gray>"
      de: "<dark_gray>[</dark_gray><color:#22D3EE>Profi</color><dark_gray>]</dark_gray>"
  builder-tag:
    category: tag
    permission: network.builder
    text: "&8[&#2DD4BFBuilder&8]"
```

- `text` is the tag itself: MiniMessage, `&` codes and hex like every text, one text or one text per language (every viewer reads it in his own language), on one line. A tag without text, with colours but no visible text or with a line break is reported and skipped.
- `tags.position` is `before-rank` (`[Pro] Admin Leon`), `after-rank` (`Admin [Pro] Leon`, behind the rank and its separator) or `after-name` (`Admin Leon [Pro]`). `after-name` is the default: rank and name stay together at the start of every line, so staff are recognised at a glance, a tag is never mistaken for a rank, names in the tab list stay aligned under their rank, and clan tags sit there by default too. An unknown value is reported and the default is used.
- `tags.chat` puts the tag into PRISMARIN's chat line through a `ChatDecorator` (`prefix`, `afterRank` or `suffix`). The decorator also fills `%tag%`, so `chat.line` of the message files can place the tag itself; set `tags.chat: false` then. `tags.tablist` puts it into the tab list through a `TablistContributor`; Minecraft uses one scoreboard team for the tab list and the name tag, so the tag shows above the head as well. Neither touches the rank system, and the tab list follows a tag change within half a second instead of the next full refresh.
- With the chat or the tab list module off, or with another chat or tab plugin (TAB, a chat formatter), put `%prismarin_tag%` into its format: the tag as everyone sees it, empty without tag (see the placeholders below). `%rel_prismarin_tag%` is the same per viewer.
- Tags show on every server by default (`categories.tag.groups: ["*"]`), `categories.tag.enabled: false` switches them off on the whole network, and a game plugin hides them for a round with `disable(CosmeticSlot.TAG)`. The viewer setting "hide others" and view filters are about particles and leave tags alone.
- **Nicks.** While a player is nicked his tag is hidden from everyone who must not see through the nick, because a rare tag would give him away. Only he and players with `prismarin.nick.realname` still see it, the same rule as for the real name; the console, `%prismarin_tag%` and `%prismarin_cosmetic_tag%` show none. The menu tells a nicked player that his tag is hidden. After unnicking it shows again.
- The menu has no right click preview for tags; instead every tag item shows the viewer's own chat line (`chat.line` with his rank, name and the sample message `cosmetics.menu.tag-message`) with the tag at the configured position.
- `TagDisplay` keeps the shown tag of every player on this server, updated on the main thread whenever his cosmetics, the catalogue or the category change, and renders each tag once per language. The async chat thread, the tab list and PlaceholderAPI only read this memory; whether a viewer may see through a nick comes from the permission snapshot. Tested in `TagDisplayTest`, `TagPositionTest` and `CosmeticSettingsTest`.

The default tags share one look: dark gray brackets, gray text for common, teal (`#2DD4BF`) for uncommon, cyan (`#22D3EE`) for rare, a cyan `●` with light cyan text for epic, a cyan `◆` on both sides for legendary and gold (`#FBBF24`) for VIP. They are listed in the default catalogue below; `veteran-tag` is a reward (`custom: {cosmetic: veteran-tag}`), `vip-tag`, `creator-tag` and `team-tag` come with `prismarin.cosmetics.vip`, `prismarin.cosmetics.creator` and `prismarin.cosmetics.team`.

### `cosmetics.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and the cosmetic is skipped or the default is used. Keep it the same on every server. `/prismarin reload` reloads it (the part `cosmetics`) and refreshes every player.

| Key | Default | Meaning |
| --- | --- | --- |
| `active-groups` | `[lobby]` | groups or server ids where categories without own `groups` show |
| `equip-after-purchase` | `true` | put a bought cosmetic on right away |
| `preview-seconds` | `5` | 0 to 30, 0 turns the preview off |
| `sub-commands.hide` | `true` | `false` removes `/cosmetics hide` and the menu button |
| `lobby.profile-entry` | `false` | extra entry in the lobby profile menu (the hotbar item is the default way) |
| `performance.interval-ticks` | `3` | 1 to 20 |
| `performance.max-particles` | `1500` | 50 to 20000 per frame of trails and auras, and per tick of projectile trails and effects |
| `performance.view-distance` | `24` | 4 to 96 blocks |
| `performance.max-effects` | `32` | 1 to 500 effects running at once |
| `performance.max-effect-entities` | `120` | 0 to 2000 effect entities at once |
| `triggers.projectile-trail.auto` | `true` | trails follow projectiles by themselves |
| `triggers.projectile-trail.projectiles` | `[arrow, spectral_arrow, trident, snowball, egg, ender_pearl]` | entity types that get the trail |
| `triggers.projectile-trail.interval-ticks` | `1` | 1 to 10 |
| `triggers.projectile-trail.max-ticks` | `160` | 20 to 1200 ticks of flight |
| `triggers.projectile-trail.max-tracked` | `200` | 1 to 2000 projectiles at once |
| `triggers.kill-effect.auto` | `true` | kill effects play by themselves on player kills |
| `triggers.kill-effect.mob-kills` | `false` | also on mob kills |
| `tags.position` | `after-name` | `before-rank`, `after-rank` or `after-name`, see [Tags](#tags) |
| `tags.chat` | `true` | the tag in PRISMARIN's chat line; `%tag%` in `chat.line` works either way |
| `tags.tablist` | `true` | the tag in the tab list and the name tag |
| `rarities.<id>` | `common`, `uncommon`, `rare`, `epic`, `legendary` | `name` (text, message key or per language), `color` (`#RRGGBB`), `order` |
| `categories.<slot>` | the seven built in slots | `enabled`, `name`, `icon`, `pane` (glass colour in the menu), `order`, `groups` |
| `catalogue-version` | `3` | how far the default catalogue was added to this file, see below |
| `cosmetics.<id>` | 100 cosmetics, see below | `category`, `name`, `description`, `rarity`, `icon`, `price`, `currency` (default `coins`), `permission`, `hidden`, `order`, for hats `item` or `texture` (texture value, URL or hash), for tags `text` (one text or one per language), for particles `effect.particle`, `shape`, `colors`, `size`, `count`, `spread`, `speed`, `radius`, `height`, `points`, `spin`, `sound`, `kind`, `duration` (0 to 200 ticks), `variant` |

A price in a currency that is not in `economy.currencies` is reported and the cosmetic is not for sale. Without a price a cosmetic comes from its permission, rewards (`custom: {cosmetic: <id>}` in `daily-rewards.yml` or the proxy's `votes.yml`), `/cosmetics give` or plugins.

**New default cosmetics in existing files.** The default catalogue is versioned: version 2 brought the second set of auras, hats, arrow trails, kill and win effects, version 3 the 19 tags. A file without `cosmetics` gets the whole catalogue and `catalogue-version: 3`. A file that has `cosmetics` but no `catalogue-version` was written by PRISMARIN 1.0 and counts as version 1. On start every cosmetic of a newer version whose id is not in the file yet is added (ids the operator already uses for something else are left as they are), then `catalogue-version` is raised to 3. Cosmetics an operator removed are not brought back, cosmetics he changed are not touched, and a cosmetic he removes after an upgrade stays removed, because each version is only added once. A higher `catalogue-version` than this build knows is left alone. `categories.tag` and the `tags` section are added like every other missing key, a `categories.tag` the operator already has (for example `enabled: false`) stays as it is. Tested in `CosmeticSettingsTest`.

Default catalogue:

| Category | Cosmetics |
| --- | --- |
| trail | `flame-trail` (common, 500 coins), `heart-trail` (uncommon, 1000 coins), `note-trail` (uncommon, 1000 coins), `rainbow-trail` (rare, 2500 coins, six dust colours), `soul-trail` (rare, 25 gems), `cherry-trail` (epic, 4000 coins), `streak-flame` (epic, reward of the 30 day login streak) |
| aura | `ring-aura` (common, 750 coins), `snow-cloud` (uncommon, 1500 coins), `frost-halo` (uncommon, 1600 coins), `light-spiral` (rare, 3000 coins), `heart-circle` (rare, 2200 coins), `rain-cloud` (rare, 25 gems), `spark-orbit` (epic, 40 gems), `ender-rings` (epic, 4500 coins), `flame-crown` (epic, 45 gems), `angel-wings` (legendary, 80 gems), `ember-wings` (legendary, 80 gems), `vip-halo` (epic, `prismarin.cosmetics.vip`), `team-wings` (legendary, `prismarin.cosmetics.team`) |
| hat | `pumpkin-head` (common, 600 coins), `melon-head` (common, 600 coins), `glowstone-head` (common, 700 coins), `astronaut` (uncommon, 1500 coins), `sea-lantern` (uncommon, 1200 coins), `slime-head` (uncommon, 1400 coins), `honey-head` (uncommon, 1400 coins), `tnt-head` (rare, 3000 coins), `birthday-cake` (rare, 20 gems), `ice-cube` (rare, 2000 coins), `tinted-visor` (rare, 15 gems), `jukebox-head` (rare, 2500 coins), `soul-lantern` (rare, reward only), `germany-fan` (epic, 30 gems, a head by texture value), `amethyst-crown` (epic, 5000 coins), `wither-skull` (epic, 40 gems), `blossom-crown` (epic, reward only), `dragon-head` (legendary, 90 gems), `vip-crown` (legendary, `prismarin.cosmetics.vip`), `team-beacon` (legendary, `prismarin.cosmetics.team`) |
| projectile-trail | `smoke-arrows` (common, 500 coins), `drip-arrows` (common, 500 coins), `flame-arrows` (common, 600 coins), `snow-arrows` (common, 600 coins), `crit-arrows` (uncommon, 900 coins), `heart-arrows` (uncommon, 1000 coins), `note-arrows` (uncommon, 1000 coins), `spark-arrows` (uncommon, 1200 coins), `ender-arrows` (uncommon, 1200 coins), `glyph-arrows` (rare, 2000 coins), `rainbow-arrows` (rare, 2500 coins), `soul-arrows` (rare, 20 gems), `cherry-arrows` (epic, 3500 coins), `totem-arrows` (epic, 30 gems), `comet-arrows` (legendary, 60 gems, a spinning ring) |
| kill-effect | `rainbow-ring` (common, 800 coins, `wave`), `explosion-kill` (uncommon, 1000 coins, particles and sound only), `blood-burst` (uncommon, 1200 coins, redstone block particles), `soul-rise` (uncommon, 1500 coins), `heart-burst` (uncommon, 1500 coins), `ice-shatter` (rare, 2200 coins, packed ice particles), `flame-pillar` (rare, 2500 coins), `ghost-rise` (rare, 2800 coins, `ghost`), `cookie-fountain` (rare, 3000 coins, `fountain`), `firework-kill` (rare, 20 gems), `lightning-kill` (rare, 25 gems, `lightning`), `tombstone` (epic, 4000 coins, `tombstone`), `firework-star` (epic, 30 gems, `firework` star), `squid-launch` (epic, 35 gems, `squid`), `gold-fountain` (legendary, 60 gems, `fountain` of gold ingots), `firework-creeper` (legendary, 50 gems, `firework` creeper) |
| win-effect | `winner-halo` (uncommon, 2500 coins, follows the winner), `confetti-rain` (rare, 4500 coins, `rain`), `totem-pop` (rare, 30 gems, `totem`), `rainbow-rings` (epic, 6000 coins, `rings`), `golden-pillar` (epic, 50 gems), `dragon-breath` (epic, 50 gems, `swirl`), `sheep-disco` (epic, 60 gems, `sheep`), `fireworks-show` (legendary, 100 gems, `fireworks`, ten rockets), `meteor-shower` (legendary, 90 gems, `meteor`), `lightning-storm` (legendary, 80 gems, `lightning-storm`) |
| tag | `gg-tag` (common, 500 coins), `explorer-tag` (common, 600 coins), `night-owl-tag` (common, 600 coins), `miner-tag` (common, 700 coins), `crafter-tag` (common, 800 coins), `strategist-tag` (uncommon, 1200 coins), `archer-tag` (uncommon, 1200 coins), `speedrunner-tag` (uncommon, 1500 coins), `collector-tag` (uncommon, 1500 coins), `tinkerer-tag` (rare, 2000 coins), `lucky-tag` (rare, 2500 coins), `pro-tag` (rare, 3000 coins), `champion-tag` (epic, 4500 coins), `dragon-slayer-tag` (epic, 5000 coins), `veteran-tag` (epic, reward only), `vip-tag` (epic, `prismarin.cosmetics.vip`), `creator-tag` (epic, `prismarin.cosmetics.creator`), `legend-tag` (legendary, 10000 coins), `team-tag` (legendary, `prismarin.cosmetics.team`) |

### Purchases

`CosmeticActions` in `:shared` (tested in `CosmeticActionsTest`): the main thread fires `CosmeticPurchaseEvent` after checking that the player does not own the cosmetic (also not through a permission), then `EconomyService.withdraw` takes the price atomically, then one `DocumentStore.update` stores the cosmetic. When the storage fails, or another server stored it first, the money is paid back and the player reads `failed` or `already-owned`. Twelve parallel purchases of the same cosmetic pay exactly once in the test.

### PlaceholderAPI

| Placeholder | Value |
| --- | --- |
| `%prismarin_cosmetics_owned%`, `_total`, `_percent` | owned cosmetics of enabled categories (with permission ones), all that are not hidden plus the hidden ones the player owns, the share; the same numbers as the menu |
| `%prismarin_cosmetics_hidden%` | `true` when the player hides the particles of others |
| `%prismarin_cosmetic_<slot>%` | name of the worn cosmetic of that slot, for example `%prismarin_cosmetic_aura%` or `%prismarin_cosmetic_kill-effect%`; empty when none |
| `%prismarin_cosmetic_<slot>_id%`, `_rarity` | its id and its rarity name; for `tag` all three stay empty while the player is nicked |
| `%prismarin_tag%` | the tag the player wears, with `§` colours, as everyone sees it: empty without tag, while he is nicked, where the category is not active and with the cosmetics module off |
| `%rel_prismarin_tag%` | the same for one viewer: a nicked player's tag only for himself and holders of `prismarin.nick.realname` |

Resolved by `CosmeticPlaceholders` from the cache (tested in `CosmeticPlaceholdersTest`).

### Texts

Under `cosmetics.*` in the PrismarinCore message files: `category.<slot>` (`category.tag` is "Titel" and "Tags"), `rarity.<id>`, `price.<currency>` and `wallet.<currency>` (with `.currency` as fallback, so a new currency still shows), `hat-lore`, the results `purchased`, `already-owned`, `not-enough-money` (`%missing%`), `not-for-sale`, `locked-rank`, `locked-reward`, `equipped`, `equipped-elsewhere`, `already-equipped`, `unequipped`, `unequipped-all`, `nothing-equipped`, `nothing-equipped-all`, `not-owned`, `category-off`, `cancelled`, `failed`, `unknown`, `preview`, `hide-on`, `hide-off`, `unlocked`, `unlocked-owned`, `given`, `given-already`, `taken`, `taken-none`, `usage-give`, `usage-take`, `usage-play`, `played` (`%cosmetic%`, `%player%`), `play-none` (`%player%`, `%category%`), `play-offline`, `play-slot` (`%category%`, `%categories%`), `help-*` and `menu.*` (for tags `menu.tag-preview` above the preview line, `menu.tag-message` the sample message in it, `menu.tag-nicked` for nicked players). `%cosmetic%` is the name in the rarity colour, `%price%` the price in the currency's colour. The names and descriptions of the default cosmetics stand in `cosmetics.yml`, in English and German. `reward.cosmetic` names a cosmetic in reward summaries, `lobby.item.cosmetics.*` is the lobby hotbar item. `CosmeticMessages` maps every result to its text (tested with every status in `CosmeticMessagesTest`).

Classes: `cosmetics/PaperCosmetics`, `CosmeticSettings`, `CosmeticMenus`, `CosmeticsCommand`, `CosmeticSubCommands`, `PlayArguments`, `CosmeticMessages`, `CosmeticTexts`, `CosmeticLayout`, `CosmeticPlaceholders`, `CosmeticReward`, `CosmeticTags`, `TagDisplay`, `TagPosition`, `ParticleTicker`, `ParticleSpawner`, `HatService`, `AutoTriggers`, `PaperEffects`, `EffectRun`, `BuiltInEffects`, `EffectEntities`; in `:shared` `CosmeticCatalog`, `CosmeticCategory`, `CosmeticLedger`, `CosmeticActions`, `CosmeticShapes`, `ActiveSlots`, `ViewRules`, `HatTextures`, `HatSafety`, `EffectScheduler`, `ProjectileTrails`, `ParticleBudget`, `TickClock`, `KillTrigger`, `EffectEntityRegistry`. Tests: `CosmeticSettingsTest`, `CosmeticSubCommandsTest`, `PlayArgumentsTest`, `CosmeticPlaceholdersTest`, `CosmeticRewardTest`, `CosmeticMessagesTest`, `CosmeticLayoutTest`, `TagDisplayTest`, `TagPositionTest` and the shared tests (`EffectSchedulerTest`, `ProjectileTrailsTest`, `KillTriggerTest`, `EffectEntityRegistryTest`, `HatSafetyTest`, `EffectShapesTest` among them).

## Teleport basics

Package `net.prismarin.core.travel` holds what homes, warps and spawn share: where a teleport is allowed, warmup, cooldown, cost, the safe arrival check and teleports to another server. A feature describes one teleport as a `TravelRequest` (kind `HOME`, `WARP` or `SPAWN`, name, destination, `TravelSettings`, `PlaceRules`, bypass permission) and hands it to `TravelService.request(player, request)` on the main thread. The destination is either an exact `NetworkLocation` (server, world, position, rotation) or the spawn of a server or group. The travel basics (`TravelService`, `Warmups`, `TravelArrivals`) start when any module of `CoreModules.TRAVEL` is on (`ModuleState.travelEnabled()`), today `homes`, `warps` and `spawn`.

### The order of a teleport

1. `TeleportStartEvent` fires on the main thread of the server the player stands on. A listener can cancel it, the player then gets no message from PRISMARIN.
2. The `use` rules of the feature: the place the player stands on (server, group, world) must be allowed, otherwise `teleport.blocked-here`. The bypass permission of the feature skips this.
3. The cooldown of this kind (`teleport.cooldown` with the time left). `prismarin.teleport.bypass-cooldown` skips it.
4. The cost: with a cost above 0 the player needs the amount before the warmup starts (`teleport.not-enough-money` with `%amount%`, `%missing%`, `%currency%`). He pays only after the arrival (`teleport.paid`), so a cancelled or failed teleport costs nothing. With the economy system off or a currency that does not exist, costs are ignored and the console gets one note per file at the start. `prismarin.teleport.free` (default `op`) skips the cost: such a player is neither checked nor charged. Only when all of this passed, a pending teleport of the player to another server (see below) is removed, so a new request replaces an older one, while a refused request leaves the older one alone. When the older one waits in the queue of its target, the player also leaves that queue (`QueueService.leave`) so that the queue does not move him there later, but only once the new teleport really starts: at the end of the warmup, after the money and the `use` rules were checked again (step 5). A warmup that is cancelled, ends without the money or in a place the rules block keeps his place in that queue; when the queue sends him meanwhile, he only joins that server, because the older pending teleport is already gone. A new request through the same queue keeps his place and the older pending teleport until the new one is written after its warmup.
5. The warmup with a countdown in the action bar. Moving to another block (looking around is fine), also when another plugin or command teleports the player, or taking damage cancels it when `cancel-on-move` and `cancel-on-damage` say so; leaving the server cancels it silently. A new teleport replaces a running warmup. `prismarin.teleport.instant` skips the warmup. At the end of the warmup the balance is checked once more, so spending the money during the warmup stops the teleport with `teleport.not-enough-money`, and the `use` rules of step 2 are checked again for the place he stands on then, so a portal into a blocked world during a warmup without `cancel-on-move` stops it with `teleport.blocked-here`.
6. The teleport itself.

From the end of the warmup until the teleport is over (he stands at the target, the teleport failed, the proxy answered a teleport to another server, or he left the server), further requests of the player are ignored without a message, so a double click in a menu or a repeated command in the same moment teleports and charges him only once. This lasts 30 seconds at most. When a step of the teleport throws an exception (for example the spawn of another plugin's `LobbySpawnProvider` or a world that was unloaded right then), the player gets `teleport.failed`, the console the error, and his next request works again. When another plugin refuses the teleport, for example WorldGuard at a closed region, he gets `teleport.refused`, pays nothing and starts no cooldown.

On the same server the chunks around the target are loaded off the main thread, then the target is checked. A spot is safe when the player has room for his whole body (no solid blocks, no lava, fire, magma, cactus, campfires or powder snow at feet and head), and ground at most 3 blocks below the feet: not the void, and no lava or fire between the feet and the ground. Players who may fly or are in creative or spectator mode at that moment may drop any height. The body is 0.6 blocks wide and 1.8 blocks tall, and every block column it reaches counts with the real collision shape of its blocks: a ladder, an open door or an open trapdoor beside the body is no obstacle, a fence reaching up into it from below is one, and lava, fire and the like at the height of the body in any of these columns make the spot unsafe. The ground is the highest block below any part of the body, so a player sneaking over the edge of a block stands on that block. Lava or fire on the way down counts in every column, magma only when it carries him: of the blocks he stands on, the one nearest to his feet, also through a carpet or snow layer on top of it, as in Minecraft; when two are equally near, the spot is unsafe if either of them is magma. A spot on a block edge or corner is therefore only safe when the player really fits there, and a spot where a player stood upright when it was set usually stays where it is. It is moved when lava, fire, magma, a campfire (also an unlit one) or powder snow is at the body, when he stood more than 3 blocks above the ground and cannot fly now, or when he stood on blocks without a collision box such as scaffolding. A spot that only had room for a lower body (sneaking under a low ceiling, crawling, swimming) is moved. When the exact spot is not safe, the nearest safe spot within 3 blocks is taken. When there is none, nothing happens and the player gets `teleport.unsafe` with a clickable `teleport.unsafe-anyway`, which runs the same command again with the hidden flag `--unsafe` and skips the check. A world that is gone gives `teleport.world-missing`; the home or warp stays.

### Teleports to another server

A destination on another server needs shared storage (`storage.mode` `MYSQL`, `MARIADB` or `MONGO` in `config.yml`) and the PRISMARIN proxy. With `LOCAL` or `SQLITE` every server keeps its own storage, so the target server never sees the pending teleport. After the warmup the source server writes a pending teleport for the player into the storage (collection `pending-teleports`) and sends him through the queue of the proxy, exactly like `/play`: the queue, full servers, maintenance and the bypass permissions apply. When he left the server while the pending teleport was written, he is not sent and the pending teleport is removed. `teleport.connecting` names the server. When the proxy answers that the server is unknown, the player gets `teleport.unknown-server`; when no server of the target can take him right now (offline or full), he gets `teleport.server-unavailable` ("not reachable or full right now"); when it is under maintenance, the proxy tells him the reason and the end and nothing else is sent; any other refusal, such as the player being offline on the proxy, gives `teleport.failed`. In each case the pending teleport is removed. The request to the proxy travels through the player himself. When he leaves the server before the answer arrives, the server keeps the pending teleport as it is: the proxy answers as soon as it handles the request, long before a connect it starts there takes the player off this server, so the answer was most likely lost because he left for another reason. With shared storage on the proxy (see below) the proxy itself extends the pending teleport through that target to 10 minutes when it queues him and removes it when it refuses him, so the pending teleport matches the answer the server never got; if the request never reached the proxy, the pending teleport simply runs out after its 60 seconds. While he waits in the queue it stays valid for 10 minutes, otherwise for 60 seconds. When the queue sent him but the server refused him (for example because it filled up in the meantime) and the queue keeps his place for another try (`queue.send-failed`), the proxy sets it to 10 minutes from then itself, so a later try still brings him to the destination and charges him there (one that already ran out while he waited stays expired and is dropped on arrival); like the removal below this needs shared storage on the proxy as well. A sent player who is not kept in a queue (the queue is off for that server or he bypasses it, and the connect failed) keeps the 60 seconds, so a later unrelated join of that server does not teleport him. When he leaves that queue (`/queue leave`, another queue, `reconnect-grace-seconds` ran out after a disconnect, the send failed for good), the proxy removes the pending teleport from the storage itself, so a later send through that queue does not teleport him any more, also when nobody is online any more on the server that wrote it. For this the proxy needs `MYSQL`, `MARIADB` or `MONGO` in its own `config.yml`, pointing to the same storage as the backends (see [`core-velocity.md`](core-velocity.md#leaving)). The relayed `QueueLeftEvent` also lets the server he stands on and the server that wrote it remove it, but a backend only gets that event while at least one player is online there. The backend stores the write time (`written`) with every pending teleport. The server that wrote it, when he is no longer on it, only removes a pending teleport written at or before its own write, so one that another server wrote for him since (after a reconnect through another proxy, for example) stays. A relayed `DISCONNECTED` about a player who is online on that server is ignored there for his own pending teleport, because it comes from a proxy he left and his pending teleport belongs to his new session; the party members who leave the queue with him lose theirs there as for every other reason. The proxy uses the write time the same way. Leaving another queue does not touch it. Without the queue module a refused connect is answered at once and removes it too.

When the player joins the target server, `TravelArrivals` takes the pending teleport off the main thread (only the target server takes it, and only once), checks his balance once more (not for a teleport without cost or with `prismarin.teleport.free`: when the money is gone, he stays where he joined, gets `teleport.not-enough-money` and pays nothing), loads the chunks, checks the spot and teleports him half a second after the join. For a spawn teleport (`target` in `spawn.yml`) the spot is the spawn of the server he lands on, see [Where `/spawn` leads](#where-spawn-leads), and it is checked the same way. A command with `--unsafe` skips the check on arrival as well. On arrival a home or warp that is not safe and has no safe spot nearby sends him to the world spawn of that world instead: the middle of the spawn block, or the nearest safe spot within 3 blocks of it, or the middle of the block anyway when there is none. He gets only `teleport.spawn-fallback`, no arrival text, does not pay for such a teleport, and the cooldown still starts. A spawn without a safe spot nearby is kept: he lands exactly on that spawn, because staff chose it and the world spawn of a lobby or void world can be far away or over the void. In every other case (a safe spot, `--unsafe` or a kept spawn) he gets the arrival text, the cooldown starts and the cost is charged on the target server, as stored with the pending teleport. The arrival text names what he chose: the display name of a warp, and for staff at the home of another player the owner (`teleport.arrived.home-other`). Without a pending teleport only the join options of the spawn module apply, see [Join, first join and respawn](#join-first-join-and-respawn).

### Rule lists

Homes, warps and the spawn have a `use` list (where a player may stand to start the teleport) and homes also a `set` list (where `/sethome` works). The `use` list of the spawn blocks `group:game` by default, see [Spawn](#spawn). A warp can have its own `use` list, see [Warps](#warps). Each list has a `mode` and a `list` of places:

| Entry | Means |
| --- | --- |
| `lobby-1` | the server `lobby-1` |
| `group:survival` | every server of the group `survival` |
| `survival-1/world_nether` | only the world `world_nether` on `survival-1` |
| `group:survival/world` | the world `world` on every server of the group `survival` |
| `*/world_nether` | the world `world_nether` on every server |
| `*` | everywhere |

Server names are the keys of `servers.yml`, groups come from `servers.<name>.group` in `servers.yml`, which the admin sets. Case does not matter. `mode: blacklist` allows everywhere except the listed places (an empty blacklist allows everywhere, the default), `mode: whitelist` allows only the listed places (an empty whitelist allows nowhere). An entry that cannot be read (`a/b/c`, `group:` without a name, `/world` without a server) is logged and left out, the rest of the list still counts. An unknown mode is logged and read as `blacklist`.

Example: homes only in the survival worlds, not in the nether:

```yaml
rules:
  use:
    mode: blacklist
    list:
    - group:lobby
  set:
    mode: whitelist
    list:
    - group:survival/world
    - group:survival/world_the_end
```

### Shared settings

Each feature file (for example `homes.yml`) has a `teleport` section:

| Key | Default | Meaning |
| --- | --- | --- |
| `warmup-seconds` | `3` | 0 to 300, `0` teleports right away |
| `cooldown-seconds` | `0` | 0 to 86400 per player and kind, kept in memory on each server; `0` turns it off |
| `cancel-on-move` | `true` | moving to another block cancels the warmup |
| `cancel-on-damage` | `true` | damage cancels the warmup |
| `cost.amount` | `0` | 0 to 1000000000, charged after the arrival |
| `cost.currency` | the primary currency | any currency id of `economy.currencies` in `config.yml` (`coins`, `gems` or your own) |

### Permissions and texts

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.teleport.instant` | `op` | no warmup |
| `prismarin.teleport.bypass-cooldown` | `op` | no cooldown |
| `prismarin.teleport.free` | `op` | no cost, neither checked nor charged |

Texts under `teleport` in `messages_de.yml` and `messages_en.yml`: `warmup` and `warmup-still` (action bar, `%seconds%`), `cancelled-move`, `cancelled-damage`, `cooldown` (`%time%`), `not-enough-money` (`%amount%`, `%missing%`, `%currency%`), `blocked-here`, `world-missing` (`%world%`), `unsafe`, `unsafe-anyway`, `unsafe-hover`, `spawn-fallback`, `connecting`, `unknown-server`, `server-unavailable` (each `%server%`), `failed`, `paid` (`%amount%`, `%currency%`) and `arrived.home`, `arrived.warp` (`%name%`), `arrived.home-other` (`%name%`, `%player%`) and `arrived.spawn`. The clickable `teleport.unsafe-anyway` runs the command with its namespace (`/prismarincore:home`, `/prismarincore:warp`, `/prismarincore:spawn`), so another plugin with the same command name cannot catch the click. The chat prompt of the menus (rename, warp fields) uses `menu.prompt.cancel-word`, `menu.prompt.cancelled` and `menu.prompt.timeout`; the player can always also type `cancel`, and the prompt ends after 30 seconds. The answer is taken at the lowest priority from the modern chat event and, when other plugins listen to it, from the older `AsyncPlayerChatEvent`, exactly once, and both events are cancelled, so chat plugins do not send it on. A proxy chat history that records messages before the server sees them still keeps it.

### API

`TeleportStartEvent` (cancellable) fires on the main thread of the source server before the rules are checked. `TeleportedEvent` (record) fires on the main thread of the server the player arrived on, after the teleport, with `switchedServer()` for teleports across servers. Both live in `net.prismarin.api.teleport`, see [`api.md`](../api.md#homes-and-teleports).

Classes: `travel/TravelService` (the flow, tested with mocked Paper objects in `TravelServiceTest`: one teleport and one charge for two requests in the same tick, every end of a teleport letting the next one start, a teleport another plugin refused costing nothing, a spawn provider or teleport that throws letting the next one start, leaving the old queue only when the new teleport starts (not after a warmup that does not end or ends in a blocked place, still when a second warmup replaced the first), a player who left before the send, the rules after the warmup, a place that ran out on a proxy he left removing only the pending teleport this server wrote, the members of a leader whose place ran out losing theirs on the server they are on), `Flights` (the teleport of each player that left its warmup, for 2 minutes at most, `FlightsTest`), `Warmups` (listener, action bar), `TravelArrivals` (join listener), `BukkitBlockProbe`; pure and tested: `PlaceRules` (`PlaceRulesTest`), `TravelSettings` and `TravelYaml` (through `HomeSettingsTest`, `WarpSettingsTest` and `SpawnSettingsTest`), `Cooldowns` (`CooldownsTest`), `SafeSpots` (`SafeSpotsTest`, also thin blocks, an edge and magma with a probe that knows collision boxes), `TravelRequest`, the queue answers and which arrival keeps its spot without a safe one nearby (`TravelRequestTest`), `PendingTeleport` and `PendingTeleports` on a real file storage (`PendingTeleportsTest`, also the `--unsafe` flag and a pending teleport the proxy kept valid; `StaleQueueLeftTest`: the write time is stored and kept by an extension, a cutoff spares a newer pending teleport, a relayed `DISCONNECTED` for a player on this server is ignored for him but not for the members leaving with him, a server he is not on removes only what it wrote), the rule which queue cancels or keeps a pending teleport in `:shared` `queue/QueuedTeleports` (`QueuedTeleportsTest`, also used by the proxy), `PendingWrites` (what the source server wrote, `PendingWritesTest`), `ArrivalText` (`TravelRequestTest`); `gui/ChatPrompt` (`ChatPromptTest`) with `PromptAnswers` (`PromptAnswersTest`).

## Homes

Module `homes` in `config.yml`, on by default. Players save places with `/sethome` and return with `/home` or the menu of `/homes`, also on other servers of the network. With EssentialsX, CMI, HuskHomes, zEssentials or AdvancedTeleport installed the module steps aside (`compatibility.homes: keep` keeps it on). Homes are stored per player in the PRISMARIN storage (collection `homes`). Homes on other servers need shared storage (`storage.mode` `MYSQL`, `MARIADB` or `MONGO`) and the PRISMARIN proxy, see [Teleports to another server](#teleports-to-another-server); with `LOCAL` or `SQLITE` every server keeps its own storage and only knows its own homes.

### Behaviour

- Names are `a` to `z`, `0` to `9`, `_` and `-`, at most 24 characters and starting with a letter or digit, case does not matter (`Base` and `base` are the same home). `/sethome` without a name uses `home`.
- `/sethome <name>` with a name that exists moves that home to the current position and says so (`homes.moved`), it never counts against the limit. A new home needs a free place below the limit (`homes.limit`).
- `/home` without a name: no home gives `homes.none`, one home teleports right away, several open the menu.
- Texts never point to a command that is switched off or useless here: without `/sethome`, or where the `set` rules do not allow a home at the player's place, the player gets `homes.none-short` and the empty menu shows `menu.empty.lore-short`; without `/delhome` a full limit gives `homes.limit-short`.
- The limit is `default-limit`, a permission `prismarin.homes.limit.<n>` sets another one (the highest wins, also when it is below the default), `prismarin.homes.limit.unlimited` removes it. The limit is read from the player's permissions on the server where he sets the home.
- `scope` decides which homes count on a server. `network`: all homes of the player on every server. `group`: the homes on the servers of this server's group. `server`: only the homes on this server. Names and the limit count within the scope, so with `server` a player can have a `base` and 3 homes on every server.
- Staff with `prismarin.homes.others` open `/homes <player>`, teleport with `/home <player>:<name>` and delete with `/delhome <player>:<name>`, also for offline players. Teleports to other players' homes are free, the cooldown still applies, and the arrival text names the owner (`teleport.arrived.home-other`).
- `/sethome` and "move here" check the `set` rules, `/home` and the menu check the `use` rules, see [Rule lists](#rule-lists). `prismarin.homes.bypass-rules` ignores both. By default `set` is a blacklist of `group:lobby` and `group:game`, the groups of the default `servers.yml`: homes were unknown in 1.1, so after an update nobody should set homes inside lobbies or minigame arenas. Networks with other group names put theirs there; `use` allows everywhere by default.

### The menu

`/homes` (or `/home` with several homes) opens the list, by default six rows (the layout is set under `menu` in `homes.yml`). Each home shows its icon (the chosen one or `default-icon`), its name and in the lore the server, world, block position and, when teleports cost something, the price. The title shows the count and the limit (`Homes 2/3`); with more homes than home slots (28 by default), arrows turn the pages. A left click closes the menu, reads the home again and teleports, so a home deleted meanwhile answers `homes.not-found`; a right click opens the edit menu of that home, other clicks (middle, drop, number keys) do nothing:

- **Change icon**: one of the `icons` of `homes.yml`, the current one glows.
- **Rename**: the menu closes and the player types the new name in the chat. The localized cancel word (`abbrechen` or `cancel`) or `cancel` stops it, after 30 seconds the prompt ends. Chat messages typed for the prompt are never sent to other players, also not for muted players: PRISMARIN takes the answer at the lowest priority from both chat events (the modern one and the older `AsyncPlayerChatEvent`) and cancels both, so plugins that listen to either see a cancelled message. The answer still passes the proxy, so it stays in the proxy's chat history that reports use as evidence.
- **Move here**: moves the home to the current position, with the `set` rules. It only moves a home that still exists, keeps its current name and icon and never counts against the limit; one deleted meanwhile gives `homes.not-found`.
- **Delete**: asks once more in a small confirm menu.

### `homes.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default. A file that is no valid YAML stays as it is, the problem is logged and the defaults apply until it is fixed. `/prismarin reload` reads the file again (part `homes`). In the `menu` section a menu whose slots do not fit (a slot outside its rows, two buttons or a button and a home slot on the same slot, no home slot at all) is logged and keeps its default layout; a material name that is no item of the server is logged at the start and the default item shows.

| Key | Default | Meaning |
| --- | --- | --- |
| `scope` | `network` | `network`, `group` or `server`, see above |
| `default-limit` | `3` | 0 to 10000 homes without a limit permission; `0` allows none |
| `teleport.*` | warmup 3, cooldown 0, cost 0 in the primary currency, cancel on move and damage | see [Shared settings](#shared-settings) |
| `rules.use.mode`, `rules.use.list` | `blacklist`, `[]` | where a player may stand to use a home |
| `rules.set.mode`, `rules.set.list` | `blacklist`, `[group:lobby, group:game]` | where `/sethome` and "move here" work, see above why lobbies and game servers are left out |
| `default-icon` | `RED_BED` | material of a home without a chosen icon |
| `icons` | 21 materials, from `RED_BED` to `TNT` | the icons the menu offers, material names; at most 28, the rest is logged and left out; names the server does not know are skipped in the menu |
| `menu.filler` | `BLACK_STAINED_GLASS_PANE` | item in the empty slots of every homes menu, `none` leaves them empty |
| `menu.list.rows` | `6` | 1 to 6 rows of the list |
| `menu.list.home-slots` | `[10-16, 19-25, 28-34, 37-43]` | slots of the homes, single slots or ranges; the number of slots is the page size |
| `menu.list.empty`, `.previous`, `.next`, `.close` | `22` `LIGHT_GRAY_DYE`, `45` `ARROW`, `53` `ARROW`, `49` `BARRIER` | `slot` and `material` of the item without homes and of the buttons |
| `menu.edit.rows`, `menu.edit.preview` | `3`, `4` | rows of the edit menu and the slot of the home in it |
| `menu.edit.icon`, `.rename`, `.move`, `.delete`, `.back`, `.close` | `10` `PAINTING`, `12` `NAME_TAG`, `14` `ENDER_PEARL`, `16` `BARRIER`, `18` `ARROW`, `26` `BARRIER` | `slot` and `material` of the buttons; `back` and `close` also serve the icon picker |
| `menu.confirm.rows`, `menu.confirm.preview` | `3`, `13` | rows of the delete question and the slot of the home in it |
| `menu.confirm.confirm`, `.cancel` | `11` `LIME_DYE`, `15` `RED_DYE` | `slot` and `material` of the two answers |
| `commands.home`, `.sethome`, `.delhome`, `.homes` | `true` | `false` removes that command everywhere, it neither runs nor shows up in suggestions; needs a restart |

### Commands, permissions and texts

| Command | Effect | Permission |
| --- | --- | --- |
| `/home [name]`, `/home <player>:<name>` | teleports to a home; without a name see above | `prismarin.homes.use`, others `prismarin.homes.others` |
| `/sethome [name]` | sets or moves a home at the current position | `prismarin.homes.use` |
| `/delhome <name>`, `/delhome <player>:<name>` | deletes a home | `prismarin.homes.use`, others `prismarin.homes.others` |
| `/homes [player]` | opens the menu | `prismarin.homes.use`, others `prismarin.homes.others` |

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.homes.use` | `true` | the four commands and the menu |
| `prismarin.homes.others` | `op` | homes of other players |
| `prismarin.homes.bypass-rules` | `op` | ignores the `use` and `set` rules |
| `prismarin.homes.limit.<n>` | not declared | another limit, the highest wins |
| `prismarin.homes.limit.unlimited` | not declared | no limit |

Tab completion offers the player's home names, and `<player>:` with the online players for staff. With the module off all four commands are removed. Texts under `homes` in `messages_de.yml` and `messages_en.yml`: `usage.home`, `usage.sethome`, `usage.delhome`, `usage.homes`, `none`, `not-found` (`%home%`), `not-found-other` (`%player%`, `%home%`), `invalid-name`, `set`, `moved`, `limit` (`%limit%`), `set-blocked`, `deleted`, `deleted-other` (`%player%`), `renamed` (`%old%`, `%home%`), `name-taken`, `rename-prompt` (`%home%`, `%cancel%`), `failed` and `none-short`, `limit-short` and `menu.empty.lore-short` (the same without a hint to a switched off command), `menu.*` (titles with `%count%`, `%limit%` and `%player%`, the home item with `%server%`, `%world%`, `%x%`, `%y%`, `%z%`, `%amount%`, `%currency%`, the edit, icon and delete menus).

### API

`PaperHomes` is the `HomeService` behind `Prismarin.homes()` and in the `ServicesManager` while the module is on (see [`api.md`](../api.md#homes-and-teleports)). Every method works with the scope of this server, returns a `CompletableFuture` and does the storage work off the main thread; `homes`, `home` and `set` complete on a worker thread, `delete`, `limit` and `teleport` on the main thread. `HomeSetEvent` (cancellable) fires on the main thread before a home is created, moved, renamed or gets another icon; `HomeDeletedEvent` (record) fires on the main thread after a home was deleted.

Classes: `home/PaperHomes` (service, cache for tab completion), `HomeCommand`, `HomeMenu`, `HomeStore`, `HomeSettings`, `HomeMenuLayout`; pure and tested: `HomeCommandParser` (`HomeCommandParserTest`), `HomeLimits`, `HomeScope`, `HomeLayout` and the slot lists of `HomeMenuLayout` (`HomeRulesTest`), `HomeStore` on a real file storage (`HomeStoreTest`), `HomeSettingsTest`, `HomeResourcesTest` for both languages and `plugin.yml`, and the conflict check in `ModuleStateTest`.

## Warps

Module `warps` in `config.yml`, on by default. Staff set warps with `/setwarp`, players teleport with `/warp <name>` or pick one in the menu of `/warps`, also on other servers of the network. With EssentialsX, CMI, HuskHomes, zEssentials or AdvancedTeleport installed the module steps aside (`compatibility.warps: keep` keeps it on). Warps belong to the whole network, not to a player: they are stored once in the PRISMARIN storage (collection `warps`, one document per warp, its name is the id). With shared storage (`storage.mode` `MYSQL`, `MARIADB` or `MONGO`) every server sees the same warps and a warp on another server sends the player there, see [Teleports to another server](#teleports-to-another-server); with `LOCAL` or `SQLITE` every server keeps its own storage and has its own warps.

### Behaviour

- Names follow the home rules: `a` to `z`, `0` to `9`, `_` and `-`, at most 24 characters, starting with a letter or digit, case does not matter. `edit` is taken by `/warp edit`. Besides its name a warp has a display name (MiniMessage, shown in the menu), a description, an icon, a category, and optionally its own permission, price and rules.
- `/setwarp <name>` creates a warp at the current position. For a name that exists it moves that warp here and says so (`warps.moved`), everything else of the warp stays.
- `/warp edit <name> rename <new name>` gives a warp a new name with the same name rules (`edit` is reserved here too). The new name must be free (`warps.name-taken`), everything else of the warp stays, also its creator; the warp is written under the new name first and then removed under the old one (`warps.renamed`), but only while the old one is still exactly the warp that was read for the rename. When another server or staff member changed, renamed or deleted it in between, the new name is removed again, nothing changes and the answer is `warps.edit.changed`. When the storage fails while the old name is removed, the new name is removed again as well and the answer is `warps.failed`. So a rename never loses an edit made at the same time, and two renames of the same warp at the same time never leave two warps.
- `/warp` without a name opens the menu, like `/warps`.
- A warp with its own permission (`/warp edit <name> permission <node>`) is only for players with that node or `prismarin.warps.manage`. Others do not see it in the menu or the suggestions, and `/warp <name>` answers like for an unknown warp. With `show-locked: true` they see it in grey with a lock and get `warps.locked`. The arrival text shows the display name of the warp.
- `/warp` and the menu check the `use` rules of `warps.yml`, see [Rule lists](#rule-lists). A warp with its own rules (`/warp edit <name> rules ...`) uses them instead. The first rule change of a warp starts from a copy of the general list, so `rules add` extends it and `rules mode whitelist` keeps its places; `rules default` goes back to the general rules. A list holds at most 64 places: a 65th `rules add` changes nothing and answers `warps.edit.rules-full`, and a longer `rules.use.list` in `warps.yml` is logged, only its first 64 places count. `prismarin.warps.bypass-rules` ignores both. In the menu a warp that is blocked where the player stands shows in grey with the reason.
- A warp with its own price (`/warp edit <name> cost <amount> [currency]`) costs that instead of `teleport.cost`, `cost 0` makes it free and `cost default` takes the default again. The currency, also the default one of `teleport.cost.currency` when none is given, must exist (`warps.edit.unknown-currency`): with the economy system on one of its currencies, with it off one of `economy.currencies` in `config.yml`. Warps that were given an unknown currency before, for example through the API or another server, are named in the console after the first load of the warp list, and the price in the staff lore is marked as not charged (`warps.word.price-unused`). Warmup, cooldown and the cancel switches always come from `warps.yml`.
- `/delwarp <name>` asks first: the player gets a clickable `[Delete]` in the chat, valid for 60 seconds. From the console a warp is deleted right away.
- Texts and buttons never point to a command that is switched off: without `/setwarp` the empty menu shows `menu.empty.lore-short` and the edit menu has no "Move here", without `/delwarp` it has no "Delete", and the "teleport anyway" link after an unsafe spot only shows while `/warp` is on.
- Every server keeps a copy of the warp list for the suggestions and refreshes it every minute and with every command and menu, so a warp set on another server shows up there within a minute. A refresh that started earlier never overwrites the list of a later one. `/warp <name>` and a click in the menu always read the warp itself from the storage.

### The menu

`/warps` opens the list, by default six rows (the layout is set under `menu` in `warps.yml`). The top row holds the category tabs: "All" first, then every category that holds a warp the player can see, in the order of `warps.yml`. Without categories, or with no warp in any of them, there are no tabs; warps without a category or with one that is not listed only show under "All". Each warp shows its icon (the chosen one or `default-icon`), its display name, the description and, when the teleport costs something, the price. With more warps than warp slots (28 by default), arrows turn the pages. A left click closes the menu and teleports: the warp is read again and checked exactly like `/warp <name>` (permission, rules), so a warp deleted or locked in the meantime answers like the command. For players with `prismarin.warps.manage` a right click opens the edit menu of that warp. Like every PRISMARIN menu the warps menus ignore a click that comes less than 300 ms after the last one and the double click Minecraft sends after it, so a fast double click neither teleports twice nor changes a value twice.

`/warp edit` without a name opens the same list for staff, with every warp, a tab for every category and the details of each warp in the lore (server, world, position, category, permission, price, rules). A click opens the edit menu of a warp, `/warp edit <name>` opens it directly. Opening it and every change in it check `prismarin.warps.manage` again, so staff who lost the permission meanwhile get `general.no-permission`. The staff list checks it as well each time it is shown again (a tab, a page, **Back** in the edit menu, the list after a delete) and opens the player list instead when the permission is gone:

- **Icon from the hand**: takes the item in the main hand.
- **Category**: a left click picks the next category, a right click the previous one; after the last comes none.
- **Display name**, **Description**, **Permission**, **Price**: the menu closes and the player types the value in the chat, `-` removes it (for the price `default` takes the default price). The prompt works like the rename of homes: the cancel word stops it, it ends after 30 seconds and the answer never reaches other players.
- **Rules**: a left click asks for a place in the chat and adds it, or removes it when it is listed already; a right click switches between whitelist and blacklist; a shift click goes back to the general rules.
- **Rename**: asks for the new name in the chat (`warps.prompt.rename`), like `/warp edit <name> rename <new name>`.
- **Move here**: moves the warp to the current position. It only moves a warp that still exists; one deleted meanwhile gives `warps.not-found`. Only shown while `/setwarp` is on.
- **Delete**: asks once more in a small confirm menu. Only shown while `/delwarp` is on.

### `warps.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default. A file that is no valid YAML stays as it is, the problem is logged and the defaults apply until it is fixed. `/prismarin reload` reads the file again (part `warps`). In the `menu` section a menu whose slots do not fit (a slot outside its rows, two buttons, a tab and a warp slot or a button and a warp slot on the same slot, no warp slot at all) is logged and keeps its default layout; a material name that is no item of the server is logged at the start and the default item shows.

| Key | Default | Meaning |
| --- | --- | --- |
| `teleport.*` | warmup 3, cooldown 0, cost 0 in the primary currency, cancel on move and damage | see [Shared settings](#shared-settings); `teleport.cost` is the price of every warp without its own |
| `rules.use.mode`, `rules.use.list` | `blacklist`, `[]` | where a player may stand to use a warp, unless the warp has its own rules; at most 64 places count |
| `show-locked` | `false` | `true` shows warps the player lacks the permission for in grey with a lock |
| `default-icon` | `ENDER_EYE` | material of a warp without a chosen icon |
| `categories.<id>.name` | `general`, `farms` and `shops` with an English and a German name | MiniMessage, one text or one per language (`en`, `de`, ...), `categories.<id>: <name>` is short for a name only; the id is `a` to `z`, `0` to `9`, `_` and `-`, at most 32 characters |
| `categories.<id>.icon` | `COMPASS`, `WHEAT`, `EMERALD` | material of the tab, `BOOK` without one |
| `menu.filler` | `BLACK_STAINED_GLASS_PANE` | item in the empty slots of every warps menu, `none` leaves them empty |
| `menu.list.rows` | `6` | 1 to 6 rows of the list |
| `menu.list.tab-slots` | `[1-7]` | slots of the tabs, "All" first; an empty list hides the tabs. Categories beyond the slots are logged and only show under "All" |
| `menu.list.all-tab` | `NETHER_STAR` | material of the "All" tab |
| `menu.list.warp-slots` | `[10-16, 19-25, 28-34, 37-43]` | slots of the warps, single slots or ranges; the number of slots is the page size |
| `menu.list.unavailable` | `GRAY_DYE` | the grey item of a locked or blocked warp |
| `menu.list.empty`, `.previous`, `.next`, `.close` | `22` `LIGHT_GRAY_DYE`, `45` `ARROW`, `53` `ARROW`, `49` `BARRIER` | `slot` and `material` of the item without warps and of the buttons |
| `menu.edit.rows`, `menu.edit.preview` | `4`, `4` | rows of the edit menu and the slot of the warp in it |
| `menu.edit.icon`, `.category`, `.name`, `.description`, `.permission`, `.cost`, `.rules` | `10` `ITEM_FRAME`, `11` `BOOKSHELF`, `12` `NAME_TAG`, `13` `WRITABLE_BOOK`, `14` `TRIPWIRE_HOOK`, `15` `GOLD_INGOT`, `16` `MAP` | `slot` and `material` of the buttons |
| `menu.edit.move`, `.rename`, `.delete`, `.back`, `.close` | `21` `ENDER_PEARL`, `22` `ANVIL`, `23` `BARRIER`, `27` `ARROW`, `35` `BARRIER` | `slot` and `material` of the buttons; `move` and `delete` only show while `/setwarp` and `/delwarp` are on |
| `menu.confirm.rows`, `menu.confirm.preview` | `3`, `13` | rows of the delete question and the slot of the warp in it |
| `menu.confirm.confirm`, `.cancel` | `11` `LIME_DYE`, `15` `RED_DYE` | `slot` and `material` of the two answers |
| `commands.warp`, `.setwarp`, `.delwarp`, `.warps` | `true` | `false` removes that command everywhere, it neither runs nor shows up in suggestions; needs a restart |

Example: a VIP area only for players with `server.vip`, free, and only reachable from the lobbies:

```
/setwarp vip
/warp edit vip name <gold>VIP Lounge
/warp edit vip permission server.vip
/warp edit vip cost 0
/warp edit vip rules mode whitelist
/warp edit vip rules add group:lobby
```

### Commands, permissions and texts

| Command | Effect | Permission |
| --- | --- | --- |
| `/warp [name]` | teleports to a warp, without a name the menu | `prismarin.warps.use` |
| `/warps` | opens the menu | `prismarin.warps.use` |
| `/setwarp <name>` | creates a warp here or moves an existing one here | `prismarin.warps.manage` |
| `/delwarp <name>` | deletes a warp after a clickable question | `prismarin.warps.manage` |
| `/warp edit [name]` | without a name the staff list, with a name the edit menu | `prismarin.warps.manage` |
| `/warp edit <name> icon [<material>\|hand]` | sets the icon, without a material or with `hand` the item in the main hand | `prismarin.warps.manage` |
| `/warp edit <name> category <id>\|none` | one of the `categories` of `warps.yml` | `prismarin.warps.manage` |
| `/warp edit <name> permission <node>\|none` | the permission the warp needs | `prismarin.warps.manage` |
| `/warp edit <name> cost <amount> [currency]`, `cost default` | its own price, or the default again | `prismarin.warps.manage` |
| `/warp edit <name> rules mode <whitelist\|blacklist>`, `add <place>`, `remove <place>`, `clear`, `default` | its own rules, `default` uses the general ones again | `prismarin.warps.manage` |
| `/warp edit <name> name <text>\|none`, `description <text>\|none` | display name and description, MiniMessage; `<newline>` starts a new line of the description | `prismarin.warps.manage` |
| `/warp edit <name> rename <new name>` | gives the warp a new, free name and keeps everything else | `prismarin.warps.manage` |

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.warps.use` | `true` | `/warp`, `/warps` and the menu |
| `prismarin.warps.manage` | `op` | `/setwarp`, `/delwarp`, `/warp edit`; sees and uses every warp, also those with their own permission |
| `prismarin.warps.bypass-rules` | `op` | ignores the general and the own rules of every warp |

Tab completion offers only what the sender may use: the warps the player may use, `edit` and its fields for staff, materials, categories, currencies and for rules the servers, groups and worlds of the network (for `remove` only the places of that warp). With the module off all four commands are removed. Texts under `warps` in `messages_de.yml` and `messages_en.yml`: `usage.*` (one per command and edit field, also `usage.rename`), `not-found`, `locked`, `invalid-name`, `reserved`, `set`, `moved`, `name-taken`, `deleted` (each `%warp%`), `renamed` (`%old%`, `%warp%`), `failed`, `delete.*` (question, button, hover and `expired`), `word.*` (none, free, price and `price-unused` with `%amount%` and `%currency%`, whitelist, blacklist), `edit.*` (the answers to `/warp edit` with `%warp%`, `%icon%`, `%category%`, `%categories%`, `%permission%`, `%cost%`, `%mode%`, `%place%`, `%name%`, `%value%` and `%max%`, also `rules-full` and `changed` for a rename that met a change from somewhere else), `prompt.*` (the chat questions of the edit menu, also `prompt.rename`, `%warp%`, `%cancel%`) and `menu.*` (titles, tabs, the warp item with `%name%`, `%text%`, `%cost%`, `%server%`, `%world%`, `%x%`, `%y%`, `%z%`, `%category%`, `%permission%`, `%mode%`, `%places%`, the edit and delete menus). `menu.empty.lore-short` is the empty menu without a hint to `/setwarp`.

### API

`PaperWarps` is the `WarpService` behind `Prismarin.warps()` and in the `ServicesManager` while the module is on (see [`api.md`](../api.md#warps)). Every method returns a `CompletableFuture` and does the storage work off the main thread; `warps`, `warp` and `set` complete on a worker thread, `delete` and `teleport` on the main thread. `WarpSetEvent` (cancellable) fires on the main thread before a warp is created, moved or changed, also through `/warp edit` and the menu; `WarpDeletedEvent` (record) fires on the main thread after a warp was deleted. A rename fires `WarpSetEvent` for the warp under its new name with the old warp as `previous()` (cancelling it stops the rename), and after the rename `WarpDeletedEvent` for the old name. The rename is stored exactly as the event announced it or not at all: when another server took the new name or changed, renamed or deleted the warp after the event, nothing is stored and no `WarpDeletedEvent` follows. Both carry the acting player as `actor()`: empty for the console, for `WarpService.set` the `updatedBy` of the warp. `WarpService.set` refuses the reserved name `edit` and rules with a place that is no place (such as `a/b/c`): its future fails with an `IllegalArgumentException` and nothing is stored.

Classes: `warp/PaperWarps` (service, cache for the suggestions), `WarpCommand`, `WarpMenu`, `WarpEditor` (applies an edit and answers), `WarpTeleports` (the checks of `/warp <name>` and the menu click), `WarpTexts`, `WarpStore`, `WarpSettings`, `WarpMenuLayout`, `WarpCategory`; `travel/MenuYaml` (slot and button reading shared by menu layouts); pure and tested: `WarpCommandParser` with every edit field (`WarpCommandParserTest`), `WarpChanges` and the rules and price of `WarpSettings` (`WarpRulesTest`), `WarpLayout`, `WarpAccess` and `DeleteConfirmations` (`WarpLayoutTest`), `WarpStore` on a real file storage, also the rename, its races with edits, deletes and a second rename, and a storage error in the middle (`WarpStoreTest`), `FreshCache` (`FreshCacheTest`), the refusals of `WarpService.set` and the check of unknown currencies (`WarpRefusalTest`), `WarpSettingsTest` (defaults, categories, layout, broken files, the 64 places), `WarpResourcesTest` for both languages and `plugin.yml`, and the conflict check in `ModuleStateTest`.

## Spawn

Module `spawn` in `config.yml`, on by default. `/spawn` takes players to the spawn, `/setspawn` sets one spawn per world on every server, and players can be taken to the spawn when they join and when they respawn. With EssentialsSpawn, CMI, HuskHomes, zEssentials or AdvancedTeleport installed the module steps aside (`compatibility.spawn: keep` keeps it on). The spawns are stored per server in the PRISMARIN storage (collection `spawns`, one document per server id with the position, yaw and pitch of each world's spawn). `/spawn` runs through the [Teleport basics](#teleport-basics) like a home, as `TeleportKind.SPAWN`: warmup, cooldown, cost and the safe arrival check, and `teleport.arrived.spawn` at the end. Its `use` list (see [Rule lists](#rule-lists)) blocks `group:game` by default, the minigame group of the default `servers.yml`, so `/spawn` cannot be used to leave a running round; `prismarin.spawn.bypass-rules` (default `op`) ignores it.

### Where `/spawn` leads

1. With a `target` in `spawn.yml` that is neither this server nor its group, the player is sent there through the queue of the proxy, see [Teleports to another server](#teleports-to-another-server). This needs shared storage (`MYSQL`, `MARIADB` or `MONGO`) and the PRISMARIN proxy, like homes on other servers; with `LOCAL` or `SQLITE` the console says so at the start, because the target server cannot see the teleport. The server he gets takes him to its spawn half a second after the join: to the lobby spawn when he stands in one of its lobby worlds (see [With PrismarinLobby](#with-prismarinlobby)), otherwise to the spawn of its default world (`default-world`, else the main world, the first world of the server, `level-name`), else to the world spawn of Minecraft there. A server without the spawn module takes him to the world spawn of its main world. That spot gets the safe arrival check of a teleport to another server: the nearest safe spot within 3 blocks, else the spawn itself, with `teleport.arrived.spawn` and the usual cost, because staff chose it. Unlike a home or warp he is not sent on to the world spawn of Minecraft, which in a lobby or void world can be far away or over the void; without a spawn set the spot already is the middle of that world spawn block. `/spawn --unsafe` skips the check there too. `target` counts in every world, also in lobby worlds.
2. Otherwise: the spawn of the world he stands in, else the spawn of the default world of this server, else the world spawn of Minecraft in the default world. The default world is `default-world` in `spawn.yml`; empty, or while that world is not loaded, it is the main world, the first world of the server. Set it when your spawn has a world of its own, so `/spawn`, joins and respawns lead there from every world without a spawn of its own. Minecraft keeps its world spawn as a block, so PRISMARIN uses the middle of that block (players would otherwise stand on its corner, half in the neighbouring blocks). A spawn set with `/setspawn` stays exactly where it was set. The spot is checked like a home; when it is not safe, `teleport.unsafe-anyway` runs `/prismarincore:spawn --unsafe`.

### Join, first join and respawn

All three only act on a server where a spawn was set: a spawn set with `/setspawn` for the world in question or for the default world, or a lobby spawn of PrismarinLobby. On a server without one Minecraft decides as usual, so installing PRISMARIN on a running game or survival server does not move anybody.

- `teleport-on-first-join` (on): the first time a player joins this server (Minecraft has no player data of him here yet) he is taken to the spawn of his world, else of the default world. Join teleports never follow `target`.
- `teleport-on-join` (off): the same on every join.
- A join teleport waits until `TravelArrivals` knows whether a pending home, warp or spawn teleport brings the player here. With one, the join teleport is skipped, so he is teleported once and lands where he wanted to go. Without one he is moved a moment after the join, as soon as the storage answered, without warmup, cost or message.
- `respawn-at-spawn` (on): after death a player respawns at the spawn, chosen from the world he died in like the join, unless he has a bed, a respawn anchor or a respawn point that a command (`/spawnpoint`) or another plugin set. Leaving the End through its exit portal leads to the spawn of the default world. PRISMARIN sets the respawn location at priority `LOW`, so minigame and other plugins that set it at `NORMAL` or later win.

### With PrismarinLobby

On a server with the lobby extension the lobby's spawn wins in its lobby worlds: every world the lobby counts as a lobby world (its `worlds`, its world lobbies and every world with a lobby spawn) and every world of `lobby-worlds` (default `[lobby, world]`). In those worlds:

- `/spawn` leads to the lobby spawn of that world, else to the default spawn of the lobby (the first world lobby with a spawn the player may enter, as on a join). Warmup, cooldown and cost apply as everywhere. Without any lobby spawn the order above applies.
- `/setspawn` runs the lobby's own `/setspawn`: it writes `locations.yml` of the lobby, needs `prismarin.lobby.setspawn` and answers with the `lobby.setspawn.*` texts. There is only one `/setspawn`.
- In its own lobby worlds the lobby takes the join while its `spawn-on-join` is on (it takes every joining player to the lobby) and the respawn while its `protection` is on (the lobby protection sets the respawn). With `spawn-on-join` off the join options of [Join, first join and respawn](#join-first-join-and-respawn) apply there, with `protection` off `respawn-at-spawn` does, and both lead to the lobby spawn, the same place as `/spawn`. The same goes for a world that is only listed in `lobby-worlds`: the lobby never sets the respawn there, so `respawn-at-spawn` applies, and the join options apply when `spawn-on-join` is off.
- In another world of the lobby server, for example an arena without a spawn of its own, `/spawn` leads to the lobby spawn when the default world is a lobby world.

`lobby-worlds` only adds worlds, for example a lobby world the lobby does not know yet; there is no need to repeat the lobby's own worlds. Without PrismarinLobby the list does nothing.

The core declares `/spawn` and `/setspawn` in its `plugin.yml` and owns both labels while the module is on. Paper registers the `plugin.yml` commands of a plugin right before its `onEnable`, and PrismarinLobby depends on the core, so the lobby starts later, finds `/setspawn` taken and removes its own copy. With the module off, or with `commands.setspawn: false`, the core removes its commands during its own start, so the lobby keeps the plain `/setspawn` as in 1.1. `/setspawn` has no permission in `plugin.yml`, because in lobby worlds the lobby's permission counts. The core sets it at the start: on servers without PrismarinLobby `prismarin.spawn.set`, with it `prismarin.spawn.set` or `prismarin.lobby.setspawn` (either one), so players with neither do not see the command, and the command itself checks the right one for the world. A plugin that registered `/spawn` before the core keeps that label; the PRISMARIN command then stays reachable as `/prismarincore:spawn`.

### `spawn.yml`

Written with comments on the first start, missing keys are added on every start, mistakes are logged and replaced by the default. A file that is no valid YAML stays as it is, the problem is logged and the defaults apply until it is fixed. `/prismarin reload` reads the file and the spawns of this server again (part `spawn`).

| Key | Default | Meaning |
| --- | --- | --- |
| `teleport.*` | warmup 3, cooldown 0, cost 0 in the primary currency, cancel on move and damage | see [Shared settings](#shared-settings) |
| `rules.use.mode`, `rules.use.list` | `blacklist`, `[group:game]` | where a player may stand to use `/spawn`, see above |
| `target` | empty | empty: this server. A server name (`lobby-1`) or `group:<name>` (`group:lobby`) sends `/spawn` there; the name or group of this server keeps it here. A target that is not in `servers.yml` is logged at the start, and so is a target with `LOCAL` or `SQLITE` storage |
| `default-world` | empty | the world whose spawn counts in every world without a spawn of its own, on arrival from another server and after leaving the End; empty: the main world. A world that is not loaded is logged on a reload and the main world counts until it is |
| `teleport-on-join` | `false` | every join on this server leads to the spawn, when a spawn is set here |
| `teleport-on-first-join` | `true` | the first join on this server leads to the spawn, when a spawn is set here |
| `respawn-at-spawn` | `true` | respawn at the spawn without a bed, respawn anchor or other respawn point, when a spawn is set here |
| `lobby-worlds` | `[lobby, world]` | further worlds in which PrismarinLobby keeps the spawn, see above |
| `commands.spawn`, `.setspawn` | `true` | `false` removes that command everywhere, it neither runs nor shows up in suggestions; needs a restart. Without the core's `/setspawn` the lobby keeps its own |

### Commands, permissions and texts

| Command | Effect | Permission |
| --- | --- | --- |
| `/spawn` | teleports to the spawn, see above | `prismarin.spawn.use` |
| `/setspawn` | sets the spawn of the current world to your position, with the direction you look in | `prismarin.spawn.set`, in lobby worlds `prismarin.lobby.setspawn` |
| `/setspawn clear` (or `remove`) | removes the spawn of the current world, `/spawn` then leads to the default world | same |

| Permission | Default | Effect |
| --- | --- | --- |
| `prismarin.spawn.use` | `true` | `/spawn` |
| `prismarin.spawn.set` | `op` | `/setspawn` outside the lobby worlds |
| `prismarin.spawn.bypass-rules` | `op` | ignores the `use` rules of `/spawn` |
| `prismarin.teleport.instant`, `prismarin.teleport.bypass-cooldown`, `prismarin.teleport.free` | `op` | no warmup, no cooldown, no cost, see [Permissions and texts](#permissions-and-texts) |

Tab completion offers `clear` for `/setspawn`. With the module off both commands are removed. Texts under `spawn` in `messages_de.yml` and `messages_en.yml`: `usage.spawn`, `usage.setspawn`, `set` (`%world%`, `%x%`, `%y%`, `%z%`), `cleared`, `none` (each `%world%`) and `failed`; the teleport itself uses the `teleport.*` texts with `arrived.spawn`. Only the usage lines name a command, so a switched off command is never mentioned.

### API

`PaperSpawns` is the `SpawnService` behind `Prismarin.spawn()` and in the `ServicesManager` while the module is on (see [`api.md`](../api.md#spawn)). `spawn(server, world)` reads a stored spawn and completes on a worker thread; `set`, `clear` and `teleport` complete on the main thread. `SpawnSetEvent` and `SpawnClearedEvent` (records) fire on the main thread after the change. The lobby spawn is not part of the service. Each server keeps its own spawns in memory for join and respawn, so a change made for another server reaches it with its next start or `/prismarin reload`.

The lobby connects through `net.prismarin.core.api`: it implements `LobbySpawnProvider` (`handles(world)`, `handlesJoin(world)` and `handlesRespawn(world)` for the worlds where it moves joining or respawning players itself (both default to `handles(world)`), `spawn(player, world)`, `setSpawn(player, args)`, `setSpawnSuggestions(player, args)`) and registers it with `CoreApi.get().lobbySpawns().register(provider)`, which returns a `Subscription` for `onDisable`. One provider counts at a time, the last registration wins.

Classes: `spawn/PaperSpawns` (service, join, respawn and arrival spawn, memory of this server's spawns), `SpawnCommand`, `SpawnStore`, `SpawnSettings`, `LobbySpawnRegistry`; pure and tested: `SpawnChoice` (current world, default world, world spawn, lobby worlds, arrival, local or remote target, when join and respawn act; `SpawnChoiceTest`), `SpawnArguments` (`SpawnArgumentsTest`), `SpawnStore` on a real file storage (`SpawnStoreTest`), `SpawnSettingsTest` (also the target syntax, and that the import sets `default-world` only when it is empty and leaves every other line alone), `SpawnResourcesTest` for both languages and `plugin.yml`, `LobbySpawnRegistryTest`, the respawn in a lobby world with and without the lobby's own respawn (`PaperSpawnsTest`), `/spawn`, arrival, first join and respawn with, without and with a not loaded `default-world` (`PaperSpawnsDefaultWorldTest`, 4) and the conflict check in `ModuleStateTest`. The join hook lives in `travel/TravelArrivals.joinsWithoutArrival`.

## EssentialsX import

`/prismarin import essentials` takes over the homes, warps and the spawn of EssentialsX, on the console and for players with `prismarin.admin.import` (default `op`). It reads the files under `plugins/Essentials`, never changes them and writes straight into the PRISMARIN storage. That works while EssentialsX is installed and PRISMARIN's own modules stepped aside, and also after EssentialsX was removed, as long as its folder is still there. The data of EssentialsX belongs to one server, so run the command on every backend that has some.

| Option | Effect |
| --- | --- |
| `--dry-run` | shows what would happen and writes only its list file |
| `--again` | ignores what earlier imports did, see [Running it again](#running-it-again) |

### Before you start

1. Give every server its own `server-id` in `config.yml` and list it in `servers.yml`. Every home, warp and spawn stores the name of its server, so the import refuses the default `unknown`. Two servers must never share an id, for example after copying a server folder: they would share one list of earlier imports, and the second one would skip what the first one imported under the same name.
2. Set up shared storage first if you plan a network (`MYSQL`, `MARIADB` or `MONGO`). With `LOCAL` or `SQLITE` the import only counts for this server and says so. `/prismarin migrate` moves whole documents and does not merge them: the homes a player has on a second server replace those from the first one. If that happened, `--again` on each server brings back the homes that exist in EssentialsX. Homes that were only set in PRISMARIN stay lost, and a warp that was overwritten that way is skipped, because its name is taken.
3. Set `scope` in `homes.yml` first, it decides whether the same home name on two servers is a clash. Without the file `network` counts.
4. Run `--dry-run`, look at the list, then run the import. Import and switch all servers in one maintenance window: on a server where homes, warps and spawn are all still off, players who arrive with a teleport from another server are not moved.
5. EssentialsX saves with a delay. A home set a moment ago may not be in its files yet.
6. Change no homes, warps or spawn in EssentialsX between the last import and the switch. A later run imports what is new and lists what got another place, but it does not take over the new place, and what was deleted in EssentialsX stays in PRISMARIN, see [Running it again](#running-it-again).

The work runs in the background, one import at a time per server, with a line every ten seconds. A restart in between stops it after the current player, and the next run does the rest.

### What is imported

- **Homes** of every player file, with position and direction. Limits and the `set` rules do not apply: a player over his limit keeps every home and can set new ones once he is below it again. The limits of EssentialsX (`sethome-multiple`) are not taken over, use `default-limit` in `homes.yml` or `prismarin.homes.limit.<n>`. When the player already has a home of that name in the same scope, the imported one becomes `home-2`, `home-3` and so on. Player ids are used as they are, files of NPCs are left out. When half of the ids or more come from offline mode, a line says so.
- **Warps**, with the player who set them last as their creator. An existing PRISMARIN warp is never replaced: a warp of the same name is skipped and named in the summary. With `per-warp-permission: true` in the `config.yml` of EssentialsX every warp gets the permission `essentials.warps.<name>`, so the entries in LuckPerms keep working. When that setting cannot be read, every warp gets its permission as well, so that none becomes public by mistake. Without `per-warp-permission` the warps come without a permission, and everyone with `prismarin.warps.use` can use them, by default that is everyone. A server that restricted `essentials.warp` as a whole has to restrict `prismarin.warps.use` the same way.
- **The spawn** `default` of EssentialsSpawn, as the spawn of its world on this server. A PRISMARIN spawn that world already has stays, and in a lobby world of PrismarinLobby the spawn is left to `/setspawn`. When the spawn is not in the main world, the import writes its world into `default-world` of `spawn.yml`, so `/spawn` leads there from every world without its own spawn. It leaves the key alone when it is already set, when the main world is a lobby world and when the main world has a PRISMARIN spawn of its own. When the key then stays empty or names another world than that of the imported spawn, a line says how to set it by hand. When a spawn that was there before stays, that line only comes if this spawn is outside the main world and the key is empty. Spawns of other groups are listed as skipped.

Balances, kits, mail, nicknames and jails are not imported.

Names PRISMARIN does not allow are changed the same way on every run and listed: accents go, other characters become `_`, a leading `_` or `-` goes, 24 characters stay, and a warp called `edit` becomes `edit_warp`. The old name of a warp stays as its display name. A restricted warp whose old name fits no permission gets `essentials.warps.<new name>`, and the summary names it.

Worlds are found by their UUID, then by name. A home in a world that is not loaded right now is imported and listed. A place whose world cannot be named, or with a broken position, is skipped and listed, and so is every player whose stored homes PRISMARIN cannot read completely.

The summary ends with the path of the full list, `plugins/PrismarinCore/imports/essentials-<date>.log`, one line per home, warp and spawn with the reason for each skipped one, and the closing warnings. When a player runs the import, the console gets these warnings as well.

When the storage fails for an entry, the import goes on with the next one and counts the failure; after five in a row it stops. In both cases it ends with the number of failures and the request to run it again instead of the line that it is finished. That includes entries that were stored but could not be noted as imported: the next run finds them in their place and only adds the note. All homes of a player count as one entry here, and an entry that needs nothing from the storage does not interrupt the row. The name of a failed warp stays free for it until the next run.

### Running it again

What was imported is noted in the collection `essentials-import`: one document per server and player, one for the warps and one for the spawn, each entry with its name and the place it had. A second run only adds what is new in EssentialsX. Homes and warps that were deleted, moved or renamed in PRISMARIN since then stay that way. The summary counts them as imported earlier, apart from those already there without an import.

What got another position or world in EssentialsX since the import is listed as moved and counted on its own, but not taken over. A new direction alone does not count.

`--again` ignores these notes and brings back whatever is missing. Even then nothing is doubled: a home or warp that is still in its place under its name (or its number, such as `home-2`) counts as there. One that was moved or renamed comes back next to it, and so does a home that moved in EssentialsX, as `home-2`. A warp that moved in EssentialsX is skipped while its name is taken. A spawn that moved within its world is not replaced either, set it with `/setspawn`. If it moved to another world, that world gets it as its spawn and the old one stays; `default-world` does not change, a line says how to set it.

### Afterwards

The import ends with a line that says it is finished; restart after it and change nothing in EssentialsX until then. There are two ways to go on:

- **Remove EssentialsX**: delete its jars and restart. Homes, warps and spawn of PRISMARIN then switch on by themselves (with `compatibility` on `auto`). Its balances, kits, mail and the rest are gone for the server with it. Keep the folder `plugins/Essentials`, a later import still needs it.
- **Keep EssentialsX** for its economy and kits: set `homes`, `warps` and `spawn` under `compatibility` in `config.yml` to `keep` and restart. PRISMARIN then takes the names of these commands back.

When something else would still keep one of the three modules off, for example HuskHomes or a switch in `config.yml`, the last lines name it.

### Texts, classes and tests

Texts under `admin.import` in `messages_de.yml` and `messages_en.yml`: `usage`, the refusals `server-id`, `no-folder`, `unreadable` and `running`, `start`, `dry-start`, `local`, `unlisted`, `progress`, the summary (`homes`, `warps`, `spawn-*`, `default-world*`, `moved`, `earlier`, `taken`, `adjusted`, `permission`, `permission-unknown`, `unloaded`, `list`) and the end (`done`, `dry-done`, `stopped`, `failures`, `failed`, `offline-ids`, `open-warps`, `still-left`, `still-off`, `losses`, `keep`).

The import writes through methods that only insert: `HomeStore.insert`, `WarpStore.insert` and `SpawnStore.insert` decide inside `DocumentStore.update` and add to the stored JSON without touching the rest. The entry is written first and the ledger after it; a crash in between is caught by the check for the same place within the name family. No `HomeSetEvent`, `WarpSetEvent` or `SpawnSetEvent` fires. `HomeSettings.peek` and `SpawnSettings.peek` read the settings without creating the files, because the modules may be off. After the import the running modules load their homes, warps and spawns again.

- `EssentialsFilesTest` (12): home names that look like YAML values, broken and missing values, NPCs, old layouts, warps, the permission switch, only the default spawn.
- `ImportNamesTest` (7), `ImportWorldsTest` (7), `ImportOptionsTest` (4), `ImportLedgerTest` (4) and `PaperImportHostTest` (3): names and their families, worlds by UUID or name, flags and suggestions, an unreadable ledger, what counts as moved, the folder and the lobby worlds.
- `ImportRunTest` (42, on a real file storage): a second import changes nothing, two servers taking turns keep `home` and `home-2`, deleted, moved and renamed homes stay that way until `--again`, places that moved in EssentialsX since, two homes on one spot, a crash before the ledger, unreadable homes, warps with and without permissions, existing warps and spawns, `default-world`, lobby worlds, a dry run that promises exactly what the import does, stopping, a storage that fails for the entry or only for its note, when five failures count as a row, the name of a failed warp, warps, homes and spawns someone else stores right before the import writes, and an update the database repeats.
- `EssentialsImportTest` (15): the texts an admin reads in both languages, the refusals, one import at a time, the list file, no go-ahead after a storage failure, the closing warnings in the list and on the console. `ImportResourcesTest` (3) compares both languages.
- `HomeStoreTest`, `WarpStoreTest` and `SpawnStoreTest` cover the insert-only methods.
