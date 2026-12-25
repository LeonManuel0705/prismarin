![A player invites a friend to the party, types /play bedwars and the whole party lands on the BedWars server](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/party-play.gif)

PRISMARIN is a network system for Velocity and Paper. It brings friends, parties, clans, moderation and a lobby to your network without other plugins. One server runs on files, a network with several servers adds a database and Redis.

![A player clicks a JoinMe in the lobby chat and lands next to the friend in the BedWars waiting lobby](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/joinme.gif)

![A player reports a cheater in a BedWars round and gets a message once the cheater is banned](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/report.gif)

![An admin types /nick, plays with a new name and skin, shows up as a normal player in the tab list and types /unnick](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/nick.gif)

![An admin opens /network, checks players, TPS and RAM of every server and clicks a BedWars server to join it](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/network.gif)

![A player switches the lobby from German to English in the profile menu, looks through party, clan and stats and claims the daily reward](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/profile.gif)

![Full lobby with the player list, ranks, clan tags, chat and sidebar](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/title.png)

*The pictures recreate the in-game views.*

## At a glance

* Friend system and party system with party chat
* Clan system with clan tags in chat and tab list
* Cross server private messages with `/msg` and `/r`
* Report system with chat evidence and a staff menu
* Ban system: bans / mutes / kicks / warnings with punishment templates
* Chat filter and alt detection
* Nick system with skins and fake ranks
* Vanish / staff mode / staff chat
* Planned maintenance with countdown, end time and access list, MOTD on the proxy
* Homes / warps / spawn across every server, with an importer for EssentialsX
* Discord messages through webhooks: maintenance / server outages / reports
* `/hub` command and lobby fallback on the proxy
* Server queue and JoinMe invites
* Coins and your own currencies for Vault and VaultUnlocked
* Levels / daily rewards / vote rewards through NuVotifier
* Playtime with an AFK timer and milestone rewards
* Announcements / chat mentions / one settings menu for every player
* Stats and leaderboards
* 100 cosmetics: hats / auras / trails / kill effects / win effects / tags
* Sidebar scoreboard / tab list / chat format with LuckPerms ranks
* PlaceholderAPI in both directions
* MySQL / MariaDB / MongoDB / SQLite / JSON storage with Redis
* Java API with events for every system
* Every player picks their own language, English and German included
* Lobby with navigator, NPCs, parkour and jump pads through the [PRISMARIN Lobby](https://hangar.papermc.io/0CPSLeon/PRISMARIN-Lobby-Extension) add-on

As the network core next to your existing plugins, PRISMARIN becomes the shared layer they connect to, so a BedWars plugin can pay out network coins, show its game state in the navigator and nick players per round. PRISMARIN steps back by itself where another plugin such as TAB, EssentialsX or CMI already does the job. Every system can be switched off, every text lives in YAML with MiniMessage, `&` codes and hex colours, and every feature has a public API with events.

![Which jar goes in which plugins folder: PrismarinVelocity.jar on the proxy, PrismarinCore.jar and PrismarinLobby.jar on lobbies, PrismarinCore.jar next to your game plugin on game servers, nothing on old 1.8 servers](https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/assets/listing/architecture.png)

## Installation

To try it first, the [starter scripts](https://github.com/LeonManuel0705/prismarin/tree/main/starter) download Velocity, Paper and PRISMARIN and set up a proxy, a lobby and a game server that are ready to join, on Linux, macOS and Windows.

1. Put `PrismarinVelocity.jar` on the Velocity proxy and `PrismarinCore.jar` on every Paper server.
2. Lobby servers also get `PrismarinLobby.jar`, a separate download: [PRISMARIN Lobby Extension](https://hangar.papermc.io/0CPSLeon/PRISMARIN-Lobby-Extension). The [GitHub releases](https://github.com/LeonManuel0705/prismarin/releases) have all three jars, also as one ZIP.
3. Start everything once. Each server writes its `config.yml` and adds new options on later updates by itself.
4. With more than one backend, set `storage.mode` to `MYSQL`, `MARIADB` or `MONGO` on all servers and turn on `redis.enabled`. A single test server runs on JSON files or SQLite without any database. The start order does not matter, every server waits up to a minute for the database.

Optional: LuckPerms for ranks, Vault or VaultUnlocked for other plugins' economy, PlaceholderAPI in both directions.

## Features

### Homes, warps and spawn

* `/home`, `/sethome` and a home menu on every server, with icons, renaming and limits by permission
* Warps with categories, prices and permissions, built in game with `/warp edit`
* `/spawn` per world, on the first join and after a death
* Warmup, cooldown, price, a safe landing and rules for the servers and worlds where they work
* `/prismarin import essentials` takes over homes, warps and the spawn from EssentialsX

### Maintenance and Discord

* `/maintenance on in 30m for 2h reason Update` announces it, counts down, moves or removes players and ends by itself
* For the whole network, one server or a server group, planned up to 14 days ahead, with an access list for your team
* Players see when you are back: in the kick text, the server list, the navigator and on NPCs
* `discord.yml` posts maintenance, servers that go down or come back, low TPS and reports to your webhooks, with your own texts and embeds

### Reports and punishments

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

* Friend requests, online notices, jumping to a friend's server and settings for who may contact you
* Parties with leader, moderators and members, party chat, invites and a leader who pulls everyone to the next server
* Network wide `/msg` and `/r`, social spy for staff
* All of it also in the lobby profile menu

### Clans

* `/clan create <name> <tag>`, the tag `&7[&f%name%&7]` shows next to the name in chat and tab list, each clan picks its colour
* Four roles: member, moderator, co-leader and leader, which role may invite, kick, promote or change the colour is set in `social.yml`
* Clan chat with `/cc`, invites with buttons, open or invite only clans, `/clan info` and `/clan list`
* The clan shows up in friend lists, party lists, `/pinfo` and the lobby menus, a clan menu sits in the lobby profile
* Full API with events, some of them cancellable, so other plugins can build clan wars or clan rankings on top

### Stats, leaderboards and rewards

* Network wide stats with weekly and monthly periods, `/stats [player] [game]` grouped by game
* Floating leaderboards in the lobby, placed with `/leaderboard create`
* Stats of other plugins show up too: through the API, as a pull source for plugins with their own database, or from a PlaceholderAPI placeholder set in `stats.yml`
* `/daily` with a login streak, rewards per day and milestones in any currency
* Vote rewards through NuVotifier with `/vote`, streaks and rewards that wait for offline players

### Queue and JoinMe

* Full servers and groups put players in a queue instead of refusing them, with the place in the action bar
* Priorities by permission, parties wait as one and only go in together, staff can pause, clear and push queues
* `/joinme` sends a clickable invite with the creator's skin face drawn in chat to the lobbies
* Game plugins decide through the API where a JoinMe player lands, otherwise it is the same server and world
* `/joinme preview` shows your own JoinMe to you only

### Cosmetics

* 100 cosmetics in hats, auras, trails, arrow trails, kill effects, win effects and tags next to the name, bought with the network's currencies
* Arrow trails and kill effects work on game servers without any integration, win effects through `/cosmetics play` in the win commands of your game plugin
* Menu with rarities, previews and a buy confirmation, opened from a hotbar chest or `/cosmetics`
* Effects never change the game: no damage, no knockback, nothing to pick up, no block changes

### Nicks

* Name and skin change on every server, with a fake rank that keeps the real permissions
* Auto nick and rules per server group, per round and per world, nether and end follow their overworld
* `/nick`, `/unnick`, `/realname` and a nick tool in the lobby hotbar
* Other players only see the nick, also when they report the nicked player

### Playtime and settings

* `/playtime` with today, this week and this month, time spent AFK does not count
* Milestone rewards and leaderboards for playtime
* `/settings` holds every personal setting in one menu
* Players hear a sound when someone mentions their name in chat
* Timed announcements that every player reads in their own language

### Lobby

* Navigator with server groups and live game states
* Several lobby worlds or lobby servers with balancing, plus premium lobbies
* Profile menu with rank, currencies, level, friends, party and language
* Nick tool, silent lobby, player hider, double jump and void teleport
* NPCs as server selectors, with players, state and queue above their heads
* Parkour courses with checkpoints, best times and rewards, jump pads
* Hotbar items with your own click actions

### Staff tools

* Vanish: hidden from the tab list, the player count and `/list`, silent chests, mobs ignore you, flight and no hunger
* Right click a player while vanished to watch their inventory, armour and offhand live
* `/mod` turns on staff mode with nick and vanish, and it stays on across server switches
* Staff chat, `/stafflist`, `/find`, `/goto`, `/send` and `/netexec`
* Bans, kicks, mutes and warnings reach the player on every proxy at once
* `/network` shows status, players, ping, TPS, memory and uptime of every server

### Everything else

* Currencies the network defines itself, each with its own balance command, registered with Vault and VaultUnlocked
* Levels and XP with `/level`
* LuckPerms prefixes, suffixes, display names and chat colours in chat, tab list and sidebar, `/rank` with durations
* Game states from the API or from a placeholder of any game plugin, `/play <group>` picks the best free server
* Essentials commands such as `/tpall`, `/heal`, `/fly`, `/gm` and `/invsee`
* `/prismarin compat` shows which parts PRISMARIN left to your other plugins, `compatibility.<module>` in `config.yml` decides it for each part
* German and English included, another language is one more `messages_<tag>.yml`
* Network name, colours and chat prefix come from the config
* `/prismarin migrate` moves all data from one storage backend to another
* `/prismarin reload` reloads texts and settings, an update check tells staff about new versions

## For developers

Every system is reachable from other plugins: players, economy, levels, vanish, staff mode, nicks, friends, parties, clans, stats, daily rewards, votes, queue, JoinMe, cosmetics, homes, warps, spawn, playtime, mentions, announcements, reports, chat filter, alt accounts, punishment templates, storage, audit log, maintenance and staff notifications, plus sidebar, tab list, chat and menu services on Paper.

```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("com.github.LeonManuel0705:prismarin:v1.2.0")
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
* License: GPL 3.0. Plugins you build with the API can have any license: [what is allowed](https://github.com/LeonManuel0705/prismarin#license)
