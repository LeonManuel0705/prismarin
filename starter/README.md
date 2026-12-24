# Starter network

`setup.sh` (Linux, macOS) and `setup.ps1` (Windows) build a small network to try PRISMARIN: a Velocity proxy, a lobby with PrismarinLobby and a game server, all on one machine.

They download Velocity and Paper from PaperMC and the jars of the latest PRISMARIN release from GitHub, and stop if a checksum does not match. Then they write the configs: modern forwarding with a fresh secret, the two backends bound to `127.0.0.1`, `server-id` and `servers.yml` for PRISMARIN. Nothing is installed outside the new folder.

## Linux and macOS

```bash
curl -fsSLO https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/starter/setup.sh
bash setup.sh
cd prismarin-network && ./start.sh
```

`start.sh` runs the lobby and the game server in the background (logs in `logs/`) and the proxy in your terminal. Type `end` there to stop all three. From a second terminal, `./console.sh lobby op <name>` runs a command on a backend.

## Windows

In PowerShell:

```powershell
Invoke-WebRequest https://raw.githubusercontent.com/LeonManuel0705/prismarin/main/starter/setup.ps1 -OutFile setup.ps1
powershell -ExecutionPolicy Bypass -File setup.ps1
prismarin-network\start.bat
```

`start.bat` opens one window per server. Type `op <name>` in the lobby and game windows, `stop` to stop a backend and `end` to stop the proxy.

## After the start

The first start downloads PRISMARIN's libraries and takes a minute or two. Then join `localhost:25565` with the Minecraft version of your servers (1.21.11 by default: in the launcher, add an installation with that release, "Latest release" does not fit), make yourself operator and try `/network`, `/friend`, `/party`, `/clan`, `/report`, `/maintenance` and the compass in the lobby. Operators of the lobby and the game server have every PRISMARIN permission on the proxy too (`permissions.trust-backend-operators` in its `admin.yml`), switch that off once you use LuckPerms. Each server keeps its data in its own files, so the welcome and the coins start fresh on the game server; a real network points `storage.mode` at MySQL, MariaDB or MongoDB on every server.

## Options

| Setting | `setup.sh` | `setup.ps1` | Default |
|:---|:---|:---|:---|
| Folder | first argument | `-Folder` | `prismarin-network` |
| Accept the Minecraft EULA without asking | `--accept-eula` | `-AcceptEula` | asks |
| Paper version | `PAPER_VERSION=` | `-PaperVersion` | `1.21.11` |
| Velocity version | `VELOCITY_VERSION=` | `-VelocityVersion` | `3.5.1` |
| Ports | `PROXY_PORT=`, `LOBBY_PORT=`, `GAME_PORT=` | `-ProxyPort`, `-LobbyPort`, `-GamePort` | `25565`, `25566`, `25567` |
| Online mode | `ONLINE_MODE=` | `-OnlineMode` | `true` |

Paper 26 and Velocity 4 need Java 25, for example `PAPER_VERSION=26.4.1 VELOCITY_VERSION=4.4.1 bash setup.sh`. Paper 1.21.11 with Velocity 3.5.1 runs on Java 21.
