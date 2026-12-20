![PRISMARIN, a framework for Minecraft networks on Paper and Velocity](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/banner.png)

PRISMARIN is a framework for Minecraft networks on Paper and Velocity. With a Velocity proxy in front of Paper servers it is a complete network system without any other plugin: lobby, ranks, currencies, friends, parties, clans, nicks, reports and moderation. Next to your existing plugins it becomes the shared layer they connect to, so a BedWars plugin can pay out network coins, show its game state in the navigator and nick players per round.

Every system can be switched off, every text lives in YAML with MiniMessage, `&` codes and hex colours, and every feature has a public API with events.

![Which jar goes in which plugins folder: PrismarinVelocity.jar on the proxy, PrismarinCore.jar and PrismarinLobby.jar on lobbies, PrismarinCore.jar next to your game plugin on game servers, nothing on old 1.8 servers](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/architecture.png)

## Installation

To try it first, the [starter scripts](https://github.com/LeonManuel0705/prismarin/tree/main/starter) download Velocity, Paper and PRISMARIN and set up a proxy, a lobby and a game server that are ready to join, on Linux, macOS and Windows.

1. Put `PrismarinVelocity.jar` on the Velocity proxy and `PrismarinCore.jar` on every Paper server.
2. Lobby servers also get `PrismarinLobby.jar`, a separate download on Hangar: [PRISMARIN Lobby Extension](https://hangar.papermc.io/0CPSLeon/PRISMARIN-Lobby-Extension). The [GitHub releases](https://github.com/LeonManuel0705/prismarin/releases) have all three jars, also as one ZIP.
3. Start everything once. Each server writes its `config.yml` and adds new options on later updates by itself.
4. With more than one backend, set `storage.mode` to `MYSQL`, `MARIADB` or `MONGO` on all servers and turn on `redis.enabled`. A single test server runs on JSON files or SQLite without any database.

Optional: LuckPerms for ranks, Vault or VaultUnlocked for other plugins' economy, PlaceholderAPI in both directions.

![Top: what works right after installing. Bottom: Java code using the PRISMARIN API](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/twoways.png)

## Features

The pictures recreate the in-game views with PRISMARIN's default English texts.

### Reports and punishments

![A report in staff chat with client, record, attached chat and click actions](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/moderation.png)

* `/report` opens a menu with the reasons from `admin.yml`, offline players can be reported too
* Reports against the same player become one case, several reporters mark it as urgent
* Chat and spam reports carry the recent chat around the reported player as evidence
* Staff see client version, ping and record and act with one click: go there, claim, punish, close
* `/reports` opens a staff menu with filters, sorting and claims that free themselves after a set time
* Punishment templates escalate on repeat offences, a punishment closes open reports and thanks the reporters
* Bans, temporary bans, IP bans, mutes, kicks and warnings, `/check`, history, `/banlist`, `/mutelist` and an audit log
* Chat filter for words, capital letters, links, repeats and spam on every server, repeated hits run a punishment template
* `/alts` lists accounts that share an address, stored only as salted hashes, with an alert when a banned player joins on an alt

### Friends and parties

![Friend notice, private messages, a party invite with buttons and a party member tooltip](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/social.png)

* Friend requests, online notices, jumping to a friend's server and settings for who may contact you
* Parties with leader, moderators and members, party chat, invites and a leader who pulls everyone to the next server
* Network wide `/msg` and `/r`, social spy for staff
* All of it also in the lobby profile menu

### Clans

![Tab list and chat with clan tags, the clan chat with roles, /clan info and a friend tooltip with the clan line](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/clans.png)

* `/clan create <name> <tag>`, the tag `&7[&f%name%&7]` shows next to the name in chat and tab list, each clan picks its colour
* Four roles: member, moderator, co-leader and leader, which role may invite, kick, promote or change the colour is set in `social.yml`
* Clan chat with `/cc`, invites with buttons, open or invite only clans, `/clan info` and `/clan list`
* The clan shows up in friend lists, party lists, `/pinfo` and the lobby menus, a clan menu sits in the lobby profile
* Full API with events, some of them cancellable, so other plugins can build clan wars or clan rankings on top

### Stats, leaderboards and rewards

* Network wide stats with weekly and monthly periods, `/stats [player] [game] [page]` grouped by game
* Floating leaderboards in the lobby, placed with `/leaderboard create`
* Stats of other plugins show up too: through the API, as a pull source for plugins with their own database, or from a PlaceholderAPI placeholder set in `stats.yml`
* `/daily` with a login streak, rewards per day and milestones in any currency
* Vote rewards through NuVotifier with `/vote`, streaks and rewards that wait for offline players

### Queue and JoinMe

![A JoinMe in the lobby chat with the skin face drawn in blocks next to game, server, time left and a join button, plus the messages for the creator and the player who clicked](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/joinme.png)

* Full servers and groups put players in a queue instead of refusing them, with the place in the action bar
* Priorities by permission, parties wait as one and only go in together, staff can pause, clear and push queues
* `/joinme` sends a clickable invite with the creator's skin face drawn in chat to the lobbies
* Game plugins decide through the API where a JoinMe player lands, otherwise it is the same server and world
* `/joinme preview` shows your own JoinMe to you only

### Cosmetics

* 81 cosmetics in hats, auras, trails, arrow trails, kill effects and win effects, bought with the network's currencies
* Arrow trails and kill effects work on game servers without any integration, win effects through `/cosmetics play` in the win commands of your game plugin
* Menu with rarities, previews and a buy confirmation, opened from a hotbar chest or `/cosmetics`
* Effects never change the game: no damage, no knockback, nothing to pick up, no block changes

### Nicks

![Tab list where a nicked admin shows up as Player Kestrel, chat and the nick action bar](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/nicks.png)

* Name and skin change on every server, with a fake rank that keeps the real permissions
* Auto nick and rules per server group, per round and per world, nether and end follow their overworld
* `/nick`, `/unnick`, `/realname` and a nick tool in the lobby hotbar
* Other players only see the nick, also when they report the nicked player

### Lobby

![Welcome title, navigator and profile tooltips and the silent lobby action bar](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/lobby.png)

* Navigator with server groups and live game states
* Several lobby worlds or lobby servers with balancing, plus premium lobbies
* Profile menu with rank, currencies, level, friends, party and language
* Nick tool, silent lobby, player hider, double jump and void teleport
* Hotbar items with your own click actions

### Staff tools

![Staff mode message, staff list with a vanished member, staff chat and the vanish action bar](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/staff.png)

* Vanish: hidden from the tab list, the player count and `/list`, silent chests, mobs ignore you, flight and no hunger
* Right click a player while vanished to watch their inventory, armour and offhand live
* `/mod` turns on staff mode with nick and vanish, and it stays on across server switches
* Staff chat, `/team`, `/find`, `/goto`, `/send`, `/netexec` and maintenance per server or group
* `/network` shows status, players, ping, TPS, memory and uptime of every server

### Everything else

* Currencies the network defines itself, each with its own balance command, registered with Vault and VaultUnlocked
* Levels and XP with `/level`
* LuckPerms prefixes, suffixes, display names and chat colours in chat, tab list and sidebar, `/rank` with durations
* Game states from the API or from a placeholder of any game plugin, `/play <group>` picks the best free server
* Essentials commands such as `/tpall`, `/heal`, `/fly`, `/gm` and `/invsee` that step aside when EssentialsX or CMI is installed
* Tab list, sidebar and chat format switch off by themselves when TAB or another scoreboard or chat plugin is found
* German and English included, another language is one more `messages_<tag>.yml`
* Network name, colours and chat prefix come from the config
* `/prismarin migrate` moves all data from one storage backend to another
* `/prismarin reload` reloads texts and settings, an update check tells staff about new versions

## For developers

Every system is reachable from other plugins: players, economy, levels, vanish, staff mode, nicks, friends, parties, clans, stats, daily rewards, votes, queue, JoinMe, cosmetics, reports, chat filter, alt accounts, punishment templates, storage, audit log, maintenance and staff notifications, plus sidebar, tab list, chat and menu services on Paper.

```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("com.github.LeonManuel0705:prismarin:v1.1.1")
}
```

```java
Prismarin prismarin = PrismarinProvider.get();

prismarin.economy().deposit(winner, prismarin.economy().primaryCurrency(), 50);
prismarin.events().subscribe(ReportFiledEvent.class, event -> alert(event.report()));
```

Add `depend: [PrismarinCore]` to your `plugin.yml`. The full list of services and events is in [docs/api.md](https://github.com/LeonManuel0705/prismarin/blob/main/docs/api.md), and the `example-paper` module is a complete plugin built only on the API.

## Compatibility

| Part | Supported |
|:---|:---|
| Backends | Paper 1.21.7 to 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1 and forks based on them. Spigot, Bukkit and Folia are not supported. |
| Proxy | Velocity 3.4, 3.5.1, 4.3.1 and 4.4.1. BungeeCord and Waterfall are not supported. |
| Java | 21 or newer. Paper 26 and Velocity 4 need Java 25 themselves. |
| Clients | Whatever the proxy accepts. With ViaVersion, ViaBackwards and ViaRewind, 26.1, 1.21 and 1.16.5 clients were tested. 1.8 clients need worlds between Y 0 and 255. |
| Older backends | A 1.8 or 1.16 server behind the proxy keeps every proxy feature. Menus, nicks, vanish and the sidebar need PRISMARIN on the server itself. |
| Storage | MySQL 5.7+, MariaDB, MongoDB, SQLite or JSON files, Redis or a Redis compatible server |

## Links

* Questions, ideas and setups: [GitHub Discussions](https://github.com/LeonManuel0705/prismarin/discussions)
* Bugs: [GitHub issues](https://github.com/LeonManuel0705/prismarin/issues)
* Source code: [github.com/LeonManuel0705/prismarin](https://github.com/LeonManuel0705/prismarin)
* API reference: [docs/api.md](https://github.com/LeonManuel0705/prismarin/blob/main/docs/api.md)
* License: GPL 3.0
