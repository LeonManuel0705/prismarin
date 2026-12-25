![A player joins the lobby, opens the navigator with the compass and clicks BedWars to join a free server](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/lobby-navigator.gif)

PRISMARIN Lobby is the lobby plugin for [PRISMARIN](https://hangar.papermc.io/0CPSLeon/Prismarin) networks, a ready-made lobby system and hub core. Put it next to PRISMARIN on your lobby servers and players get a navigator, their profile, a language menu, a nick tool and a quiet place to wait. Every item, menu and text is set in YAML, and every part can be switched off.

![A player double jumps across the lobby and hides all other players with one click](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/lobby-double-jump.gif)

![A player puts on a flame trail, buys angel wings in the cosmetics menu and shows them off in the lobby](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/lobby-cosmetics.gif)

![A player opens the lobby selector and switches to the golden premium lobby](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/lobby-selector.gif)

![A player switches the lobby from German to English in the profile menu, looks through party, clan and stats and claims the daily reward](https://raw.githubusercontent.com/LeonManuel0705/prismarin/media/lobby-profile.gif)

*The pictures recreate the in-game views.*

## Features

* Navigator as server selector with the server groups from servers.yml, live player counts and game states, one click to the best free server
* Lobby selector for several lobby worlds or lobby servers with balancing, plus premium lobbies by permission
* Lobby NPCs that send players to a server group, with players, state and queue above their heads in the language of each viewer
* Parkour courses built in game with checkpoints, best times, rewards and anti cheat rules
* Jump pads with power, height, sound and particles per pad
* Nick tool, silent lobby, player hider, double jump and void teleport
* Spawn on join plus lobby and spawn protection: no block breaking, no damage, no hunger, no weather changes and no mob spawns, while NPC plugins still work
* Welcome title on the first join of a session, not on every server switch
* Join items in the hotbar: every item can be moved, renamed, switched off or replaced
* Your own items with actions per click: player or console commands, messages, action bar texts, menus, servers, server groups, lobbies and sounds
* Profile menu behind the player's own head with rank, currencies, level, friends, party, clan, stats and the daily reward
* Lobby scoreboard in the sidebar with rank, coins, level, an XP bar and the players online
* Floating leaderboards placed with `/leaderboard create`, a cosmetics chest in the hotbar and JoinMe invites in the navigator
* `/lobbybuild` (or `/build`) puts the lobby items away for building and gives them back afterwards
* Language menu with German and English included, another language is one more messages file

## Installation

1. Install [PRISMARIN](https://hangar.papermc.io/0CPSLeon/Prismarin) first: PrismarinCore on every Paper server, PrismarinVelocity on the proxy.
2. Put `PrismarinLobby.jar` into the plugins folder of each lobby server and start it once.
3. Stand where players should appear and run `/setspawn`, then `/setvoid <height>` for the void teleport.

## Commands and permissions

| Command | Permission | Default |
|:---|:---|:---|
| `/lobbybuild [player]`, alias `/build` | `prismarin.lobby.build`, `prismarin.lobby.build.others` | op |
| `/leaderboard create\|remove\|move\|list` | `prismarin.lobby.leaderboard` | op |
| `/lobbynpc create\|remove\|move\|list\|skin\|name\|reload` | `prismarin.lobby.npc` | op |
| `/parkour leave\|checkpoint\|restart\|top` | none | everyone |
| `/parkour create` and the other building commands | `prismarin.lobby.parkour.admin` | op |
| `/jumppad create\|remove\|list\|reload` | `prismarin.lobby.jumppad` | op |
| `/setspawn [clear]` | `prismarin.lobby.setspawn` | op |
| `/setvoid <height\|here\|off> [world]` | `prismarin.lobby.setvoid` | op |
| Premium lobbies | `prismarin.lobby.premium` | nobody |
| Silent lobby item | `prismarin.lobby.silent` | op |

## For developers

`net.prismarin.lobby.api.LobbyService` lets other plugins add hotbar items and entries to the navigator, profile and lobby selector, open lobby menus, send players to a lobby or its spawn, and listen to `LobbyEnteredEvent` and `LobbyLeftEvent`. The full reference is in [docs/modules/lobby.md](https://github.com/LeonManuel0705/prismarin/blob/main/docs/modules/lobby.md).

## Requirements

Paper 1.21.7 to 1.21.11, 26.1.2, 26.2, 26.3 or 26.4.1, Java 21 (Java 25 on Paper 26) and PRISMARIN 1.2.0 or newer on the same server. GPL 3.0 licensed, plugins you build with the API can have any license, source code: https://github.com/LeonManuel0705/prismarin

Questions and ideas: [GitHub Discussions](https://github.com/LeonManuel0705/prismarin/discussions). Bugs: [GitHub issues](https://github.com/LeonManuel0705/prismarin/issues).
