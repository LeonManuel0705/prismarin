#!/usr/bin/env bash
set -euo pipefail

PAPER_VERSION="${PAPER_VERSION:-1.21.11}"
VELOCITY_VERSION="${VELOCITY_VERSION:-3.5.1}"
PROXY_PORT="${PROXY_PORT:-25565}"
LOBBY_PORT="${LOBBY_PORT:-25566}"
GAME_PORT="${GAME_PORT:-25567}"
ONLINE_MODE="${ONLINE_MODE:-true}"
REPO="LeonManuel0705/prismarin"
AGENT="prismarin-starter"

usage() {
  cat <<USAGE
Sets up a small PRISMARIN network: a Velocity proxy, a lobby and a game server.

  ./setup.sh [--accept-eula] [folder]

folder          where the network goes, default prismarin-network
--accept-eula   you accept the Minecraft EULA (https://aka.ms/MinecraftEULA)

Environment variables, with their defaults:
  PAPER_VERSION=$PAPER_VERSION  VELOCITY_VERSION=$VELOCITY_VERSION
  PROXY_PORT=$PROXY_PORT  LOBBY_PORT=$LOBBY_PORT  GAME_PORT=$GAME_PORT  ONLINE_MODE=$ONLINE_MODE
Paper 26 and Velocity 4 need Java 25, for example PAPER_VERSION=26.4.1 VELOCITY_VERSION=4.4.1.
USAGE
}

EULA=false
TARGET=prismarin-network
for arg in "$@"; do
  case "$arg" in
    --accept-eula) EULA=true ;;
    -h|--help) usage; exit 0 ;;
    -*) echo "Unknown option $arg" >&2; usage; exit 1 ;;
    *) TARGET="$arg" ;;
  esac
done

fail() { echo "Error: $*" >&2; exit 1; }

command -v java >/dev/null || fail "Java is not installed. Paper $PAPER_VERSION needs Java 21 or newer."
command -v curl >/dev/null || fail "curl is not installed."
JAVA_MAJOR=$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1) || true
NEEDED=21
case "$PAPER_VERSION" in 1.*) ;; *) NEEDED=25 ;; esac
case "$VELOCITY_VERSION" in 3.*) ;; *) NEEDED=25 ;; esac
[ -n "$JAVA_MAJOR" ] && [ "$JAVA_MAJOR" -ge "$NEEDED" ] || fail "Found Java ${JAVA_MAJOR:-unknown}, these versions need Java $NEEDED or newer."

if [ "$EULA" != true ]; then
  printf 'Minecraft servers need you to accept the Minecraft EULA (https://aka.ms/MinecraftEULA). Accept it? [y/N] '
  read -r answer
  case "$answer" in y|Y|yes|Yes) EULA=true ;; *) fail "The servers cannot start without the EULA." ;; esac
fi

[ -e "$TARGET" ] && fail "$TARGET already exists. Pick another folder or remove it first."

sha256() {
  if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

download() {
  curl -fsSL -A "$AGENT" --retry 2 -o "$1" "$2" || fail "Download failed: $2"
  [ "$(sha256 "$1")" = "$3" ] || fail "Checksum of $(basename "$1") does not match."
}

papermc() {
  local json url sum channel
  json=$(curl -fsSL -A "$AGENT" "https://fill.papermc.io/v3/projects/$1/versions/$2/builds/latest") \
    || fail "PaperMC has no $1 $2."
  url=$(printf '%s' "$json" | grep -o '"url":"https://[^"]*\.jar"' | head -1 | cut -d'"' -f4)
  sum=$(printf '%s' "$json" | grep -o '"sha256":"[0-9a-f]\{64\}"' | head -1 | cut -d'"' -f4)
  channel=$(printf '%s' "$json" | grep -o '"channel":"[A-Z]*"' | head -1 | cut -d'"' -f4)
  [ -n "$url" ] && [ -n "$sum" ] || fail "Could not read the download of $1 $2."
  echo "  $1 $2: $(basename "$url")"
  case "$channel" in ALPHA|BETA) echo "  PaperMC marks this build as $channel, keep it away from live servers." ;; esac
  download "$3" "$url" "$sum"
}

RELEASE=""
prismarin() {
  local sum
  [ -n "$RELEASE" ] || RELEASE=$(curl -fsSL -A "$AGENT" "https://api.github.com/repos/$REPO/releases/latest" | tr ',{}' '\n\n\n') \
    || fail "Could not reach GitHub."
  sum=$(printf '%s\n' "$RELEASE" | awk -v want="\"name\":\"$1\"" '$0 == want { found = 1; next } found && /^"digest":"sha256:/ { sub(/^"digest":"sha256:/, ""); sub(/"$/, ""); print; exit }')
  [ -n "$sum" ] || fail "The latest release has no $1."
  download "$2" "https://github.com/$REPO/releases/latest/download/$1" "$sum"
}

SECRET=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')

echo "Downloading into $TARGET"
mkdir -p "$TARGET"/proxy/plugins/prismarin-core "$TARGET"/lobby/plugins/PrismarinCore "$TARGET"/game/plugins/PrismarinCore "$TARGET"/logs
cd "$TARGET"
papermc velocity "$VELOCITY_VERSION" proxy/velocity.jar
papermc paper "$PAPER_VERSION" lobby/paper.jar
cp lobby/paper.jar game/paper.jar
prismarin PrismarinVelocity.jar proxy/plugins/PrismarinVelocity.jar
TAG=$(printf '%s\n' "$RELEASE" | grep -o '^"tag_name":"[^"]*"' | cut -d'"' -f4)
echo "  PRISMARIN $TAG"
prismarin PrismarinCore.jar lobby/plugins/PrismarinCore.jar
cp lobby/plugins/PrismarinCore.jar game/plugins/PrismarinCore.jar
prismarin PrismarinLobby.jar lobby/plugins/PrismarinLobby.jar

printf '%s' "$SECRET" > proxy/forwarding.secret
cat > proxy/velocity.toml <<TOML
config-version = "2.7"
bind = "0.0.0.0:$PROXY_PORT"
motd = "<#22D3EE>A PRISMARIN network"
online-mode = $ONLINE_MODE
player-info-forwarding-mode = "MODERN"
forwarding-secret-file = "forwarding.secret"

[servers]
lobby = "127.0.0.1:$LOBBY_PORT"
game = "127.0.0.1:$GAME_PORT"
try = ["lobby"]

[forced-hosts]
TOML

SERVERS=$(cat <<YAML
servers:
  lobby:
    display-name: "<gradient:#22D3EE:#2DD4BF>Lobby</gradient>"
    host: "127.0.0.1"
    port: $LOBBY_PORT
    group: lobby
    icon: PRISMARINE
  game:
    display-name: "&#FBBF24Game"
    host: "127.0.0.1"
    port: $GAME_PORT
    group: game
    icon: ENDER_PEARL
YAML
)
printf '%s\n' "$SERVERS" > proxy/plugins/prismarin-core/servers.yml
printf 'permissions:\n  trust-backend-operators: true\n' > proxy/plugins/prismarin-core/admin.yml

for server in lobby game; do
  port=$LOBBY_PORT
  [ "$server" = game ] && port=$GAME_PORT
  echo "eula=true" > "$server/eula.txt"
  cat > "$server/server.properties" <<PROPS
server-ip=127.0.0.1
server-port=$port
online-mode=false
white-list=false
PROPS
  mkdir -p "$server/config"
  cat > "$server/config/paper-global.yml" <<YAML
proxies:
  velocity:
    enabled: true
    online-mode: $ONLINE_MODE
    secret: '$SECRET'
YAML
  printf 'server-id: %s\n' "$server" > "$server/plugins/PrismarinCore/config.yml"
  printf '%s\n' "$SERVERS" > "$server/plugins/PrismarinCore/servers.yml"
done

cat > start.sh <<'START'
#!/usr/bin/env bash
cd "$(dirname "$0")"
ROOT=$(pwd)
JAVA="${JAVA:-java}"
pids=()
for server in lobby game; do
  rm -f "$server/.console"
  mkfifo "$server/.console"
  (cd "$server" && exec "$JAVA" -Xms1G -Xmx2G -jar paper.jar --nogui < .console) > "logs/$server.log" 2>&1 &
  pids+=("$!")
done
exec 4<>lobby/.console 5<>game/.console
stop_backends() {
  echo stop >&4
  echo stop >&5
  wait "${pids[@]}" 2>/dev/null
  rm -f "$ROOT/lobby/.console" "$ROOT/game/.console"
}
trap stop_backends EXIT
echo "Lobby and game start in the background, their logs are in logs/."
echo "Run their commands with ./console.sh lobby op <name> from a second terminal."
echo "The proxy runs in this window. Type end to stop the whole network."
cd proxy && "$JAVA" -Xms512M -Xmx1G -jar velocity.jar
START
cat > console.sh <<'CONSOLE'
#!/usr/bin/env bash
cd "$(dirname "$0")"
server="${1:-}"
shift || true
if [ ! -p "$server/.console" ] || [ "$#" -eq 0 ]; then
  echo "Usage: ./console.sh lobby|game <command>, while ./start.sh runs" >&2
  exit 1
fi
printf '%s\n' "$*" > "$server/.console"
echo "Sent to $server, see logs/$server.log"
CONSOLE
chmod +x console.sh
chmod +x start.sh

cat <<DONE

Done. Start the network with

  cd $TARGET && ./start.sh

Join localhost:$PROXY_PORT with Minecraft $PAPER_VERSION (in the launcher, add an
installation with that release), then make yourself operator from a second terminal:

  ./console.sh lobby op <your name>
  ./console.sh game op <your name>

Try /network, /friend, /party, /maintenance and the compass in the lobby.

Every operator of the lobby or the game server can use all staff commands on
the proxy too. Before you make anybody else operator, switch that off in
proxy/plugins/prismarin-core/admin.yml (trust-backend-operators: false).
DONE
