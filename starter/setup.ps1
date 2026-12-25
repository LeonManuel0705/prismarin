param(
    [string]$Folder = 'prismarin-network',
    [switch]$AcceptEula,
    [string]$PaperVersion = '1.21.11',
    [string]$VelocityVersion = '3.5.1',
    [int]$ProxyPort = 25565,
    [int]$LobbyPort = 25566,
    [int]$GamePort = 25567,
    [string]$OnlineMode = 'true'
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Repo = 'LeonManuel0705/prismarin'
$Headers = @{ 'User-Agent' = 'prismarin-starter' }

function Fail([string]$Message) {
    Write-Host "Error: $Message" -ForegroundColor Red
    exit 1
}

function Write-Text([string]$Path, [string]$Text) {
    [IO.File]::WriteAllText($Path, $Text.Replace("`r`n", "`n"), (New-Object Text.UTF8Encoding $false))
}

$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { Fail "Java is not installed. Paper $PaperVersion needs Java 21 or newer." }
$versionLine = (& cmd /c "java -version 2>&1" | Where-Object { $_ -match 'version "' } | Select-Object -First 1)
$major = if ($versionLine -match 'version "(\d+)') { [int]$Matches[1] } else { 0 }
$needed = if ($PaperVersion.StartsWith('1.') -and $VelocityVersion.StartsWith('3.')) { 21 } else { 25 }
if ($major -lt $needed) { Fail "Found Java $major, these versions need Java $needed or newer." }

if (-not $AcceptEula) {
    $answer = Read-Host 'Minecraft servers need you to accept the Minecraft EULA (https://aka.ms/MinecraftEULA). Accept it? [y/N]'
    if ($answer -notmatch '^(y|yes)$') { Fail 'The servers cannot start without the EULA.' }
}

if (Test-Path $Folder) { Fail "$Folder already exists. Pick another folder or remove it first." }

function Get-Checked([string]$Path, [string]$Url, [string]$Sha256) {
    Invoke-WebRequest -Uri $Url -OutFile $Path -Headers $Headers -UseBasicParsing
    $actual = (Get-FileHash -Algorithm SHA256 -Path $Path).Hash.ToLowerInvariant()
    if ($actual -ne $Sha256.ToLowerInvariant()) { Fail "Checksum of $(Split-Path $Path -Leaf) does not match." }
}

function Get-PaperMc([string]$Project, [string]$Version, [string]$Path) {
    try {
        $build = Invoke-RestMethod -Uri "https://fill.papermc.io/v3/projects/$Project/versions/$Version/builds/latest" -Headers $Headers
    } catch {
        Fail "PaperMC has no $Project $Version."
    }
    $download = $build.downloads.'server:default'
    Write-Host "  $Project ${Version}: $($download.name)"
    if ($build.channel -in 'ALPHA', 'BETA') {
        Write-Host "  PaperMC marks this build as $($build.channel), keep it away from live servers."
    }
    Get-Checked $Path $download.url $download.checksums.sha256
}

$release = $null
function Get-Prismarin([string]$Name, [string]$Path) {
    if (-not $script:release) {
        $script:release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers $Headers
    }
    $asset = $script:release.assets | Where-Object { $_.name -eq $Name } | Select-Object -First 1
    if (-not $asset -or -not $asset.digest) { Fail "The latest release has no $Name." }
    Get-Checked $Path $asset.browser_download_url ($asset.digest -replace '^sha256:', '')
}

$bytes = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$secret = -join ($bytes | ForEach-Object { $_.ToString('x2') })

Write-Host "Downloading into $Folder"
foreach ($dir in 'proxy\plugins\prismarin-core', 'lobby\plugins\PrismarinCore', 'game\plugins\PrismarinCore', 'lobby\config', 'game\config') {
    New-Item -ItemType Directory -Force -Path (Join-Path $Folder $dir) | Out-Null
}
$root = (Resolve-Path $Folder).Path
Get-PaperMc 'velocity' $VelocityVersion "$root\proxy\velocity.jar"
Get-PaperMc 'paper' $PaperVersion "$root\lobby\paper.jar"
Copy-Item "$root\lobby\paper.jar" "$root\game\paper.jar"
Get-Prismarin 'PrismarinVelocity.jar' "$root\proxy\plugins\PrismarinVelocity.jar"
Write-Host "  PRISMARIN $($release.tag_name)"
Get-Prismarin 'PrismarinCore.jar' "$root\lobby\plugins\PrismarinCore.jar"
Copy-Item "$root\lobby\plugins\PrismarinCore.jar" "$root\game\plugins\PrismarinCore.jar"
Get-Prismarin 'PrismarinLobby.jar' "$root\lobby\plugins\PrismarinLobby.jar"

Write-Text "$root\proxy\forwarding.secret" $secret
Write-Text "$root\proxy\velocity.toml" @"
config-version = "2.7"
bind = "0.0.0.0:$ProxyPort"
motd = "<#22D3EE>A PRISMARIN network"
online-mode = $OnlineMode
player-info-forwarding-mode = "MODERN"
forwarding-secret-file = "forwarding.secret"

[servers]
lobby = "127.0.0.1:$LobbyPort"
game = "127.0.0.1:$GamePort"
try = ["lobby"]

[forced-hosts]

"@

$servers = @"
servers:
  lobby:
    display-name: "<gradient:#22D3EE:#2DD4BF>Lobby</gradient>"
    host: "127.0.0.1"
    port: $LobbyPort
    group: lobby
    icon: PRISMARINE
  game:
    display-name: "&#FBBF24Game"
    host: "127.0.0.1"
    port: $GamePort
    group: game
    icon: ENDER_PEARL

"@
Write-Text "$root\proxy\plugins\prismarin-core\servers.yml" $servers
Write-Text "$root\proxy\plugins\prismarin-core\admin.yml" "permissions:`n  trust-backend-operators: true`n"

foreach ($server in 'lobby', 'game') {
    $port = if ($server -eq 'lobby') { $LobbyPort } else { $GamePort }
    Write-Text "$root\$server\eula.txt" "eula=true`n"
    Write-Text "$root\$server\server.properties" "server-ip=127.0.0.1`nserver-port=$port`nonline-mode=false`nwhite-list=false`n"
    Write-Text "$root\$server\config\paper-global.yml" @"
proxies:
  velocity:
    enabled: true
    online-mode: $OnlineMode
    secret: '$secret'

"@
    Write-Text "$root\$server\plugins\PrismarinCore\config.yml" "server-id: $server`n"
    Write-Text "$root\$server\plugins\PrismarinCore\servers.yml" $servers
}

[IO.File]::WriteAllText("$root\start.bat", (@(
    '@echo off',
    'cd /d "%~dp0"',
    'start "PRISMARIN lobby" /D lobby java -Xms1G -Xmx2G -jar paper.jar --nogui',
    'start "PRISMARIN game" /D game java -Xms1G -Xmx2G -jar paper.jar --nogui',
    'start "PRISMARIN proxy" /D proxy java -Xms512M -Xmx1G -jar velocity.jar'
) -join "`r`n") + "`r`n")

Write-Host ''
Write-Host 'Done. Start the network with'
Write-Host ''
Write-Host "  $root\start.bat"
Write-Host ''
Write-Host 'Three windows open, one per server. The first start downloads libraries and takes a minute or two.'
Write-Host "Join localhost:$ProxyPort with Minecraft $PaperVersion (in the launcher, add an installation with that release),"
Write-Host "type op <your name> in the lobby and game windows,"
Write-Host 'then try /network, /friend, /party, /maintenance and the compass in the lobby. Type stop in the server windows and end in the proxy window to shut down.'
Write-Host ''
Write-Host 'Every operator of the lobby or the game server can use all staff commands on the proxy too.'
Write-Host 'Before you make anybody else operator, switch that off in proxy\plugins\prismarin-core\admin.yml (trust-backend-operators: false).'
