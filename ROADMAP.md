# Roadmap

PRISMARIN is a framework for Minecraft networks on Paper and Velocity. A network installs the jars, puts its own game servers behind it (an existing game plugin just as well as a mode written from scratch) and gets profiles, currencies, languages, server management and staff tools across every server. PRISMARIN ships no game modes of its own, and the lobby is an optional module.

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

## Next: 1.2.0

Finished on `main` and due at the end of December 2026: homes, warps and a spawn that work across the network, PRISMARIN stepping back where another plugin already does the same job (EssentialsX, CMI, LibertyBans, LiteBans, kennytv's Maintenance and more), an import of homes, warps and the spawn from EssentialsX, chat mentions, a settings menu behind `/settings`, playtime with AFK detection, an AFK timer, today, break reminders, an auto-kick and milestone rewards, timed announcements, maintenance of the network, a group or a server with a plan and a countdown, Discord messages through webhooks, punishments that reach a player on every proxy, tags as a cosmetic, lobby NPCs, parkour courses and jump pads, numbers grouped in the player's language, `/prismarin migrate` moving every data collection, a broken `leaderboards.yml` that is never overwritten, and login checks on Paper's connection API, so Paper no longer warns that PrismarinCore listens to the old login event.

## Later

- A documentation site on GitHub Pages: installation, a config reference, placeholders and API examples.
- A toolkit for game modes: arena states, countdowns, map templates with reset, spectators and kits. Optional, a network can just as well keep its own game plugins.

## Not planned

Game modes of PRISMARIN's own, such as MLGRush, Bedwars, Skywars or Murder Mystery, and a season pass. Networks bring those themselves.
