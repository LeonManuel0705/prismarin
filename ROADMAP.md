# Roadmap

PRISMARIN is a core plugin for Minecraft networks on Velocity and Paper. A network installs the jars, puts its own game servers behind it (an existing game plugin just as well as a mode written from scratch) and gets profiles, currencies, languages, server management and staff tools across every server. PRISMARIN ships no game modes of its own, and the lobby is an optional module.

Ground rules for everything that goes in:

- Being compatible means serving the standards other plugins already use (Vault, PlaceholderAPI, LuckPerms) instead of asking them to build PRISMARIN in.
- Every module can be switched off, so PRISMARIN never fights TAB, EssentialsX and the like.
- Every system has a public API with events, so other plugins build on it instead of next to it.
- Texts understand MiniMessage, `&` colour codes and hex (`&#RRGGBB`), placeholders are written as `%name%`.
- Platforms are Paper (and forks such as Purpur) and Velocity. Folia and BungeeCord only if networks ask for them.
- GPL 3.0. Plugins that use only the public API can have any license, and the `api` module and the example plugin are MIT.

## Released

The notes of every version are on the [releases page](https://github.com/LeonManuel0705/prismarin/releases).

| Version | What came in |
| --- | --- |
| 0.2.0 | Branding from the config, currencies the network defines, server groups with properties, the public API with events, modules and whole systems that can be switched off, `/network`, Vault and PlaceholderAPI |
| 0.3.0 | Game states and the connector with `/play`, MySQL, MariaDB and SQLite, the staff tools on the proxy (bans, mutes, kicks, warnings, reports, alerts, maintenance, audit log) and vanish |
| 0.4.0 | `/prismarin migrate` between storage backends, silent containers in vanish, operators of a backend trusted on the proxy |
| 1.0 | Friends, parties and `/msg`, nicks with skins, reports with evidence, punishment templates that escalate, essentials, several lobbies, an API for every system and the example plugin; 1.0.1 to 1.0.4 added the rank display, coloured feedback and much smaller jars |
| 1.1.0 | Clans, the chat filter, alt accounts, `/prismarin reload`, an update check, stats with leaderboards, daily and vote rewards, the server queue, JoinMe and 81 cosmetics; 1.1.1 lets NPC plugins such as SimpleCloud place their NPCs in a protected lobby; 1.1.2 brings players back to a lobby when a full server turns them away, keeps `/play` working while other players switch servers and fixes vanish, nick and operator leaks on the proxy |
| 1.2.0 | Homes, warps and a spawn across the network with an import from EssentialsX, planned maintenance with a countdown for the network, a group or a server, Discord messages, playtime with an AFK timer, a settings menu, chat mentions, timed announcements, tags, lobby NPCs, parkour and jump pads, PRISMARIN stepping back where another plugin already does the same job, punishments that reach a player on every proxy, and a start that waits for the database; 1.2.1 keeps a server running through typos in its settings files and names the line, and notices a database or Redis that disappeared without a word |

## Next: 1.3.0

One chat for several servers: what a player writes on one of them shows on the others, with rank, nick and clan tag. Off until you switch it on, with or without Redis, and every player can turn it off for themselves.

## Then: 1.4.0

PRISMARIN on a single Paper server, without a proxy and without a database: a lobby world next to the survival world, a compass between them, homes, warps, `/tpa`, `/pay`, coins, levels and daily rewards. Setting up a proxy later keeps everything.

## After that

The first evening with a network of your own, from the download to playing with friends:

- One profile on all servers of a machine without a database: coins, friends, homes and stats in one shared file, set up by the starter scripts.
- `/prismarin check` tells in plain words what is set up wrong, also in the console of the proxy when a server cannot be reached.
- A guide that starts with the question where to run a network and explains the common error messages.
- Menus and messages that work for Bedrock players without right clicks and without clicking chat.
- Server groups by name pattern, for clouds that start and stop servers by themselves.

## Later

- `/tpa` and `/ignore` across servers, and a starter network that comes with a game to play.
- Bans, mutes and reports on a single server without a proxy.
- Bedrock forms, and working together with DiscordSRV.
- A toolkit for game modes: arena states, countdowns, map templates with reset, spectators and kits. Optional, a network can just as well keep its own game plugins.

Ideas and wishes go to the [discussions](https://github.com/LeonManuel0705/prismarin/discussions), they decide what comes first.

## Not planned

Game modes of PRISMARIN's own, such as MLGRush, Bedwars, Skywars or Murder Mystery, and a season pass. Networks bring those themselves.
