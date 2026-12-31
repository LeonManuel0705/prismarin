# PRISMARIN

![PRISMARIN, a free core plugin for Minecraft networks on Velocity and Paper](assets/listing/banner.png)

PRISMARIN is a free core plugin for Minecraft networks on Velocity and Paper. It is one plugin instead of a MOTD plugin, a maintenance plugin, a tab plugin, a hub command plugin, a ban plugin, a staff chat plugin and a party and friends plugin. Players also get clans, homes and warps, nicknames, private messages and cosmetics, and there is a ready-made lobby to go with it. You add the games.

**Download:** [Hangar](https://hangar.papermc.io/0CPSLeon/Prismarin) · [SpigotMC](https://www.spigotmc.org/resources/prismarin.140512/) · [GitHub Releases](https://github.com/LeonManuel0705/prismarin/releases/latest) · Lobby add-on on [Hangar](https://hangar.papermc.io/0CPSLeon/PRISMARIN-Lobby-Extension)

**Help:** [Discussions](https://github.com/LeonManuel0705/prismarin/discussions) for questions and ideas, [issues](https://github.com/LeonManuel0705/prismarin/issues) for bugs

![A player invites a friend to the party, types /play bedwars and the whole party lands on the BedWars server](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/party-play.gif)

## Try it in a few minutes

The [starter scripts](starter/) download Velocity, Paper and the latest PRISMARIN release, check every checksum and set up a proxy, a lobby and a game server that are ready to join.

New to networks? [How to make your own Minecraft network](https://leonmanuel0705.github.io/prismarin/) explains every step, from Java to the first game.

```bash
curl -fsSLO https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/starter/setup.sh
bash setup.sh
```

On Windows, in PowerShell:

```powershell
Invoke-WebRequest https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/starter/setup.ps1 -OutFile setup.ps1
powershell -ExecutionPolicy Bypass -File setup.ps1
```

Java 21 is enough for the default Paper 1.21.11 and Velocity 3.5.1.

## Download and install

| Jar | Goes on |
|:---|:---|
| `PrismarinCore.jar` | every Paper backend |
| `PrismarinVelocity.jar` | the Velocity proxy |
| `PrismarinLobby.jar` | lobby servers, optional |

All three come in one ZIP with a short install guide on the [latest GitHub release](https://github.com/LeonManuel0705/prismarin/releases/latest). Out of the box every server keeps its data in local files, which is enough to try it out. For one shared profile across all servers switch `storage.mode` to MySQL, MariaDB or MongoDB, and add Redis for live updates between servers.

## Screenshots

Taken on a test network running PRISMARIN 1.1.

<img src="assets/listing/screenshots/01-joinme.png" alt="JoinMe invite with the player's face in chat" width="49%"> <img src="assets/listing/screenshots/02-network.png" alt="Network overview with TPS, memory and uptime per server" width="49%">
<img src="assets/listing/screenshots/03-reports.png" alt="Staff report menu with reasons and claim state" width="49%"> <img src="assets/listing/screenshots/04-clan.png" alt="Clan menu with role and join setting" width="49%">
<img src="assets/listing/screenshots/05-cosmetics.png" alt="Cosmetics menu with categories" width="49%">

## What a network gets

| Area | What it does |
|:---|:---|
| Profiles | One profile per player across every server, with locale, level, settings and balances |
| Economy | Any number of currencies the network defines itself, with atomic transactions on every backend |
| Branding | Name, colours and chat prefix come from the config, every bundled text uses `%brand%` and `%brand_prefix%`, confirmations and errors use `%success_prefix%` (light green) and `%error_prefix%` (light red) |
| Text | MiniMessage, `&` colour codes, `&#RRGGBB` and `&x&R&R&G&G&B&B` hex, placeholders written as `%name%` |
| Servers | A directory with groups and properties per server, used by the navigator and by plugins |
| Game servers | Game states (waiting, starting, running, ending, full) from the API or from a placeholder of any game plugin, visible to lobbies even without Redis, plus `/play <group>` and `connectToGroup` that pick the best free server |
| Server queue | Full servers and groups, and servers with a running round, put players into a queue on the proxy instead of an error: priority levels by permission, first come first served, parties that queue together and go in together, a reconnect grace time, action bar or boss bar with the place, `/queue` for players and pause, clear and send for staff, all from `queue.yml` and the API |
| Announcements | Timed announcements in chat, action bar, boss bar or title with one text per language, so every player reads their own; aimed at servers, server groups or a permission (also only at players without it), in order or shuffled, paused below a player count; players switch them off with `/announcements toggle`, staff list, send and reload them; the bundled examples ship switched off, so an update never starts sending on its own |
| Admin | Staff chat, staff list, `/find`, `/send`, `/goto`, bans, temporary bans, IP bans, mutes, kicks and warnings with templates that escalate on repeat offences, a punish menu, `/check` and history, reports, broadcasts, maintenance of the network, a group or a server with timers, countdown and access list, player records, an audit log, outage alerts, Discord messages with your own texts for outages, reports and maintenance, `/netexec`, a SuperVanish style vanish with silent containers, and `/prismarin migrate` to move all data between storage backends |
| Essentials | `/tpall`, `/tphere`, `/heal`, `/feed`, `/fly`, `/gm`, `/speed`, `/clearinventory`, `/invsee`, `/enderchest`, `/day`, `/night`, `/sun`, `/rain`, `/thunder`, `/ping`, `/hat` and `/skull`, each with its own permission and switch, stepping aside when EssentialsX or CMI is installed |
| Reports | `/report` opens a reason menu, bundles reports against the same player into one case, attaches the recent chat as evidence, shows staff the client, ping and record with one click actions, closes cases when a punishment is issued and thanks the reporters, also for offline players |
| Nicks | A cross server nick system that changes the name and the skin, with a fake rank that keeps real permissions, auto nick, rules per server group, per round and per world |
| Chat mentions | A name in chat, with or without `@`, pings that player with a sound and an action bar line and highlights it in their own view of the line; `@everyone` for staff, a cooldown against ping spam, `/mentions` to turn it off; nicks and vanish give nothing away, and it keeps working next to other chat plugins |
| Friends and parties | Friend requests, online status and jump, parties with chat and follow the leader, network wide `/msg` and `/r`, all reachable from the lobby profile menu |
| JoinMe | `/joinme` sends a clickable invite with the creator's skin face drawn in chat to the lobbies, the whole network or only friends, party and clan; tiers for cooldown, cost, lifetime and joins by permission; a click brings the player to the creator's server and world, or a game plugin's handler puts them into the arena or team; works without Redis |
| Clans | Persistent clans across the network with member, moderator, co-leader and leader, a coloured tag next to the name in chat, tab list and name tag, clan chat, a lobby menu and a full API for plugins such as clan wars |
| Cosmetics | Particle trails, auras and wings, hats from any item or head texture, arrow trails and kill effects that play by themselves, win effects through one command for any minigame plugin, effects with real fireworks, lightning, squids and sheep that never touch the game, tags next to the name in chat, tab list and name tag that stay hidden while a player is nicked; bought with the network's currencies in a colourful paged menu with preview and confirmation, unlocked by permission, daily rewards, votes or the API; network wide ownership, particles only for players who may see the wearer and on one task that only runs while someone wears them |
| Playtime | Network wide playtime per player and per server group with a separate AFK timer (a player counts as active only with two different kinds of activity, so AFK pools, mouse jigglers and auto clickers do not count), `/playtime` with today, this week, this month, the time without a break and the most played groups, break reminders in the chat and an auto-kick each player can choose, milestone rewards paid once per player, weekly and monthly leaderboards through the stats, placeholders, events and an API |
| Ranks and levels | `/rank` sets, adds or removes LuckPerms groups with optional durations, LuckPerms prefixes with `&` codes colour the name, `/level` sets, adds or removes levels and XP, a balance command per currency plus `/balance` |
| Network overview | `/network` opens a live inventory with status, players, ping, version, TPS, memory and uptime per server |
| Events | Profiles and their settings, balances, levels, server switches, languages, nicks, vanish, staff mode, mentions, the chat filter, punishments, reports, friends, parties, clans, the queue, JoinMe, cosmetics, stats, playtime, daily and vote rewards, announcements, maintenance and staff alerts, plus lobby events for NPC clicks, parkour runs and jump pads, all listed in `docs/api.md` |
| Plugin API | One interface for every service, storage for other plugins, audit log, maintenance and staff alerts reachable from backends, see `docs/api.md` |
| Vault | Registers as the Vault economy for the classic API and the multi currency VaultUnlocked API, so every shop or game plugin pays out network currency |
| PlaceholderAPI | `%prismarin_balance%`, `%prismarin_group_online_bedwars%`, `%prismarin_rank_prefix%`, `%prismarin_language%`, `%prismarin_data_<key>%` for attributes of other plugins and more, and PlaceholderAPI placeholders inside PRISMARIN's own tablist, sidebar and chat |
| Compatibility | Steps back wherever another plugin already does the same: its tablist, sidebar, chat format, vanish, nicks, homes, warps, spawn, essentials commands and more switch off when TAB, EssentialsX, CMI, SuperVanish, HuskHomes or a similar plugin is installed, a command name another plugin also registers goes to that plugin (PRISMARIN's stays reachable as `/prismarincore:<command>`), another Vault economy wins, and the console and `/prismarin compat` show what was left to whom; `compatibility.<module>: keep` keeps any part. `/prismarin import essentials` takes over homes, warps and the spawn of EssentialsX |
| Systems and modules | Whole systems (economy, levels, network status) and single features (chat, tablist, sidebar, join messages, commands, proxy features, lobby parts) can each be switched off |
| Lobby | An optional ready made lobby with navigator, lobby selector for several lobby worlds or servers with premium lobbies, profile menu, language menu, nick tool, silent lobby, player hider, double jump, void teleport and custom hotbar items with click actions |
| Lobby NPCs | Player figures as server selectors in the lobby, placed with `/lobbynpc`: a floating text shows the group, its players, its state and its queue in the language of each player, and a click sends the player there or runs actions like the custom items; mannequins with any skin on 1.21.9 and newer, armor stands wearing the skin as a head on 1.21.7 and 1.21.8; an API to spawn NPCs from plugins and a cancellable click event |
| Parkour | Lobby courses built in game with `/parkour` on pressure plates: a start, checkpoints that count in order and a finish, a live clock in the action bar, falls back to the last checkpoint, back, restart and leave items in the hotbar; flying, teleports, pearls, elytra, riptide, jump boost and other blocked effects and game mode changes are stopped or end the run; best times and finishes are stats, so `/stats` and the floating leaderboards show them, a new course record is announced in every player's language, rewards for the first finish, for time goals and for new best times with a cooldown that cannot be farmed, stored network wide, a floating record text at the start, events and an API |
| Jump pads | Pressure plates that launch players forward and up, placed with `/jumppad create` in the direction you look or as a plate on block combination (shipped switched off); power, height, sound and particles per pad, a cooldown, no fall damage after a launch, nothing during a parkour run and a cancellable launch event |

## Compatibility

| Part | Supported |
|:---|:---|
| Backends | Paper 1.21.7 to 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1 and forks based on them, tested live on 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1. Spigot, Bukkit and Folia are not supported. |
| Proxy | Velocity 3.4, 3.5.1, 4.3.1 and 4.4.1. BungeeCord and Waterfall are not supported. |
| Java | 21 or newer. Paper 26 and Velocity 4 need Java 25 themselves. |
| Clients | Whatever the proxy accepts. With ViaVersion, ViaBackwards and ViaRewind 26.1, 1.21 and 1.16.5 clients were tested with bots; 1.8 clients need worlds that stay between Y 0 and 255. |
| Older backends | A 1.8 or 1.16 server can still run behind the proxy and gets every proxy feature (bans, mutes, reports as clickable chat, friends, parties, private messages, staff chat, maintenance), only the backend features such as menus, nicks, vanish and sidebar need PRISMARIN on the server itself. |
| Optional | MySQL 5.7+, MariaDB, MongoDB, SQLite, Redis or a Redis compatible server, LuckPerms, Vault or VaultUnlocked, PlaceholderAPI |

## Architecture

For developers, PRISMARIN is a framework: profiles, currencies, localisation, events, a cross server message bus and a server directory live in one shared layer, and a network plugs its own game servers in behind it, whether that is an existing game plugin or a mode written from scratch.

The point of the architecture is that a game mode never talks to a database. It asks the profile service for a player, the economy service for a balance, or the message bus to reach another server. The implementation behind those interfaces can be JSON files or SQLite on a laptop, or MySQL, MariaDB, MongoDB and Redis across a real network, without a single line changing in the game mode.

```
        api          public contracts, zero platform dependencies
         |
       shared        storage, message bus, config, locale, text, status
        /   \
core-velocity  core-paper
    proxy         backends
                     |
                 lobby-paper   optional
```

| Module | Purpose |
|:---|:---|
| `:api` | The contract for other plugins: `Prismarin` with one service per system (players, profiles, economy, levels, servers and game states, moderation, social, cosmetics, stats, rewards, queue, JoinMe, playtime, mentions, announcements, storage, admin tools), and the events. |
| `:shared` | What both platforms share: config loading, JSON, SQLite, MySQL/MariaDB and MongoDB storage, the local and the Redis message bus, YAML locales, the text formatter, server list ping, heartbeats, server selection and the logic of moderation, social, stats, rewards and cosmetics. |
| `:core-paper` | Core plugin for Paper backends: chat, tab list, sidebar and menus, nicks, vanish, mentions, cosmetics, stats, playtime, rewards, essentials, the network overview, and the Vault and PlaceholderAPI bridges. |
| `:core-velocity` | Core plugin for the proxy: bans, mutes, reports and the other staff tools, friends, parties, clans and `/msg`, the server queue, JoinMe, announcements, votes, MOTD, maintenance, `/hub` and the lobby fallback when a backend drops a player. |
| `:lobby-paper` | The optional lobby on top of the core: hotbar items, navigator, profile menu, NPCs, parkour, jump pads and floating leaderboards. |
| `:example-paper` | An example plugin that uses only the API, built but not shipped. |

## Using the API

The API is a small jar on JitPack, with a sources jar next to it. Add it as `compileOnly`, PrismarinCore provides it at runtime:

```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("com.github.LeonManuel0705:prismarin:v1.2.1")
}
```

To build it yourself, `./gradlew :api:publishToMavenLocal` puts `net.prismarin:prismarin-api` into `mavenLocal()`, with the version set in `gradle.properties`.

Add `depend: [PrismarinCore]` to your `plugin.yml` (on Velocity a dependency on `prismarin-core`), then:

```java
Prismarin prismarin = PrismarinProvider.get();

Currency coins = prismarin.economy().primaryCurrency();
prismarin.economy().deposit(player.getUniqueId(), coins, 50);

prismarin.events().subscribe(BalanceChangedEvent.class,
        event -> getLogger().info(event.uuid() + " now has " + event.newBalance()));

List<NetworkServer> bedwars = prismarin.servers().byGroup("bedwars");
```

Everything PRISMARIN knows about a player sits behind `players()`, with nicks, vanish and the chosen language already applied, so a game plugin does not rebuild any of it:

```java
PlayerService players = prismarin.players();

String shown = players.displayName(viewer.getUniqueId(), target.getUniqueId());
Locale language = players.locale(target.getUniqueId());
players.online(target.getUniqueId()).ifPresent(player -> log(player.server() + " / " + player.world()));
players.resolve(viewer.getUniqueId(), typedName).thenAccept(found -> { });
players.find(friendUuid).thenAccept(found -> { });

prismarin.events().subscribe(ServerChangedEvent.class, event -> { });
players.attributes().register(PlayerAttribute.of("bedwars_wins", player -> wins(player.uuid())));
```

A game plugin keeps its own data in PRISMARIN's storage, and an anticheat on a backend reaches the proxy without any channel code of its own:

```java
TypedCollection<Stats> stats = prismarin.storage().namespace("bedwars").collection("stats", Stats.class);
stats.save(uuid.toString(), new Stats(12, 30));

prismarin.audit().record("AntiCheat", "anticheat.flag", suspectName, "Reach 4.2");
prismarin.notifications().notifyStaff(StaffAlert.of("AntiCheat",
        NoticeText.of("%player% may use Reach").with("player", suspectName)));
prismarin.reports().ifPresent(reports -> reports.file(anticheatId, "AntiCheat", suspect, "hacking Reach 4.2"));
prismarin.punishmentTemplates().ifPresent(templates -> templates.punish(suspect, "hacking", "AntiCheat"));
prismarin.maintenance().ifPresent(maintenance -> maintenance.setServer("bw-1", true, "BedwarsReset"));
```

`displayName` shows the real name of a nicked player only to that player and to staff with `prismarin.nick.realname`, `resolve` finds a player by what someone typed without leaking a real name. Registered attributes show up as `%prismarin_data_<key>%` and in the lobby profile.

Every service, how to get it on Paper and Velocity, the events and the limits are listed in [`docs/api.md`](docs/api.md). The module `example-paper` is a complete plugin that uses the API in small classes; it is built with the project but not shipped in `dist`.

## Configuration

Every server writes a `config.yml` on first start and adds missing sections on later starts, so an update never needs a manual merge.

```yaml
server-id: lobby
storage:
  mode: LOCAL
branding:
  name: PRISMARIN
  primary-color: "#22D3EE"
  accent-color: "#2DD4BF"
  prefix: "%brand% <dark_gray>|</dark_gray> <gray>"
economy:
  currencies: [coins, gems]
  primary: coins
systems:
  economy: true
  levels: true
  network-status: true
modules:
  chat: true
  tablist: true
```

A network that keeps its own coin plugin sets `systems.economy: false`. Commands, displays and transactions disappear, and `prismarin.systemEnabled("economy")` tells other plugins about it.

On Paper, `compatibility` in `config.yml` decides per module what happens when another plugin already does the same:

```yaml
compatibility:
  vanish: auto
  homes: keep
  nick: off
```

`auto` (the default) steps back: the module switches off when a known plugin for it is installed, and a command name that another plugin registers too goes to that plugin, while PRISMARIN's command stays reachable as `/prismarincore:<command>`. `keep` keeps the module and its command names, also a name another plugin registered first. `off` switches the module off on this server. The console lists on every start what was left to which plugin, `/prismarin compat` shows the same in game. A network that updates from 1.1 keeps the modules it ran: on the first start `compatibility.auto-detect: false` becomes `keep` for every module, and with `auto-detect: true` every module that 1.1 kept next to the installed plugins gets `keep` (also `vault` when Vault is installed); the console names them in one warning. Command names follow the 1.2 rules, `/prismarin compat` lists where each went. The lobby has its own `compatibility: auto` or `keep` in its `config.yml` for its commands; a lobby from 1.1 starts with `keep` when another plugin registers one of the commands it had in 1.1.

On the proxy, PRISMARIN steps back for plugins that already do the same job. LibertyBans or LiteBans take over punishments and alt checks, kennytv's Maintenance the maintenance, MiniMOTD or ServerListPlus the MOTD, ajQueue the queue, VotingPlugin the votes, HuskChat the private messages and Party and Friends the friends and parties. With TAB or Velocitab on the proxy, the servers leave the tab list to it. `compatibility.<module>` in the proxy's `config.yml` is `auto` for each of them, `keep` runs the module anyway and takes its command names back, and `off` switches it off. Otherwise a command name another plugin registered first stays with that plugin, and `/friend`, `/party`, `/msg` and the other social commands leave a server to a backend plugin that owns the same name there. The proxy log and `/prismarinproxy compat` list what was left to whom, see [`docs/modules/core-velocity.md`](docs/modules/core-velocity.md#compatibility-with-other-plugins). A proxy that updates from 1.1 keeps the behaviour of its modules: on the first start every module that would now step back or leave its commands to a backend plugin gets `keep`, and the log names them in one warning.

`storage.mode` decides where profiles, balances and documents live:

| Mode | Backend | Shared across servers |
|:---|:---|:---|
| `LOCAL` | JSON files in the plugin folder | no |
| `SQLITE` | One SQLite file, `storage.sqlite.file` (default `prismarin.db`, relative to the plugin folder) | no |
| `MONGO` | MongoDB, `storage.mongo.uri` and `storage.mongo.database` | yes |
| `MYSQL` or `MARIADB` | MySQL 5.7 or newer, or MariaDB, through MariaDB Connector/J and a HikariCP pool | yes |

`LOCAL` and `SQLITE` make a single server usable with no infrastructure at all, the message bus then runs in process. Drivers, the Redis client, Guice and Configurate are downloaded from Maven Central on the first start instead of being packed into the jars: Paper loads them through `libraries:` in `plugin.yml`, the proxy fetches only what its configuration uses into `plugins/prismarin-core/libraries/` and checks the SHA-256 of every file. That keeps all three jars under 9 MB together. `MONGO` or `MYSQL` plus `redis.enabled: true` turns the same jars into a network where profiles, messages and heartbeats are shared across every server.

A MySQL or MariaDB network sets the connection under `storage.mysql`:

```yaml
storage:
  mode: MYSQL
  mysql:
    host: db.example.net
    port: 3306
    database: prismarin
    username: prismarin
    password: "change me"
    pool-size: 8
    properties:
      sslMode: trust
```

The database has to exist, the tables `prismarin_profiles`, `prismarin_balances` and `prismarin_documents` are created on startup. `pool-size` is the number of connections each server keeps open. `properties` passes options straight to the driver. A database on the same machine (`localhost`) needs no options. For a database on another machine the driver verifies the TLS certificate: a server with a self signed certificate needs `sslMode: trust`, and a server without TLS needs `sslMode: disable` (MySQL 8 then also wants `allowPublicKeyRetrieval: true`). When the connection is refused for one of these reasons, the log names the option.

The order in which you start things does not matter: when MySQL, MariaDB or Redis is not up yet, the proxy and the servers wait up to a minute for it and then go on.

Servers are listed in `servers.yml` with a group and any extra properties:

```yaml
servers:
  bw-1:
    display-name: "&cBedwars 1"
    host: 127.0.0.1
    port: 25570
    group: bedwars
    icon: RED_BED
```

## Testing

More than 3,300 unit tests run on every build. 5 more classes are integration tests, tagged separately, that spin up real MongoDB, Redis, MySQL and MariaDB containers through Testcontainers.

```bash
./gradlew build             # compile plus unit tests
./gradlew integrationTest   # Testcontainers backed integration suite
./gradlew dist              # collect the plugin jars in dist/
```

## Status

Version 1.2.1 is the current release and runs unchanged on Paper 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1 behind Velocity 3.4, 3.5.1, 4.3.1 or 4.4.1. A typo in a settings file no longer stops a server: PRISMARIN goes on with the settings of the last start and names the line. When the database or Redis disappears without a word, after a power loss for example, every server notices within a minute and connects again by itself. Version 1.2 brought homes, warps and a spawn that work across the network with an importer for EssentialsX, planned maintenance with a countdown and an access list, Discord messages, playtime, a settings menu, chat mentions and announcements, lobby NPCs, parkour and jump pads, and PRISMARIN now steps back wherever another plugin already does the same job. Punishments reach a player on every proxy at once, and the notes an owner leaves in the config files stay. The 1.1 releases brought clans, stats with weekly and monthly leaderboards, daily and vote rewards, the server queue, JoinMe and cosmetics. Every system has a public API, see `docs/api.md` and the example plugin in `example-paper`.

## Help and contributing

Questions, setups and ideas go to [Discussions](https://github.com/LeonManuel0705/prismarin/discussions), bugs to the [issues](https://github.com/LeonManuel0705/prismarin/issues) with the versions of Paper, Velocity and PRISMARIN. Pull requests are welcome, [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build and test. Security problems please report privately as described in [SECURITY.md](SECURITY.md). The few house rules are in [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).

## License

PRISMARIN is free and open source under the [GPL 3.0](LICENSE). Your own plugins are yours: a plugin that uses only the [public API](docs/api.md) can have any license, and you do not have to publish its code.

**On your network**

| What you want to do | Allowed? |
|:---|:---|
| Run PRISMARIN and earn money with your network | Yes |
| Use your own name, prefix, colours and texts in the game | Yes |
| Keep your configs, your setup and your other plugins private | Yes, running a server never means you have to publish anything |
| Change the code for your own servers | Yes, and you can keep it to yourself as long as you do not pass that version on |

**With your own plugins**

| What you want to do | Allowed? |
|:---|:---|
| Write a game mode or plugin that uses the API | Yes, under any license, also closed source or paid |
| Copy code from the `api` folder, the example plugin or the docs | Yes. `api` and the [example plugin](example-paper) are MIT, so keep their license text. The examples in the docs are free to use |
| Copy other code from PRISMARIN into a plugin you publish | Yes, if the whole plugin is under GPL 3.0 and you keep the notices with the author |

**Passing PRISMARIN on**

| What you want to do | Allowed? |
|:---|:---|
| Share it unchanged, also in a setup with your own plugins | Yes, with a link to this page |
| Publish your own version | Yes, all of it under GPL 3.0, with the source code, the notices with author and link, and a note that you changed it and when. You can add your own name |
| Sell your version or build one for a customer | Yes, the customer gets the source code under GPL 3.0 and may share it |
| Publish PRISMARIN, or a plugin with its code, as closed source | No, only `api` and the example plugin are MIT |
| Publish it without the author or as your own work | No |

Not sure about your case? [Just ask](https://github.com/LeonManuel0705/prismarin/discussions). The tables are a summary, [LICENSE](LICENSE) and [NOTICE](NOTICE) are what counts. Versions up to 1.1.2 stay under MIT.
