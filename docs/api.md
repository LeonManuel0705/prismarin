# PRISMARIN API

Everything PRISMARIN does for a network is reachable from other plugins through the `:api` module: players, profiles, currencies, storage, stats and leaderboards, playtime, daily rewards, votes, friends, parties, nicks, chat mentions, reports, punishments, the chat filter, alt accounts, the audit log, maintenance, staff alerts, game states, the server queue, announcements and the server directory. A game plugin or an anticheat never needs its own database, its own nick handling or its own connection to the proxy.

This page lists every service, how to get it on Paper and on Velocity, the events, and short examples. The example plugin in [`example-paper`](../example-paper) uses most of it in small classes. Module details live in [`docs/modules`](modules).

**Your plugin, your license:** a plugin that uses only the public API can have any license, also closed source or paid, and you do not have to publish its code. The public API is everything in `net.prismarin.api`, `net.prismarin.core.api`, `net.prismarin.core.gui` and `net.prismarin.lobby.api`, plus the class `CoreApi`. The examples on this page are free to copy. PRISMARIN itself is GPL 3.0, see [what is allowed](../README.md#license).

## Adding the dependency

The API is a small jar without platform code. Paper and Velocity already ship Adventure and Gson, so the jar declares no dependencies of its own. Always add it as `compileOnly`, PrismarinCore provides the classes at runtime.

### JitPack

```kotlin
repositories {
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("com.github.LeonManuel0705:prismarin:v1.2.0")
}
```

JitPack builds the tag with `jitpack.yml` (Java 21, only `:api` is installed). Because that is the only artifact, JitPack publishes it as `com.github.LeonManuel0705:prismarin:<tag>`.

With Maven:

```xml
<repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
</repository>

<dependency>
    <groupId>com.github.LeonManuel0705</groupId>
    <artifactId>prismarin</artifactId>
    <version>v1.2.0</version>
    <scope>provided</scope>
</dependency>
```

### Building it yourself

```bash
./gradlew :api:publishToMavenLocal
```

Then use `mavenLocal()` and `net.prismarin:prismarin-api` with the version of your checkout (`1.2.0` for the tag `v1.2.0`). The publication contains the jar, a sources jar and a POM with the MIT license, which applies to this jar.

## Getting the API

### Paper

```yaml
depend: [PrismarinCore]
```

```java
Prismarin prismarin = PrismarinProvider.get();
```

The same instances are registered in the Bukkit `ServicesManager`: `Prismarin`, `PlayerService`, `FriendService`, `PartyService`, `ClanService`, `NickService` (when the nick module is on), `DataStorage`, `AuditService`, `MaintenanceService`, `NotificationService`, `ReportService`, `PunishmentTemplates`, `AltService`, `VoteService`, `QueueService`, `LevelService` (when `systems.levels` is on), `VanishService` (when `modules.vanish` is on), `StaffModeService` (when `modules.staff-mode` is on), `ChatFilterService` (when the chat filter module is on), `MentionService` (when `modules.mentions` is on), `StatsService` (when `modules.stats` is on), `PlaytimeService` (when `modules.playtime` is on), `DailyRewardService` (when `modules.daily-rewards` is on), `JoinMeService` (when `modules.joinme` is on) and `CosmeticService` (when `modules.cosmetics` is on).

```java
NotificationService notifications = Bukkit.getServicesManager().load(NotificationService.class);
```

Modules inside this repository can also use a child injector, see [`conventions.md`](conventions.md). It gives access to internal classes, which are not part of the public API.

What only exists on Paper lives in `net.prismarin.core.api` and `net.prismarin.core.gui` of PrismarinCore and is reached through `CoreApi.get()`: the sidebar, the tab list, the chat line, menus (with the click pause of PRISMARIN's menus, which a menu of your own can turn off with `Menu.clickPause(false)`) and the player settings of `/settings` (`CoreApi.get().settings()`, a `PlayerSettingsService` where plugins register their own settings and listen to `PlayerSettingChangedEvent`). See [`core-paper.md`](modules/core-paper.md#plugin-apis-on-paper) and [Player settings](modules/core-paper.md#player-settings). These classes and the lobby API are not in the JitPack jar: add `PrismarinCore.jar` or `PrismarinLobby.jar` from the [release](https://github.com/LeonManuel0705/prismarin/releases) as `compileOnly`, and never pack them into your own jar.

### Velocity

```java
@Plugin(id = "myplugin", dependencies = {@Dependency(id = "prismarin-core")})
public final class MyPlugin {

    @Subscribe
    public void onInitialize(ProxyInitializeEvent event) {
        Prismarin prismarin = PrismarinProvider.get();
    }
}
```

`PrismarinProvider.isAvailable()` tells whether PrismarinCore is enabled. Every service below hangs off the `Prismarin` instance; the static holders of each package (`PlayerApi`, `SocialApi`, `ModerationApi`, `StatsApi`, `AdminApi` and the other classes named `...Api`) return the same objects for code that has no `Prismarin` at hand.

## Entry points

| Call | Type | Paper | Velocity |
|:---|:---|:---|:---|
| `serverId()` | `String` | `server-id` of this server | `server-id` of the proxy |
| `branding()` | `Branding` | yes | yes |
| `profiles()` | `ProfileService` | yes | yes |
| `economy()` | `EconomyService` | yes, a stub when `systems.economy` is off | yes |
| `locale()` | `LocaleService` | yes | yes |
| `messageBus()` | `MessageBus` | Redis or in process | Redis or in process |
| `servers()` | `ServerDirectory` | `servers.yml` | `servers.yml` plus Velocity servers |
| `serverStatus()` | `ServerStatusService` | yes | yes |
| `gameState()` | `GameStateService` | state of this server | not used |
| `connector()` | `NetworkConnector` | yes | yes |
| `punishments()` | `PunishmentService` | yes | yes |
| `events()` | `EventBus` | events of this server | events of the proxy |
| `enabledSystems()`, `systemEnabled(name)` | `Set<String>`, `boolean` | yes | yes |
| `players()` | `PlayerService` | yes | yes |
| `levels()` | `Optional<LevelService>` | when `systems.levels` is on | when `systems.levels` is on |
| `vanish()`, `staffMode()` | `Optional<VanishService>`, `Optional<StaffModeService>` | `vanish()` when `modules.vanish` is on, `staffMode()` when `modules.staff-mode` is on | empty |
| `friends()`, `parties()` | `Optional<FriendService>`, `Optional<PartyService>` | yes | when the module is on |
| `clans()` | `Optional<ClanService>` | yes, mirror plus calls to the proxy | when `modules.clans` is on |
| `reports()` | `Optional<ReportService>` | forwarded to the proxy | when `modules.reports` is on |
| `punishmentTemplates()` | `Optional<PunishmentTemplates>` | forwarded to the proxy | when `modules.punishments` is on |
| `chatFilter()` | `Optional<ChatFilterService>` | this server's filter when `modules.chat-filter` is on | the proxy's filter for private and party messages when `modules.chat-filter` is on |
| `alts()` | `Optional<AltService>` | forwarded to the proxy | when `modules.alts` is on |
| `nicks()` | `Optional<NickService>` | when `modules.nick` is on | empty |
| `mentions()` | `Optional<MentionService>` | when `modules.mentions` is on | empty |
| `stats()` | `Optional<StatsService>` | when `modules.stats` is on | empty |
| `playtime()` | `Optional<PlaytimeService>` | when `modules.playtime` (and `modules.stats`) is on | empty |
| `dailyRewards()` | `Optional<DailyRewardService>` | when `modules.daily-rewards` is on | empty |
| `votes()` | `Optional<VoteService>` | forwarded to the proxy | when `modules.votes` is on |
| `queue()` | `Optional<QueueService>` | yes, forwarded to the proxy | when `modules.queue` is on |
| `announcements()` | `Optional<AnnouncementService>` | empty | when `modules.announcements` is on: the timed announcements and the choice of every player |
| `joinMe()` | `Optional<JoinMeService>` | when `modules.joinme` is on: the command side, handlers, calls to the proxy | when `modules.joinme` is on: the JoinMes, cooldowns and broadcast |
| `skinFaces()` | `Optional<SkinFaces>` | when `modules.joinme` is on | when `modules.joinme` is on |
| `cosmetics()` | `Optional<CosmeticService>` | when `modules.cosmetics` is on: catalogue, ownership, menus, particles, hats, effects, tags | empty |
| `homes()` | `Optional<HomeService>` | when `modules.homes` is on: the homes of this server's scope, set, delete, teleport | empty |
| `warps()` | `Optional<WarpService>` | when `modules.warps` is on: the warps of the network, set, delete, teleport | empty |
| `spawn()` | `Optional<SpawnService>` | when `modules.spawn` is on: the spawn of each world, set, clear, teleport | empty |
| `storage()` | `DataStorage` | yes | yes |
| `audit()` | `AuditService` | yes | yes |
| `maintenance()` | `Optional<MaintenanceService>` | forwarded to the proxy | when `maintenance` or `server-maintenance` is on |
| `notifications()` | `NotificationService` | forwarded to the proxy | yes |
| `reloads()`, `updates()` | `ReloadService`, `Optional<UpdateService>` | yes | yes |

All I/O returns a `CompletableFuture` that completes on a worker thread. Switch back to the main thread before touching Bukkit (`Bukkit.getScheduler().runTask(plugin, ...)`); sending Adventure messages is safe from any thread.

## Players

`PlayerService` answers everything about a player with nicks, vanish and the chosen language already applied.

```java
PlayerService players = prismarin.players();
String shown = players.displayName(viewer, target);
RankDisplay rank = players.rank(viewer, target);
Locale language = players.locale(target);
players.resolve(viewer, typedName).thenAccept(found -> found.ifPresent(player -> log(player.shownName())));
players.attributes().register(PlayerAttribute.of("bedwars_wins", player -> String.valueOf(wins(player.uuid()))));
players.ranks().register(uuid -> premium(uuid) ? Optional.of(PREMIUM_RANK) : Optional.empty(), 10);
```

`displayName` shows the real name only to the player himself and to holders of `prismarin.nick.realname`. Attributes appear as `%prismarin_data_<key>%` and in the lobby profile, rank sources override the LuckPerms rank in chat, tablist and sidebar. Details: [`core-paper.md`](modules/core-paper.md#players-names-nicks-language-server-and-world).

## Profiles, levels and XP

```java
prismarin.profiles().getCached(uuid).ifPresent(profile -> log(profile.getLevel()));
prismarin.profiles().modify(uuid, profile -> profile.addXp(50));
```

`getCached` reads the profile of an online player without I/O. `modify` loads the profile when needed, applies the change in order with other changes of that player and saves it. `addXp` levels up automatically. Check `systemEnabled(PrismarinSystems.LEVELS)` before showing levels.

`prismarin.levels()` is the level service itself (`Optional<LevelService>`, empty while `systems.levels` is off): `addXp(uuid, amount, reason)`, `setLevel` and `addLevels` answer with a `LevelChange`, `progress(uuid)` and `find(uuid)` read the progress. `XpGainedEvent` fires when XP was added, `LevelChangedEvent` when the level changed. Details: [`modules/api.md`](modules/api.md#levels-and-xp).

## Economy

```java
Currency coins = prismarin.economy().primaryCurrency();
prismarin.economy().deposit(uuid, coins, 50).thenAccept(result -> log(result.success() + " " + result.newBalance()));
prismarin.economy().currency("gems").ifPresent(gems -> prismarin.economy().withdraw(uuid, gems, 3));
```

Every transaction is atomic in the database. With `systems.economy: false` every call fails with `SYSTEM_DISABLED`; check `systemEnabled(PrismarinSystems.ECONOMY)` first.

## Storage for plugins

`storage()` gives each plugin its own namespace in PRISMARIN's configured storage (JSON files, SQLite, MySQL or MariaDB, MongoDB). A game plugin stores its stats there and gets the same backend, the same backups and `/prismarin migrate` for free.

```java
DataNamespace data = prismarin.storage().namespace("bedwars");

TypedCollection<Stats> stats = data.collection("stats", Stats.class);
stats.save(uuid.toString(), new Stats(12, 30));
stats.find(uuid.toString()).thenAccept(found -> found.ifPresent(value -> log(value.wins())));
stats.findBy("wins", "12").thenAccept(list -> log(list.size()));
stats.list().thenAccept(all -> all.forEach((id, value) -> log(id + " " + value)));

DataCollection raw = data.collection("maps");
raw.save("castle", "{\"author\":\"Leon\",\"size\":4}");
```

| Rule | Value |
|:---|:---|
| Namespace | `[a-z0-9][a-z0-9-]{1,23}`, lowercased, `prismarin` is reserved |
| Collection | `[a-z0-9][a-z0-9-]{0,31}`, lowercased |
| Document id | 1 to 128 characters, case sensitive, any text |
| Physical name | `ext_<namespace>_<collection>`; PRISMARIN's own collections never start with `ext_`, and namespaces cannot contain `_`, so two plugins never share a collection |
| `findBy(field, value)` | matches top level primitive fields as text (`"wins"` and `"12"` match `{"wins":12}`) |
| Typed collections | Gson, records work; pass your own `Gson` with `collection(name, type, gson)` |
| Sharing | with `MONGO` or `MYSQL` every server sees the same documents, with `LOCAL` or `SQLITE` each server has its own |
| Migration | `/prismarin migrate` and `/prismarinproxy migrate` move every `ext_` collection along |

Invalid names and ids throw `IllegalArgumentException` right away. Writes are last write wins; keep one writer per document (for example the server the player is on) when several servers could change it.

## Stats and leaderboards

```java
prismarin.stats().ifPresent(stats -> {
    stats.increment(winner, "bedwars.wins");
    stats.increment(killer, "bedwars.kills", 1);
    stats.record(runner, "parkour.time", millis);
    stats.set(player, "bedwars.level", 12);

    stats.top("bedwars.wins", StatPeriod.WEEKLY, 10).thenAccept(board -> board.entries().forEach(entry ->
            log(entry.rank() + ". " + entry.name() + " " + entry.value())));
    stats.rank(player, "bedwars.wins", StatPeriod.ALL_TIME).thenAccept(rank -> rank.ifPresent(this::show));
    stats.cached(player).ifPresent(values -> log(values.value("bedwars.wins", StatPeriod.MONTHLY)));
    stats.define(StatDefinition.of("bedwars.wins", "Wins").withProfile(true));
});
prismarin.events().subscribe(StatRecordEvent.class, event -> announce(event.player(), event.key(), event.value()));
```

| Call | What it does |
|:---|:---|
| `increment(player, key[, amount])` | adds to the all time value and the current weekly and monthly totals, atomic in the storage |
| `set(player, key, value)` | sets the all time value; weekly and monthly move by the same difference |
| `record(player, key, value)` | keeps the better value (`highest` or `lowest` from `stats.yml`) for all time, the week and the month; `StatRecordEvent` when it improved |
| `stats(player)`, `value(player, key, period)` | read one player's `PlayerStats` |
| `cached(player)` | players on this server without I/O, used by placeholders and menus |
| `top(key, period, size)`, `cachedTop(key, period)` | `Leaderboard` with `LeaderboardEntry(rank, player, name, value)`; names respect nicks and vanish |
| `rank(player, key, period)`, `cachedRank(...)` | position of a player, also below the cached list |
| `periods()`, `periodId(period)` | enabled periods and the id of the running week (`2026-11-09`) or month (`2026-11`) |
| `definition(key)`, `definitions()`, `define(definition)`, `format(key, value, locale)` | shown name, `StatFormat` (`number`, `plain`, `duration`, `millis`, `decimal`) and `StatOrder`; `stats.yml` wins over `define` |
| `game(id)`, `games()`, `defineGame(game)` | `StatGame` metadata of a game: name (one text or one per language), icon material for menus, colour, order, featured stats; `stats.yml` wins field by field |
| `registerSource(source)`, `source(game)` | a `StatSource` for a game whose plugin keeps its stats in its own storage |

Keys match `[a-z0-9][a-z0-9.-]{0,63}`, the part before the first dot is the game (`bedwars.wins` belongs to `bedwars`). Underscores are not allowed so placeholders can split on them. Top lists are never read per call: one read of all stats builds every list that was asked for in the last ten minutes, every `leaderboards.refresh-seconds`. With `MONGO` or `MYSQL` every server counts into the same numbers, with `LOCAL` or `SQLITE` each server has its own. Details: [`core-paper.md`](modules/core-paper.md#stats-and-leaderboards).

### Stats of other plugins

`/stats`, the PlaceholderAPI placeholders and the lobby leaderboards are open for every plugin. There are three ways in, and a plugin can mix them.

**1. Push values.** `increment`, `set` and `record` as above. Nothing else is needed: a key nobody described gets a name from the key (`bedwars.final-kills` shows as "Final kills" under the game "Bedwars", `bedwars.solo.wins` as "Solo wins") and a format guessed from its unit (`-millis` or `-ms` as `1:02.345`, `-seconds` as `1:02:03`, everything else as a grouped number in the viewer's language). `define` and `defineGame` make it look exactly right:

```java
prismarin.stats().ifPresent(stats -> {
    stats.define(new StatDefinition("bedwars.kd", NoticeText.of("K/D"), StatFormat.DECIMAL, StatOrder.HIGHEST,
            true, false));
    stats.defineGame(StatGame.of("bedwars", "Bed Wars").withName("de", "Bettenkrieg")
            .withIcon("RED_BED").withColor("#F87171").withOrder(10).withFeatured("wins", "final-kills"));
});
```

`StatGame`: `id` (the part before the dot, `[a-z0-9][a-z0-9-]{0,62}`), `name` (a `NoticeText`: one text, a message key or one text per language), `icon` (a material name such as `RED_BED`, for menus that list games), `color` (`#RRGGBB` or a colour name such as `gold`, used for the game in `/stats`), `order` (lower first, default `100`) and `featured` (stats shown first, with or without the game in front). Definitions and games registered through the API are also written to the shared collection `stat-catalog`, so a lobby without the game plugin names and formats its stats the same way (with `MONGO` or `MYSQL`; every server reads it on start and every five minutes). `stats.yml` still wins.

**2. Register a pull source.** A plugin with its own database answers on demand instead of pushing:

```java
Subscription source = prismarin.stats().orElseThrow().registerSource(
        StatSource.of("arena", player -> arenaDatabase.load(player)
                .thenApply(found -> Map.of("wins", found.wins(), "games", found.games()))));
```

| Method of `StatSource` | Default | Meaning |
| --- | --- | --- |
| `game()` | | the game the source answers for, one source per game (a new one replaces the old) |
| `values(player)` | | all time values as `CompletableFuture<Map<String, Long>>`; keys with or without the game in front (`wins` and `arena.wins` are the same) |
| `periods()`, `values(player, period)` | `ALL_TIME` only | a source that knows its weekly or monthly values lists those periods and answers them |
| `topLists()`, `top(key, period, size)` | `false`, empty | a source with its own top lists answers them; ranks are then only known for listed players |

The source is called off the main thread and may answer on any thread; a source that fails or takes longer than `sources.timeout-millis` (default 3 s) is skipped and the stored values show. Every read of a player's stats (`stats(player)`, `/stats`, `rank`, a join on any server with the source) asks the source and puts its values over the stored ones of that game; stored keys the source does not return stay.

Mirroring: when a source has no top lists of its own, every value it returns is written into the shared stats store when it is read, whenever it differs from the stored one. Leaderboards, ranks, the `top_` placeholders and the lobby boards then work from the store like for pushed stats, for every player the source was read for at least once (on join on a server with the plugin, or by `/stats`). Players nobody has looked at since the source was registered are missing until then. The first mirrored value of a key does not count into the running week and month; later changes move the weekly and monthly totals by the difference, unless the source answers those periods itself. Sources with their own top lists are never mirrored. The values of a source that is unregistered stay in the store.

**3. Read a PlaceholderAPI placeholder.** For plugins without any API, `stats.yml` maps a stat to a placeholder (`stats.bedwars.wins.placeholder: "%bedwars_stats_wins%"`), see [`core-paper.md`](modules/core-paper.md#placeholderapi-stats). Only servers where that placeholder resolves write the value.

## Playtime

```java
prismarin.playtime().ifPresent(playtime -> {
    playtime.playtime(uuid).thenAccept(time -> log(time.total() + " s in total, " + time.weekly() + " s this week, "
            + "most played " + time.topGroups(1).keySet()));
    playtime.session(uuid).ifPresent(session -> log(session.playedSeconds() + " s on this server, "
            + session.streakSeconds(System.currentTimeMillis()) + " s without a break"));
    if (playtime.afk(uuid)) {
        skipRewardFor(uuid);
    }
    playtime.markActive(uuid, ActivityKind.CLICKS);
});
prismarin.events().subscribe(AfkChangedEvent.class, event -> log(event.player() + " afk " + event.afk()));
prismarin.events().subscribe(PlaytimeMilestoneEvent.class, event -> {
    if (event.hours() >= 100) {
        event.reward(event.reward().plus(Reward.currency("gems", 10)));
    }
});
prismarin.events().subscribe(PlaytimeKickEvent.class, event -> {
    if (arena.isPlaying(event.player())) {
        event.setCancelled(true);
    }
});
```

Playtime is stored as stats in seconds: `PlaytimeService.TOTAL` (`playtime.total`), the AFK timer `PlaytimeService.AFK` (`playtime.afk`) and one key per server group, `groupKey("bedwars")` gives `playtime.bedwars`. Leaderboards, ranks and weekly or monthly values therefore come from `stats()` like for every other stat: `stats.top(PlaytimeService.TOTAL, StatPeriod.WEEKLY, 10)` is the most played list of the week.

| Call | What it does |
|:---|:---|
| `playtime(player)` | `Playtime(player, total, weekly, monthly, afk, today, todayAfk, groups)` of any player, in seconds: the stats, the AFK timer and the time of today (it starts again at the reset time of `stats.yml`); for players on this server the time not written yet is included. `groups` maps the group part of the key (`bedwars` for `playtime.bedwars`) to its seconds, most played first, `topGroups(n)` cuts it |
| `cached(player)` | the same without I/O for players on this server, used by placeholders |
| `rank(player)` | place of the player in the all time list of `playtime.total` |
| `session(player)` | `PlaytimeSession(player, startedAt, playedSeconds, afkSeconds, afk, lastActivity, streakStartedAt)` while the player is on this server; a server switch starts a new session, the stretch without a break (`streakSeconds(now)`) goes on over the whole network |
| `afk(player)`, `afkAfter()`, `requiredKinds()`, `countedKinds()` | AFK state on this server, the window of `playtime.yml` (`Duration.ZERO` when off), how many different `ActivityKind`s (`KEYS`, `LOOK`, `CHAT`, `COMMANDS`, `CLICKS`) have to happen in it and which kinds count |
| `markActive(player)`, `markActive(player, kind)` | the first counts as enough activity at once and ends AFK, the second adds one kind, for input the server sees no event for |
| `breakReminders(player)`, `setBreakReminders(player, on)` | the player's choice for break reminders (profile setting `playtime-breaks`) |
| `kickAfter(player)`, `setKickAfter(player, minutes)`, `kickOptions()` | the auto-kick a player chose (profile setting `playtime-kick`, empty when off or no longer one of the options) and the minutes he can choose from; setting a value outside the options fails |
| `group()`, `groupKey(group)` | group of this server and the stat key of a group (empty when the group gives no key or `per-group` is off) |
| `milestones()`, `reachedMilestones(player)` | the `PlaytimeMilestone(hours, reward)` of `playtime.yml` and the hours a player has reached |

`PlaytimeMilestoneEvent` fires on the main thread once per player and milestone, after the milestone was stored as reached and before the reward is paid. `setCancelled(true)` pays nothing and the milestone stays reached, `reward(Reward)` replaces what is paid. `AfkChangedEvent(player, afk, idleMillis)` fires on the main thread when a player becomes AFK and when he is active again; `idleMillis` is the time since the activity rule last held. `PlaytimeBreakEvent(player, minutes, streakSeconds, message)` fires before a break reminder, `setCancelled(true)` hides it and `message(...)` replaces the message key or text. `PlaytimeKickEvent(player, limitMinutes, playedSeconds, moment)` fires before the auto-kick sends a player off the network, at the end of his time (`LIMIT`) or when he comes back during his break (`REJOIN`); cancelling holds it back and it is asked again every 10 seconds, for example while he is in a round. Rewards of milestones reach custom reward handlers with the source `playtime` and the hours as detail. Details: [`core-paper.md`](modules/core-paper.md#playtime).

## Daily rewards

```java
prismarin.dailyRewards().ifPresent(daily -> {
    daily.status(uuid).thenAccept(status -> log(status.streak() + " days, open " + status.claimable()
            + ", next reward " + daily.reward(status.nextStreak())));
    daily.claim(uuid).thenAccept(claim -> log(claim.result() + " day " + claim.day() + " of " + daily.cycle()));
});
prismarin.events().subscribe(DailyRewardClaimedEvent.class, event -> giveBonus(event.player(), event.claim()));
prismarin.events().subscribe(DailyStreakBrokenEvent.class, event -> log(event.lostStreak()));
```

`claim` needs the player online on this server and pays the reward of `daily-rewards.yml` (currencies, XP, levels, console commands, messages, custom rewards). The claim is one atomic update of the player's document: two servers that claim at the same moment get `CLAIMED` once and `ALREADY_CLAIMED` once. `DailyStatus` holds the streak, the best streak, the number of claims, whether today's reward is open, the next reset and the streak the next claim reaches.

## Votes

```java
prismarin.votes().ifPresent(votes -> {
    votes.vote("Steve", "my-own-list.com");
    votes.vote(uuid, "my-own-list.com");
    votes.stats(uuid).thenAccept(stats -> log(stats.total() + " votes, streak " + stats.streak()));
    votes.sites().thenAccept(sites -> sites.forEach(site -> log(site.name() + " " + site.url())));
});
prismarin.events().subscribe(VoteReceivedEvent.class, event -> log(event.vote().name()));
prismarin.events().subscribe(VoteRewardGivenEvent.class, event -> log(event.player()));
```

Votes live on the proxy. NuVotifier on the proxy delivers them, `vote(name, service)` and `vote(uuid, service)` count a vote from a site without Votifier. Every vote is queued with its reward in the proxy's storage; the first PRISMARIN backend with `modules.vote-rewards` the player is on takes it out of the queue (`claim`) and hands it out, so offline players get it on their next join on any server. `pending(uuid)` lists the queue, `claim(uuid, name[, limit])` takes votes out for plugins that give their own rewards. `VoteReceivedEvent` fires on the proxy and on every backend with players, `VoteRewardGivenEvent` on the backend that handed it out. Details: [`core-velocity.md`](modules/core-velocity.md#votes).

## Custom rewards

```java
Subscription crate = RewardApi.handlers().register("crate", (context, value) ->
        crates.give(context.player(), value, context.source()));
```

A reward in `daily-rewards.yml`, `playtime.yml` or `votes.yml` with `custom: {crate: vote}` calls the handler on the main thread of the server that hands it out. `RewardContext` holds the source (`daily`, `playtime` or `vote`), the player, the name, the streak and the detail (day of the cycle, hours of the milestone or vote service). Unknown ids are logged and skipped.

PRISMARIN registers the type `cosmetic` itself while `modules.cosmetics` is on: `custom: {cosmetic: angel-wings}` unlocks that cosmetic for the player (source `REWARD`) and tells him, a player who owns it already reads `cosmetics.unlocked-owned`. The default `daily-rewards.yml` gives the reward only cosmetic `streak-flame` at the 30 day milestone.

## Cosmetics

```java
prismarin.cosmetics().ifPresent(cosmetics -> {
    cosmetics.purchase(uuid, "angel-wings").thenAccept(result -> log(result.status() + ", missing " + result.missing()));
    cosmetics.unlock(uuid, "streak-flame", CosmeticSource.REWARD);
    cosmetics.equip(uuid, "angel-wings");
    cosmetics.unequip(uuid, CosmeticSlot.HAT);
    cosmetics.equipped(uuid, CosmeticSlot.AURA).ifPresent(aura -> log(aura.id()));
    cosmetics.tag(target, viewer).ifPresent(tag -> hologram.line(viewer, tag));

    cosmetics.enable(CosmeticSlot.TRAIL);
    cosmetics.setAutomatic(CosmeticSlot.KILL_EFFECT, false);
    cosmetics.playEffect(killer, CosmeticSlot.KILL_EFFECT, CosmeticSpot.of(world, x, y, z, yaw));
    cosmetics.playEffect(winner, CosmeticSlot.WIN_EFFECT);
    cosmetics.cosmetic("fireworks-show").ifPresent(show -> cosmetics.playEffect(winner, show, podium));
    cosmetics.trail(shooter, fireball.getUniqueId());
    boolean skip = cosmetics.effectEntity(entity.getUniqueId());
    cosmetics.stopEffects(winner);
    cosmetics.resetAutomatic(CosmeticSlot.KILL_EFFECT);
    cosmetics.reset(CosmeticSlot.TRAIL);
});
prismarin.events().subscribe(CosmeticPurchaseEvent.class, event -> event.setCancelled(roundRunning));
prismarin.events().subscribe(CosmeticEffectEvent.class, event -> event.setCancelled(
        event.trigger() == CosmeticEffectEvent.Trigger.KILL && !finalKill(event.player())));
```

| Call | What it does |
|:---|:---|
| `cosmetics()`, `cosmetic(id)`, `cosmetics(slot)` | the catalogue: `cosmetics.yml` plus cosmetics of plugins, sorted like the menu |
| `slots()`, `rarities()`, `rarity(id)` | categories that are switched on and have cosmetics, in menu order; rarities with colour and order |
| `load(player)`, `cached(player)` | `PlayerCosmetics(player, owned, equipped, hidesOthers)` from the storage, the cache holds players on this server |
| `owns(player, id)`, `equipped(player, slot)` | owned in the storage or through a permission (`permission` of the cosmetic or `prismarin.cosmetics.all`), the worn cosmetic of a slot |
| `tag(player, viewer)`, `tag(player)` | the tag a player on this server shows to that viewer, rendered in the viewer's language: empty without tag, where the category is not active, and while the player is nicked unless the viewer is the player himself or holds `prismarin.nick.realname`. Without a viewer (`null` or `tag(player)`) it is the tag as everyone sees it, in the player's own language. Any thread, answered from memory |
| `purchase(player, id)` | checks ownership, fires `CosmeticPurchaseEvent`, withdraws the price, stores the cosmetic and pays back when storing fails or another server was faster |
| `unlock(player, id[, source])`, `revoke(player, id)` | give or take away without money; revoking takes it off too |
| `equip(player, id)`, `unequip(player, slot)` | one cosmetic per slot, the old one comes off; fires `CosmeticEquipEvent` before and `CosmeticUnequippedEvent` after |
| `hideOthers(player, hide)` | the viewer setting: no particles of other players |
| `register(cosmetic)`, `registerShape(id, renderer)`, `addViewFilter(filter)` | extension points, see below |
| `active(slot)`, `enable(slot)`, `disable(slot)`, `reset(slot)` | whether a category shows on this server; game plugins switch it for a round, `reset` goes back to `cosmetics.yml` |
| `playEffect(player, slot[, spot])` | plays the player's cosmetic of that slot at the spot for everyone who may see it; without a spot it plays where he stands and a running effect follows him; `false` when he wears none there, the category is not active here, he is vanished or spectating, too many effects run or a `CosmeticEffectEvent` was cancelled |
| `playEffect(player, cosmetic, spot)` | plays a given cosmetic (also one that is not registered) as if the player wore it, for example a default effect for winners who wear none; `spot` `null` follows him; its category must be enabled |
| `stopEffects(player)` | ends the running effects of a player and removes their entities, the number of effects |
| `trail(player, projectile)` | starts the player's projectile trail on a projectile a game spawned itself, regardless of the automatic trigger |
| `automatic(slot)`, `setAutomatic(slot, on)`, `resetAutomatic(slot)` | the automatic triggers of `PROJECTILE_TRAIL` (projectiles shot or thrown by players) and `KILL_EFFECT` (player kills) on this server; `reset` goes back to `triggers` in `cosmetics.yml`, other slots throw `IllegalArgumentException` |
| `effectEntity(uuid)`, `CosmeticApi.effectEntity(uuid)` | `true` for squids, sheep, items, fireworks, displays and lightning of cosmetic effects; game plugins that count mobs or entities skip them |
| `registerEffectKind(kind, effect)` | an effect kind of your own, see below |

`purchase`, `unlock`, `revoke`, `equip` and `unequip` answer `CosmeticResult(status, cosmetic, missing)` with `DONE`, `UNKNOWN`, `CATEGORY_OFF`, `NOT_OWNED`, `ALREADY_OWNED`, `ALREADY_EQUIPPED`, `NOT_EQUIPPED`, `NOT_FOR_SALE` (no price, unknown currency or economy off), `NOT_ENOUGH_MONEY` (`missing` is the difference in the cosmetic's currency), `CANCELLED` or `FAILED`. Ownership, the worn cosmetics and the viewer setting are one document `cosmetics/<uuid>` that every change updates atomically, so with `MONGO`, `MYSQL` or `MARIADB` they count on every server. Built in slots (`CosmeticSlot`): `TRAIL` (particles while walking), `AURA` (particles while standing, while walking too when no trail is worn), `HAT` (head slot), `TAG` (a title next to the name in chat, the tab list and the name tag), and the effect slots `PROJECTILE_TRAIL` (follows the projectiles a player shoots or throws, by itself), `KILL_EFFECT` (plays where his victim fell, by itself) and `WIN_EFFECT` (through `playEffect` or `/cosmetics play`, because Bukkit has no win event). A game that wants to decide itself, for example only final kills, switches the automatic trigger off with `setAutomatic(slot, false)` or `triggers.<slot>.auto: false` and plays the effect through the API; a game without code adds `cosmetics play {player} win-effect` to the commands it runs for winners (see [`core-paper.md`](modules/core-paper.md#win-effects-without-code)).

### Own cosmetics, shapes and filters

```java
Subscription star = cosmetics.registerShape("example-star", frame -> List.of(
        CosmeticPoint.of(frame.rightX() * 0.5, 1.2, frame.rightZ() * 0.5),
        new CosmeticPoint(0, 2.2, 0, 0xFDE68A)));
Subscription cosmetic = cosmetics.register(Cosmetic.particles("example-star", CosmeticSlot.AURA, "Star",
                CosmeticParticles.of("example-star", "dust").withColors(0xFDE68A, 0xF472B6))
        .withPrice("coins", 1500).withRarity("epic").withIcon("nether_star"));
Subscription teams = cosmetics.addViewFilter((viewer, wearer, slot) -> !slot.equals(CosmeticSlot.AURA)
        || sameTeam(viewer, wearer));
```

- A `Cosmetic` has an id (`[a-z0-9][a-z0-9-]{0,47}`), a slot, a name and a description (`NoticeText`), a rarity, an icon, a `CosmeticPrice(currency, amount)` or none, a permission, `hidden` and `order`, and its look: `CosmeticParticles` for every slot but hats and tags, `CosmeticHat(material, texture)` for hats, `CosmeticTag(text)` for tags (`text` is a `NoticeText` on one line, one text or one per language, for example `Cosmetic.tag("example-tag", "Example", CosmeticTag.of("&8[&#22D3EEExample&8]"))`). `cosmetics.yml` wins: an id it already has is refused. A slot of your own (`CosmeticSlot.of("pet")`) gets its own menu category and shows through `playEffect`.
- `CosmeticParticles(shape, particle, colors, size, count, spread, speed, radius, height, points, spin, sound, kind, duration, variant)` (the constructor without the last three still works): built in shapes are `point`, `ring`, `halo`, `spiral`, `orbit`, `wings`, `burst`, `heart`, `pillar`, `wave`, `rings`, `meteor`, `rain`, `swirl`, `ghost`, `crown`, `gyro`, `rain-cloud` and `none`; `radius`, `points` and `spin` 0 use the shape's own value, `height` lifts it. `kind` (default `particles`) picks the effect kind, `duration` (0 to 200 ticks) lets an effect run, `variant` is the block or item of block and item particles, fountains and tombstones or the firework type. `withKind`, `withDuration`, `withVariant` and `runs()` help.
- A `CosmeticRenderer` gets a `CosmeticFrame(player, tick, yaw, moving, look)` and returns `CosmeticPoint(x, y, z, color)` offsets from the feet of the wearer or from the spot of an effect, in world axes. `forwardX/Z` and `rightX/Z` turn the frame's yaw into directions. A colour of `-1` takes the look's palette by index. At most 200 points per frame, a failing renderer is logged once and draws nothing. Shapes `cosmetics.yml` names but nobody registered draw a point and are logged once.
- A `CosmeticViewFilter` can only hide more: it runs after vanish, the lobby player hider, the silent lobby and the viewer's own setting, never for the wearer himself.

### Own effect kinds

```java
Subscription bubbles = cosmetics.registerEffectKind("example-bubbles", new CosmeticEffectKind() {
    @Override
    public void frame(CosmeticEffectFrame frame) {
        if (frame.tick() % 4 == 0) {
            frame.draw(List.of(CosmeticPoint.of(0, 0.5 + frame.tick() * 0.05, 0)));
        }
        if (frame.first()) {
            frame.sound("block.bubble_column.upwards_inside", 1.0f, 1.2f);
        }
    }

    @Override
    public void end(CosmeticEffectFrame frame) {
        frame.drawShape();
    }
});
```

`cosmetics.yml` names the kind with `effect.kind: example-bubbles` and `effect.duration`. The effect scheduler calls `frame` once per tick on the main thread, from tick 0 to `duration`, and `end` once at the end, also when the effect is stopped early. The frame knows `player()`, `cosmetic()`, `look()`, `spot()` (follows the player for effects without a spot), `tick()`, `duration()`, `first()`, `last()`, `preview()` (only the viewer in the menu sees it) and `viewers()`. `drawShape()` draws the look's shape for this tick, `draw(points)` and `draw(look, points)` draw points around the spot; both share the per tick particle budget and return `false` when this tick is full. `sound(key, volume, pitch)` plays to the viewers only. An entity you spawn for an effect should be spawned with `setVisibleByDefault(false)`; `adopt(uuid)` then shows it to the viewers, marks it as an effect entity (`effectEntity` is `true`, PRISMARIN cancels damage, pickups and interaction for it) and removes it when the effect ends. A kind that throws is logged once and its effect stopped. Built in kinds (`particles`, `lightning`, `lightning-storm`, `squid`, `fountain`, `tombstone`, `firework`, `fireworks`, `totem`, `sheep`) cannot be replaced; unknown kinds draw particles and are logged once.

### Events

| Event | When | Thread |
|:---|:---|:---|
| `CosmeticPurchaseEvent` (cancellable) | before the money is taken | main thread |
| `CosmeticEquipEvent` (cancellable, `previous()`) | before a cosmetic is put on | main thread |
| `CosmeticUnlockedEvent(player, cosmetic, source)` | after it is stored, for purchases, rewards, `/cosmetics give` and `unlock` | the storage thread |
| `CosmeticUnequippedEvent(player, cosmetic, slot, reason)` | `UNEQUIPPED`, `REPLACED` by another one, `REVOKED` | the storage thread |
| `CosmeticEffectEvent(player, cosmetic, spot, trigger)` (cancellable) | before an effect plays or a projectile trail starts; `trigger()` is `KILL`, `PROJECTILE`, `COMMAND` or `API`, not fired for previews | main thread |

Tags fire the same events with `slot()` `CosmeticSlot.TAG`: cancel `CosmeticEquipEvent` to keep a tag off (for example during a ranked round), `CosmeticUnequippedEvent` tells that one came off or was replaced, `NickChangedEvent` that a tag was hidden or shown again by a nick. Plugins that draw tags themselves read `tag(player, viewer)` whenever they draw, so they always show the current one.

Details of the module, the menu and `cosmetics.yml`: [`core-paper.md`](modules/core-paper.md#cosmetics).

## Friends and parties

```java
prismarin.parties().flatMap(parties -> parties.partyOf(uuid)).ifPresent(party -> teams.join(party.memberIds()));
prismarin.players().areFriends(first, second).thenAccept(together -> { });
prismarin.friends().ifPresent(friends -> friends.sendRequest(sender, target));
```

On a backend the party mirror answers without waiting; actions go to the proxy as the acting player. Clans have their own section below. Details: [`core-paper.md`](modules/core-paper.md#friends-and-parties-for-backend-plugins) and [`core-velocity.md`](modules/core-velocity.md).

## Clans

`prismarin.clans()` returns `Optional<ClanService>` from `net.prismarin.api.social`, on Paper and on Velocity alike; on the proxy it is empty without the `clans` module; on Paper the service is always registered, with clans off on the proxy lookups come back empty and actions fail. `players().clan(uuid)` and `players().lookupClan(uuid)` are shortcuts.

Read model: `Clan` (`id`, `name`, `tag`, `color`, `access`, `leader`, `members`, `invited`, `data`, `created`) with `member`, `role`, `withRole`, `contains`, `data(key)`, `number(key, fallback)` and `can(actor, ClanAction, target, rights)`; `ClanMember` (`uuid`, `name`, `role`, `joined`); `ClanRole` (`MEMBER`, `MODERATOR`, `CO_LEADER`, `LEADER`, with `atLeast`, `outranks`, `above`, `below`); `ClanRights` (lowest role per `ClanAction`, from `social.yml`); `ClanRules`; `ClanPage`; `ClanResult` (`SocialResult` plus the clan after the change).

| Group | Methods |
| --- | --- |
| Lookups | `clanOf(player)`, `clan(id)` without waiting (on Paper only for clans with a member on this server), `lookup(player)`, `byId(id)`, `find(nameOrTag)`, `list(page, pageSize)` (biggest first, at most 50 per page on Paper), `rights()`, `formatTag(clan)`, `formattedTag(player)` |
| As a player | `create`, `invite`, `join`, `leave`, `kick`, `promote`, `demote`, `transfer`, `disband`, `changeColor`, `changeAccess`, `chat`: same checks and chat feedback as the commands, the player has to be online |
| Management | `createClan(leader, name, tag)`, `renameClan(id, name, tag)` (`null` keeps a part), `disbandClan(id)`, `addMember(id, player, role)`, `removeMember(id, player)`, `setRole(id, player, role)` (`LEADER` hands over the lead), `setColor(id, color)`, `setAccess(id, access)`, `setData(id, key, value)`, `broadcast(id, message)`: no role checks, players may be offline; names, tags and colours are still validated |

Clan data is a small string map on the clan, stored with it and sent to every server: keys match `[a-z0-9_.:-]{1,48}` (prefix them with your plugin, `wars:points`), values have at most 256 characters, a clan holds at most 32 keys; `null` or an empty value removes a key. For bigger data use `prismarin.storage()` with the clan id as document id.

### Example: a small clan war

```java
ClanService clans = prismarin.clans().orElseThrow();

void startWar(UUID attackerId, UUID defenderId) {
    clans.byId(attackerId).thenCombine(clans.byId(defenderId), (attacker, defender) -> {
        if (attacker.isEmpty() || defender.isEmpty()) {
            return null;
        }
        String line = "&6War: &f" + attacker.get().name() + " &7against &f" + defender.get().name();
        clans.broadcast(attackerId, line);
        clans.broadcast(defenderId, line);
        return null;
    });
}

void kill(UUID killer) {
    clans.clanOf(killer).ifPresent(clan -> clans.setData(clan.id(), "wars:points",
            String.valueOf(clan.number("wars:points", 0) + 1)));
}

prismarin.events().subscribe(ClanDataChangedEvent.class, event -> {
    if ("wars:points".equals(event.key()) && event.clan().number("wars:points", 0) >= 50) {
        clans.setData(event.clan().id(), "wars:wins", String.valueOf(event.clan().number("wars:wins", 0) + 1));
        clans.setData(event.clan().id(), "wars:points", null);
    }
});
prismarin.events().subscribe(ClanJoinEvent.class, event -> {
    if (warRunning(event.clan().id())) {
        event.setCancelled(true);
    }
});
```

The player sees `%prismarin_clan_data_wars:points%` on a scoreboard. Writes are last write wins per key; count on one server (the game server of the war) to avoid lost updates.

### Events

Post events (records) fire on the proxy and are relayed to every backend with players: `ClanCreatedEvent`, `ClanDisbandedEvent`, `ClanRenamedEvent`, `ClanMemberJoinedEvent`, `ClanMemberLeftEvent` (reason `LEFT`, `KICKED`, `REMOVED`), `ClanRoleChangedEvent` (also for hand overs), `ClanColorChangedEvent`, `ClanAccessChangedEvent`, `ClanDataChangedEvent`, `ClanInviteEvent`. Cancellable events implement `net.prismarin.api.event.Cancellable` and fire on the proxy before the change: `ClanCreateEvent`, `ClanJoinEvent` (invite, open join and `addMember`), `ClanDisbandEvent` (also when the last member leaves), `ClanChatEvent` (before the message goes out; backends get it afterwards, cancelling there changes nothing). A cancelled action answers `CANCELLED`.

## JoinMe

`prismarin.joinMe()` returns `Optional<JoinMeService>` from `net.prismarin.api.joinme`. The proxy keeps every JoinMe; a game server forwards to it, adds the game side and runs the handlers. Details: [`core-velocity.md`](modules/core-velocity.md#joinme) and [`core-paper.md`](modules/core-paper.md#joinme).

| Method | What it does |
| --- | --- |
| `preview(uuid)`, `preview(JoinMeRequest)` | builds the same message as `create` (handler, placeholders, face rows, skin face with nick skin) and sends it only to the creator; no cooldown, no cost, no group or game state check, nothing is stored and no create event fires. `SUCCESS`, `OFFLINE`, `DISABLED`, `UNAVAILABLE` or `FAILED` |
| `create(uuid)`, `create(JoinMeRequest)` | starts a JoinMe for an online player with the same checks as `/joinme` (cooldown, groups, game state, vanish, cost on a game server). `JoinMeRequest.of(uuid)` with `withLifetime`, `withMaxJoins`, `withAudience`, `withPlaceholder(s)`, `ignoringCooldown()`, `withoutCost()` |
| `active()`, `visibleTo(viewer)`, `find(id)`, `byCreator(uuid)` | open JoinMes, `visibleTo` applies the friends, party and clan filter |
| `join(player, id)` | the same as a click, the player is connected and placed |
| `cancel(id)`, `cancelFor(creator)` | ends it with `CANCELLED` |
| `registerHandler(handler)`, `registerHandler(JoinMeScope, handler)`, `handlers()` | game server only; on the proxy `registerHandler` throws |

Every call answers a `JoinMeResult(status, joinMe, waitMillis)`; `status` is one of `SUCCESS`, `DISABLED`, `NO_PERMISSION`, `OFFLINE`, `COOLDOWN` (with `waitMillis`), `GROUP_BLOCKED`, `GAME_STATE`, `VANISHED`, `REFUSED`, `NOTHING_TO_JOIN`, `NOT_ENOUGH_MONEY`, `CANCELLED`, `NOT_FOUND`, `EXPIRED`, `USED_UP`, `OWN`, `ALREADY_THERE`, `OTHER_SERVER`, `SERVER_OFFLINE`, `UNAVAILABLE`, `FAILED`, `MAINTENANCE`. API calls send no chat feedback, the plugin decides; only for `MAINTENANCE` the proxy has already told the player why. Read model `JoinMe`: `id`, `creator`, `creatorName`, `shownName` (the nick at creation), `name(revealed)`, `server`, `group`, `world`, `state`, `handler`, `placeholders`, `audience` (`JoinMeAudience`: scope `NETWORK` or `GROUPS`, `groups`, `circles` `FRIENDS`, `PARTY`, `CLAN`), `maxJoins`, `joins`, `joinsLeft()`, `createdAt`, `expiresAt`, `open(now)`.

### A game plugin decides what joining means

A handler runs on the game server. It can refuse a JoinMe, add placeholders and face rows for the message, and place every player who arrives through a click.

```java
public final class ArenaJoinMe implements JoinMeHandler {

    private final Arenas arenas;

    public ArenaJoinMe(Arenas arenas) {
        this.arenas = arenas;
    }

    @Override
    public String id() {
        return "bedwars";
    }

    @Override
    public boolean allows(JoinMeSpot spot) {
        return arenas.of(spot.creator()).map(Arena::waiting).orElse(false);
    }

    @Override
    public Map<String, String> placeholders(JoinMeSpot spot) {
        return arenas.of(spot.creator())
                .map(arena -> Map.of("map", arena.map(), "mode", arena.mode()))
                .orElse(Map.of());
    }

    @Override
    public Map<Integer, String> lines(JoinMeSpot spot) {
        return Map.of(4, "<gray>on</gray> <aqua>%map%</aqua> <dark_gray>·</dark_gray> <gold>%mode%</gold>");
    }

    @Override
    public JoinMeOutcome arrive(JoinMeArrival arrival) {
        Player player = Bukkit.getPlayer(arrival.player());
        Optional<Arena> arena = arenas.of(arrival.creator());
        if (player == null || arena.isEmpty()) {
            return JoinMeOutcome.FALLBACK;
        }
        if (arena.get().full()) {
            return JoinMeOutcome.REFUSED;
        }
        arena.get().join(player, arena.get().teamOf(arrival.creator()));
        return JoinMeOutcome.HANDLED;
    }
}

Subscription handler = prismarin.joinMe().orElseThrow().registerHandler(
        JoinMeScope.when(spot -> arenas.of(spot.creator()).isPresent()), new ArenaJoinMe(arenas));
```

- `allows`, `placeholders` and `lines` run on the main thread when the creator types `/joinme`, `arrive` runs on the main thread `arrival.delay-ticks` after the player joined the server (or right away when he already was there). `arrival.party()` is true for party members who followed their leader.
- `FALLBACK` hands the player to the configured fallback (same world, spawn or next to the creator), `REFUSED` tells him and sends him back.
- Without a handler JoinMe puts the player on the creator's server (`join.same-server` on the proxy) and into the creator's world (`fallback.same-world` on the game server); both together are the default for multi world servers.
- Unregister in `onDisable` with `handler.unsubscribe()`.

### Events

| Event | Fires | Notes |
| --- | --- | --- |
| `JoinMeCreateEvent` | on the creator's game server before the request goes to the proxy, then on the proxy before the message goes out | cancellable; `placeholders()`, `placeholder(key, value)`, `lines()`, `line(row, text)`, `lifetime(duration)`, `maxJoins(count)`, `audience(audience)` |
| `JoinMeCreatedEvent(joinMe)` | the proxy, relayed to every game server with players | after the message went out |
| `JoinMeJoinEvent` | on the game server of the clicking player, then on the proxy before the connect | cancellable |
| `JoinMeArrivedEvent(player, joinMe, placement, handler, party)` | the target game server | after the handler or the fallback |
| `JoinMeExpiredEvent(joinMe, reason)` | the proxy, relayed to game servers | `EXPIRED`, `USED_UP`, `CANCELLED`, `CREATOR_LEFT`, `REPLACED` |
| `JoinMePreviewEvent` | on the creator's game server for `/joinme preview`, then on the proxy | not cancellable; `placeholders()`, `placeholder(key, value)`, `lines()`, `line(row, text)`, so a plugin that adds rows in `JoinMeCreateEvent` can add them to the preview too |

```java
prismarin.events().subscribe(JoinMeCreateEvent.class, event -> {
    if (tournament.running()) {
        event.setCancelled(true);
        return;
    }
    event.placeholder("season", "3");
    event.line(9, "<gray>Season</gray> <gold>%season%</gold>");
});
```

## Skin faces in chat

`prismarin.skinFaces()` (`SkinFaces` in `net.prismarin.api.skin`) turns a skin into a `ChatFace`: 64 RGB pixels of the face with the hat laid over it. `face.lines()` gives 8 `Component`s of `█` in the exact colours, `lines(symbol)` another character, `line(row, symbol)`, `rgb(x, y)` and `color(x, y)` single pixels. `fallback()` is true for the built-in Steve and Alex faces.

```java
SkinFaces faces = prismarin.skinFaces().orElseThrow();
faces.face(player.getUniqueId()).thenAccept(face -> {
    List<Component> lines = face.lines();
    for (int row = 0; row < lines.size(); row++) {
        player.sendMessage(lines.get(row).append(Component.text(row == 3 ? "  Welcome back" : "")));
    }
});
faces.fromTextures(texturesPropertyValue, owner).thenAccept(face -> board.show(face.lines("■")));
```

`face(uuid)` reads the skin other players see: on a game server the player's current profile (a nick's skin included), on the proxy the login profile and the default face for nicked players. `fromTextures(value, owner)` takes the base64 value of a `textures` profile property, `defaultFace(owner)` the built-in face, `cached(value)` answers without waiting. Downloads only go to `https://textures.minecraft.net/texture/<hash>`, run off the main thread and are cached by texture in memory and optionally on disk (`face.*` in `joinme.yml`).

## Nicks

```java
prismarin.nicks().ifPresent(nicks -> {
    boolean nicked = nicks.isNicked(uuid);
    nicks.nickRandom(uuid).thenAccept(result -> log(result.status() + " " + result.name()));
    nicks.markInRound(uuid, true);
});
```

`NickService` lives on the backends (`modules.nick`). For names shown to other players use `players().displayName(viewer, target)`, it already respects nicks and the real name permission.

## Reports and punishment templates

```java
prismarin.reports().ifPresent(reports -> reports.file(anticheatId, "AntiCheat", suspect, "hacking Reach 4.2")
        .thenAccept(result -> log(result.report().id() + " " + result.outcome())));

prismarin.punishmentTemplates().ifPresent(templates -> templates.preview(suspect, "hacking")
        .thenCompose(preview -> templates.punish(suspect, "hacking", "AntiCheat", "automatic"))
        .thenAccept(punishment -> log(punishment.type() + " until " + punishment.expiresAt())));
```

On the proxy both services run directly. On a backend they forward every call to the proxy and return the proxy's answer, so a Paper anticheat files reports and applies templates exactly like a proxy plugin.

| Backend behaviour | |
|:---|:---|
| `file`, `open`, `openAgainst`, `find`, `claim`, `release`, `close`, `preview`, `punish` | forwarded, the future fails with the proxy's message when the module is off or the call is refused |
| `reasons()`, `templates()`, `template(id)`, `claimTimeout()` | a cached copy of the proxy's lists, refreshed at most once a minute and after a player joins; empty until the first answer |
| `registerReason`, `registerTemplate` | sent to the proxy and sent again when the proxy lost them after a restart; ids the proxy refuses (configured ids) are dropped |
| `registerAction` | throws `UnsupportedOperationException`: action handlers run on the proxy, register them from a Velocity plugin |

`ReportFiledEvent` fires on the proxy and, relayed by the proxy, on every backend with players online. Details: [`core-velocity.md`](modules/core-velocity.md#reports-ban-lists-and-the-moderation-api).

## Chat filter

```java
prismarin.chatFilter().ifPresent(filter -> {
    ChatFilterResult sign = filter.check(String.join(" ", lines));
    if (sign.blocked()) {
        event.setCancelled(true);
    }

    ChatFilterResult clan = filter.filter(new ChatMessage(uuid, name, "clan", text));
    if (!clan.blocked()) {
        clanChat.broadcast(clan.text());
    }

    filter.registerRule(new ChatFilterRule() {
        @Override
        public String id() {
            return "no-spoilers";
        }

        @Override
        public Optional<ChatFilterMatch> check(ChatMessage message) {
            return message.text().contains("the ending")
                    ? Optional.of(ChatFilterMatch.replace(id(), "spoiler", message.text().replace("the ending", "***")))
                    : Optional.empty();
        }
    });
});

prismarin.events().subscribe(ChatFilteredEvent.class, event -> {
    if (event.message().channel().equals("clan") && event.result().rules().equals(List.of("caps"))) {
        event.setCancelled(true);
    }
});
```

| Call | What it does |
|:---|:---|
| `check(text)` | runs the content rules (`words`, `links`, `caps` and plugin rules) without player state and without side effects. For signs, books, item names, clan tags. Long texts such as whole books are checked completely; call it off the main thread for them, crafted input can take a few hundred milliseconds |
| `filter(message)` | everything PRISMARIN does with its own chat: every rule including `flood` and `repeat` (counted per player and channel), `ChatFilteredEvent`, the text for the writer, the staff alert, the audit log and the escalation on the proxy. Use it only for messages PRISMARIN does not filter itself, otherwise flood and repeat count twice |
| `rules()` | ids of the active rules: `flood`, `repeat`, `words`, `links`, `caps`, then plugin rules |
| `registerRule(rule)`, `unregisterRule(id)` | plugin rules run after the built-in ones and see the text after their replacements. Ids match `[a-z0-9][a-z0-9_-]{0,31}`, built-in ids are refused, a second rule with the same id replaces the first. Operators tune them in `chat-filter.yml` under `custom.<id>` (enabled, action, staff alert, audit, channels, escalation) |

| Type | What it holds |
|:---|:---|
| `ChatMessage` | sender (or `NOBODY`), sender name, channel (`public`, `private`, `party`, `text` or a name of your own) and text |
| `ChatFilterMatch` | rule id, `ChatFilterAction`, detail (the word, domain or percentage that matched) and, for `REPLACE`, the changed text. Factories `block`, `warn`, `log`, `replace` |
| `ChatFilterAction` | `BLOCK` (not sent), `REPLACE` (sent changed), `WARN` (sent, the writer is warned), `LOG` (sent, only staff and the audit log know) |
| `ChatFilterResult` | original and shown text, `blocked`, every match; `clean()`, `changed()`, `warned()`, `blocking()`, `rules()` |

The filter runs where the message is: a backend filters its public chat (`AsyncChatEvent` at priority `LOW`, so it also works when another plugin formats the chat), the proxy filters the commands listed under `proxy-commands` in its own `chat-filter.yml` (private and party messages). The backend reports every hit that needs the proxy as `chat-violation` on `prismarin:moderation`; the proxy shows it to `prismarin.staff.chatfilter`, writes the audit log and counts hits for the whole network. After `escalation.violations` hits of one rule within `escalation.within` the proxy applies the punishment template `escalation.template` with the next step of the player's record (actor "Chat filter") and, with `escalation.report: true`, files a report whose chat evidence is exactly the messages that counted. `ChatFilterEscalatedEvent` follows on the proxy.

`ChatFilteredEvent` fires on the server that filtered the message, after the rules and before the writer is told. Cancelling it lets the original message through and skips the alert, the audit entry and the escalation. Details and every setting: [`core-paper.md`](modules/core-paper.md#chat-filter) and [`core-velocity.md`](modules/core-velocity.md#chat-filter-on-the-proxy).

## Chat mentions

```java
prismarin.mentions().ifPresent(mentions -> {
    if (mentions.enabled(player.getUniqueId())) {
        mentions.setEnabled(player.getUniqueId(), false).thenRun(() -> log("mentions off for the tournament"));
    }
});

prismarin.events().subscribe(MentionEvent.class, event -> {
    if (event.everyone() && arenas.running()) {
        event.setCancelled(true);
    } else if (arenas.playing(event.target())) {
        event.ping(false);
    }
});
```

`MentionService` lives on the backends (`modules.mentions`). A player is mentioned when his name, as everyone sees it (the nick of a nicked player), stands in a chat message he receives; he hears a sound, sees the writer in the action bar and, with PRISMARIN's chat format, sees his name highlighted in his own view of the line.

| Call | What it does |
|:---|:---|
| `enabled(uuid)` | whether the player gets mentions, read from the profile cache of this server; `true` for players without a loaded profile |
| `setEnabled(uuid, enabled)`, `toggle(uuid)` | stores the choice in the profile (setting `mentions`), so it counts on every server, also for offline players with a stored profile; `toggle` answers with the new state |
| `PERMISSION_EVERYONE` | `prismarin.mentions.everyone`, needed for `@everyone` |

`MentionEvent` fires once per mentioned player and message, before anything happens, on the thread of the chat event: the async chat thread for everything players type. Answer from memory there and do not touch worlds or entities.

| Method | Meaning |
|:---|:---|
| `sender()`, `target()` | the writer and the mentioned player |
| `message()` | the text as it is sent, after the chat filter, without formatting |
| `everyone()` | `true` when the player is only reached through `@everyone`, not by name |
| `hidden()` | `true` when the writer cannot see the player because of vanish. Leave such mentions out of anything other players or the writer can see |
| `ping()`, `ping(boolean)` | whether the sound and the action bar play; `false` while the cooldown of this writer and player runs. `ping(false)` keeps only the highlight, `ping(true)` plays them anyway and starts the cooldown again |
| `setCancelled(true)` | no highlight, sound or action bar for this player |

Players with mentions off, the writer and players who do not get the message never cause an event. Details and every setting: [`core-paper.md`](modules/core-paper.md#chat-mentions).

## Homes and teleports

```java
prismarin.homes().ifPresent(homes -> homes.homes(player.getUniqueId()).thenAccept(list ->
        log(player.getName() + " has " + list.size() + " homes")));

prismarin.events().subscribe(TeleportStartEvent.class, event -> {
    if (arenas.playing(event.player())) {
        event.setCancelled(true);
    }
});

prismarin.events().subscribe(HomeSetEvent.class, event -> {
    if (event.home().location().world().equals("arena")) {
        event.setCancelled(true);
    }
});
```

`HomeService` (package `net.prismarin.api.home`) lives on the backends while `modules.homes` is on. Every call works within the `scope` of `homes.yml` on this server (network, group or server) and does its storage work off the main thread. `homes`, `home` and `set` complete on a worker thread, `delete` (after `HomeDeletedEvent`), `limit` (it reads the player's permissions) and `teleport` on the main thread; switch to the main thread yourself before touching Bukkit after the first three.

| Call | What it does |
|:---|:---|
| `homes(uuid)` | the player's homes in this server's scope, sorted by name, also for offline players |
| `home(uuid, name)` | one home, the name is case-insensitive |
| `set(uuid, home)` | creates or moves a home. `HomeSetResult`: `CREATED`, `REPLACED` (a home with that name was moved, its icon stays when the new one has none), `LIMIT_REACHED`, `CANCELLED` (by a `HomeSetEvent` listener). The limit is read from the permissions of an online player, `default-limit` otherwise |
| `delete(uuid, name)` | `true` when a home was removed |
| `limit(uuid)` | the limit, empty for `prismarin.homes.limit.unlimited`; read from the permissions of an online player, `default-limit` otherwise |
| `teleport(uuid, name)` | starts the teleport for an online player with warmup, cooldown, cost, rules and the safe arrival check, like `/home`; `false` when the player is offline or has no such home. The teleport may still be cancelled or fail after that |
| `PERMISSION_USE`, `PERMISSION_OTHERS`, `PERMISSION_BYPASS_RULES`, `LIMIT_PREFIX`, `PERMISSION_UNLIMITED` | the permission nodes |

`Home` is a record of `name` (lowercase, `a` to `z`, `0` to `9`, `_`, `-`, at most 24 characters, starting with a letter or digit; `Home.normalize(text)` and `Home.validName(text)` check a name), `location` and `icon` (a material name, empty for the default). `NetworkLocation` (package `net.prismarin.api.teleport`) is a place in the network: `server`, `world`, `x`, `y`, `z`, `yaw`, `pitch`, with `blockX()` and friends.

Events of homes and teleports, all on the local `EventBus`:

| Event | Fires |
|:---|:---|
| `TeleportStartEvent` (cancellable) | before every home, warp and spawn teleport: on the main thread of the server the player stands on, before rules, cooldown, cost and warmup. A request that comes while another teleport of the player is past its warmup and not over yet is ignored and fires nothing. `kind()` is `HOME`, `WARP` or `SPAWN`, `name()` the home or warp, `destination()` empty for the spawn of another server |
| `TeleportedEvent` | after the teleport on the main thread of the server the player arrived on, with the real `location()` and `switchedServer()` |
| `HomeSetEvent` (cancellable) | on the main thread before a home is created, moved, renamed or gets another icon; `previous()` is the home before the change, empty for a new one |
| `HomeDeletedEvent` | on the main thread after a home was deleted |

Details and every setting: [`core-paper.md`](modules/core-paper.md#homes) and [Teleport basics](modules/core-paper.md#teleport-basics).

## Warps

```java
prismarin.warps().ifPresent(warps -> warps.warps().thenAccept(list ->
        log(list.size() + " warps in the network")));

prismarin.warps().ifPresent(warps -> warps.set(Warp.of("arena", location, null)
        .withDisplayName("<red>Arena")
        .withCategory("games")
        .withCost(new WarpCost(25, "coins"))));

prismarin.events().subscribe(WarpSetEvent.class, event -> {
    if (event.warp().location().world().equals("build")) {
        event.setCancelled(true);
    }
});
```

`WarpService` (package `net.prismarin.api.warp`) lives on the backends while `modules.warps` is on. Warps belong to the whole network: with `MYSQL`, `MARIADB` or `MONGO` storage every server sees the same ones, with `LOCAL` or `SQLITE` every server has its own. Every call does its storage work off the main thread. `warps`, `warp` and `set` complete on a worker thread, `delete` (after `WarpDeletedEvent`) and `teleport` on the main thread; switch to the main thread yourself before touching Bukkit after the first three.

| Call | What it does |
|:---|:---|
| `warps()` | every warp, sorted by name |
| `warp(name)` | one warp, the name is case-insensitive |
| `set(warp)` | creates a warp or replaces the one with that name; the creator of the existing one stays. `WarpSetResult`: `CREATED`, `REPLACED`, `CANCELLED` (by a `WarpSetEvent` listener). The reserved name `edit` and rules with a place that is no place (such as `a/b/c`) are refused: the future fails with an `IllegalArgumentException` and nothing is stored |
| `delete(name)` | `true` when a warp was removed |
| `teleport(uuid, name)` | starts the teleport for an online player with warmup, cooldown, price and rules of the warp and the safe arrival check, like `/warp`; the warp's own permission is not checked, that is up to the caller. `false` when the player is offline or there is no such warp. The teleport may still be cancelled or fail after that |
| `PERMISSION_USE`, `PERMISSION_MANAGE`, `PERMISSION_BYPASS_RULES` | the permission nodes |

`Warp` is a record of `name` (the rules of home names, `Warp.normalize(text)`, `Warp.validName(text)`, `Warp.reserved(text)` for `edit`), `displayName` (MiniMessage, empty shows the name, `shownName()`), `description`, `location` (`NetworkLocation`), `icon` (material name, empty for the default), `category` (an id of `warps.yml`, empty for none), `permission` (empty for none, `restricted()`), `cost` (`Optional<WarpCost>`: `amount`, `currency`; empty uses `teleport.cost`), `rules` (`Optional<WarpRules>`: `mode` `WHITELIST` or `BLACKLIST` and `places` such as `group:lobby` or `*/world_nether`; empty uses the general rules), `createdBy` and `updatedBy`. `Warp.of(name, location, creator)` starts a warp, the `with...` methods change one part (`withName` for another name, with the same name rules).

| Event | Fires |
|:---|:---|
| `WarpSetEvent` (cancellable) | on the main thread before a warp is created, moved or changed, also through `/warp edit` and the menu; `previous()` is the warp before, empty for a new one, `actor()` the player who changed it, empty for the console (for `set` the `updatedBy` of the warp). For a rename `warp()` has the new name and `previous()` the old one; cancelling stops the rename. A rename that nobody cancelled can still fail when another server took the new name or changed, renamed or deleted the warp right after the event: then nothing is stored and no `WarpDeletedEvent` follows, so for a rename the `WarpDeletedEvent` of the old name confirms it. Likewise a change to a warp that another server deleted right after the event is not stored |
| `WarpDeletedEvent` | on the main thread after a warp was deleted, with `actor()`; after a rename for the old name, only once the rename was stored |

Teleports to warps fire `TeleportStartEvent` and `TeleportedEvent` with `kind()` `WARP`, see [Homes and teleports](#homes-and-teleports). Details and every setting: [`core-paper.md`](modules/core-paper.md#warps).

## Spawn

```java
prismarin.spawn().ifPresent(spawn -> spawn.spawn("lobby-1", "world").thenAccept(found ->
        found.ifPresent(location -> log("spawn at " + location.blockX() + " " + location.blockZ()))));

prismarin.events().subscribe(SpawnSetEvent.class, event ->
        log("new spawn in " + event.spawn().world()));
```

`SpawnService` (package `net.prismarin.api.spawn`) lives on the backends while `modules.spawn` is on. Spawns are stored per server and world; `server` is a server id from `servers.yml` (the name of this server for its own spawns), `world` the world name, both case-insensitive. Storage work runs off the main thread. `spawn` completes on a worker thread, `set`, `clear` and `teleport` on the main thread.

| Call | What it does |
|:---|:---|
| `spawn(server, world)` | the stored spawn of that world on that server, empty when none is set. The lobby spawn of PrismarinLobby is not part of it |
| `set(spawn)` | sets or moves the spawn of `spawn.world()` on `spawn.server()`, with yaw and pitch |
| `clear(server, world)` | `true` when a spawn was removed |
| `teleport(uuid)` | starts the teleport like `/spawn`, without its permission check: the `use` rules of `spawn.yml`, warmup, cooldown, cost and the safe arrival check, to the server of `target` when one is set; `false` when the player is offline. The teleport may still be cancelled or fail after that |
| `PERMISSION_USE`, `PERMISSION_SET`, `PERMISSION_BYPASS_RULES` | the permission nodes; `PERMISSION_BYPASS_RULES` (`prismarin.spawn.bypass-rules`) ignores the `use` rules |

Each server keeps its own spawns in memory for join and respawn, which only act on a server with a spawn set there. A spawn set or cleared for another server reaches that server with its next start or `/prismarin reload`. The moves at join and respawn do not fire `TeleportStartEvent` or `TeleportedEvent`, `/spawn` and `teleport` do (kind `SPAWN`).

| Event | Fires |
|:---|:---|
| `SpawnSetEvent` | on the main thread after a spawn was set through `/setspawn` or `set`; `spawn()` is the new spawn |
| `SpawnClearedEvent` | on the main thread after a spawn was removed through `/setspawn clear` or `clear`, with `server()` and `world()` |

`/setspawn` in a lobby world of PrismarinLobby writes the lobby's own spawn and fires neither event. Details and every setting: [`core-paper.md`](modules/core-paper.md#spawn).

## Alt accounts

```java
prismarin.alts().ifPresent(alts -> alts.bannedAlts(uuid).thenAccept(banned -> {
    if (!banned.isEmpty()) {
        log(name + " shares an address with the banned account " + banned.getFirst().name());
    }
}));
prismarin.events().subscribe(BannedAltJoinEvent.class, event ->
        log(event.name() + " joined with " + event.bannedAlts().size() + " banned alts, denied " + event.denied()));
```

| Call | Result |
|:---|:---|
| `alts(uuid)` | every account that used one of the player's addresses within the retention, newest first, as `AltAccount` (uuid, name, first and last seen, number of shared addresses, `banned`, `muted`) |
| `bannedAlts(uuid)` | only the accounts with a ban in force |
| `related(first, second)` | whether `second` is one of the alts of `first` |

The proxy stores a salted SHA-256 hash of every login address (IPv6 as its /64 network) with the salt of the IP bans, never the address itself, and neither the address nor the hash ever leaves the proxy through the API. Addresses that more accounts share than `shared-address-limit` (schools, mobile networks, a proxy in front of the network) link nobody. On a backend every call goes to the proxy and fails with "alt detection is off on the proxy" when `modules.alts` is off there. Details: [`core-velocity.md`](modules/core-velocity.md#alt-accounts).

## Punishments

`punishments()` is the raw `PunishmentService`: `punish`, `active`, `history`, `inForce`, `revoke`. It writes to the storage directly. The proxy that holds the player enforces it: a ban or a kick disconnects him with the normal screen, a mute and its end reach his server, a warning shows him the notice. From a game server, or from a proxy the player is not on, that needs shared storage and Redis; without Redis a ban or a mute takes effect with his next server switch and a kick or a warning only goes into the record (see [`core-velocity.md`](modules/core-velocity.md#punishments-with-several-proxies)). That enforcement belongs to the `punishments` module of the proxy: with the module switched off, or given up because LiteBans or LibertyBans is installed, `punishments()` only writes the record and nobody is disconnected or muted. There is no escalation, no exemption, no staff message and no audit entry; for the full flow use `punishmentTemplates().punish`.

## Audit log

```java
prismarin.audit().record("AntiCheat", "anticheat.flag", suspectName, "Reach 4.2 on bw-1");
prismarin.audit().latest(suspectName, 20).thenAccept(entries -> entries.forEach(entry -> log(entry.action())));
```

Entries show up in `/audit` on the proxy. `action` matches `[a-z0-9][a-z0-9_.:-]{0,63}`, the actor has 1 to 64 characters, the target up to 128, details up to 1024. With `MONGO` or `MYSQL` a backend writes into the shared storage itself; with `LOCAL` or `SQLITE` it sends the entry to the proxy and keeps it locally only when no route exists. `latest` returns at most 100 entries.

## Maintenance

### Closing at once

```java
prismarin.maintenance().ifPresent(maintenance -> {
    maintenance.state().thenAccept(state -> log(state.network() + " " + state.targets()));
    maintenance.setServer("bw-1", true, "BedwarsReset");
    maintenance.setGroup("bedwars", false, "BedwarsReset");
    maintenance.setNetwork(true, "Leon");
});
```

`MaintenanceState` holds the network switch and the blocked servers and groups (`blocks(server, group)`). `true` blocks new joins and removes nobody, without an end; whoever waits in the queue of such a server keeps the place and is sent when it opens again, and others may join that queue meanwhile; `false` opens the target again, also when the staff started its maintenance, but a planned one stays planned. Calls run in the order they were made. Every switch returns whether something changed, is written to the audit log and fires `MaintenanceChangedEvent` on every proxy that learns of the change, also when the staff switched with `/maintenance` or a planned maintenance started or ended. The event comes after the change is saved. Proxies that share their storage (`MYSQL` or `MONGO`) share the state; with `LOCAL` or `SQLITE` every proxy has its own. On the proxy the service exists when `modules.maintenance` or `modules.server-maintenance` is on; `setNetwork` needs the first, `setServer` and `setGroup` the second, otherwise the future fails with the reason. Backends always get the service and forward to the proxy.

### Planning like the staff

```java
Instant start = Instant.now().plus(Duration.ofMinutes(30));
MaintenanceSchedule update = MaintenanceSchedule.of(MaintenanceTarget.group("bedwars"))
        .withReason("New maps")
        .startingAt(start)
        .endingAt(start.plus(Duration.ofHours(2)));
maintenance.schedule(update, "MapUpdater");
```

| Call | What it does |
|:---|:---|
| `overview()` | `MaintenanceOverview`: every `MaintenanceWindow` that is planned or active, with id, target, kind, reason, start, end, `actor` (who planned or started it), `active` and `blockOnly` (closed by a plugin, new joins only) |
| `schedule(schedule, actor)` | the whole flow of `/maintenance on`: countdown, grace, players without access are moved or disconnected, staff lines, audit entry, Discord. Without a start it begins at once, without an end it stays until it is ended. `false` when the target already has a maintenance, or when the `id` belongs to one with another target, kind, reason, start or end |
| `extend(target, end, actor)` | moves the end of a planned or active one to a later time, `false` when it has no end or the new one is not later |
| `cancel(target, actor)` | takes back a planned one, `false` when it is already active |
| `end(target, actor)` | ends an active one, also one of the staff; a planned one stays planned |

`actor` is the name shown to the staff and in the audit log. The future fails with an `IllegalArgumentException` when the start is more than 14 days ahead, the end has passed, a time is out of range (`Instant.MAX`, leave the end out instead) or the kind is not in `maintenance.yml`, and with an `IllegalStateException` when the module for the target is off; on a backend the reason comes as the text of the exception. These methods are `default`: a service or a proxy from before 1.2 fails the future instead. The stop commands of `maintenance.yml` run for a schedule of a proxy plugin, not for one of a backend. The audit log names the game server a change came from, for example `on (from bw-1)`.

A call from a game server that ends with a `TimeoutException` may still have worked, only the answer is missing. Send the same `MaintenanceSchedule` object again: it answers `true` and changes nothing when the maintenance is already planned or active, and creates it otherwise. When you no longer want it, call `cancel` (planned) or `end` (active). Do not repeat it later than that: once the maintenance was ended or cancelled, the same schedule starts it again. When the staff extended it in the meantime the end differs, so the repeat answers `false`; `overview()` shows it with the `id` of your schedule.

`MaintenanceOverview` answers the usual questions: `closing(server, group)` is what keeps a server closed (a real maintenance before a closure by a plugin, then the one that lasts longest; `null` where you have no group), `next(server, group)` what comes next, `closingGroup(group, servers)` a group that is closed as a whole or server by server. `window.left(now)` and `window.startsIn(now)` give the remaining time. The reason is typed by the staff, so show it as plain text.

### Following it

```java
Map<String, String> announcements = new ConcurrentHashMap<>();
prismarin.events().subscribe(MaintenancePhaseEvent.class, event -> {
    if (event.phase() == MaintenancePhase.SCHEDULED) {
        announcements.put(event.maintenanceId(), event.target().id() + " closes at " + event.start());
    } else if (event.phase() != MaintenancePhase.EXTENDED) {
        announcements.remove(event.maintenanceId());
    }
});
```

`MaintenancePhaseEvent` fires once per change on every proxy and every backend: `SCHEDULED`, `STARTED`, `EXTENDED`, `ENDED`, `CANCELLED`. `id` is the change, the same everywhere and new for every phase. `maintenanceId` is the maintenance, the same from `SCHEDULED` to `ENDED` and equal to `MaintenanceWindow.id()` and to the `id` of your `MaintenanceSchedule`; it is empty for a change that a build before 1.2.0 wrote. `automatic` marks a start or end on schedule, `blockOnly` what a plugin closed or opened. Nothing fires for a maintenance that was already there when a proxy or server started, ask `overview()` for that. On a game server handlers run on the main thread, in the order of the changes. On a proxy they run on a worker thread of PRISMARIN, one after the other, so a slow handler delays the ones behind it. On a backend it comes over Redis, or without Redis through a player on that server: an empty server without Redis misses it. With `LOCAL` or `SQLITE` every proxy has its own maintenance and sends its own events. Every proxy and every backend gets it, so what must happen once for the whole network belongs on one of them.

1.2 adds `QueueStatus.MAINTENANCE`, `QueueLeftEvent.Reason.MAINTENANCE` and `JoinMeResult.Status.MAINTENANCE`. In a plugin compiled against 1.1 a `switch` over one of these enums without `default` does nothing for the new value as a statement and throws a `MatchException` as an expression, so give it a `default`.

## Staff alerts, staff chat and broadcasts

```java
NoticeText text = NoticeText.of("%player% may fly (%check%)")
        .and("de", "%player% fliegt vielleicht (%check%)")
        .with("player", suspectName)
        .with("check", "Fly A");
prismarin.notifications().notifyStaff(StaffAlert.of("AntiCheat", text).permission("anticheat.alerts"))
        .thenAccept(delivery -> log(delivery));
prismarin.notifications().staffChat("AntiCheat", suspectName + " was kicked for Fly");
prismarin.notifications().broadcast(Broadcast.group("bedwars", NoticeText.of("<gold>Double coins this hour")));
```

| Type | What it holds |
|:---|:---|
| `NoticeText` | MiniMessage or `&` texts per language (the exact tag first, then the language, then `*` for any language, then `en`) and placeholders that are inserted as plain text, so player names cannot inject tags |
| `StaffAlert` | source label shown in brackets, permission (default `prismarin.staff.alerts`), text; shown to every player with the permission and the proxy console, and fired as `StaffAlertEvent` on the proxy |
| `StaffChat` | author and message, shown in the `/sc` format to `prismarin.staff.chat` |
| `Broadcast` | scope `all`, `server:<name>` or `group:<name>` and a text, shown like `/alert` and written to the audit log |
| `Delivery` | `DELIVERED` once the proxy showed it, `NO_ROUTE` when a backend had neither a player online nor Redis |

Texts are rendered per receiver in the language PRISMARIN knows for him. Limits: 1024 characters per text, 16 languages, 16 placeholders with up to 256 characters.

## Reload and updates

`/prismarin reload` on a backend and `/prismarinproxy reload` on the proxy (permission `prismarin.admin.reload`) reload every registered part and fire `PrismarinReloadedEvent(result, actor)`. PRISMARIN registers its languages and, on Paper, the rank display. Another plugin adds its own config:

```java
Subscription part = prismarin.reloads().register("bedwars", this::loadConfig);
prismarin.events().subscribe(PrismarinReloadedEvent.class, event -> getLogger().info(event.result().reloaded().toString()));
```

A failing part is reported in `ReloadResult#failed` and does not stop the others. Storage, Redis and module switches still need a restart.

`prismarin.updates()` checks GitHub for a newer release (`update-check` in `config.yml`, every 6 hours by default) and fires `UpdateAvailableEvent` once per new version. `available()` returns the pending update, staff with `prismarin.admin.update` get a clickable note on join.

## Game state, servers and connecting

```java
prismarin.gameState().state(GameState.WAITING, "3/8");
prismarin.gameState().state(GameState.RUNNING);
prismarin.servers().byGroup("bedwars").forEach(server -> log(server.name()));
prismarin.connector().connectToGroup(uuid, "bedwars");
prismarin.serverStatus().status("bw-1").ifPresent(status -> log(status.players() + "/" + status.maxPlayers()));
```

Lobbies see the game state through the server list ping even without Redis. Details: [`core-paper.md`](modules/core-paper.md).

With the server queue on, `connect` to a full server puts the player into the queue of that server, and `connectToGroup` joins the group queue; it returns the server only when the player was sent right away and an empty `Optional` while he waits.

## Server queue

```java
prismarin.queue().ifPresent(queue -> queue.join(uuid, QueueTarget.group("bedwars")).thenAccept(result -> {
    if (result.sent()) {
        log("off to " + result.server().orElseThrow());
    } else if (result.waiting()) {
        log("place " + result.position().orElseThrow().position() + " of " + result.position().orElseThrow().size());
    }
}));

prismarin.queue().ifPresent(queue -> queue.joinable(prismarin.serverId(), false));
prismarin.gameState().state(GameState.RUNNING);

prismarin.events().subscribe(QueueSentEvent.class, event ->
        log(event.player() + " waited " + event.waitedMillis() + " ms for " + event.target().id()));
```

The queue runs on the proxy, one per server and one per server group of `servers.yml`. A player who connects to a full server (or one whose round runs) waits there and is sent as soon as there is room, highest priority first and first come, first served within a priority. A party leader queues the whole party as one unit that is only sent when everyone fits. On Paper every call goes to the proxy; with `modules.queue` off there, `join` answers `DISABLED` and the rest fails with the proxy's reason.

| Call | What it does |
|:---|:---|
| `join(player, target)` | gets the player onto a server or group: `SENT` (with `server`) when there is room, `QUEUED` or `ALREADY_QUEUED` (with `position`) when he waits; `ALREADY_QUEUED` with place 1 also while the queue is sending him to that target, so a second click adds no second place. `ALREADY_THERE`, `NOT_LEADER` (a party member while `members-queue-alone` is false, unless he already waits in that queue), `UNKNOWN_TARGET`, `NO_SERVER` (nothing online), `OFFLINE`, `CANCELLED` (a plugin cancelled `QueueJoinEvent`), `DISABLED`, `FAILED`, `MAINTENANCE` (the server, or every server of the group, is under maintenance and the player has no access). A server that only a plugin closed keeps its queue, so there the player waits; he gets `MAINTENANCE` only when he skips the queue (bypass, or the queue is off for the target). The proxy tells the player about waiting and about maintenance with reason and end, the caller about everything else. Bypass and switched off targets connect directly |
| `leave(player)`, `leave(player, target)` | leaves every queue or one, `true` when the player was in it; a unit the queue is already sending cannot be left (see `positions`) |
| `positions(player)`, `position(player)` | `QueuePosition`: target, owner of the unit, party, place, size, players, weight, paused, joined, online. A unit the queue is already sending is not listed and cannot be left; a second `join` for that target answers `ALREADY_QUEUED` meanwhile, and the send then lands, or the unit comes back to the queue or leaves it with a `QueueLeftEvent` |
| `size(target)`, `queues()`, `queue(target)` | `QueueInfo` with display name, units, players, paused and, for one queue, its `QueueEntry`s (on Paper cut to the message size) |
| `pause(target, actor)`, `resume(target, actor)` | holds a queue, players keep their places; works on empty queues too |
| `clear(target)` | removes everyone, returns how many units |
| `sendNext(target)` | sends the next online unit even if paused or full, returns its owner |
| `joinable(server, joinable)`, `closedServers()` | a plugin closes its server for the queue (for example during a round) and opens it again |

`QueueTarget.group("bedwars")`, `QueueTarget.server("bw-1")` and `QueueTarget.parse("group:bedwars")` name targets, names are lowercased. `QueueApi.BYPASS_PERMISSION` is `prismarin.queue.bypass`. Settings, commands and permissions: [`core-velocity.md`](modules/core-velocity.md#server-queue), backends: [`core-paper.md`](modules/core-paper.md#server-queue-on-backends).

The queue is per proxy: with several proxies each one keeps its own queues and shares only the player counts of the servers through the ping.

## Announcements

```java
prismarin.announcements().ifPresent(announcements -> {
    Subscription tournament = announcements.register(Announcement.of("bedwars-tournament", "de",
                    "%brand_prefix%Heute um 20 Uhr startet das BedWars-Turnier. "
                            + "<click:run_command:\"/play bedwars\"><color:#22D3EE>[Mitspielen]</color></click></gray>")
            .withText("en", "%brand_prefix%The BedWars tournament starts tonight at 8 pm. "
                    + "<click:run_command:\"/play bedwars\"><color:#22D3EE>[Join]</color></click></gray>")
            .withGroups("lobby"));
    announcements.send("bedwars-tournament").thenAccept(result -> log(result.status() + " " + result.receivers()));
    announcements.send(Announcement.of("restart", "en", "<red>Restart in 5 minutes<newline><gray>%server_display%")
            .withText("de", "<red>Neustart in 5 Minuten<newline><gray>%server_display%")
            .withDisplay(AnnouncementDisplay.TITLE));
    announcements.hidden(uuid).thenAccept(hidden -> log(uuid + " hides announcements: " + hidden));
    announcements.toggle(uuid).thenAccept(hidden -> menu.refresh(uuid));
});
prismarin.events().subscribe(AnnouncementSendEvent.class, event -> {
    event.recipients().removeIf(arenas::inRound);
    event.placeholder("next_event", tournaments.nextStart());
});
```

Announcements live on the proxy (`modules.announcements`, file `announcements.yml`): every `interval-seconds` the next one goes to every player it is meant for, each in his own language. On Paper `announcements()` is empty; the settings menu of a backend (`/settings`) still shows and switches the choice of its player, because it asks the player's proxy with the calls `announcement-choice` and `announcement-choose` (see [`core-paper.md`](modules/core-paper.md#player-settings)). The proxy answers them only for players online on it and only while `toggle.enabled` is true and the player has `toggle.permission`, and stores the change like `setHidden`.

| Call | What it does |
|:---|:---|
| `announcements()`, `announcement(id)` | every announcement, those of `announcements.yml` first, then those of plugins, switched off ones included |
| `register(announcement)` | adds an announcement to the rotation (with `withEnabled(false)` only for `send`). An id of `announcements.yml` is refused with `IllegalArgumentException`, registering an id that a plugin already registered replaces that entry, `unsubscribe()` removes it; when a reload brings the same id into the file, the file wins |
| `send(id)`, `send(announcement)` | sends now to everyone it is meant for, also a switched off or unregistered announcement, without looking at `min-players`; answers `AnnouncementResult(status, receivers)` with `SENT`, `NO_RECEIVERS`, `CANCELLED` (a plugin cancelled `AnnouncementSendEvent`) or `UNKNOWN` |
| `hidden(player)`, `setHidden(player, hidden)`, `toggle(player)` | the player's own choice, stored in his profile setting `announcements.hidden` (`AnnouncementService.SETTING_HIDDEN`); `setHidden` answers whether it changed, `toggle` the new state. For a player on this proxy it applies at once and reaches his server; for an offline player it is stored. A player online through another proxy keeps his old state there until his next login, and his server may write the old value back, so call it on the player's proxy. While `toggle.enabled` is false or the player lacks `toggle.permission` the announcements reach him anyway |

`Announcement` is a record: `id` (`[a-z0-9][a-z0-9_-]{0,47}`, lowercased), `texts` (language tag to text; `text(language, fallback)` picks the exact tag, the language, another text of that language such as `pt-br` for `pt`, then the same for the fallback, then the first text), `display` (`AnnouncementDisplay`: `CHAT`, `ACTION_BAR`, `BOSS_BAR`, `TITLE`), `servers` and `groups` (lowercased, both empty means everywhere, `covers(server, group)`), `permission` (a `!` in front negates it, `permits(permissions)`), `enabled`, `bossBar` (`BossBarOptions(color, overlay, seconds)` with Adventure's `BossBar.Color` and `BossBar.Overlay`, 1 to 300 seconds) and `title` (`TitleOptions(fadeInMillis, stayMillis, fadeOutMillis)`; the text up to the first line break is the title, the rest the subtitle). `of(id, texts)` and `of(id, language, text)` create one for chat, everywhere and switched on; `withText`, `withDisplay`, `withServers`, `withGroups`, `withPermission`, `withEnabled`, `withBossBar` and `withTitle` return changed copies. Invalid ids, language tags, empty texts and permissions throw `IllegalArgumentException`. Texts are formatted like PRISMARIN's own (MiniMessage, `&` codes, brand tags) with `%player%`, `%server%`, `%server_display%` and `%online%`.

| Event | Fires | Notes |
| --- | --- | --- |
| `AnnouncementSendEvent` | the proxy, before an announcement goes out | cancellable; `announcement()`, `trigger()` (`ROTATION`, `COMMAND`, `API`), `recipients()` (a live set of UUIDs: remove players, for example those in a round, or add some), `placeholders()` and `placeholder(key, value)` (more `%key%` placeholders as plain text, keys `[a-z0-9_]{1,32}`; keys named like a built-in placeholder, a MiniMessage tag such as `color` or `newline`, or a brand tag are ignored) |
| `AnnouncementSentEvent(announcement, trigger, recipients)` | the proxy, after it went out | the players who got it |
| `AnnouncementVisibilityChangedEvent(player, hidden)` | the proxy | a player switched the announcements off or on, through `/announcements toggle` or `setHidden`; for a player on the proxy right away on the calling thread, for an offline player on a worker thread once the change is stored |
| `ProfileSettingChangedEvent(player, key, value)` | the proxy, relayed to the server the player is on | package `profile`; an empty value means removed. Every `ProfileService` writes it into its cached profile, so a backend's next save keeps a setting the proxy changed. PRISMARIN relays only its own changes (the announcement choice); publishing the event on the proxy yourself reaches no backend |

The events fire on the thread that sends: the proxy scheduler for the rotation, the command thread for `/announcements send`, the calling thread for `send`. The file, the commands and the permissions: [`core-velocity.md`](modules/core-velocity.md#announcements).

## Lobby NPCs

The clickable NPCs of PrismarinLobby ([`lobby.md`](modules/lobby.md#npcs)) have a service in the lobby API, `net.prismarin.lobby.api.LobbyNpcService`. Add `PrismarinLobby` to `depend` or `softdepend`. The service is there while the lobby feature `npcs` is on: `LobbyApi.get().npcs()` (empty otherwise) or `Bukkit.getServicesManager().load(LobbyNpcService.class)`. Call it on the main thread; only the future of `skin(name)` completes on a worker thread.

```java
LobbyApi.service().flatMap(LobbyService::npcs).ifPresent(npcs -> {
    LobbyNpc arena = LobbyNpc.at("arena", arenaSpot)
            .withGroup("arena")
            .withName("<gradient:#F472B6:#FBBF24><b>Arena</b></gradient>")
            .withLines("de", List.of("<b>%name%</b>", "<gray>%online% Spieler</gray> <dark_gray>·</dark_gray> %state%"))
            .withLines(LobbyNpc.EVERY_LANGUAGE, List.of("<b>%name%</b>",
                    "<gray>%online% players</gray> <dark_gray>·</dark_gray> %state%"))
            .withEquipment("hand", "DIAMOND_SWORD")
            .withActions(LobbyNpcClick.RIGHT_CLICK, List.of("group: arena"));
    npcs.skin("Notch").thenAccept(skin -> Bukkit.getScheduler().runTask(plugin,
            () -> arenaNpc = npcs.spawn(arena.withSkin(skin.orElse(LobbyNpc.Skin.NONE)))));
});

PrismarinProvider.get().events().subscribe(LobbyNpcClickEvent.class, event -> {
    if (event.npc().equals("arena") && event.left()) {
        event.setCancelled(true);
        Player player = Bukkit.getPlayer(event.player());
        if (player != null) {
            arenaStats.open(player);
        }
    }
});
```

Call `arenaNpc.unsubscribe()` in `onDisable`.

| Call | What it does |
|:---|:---|
| `npcs()`, `npc(id)` | every NPC, those of `npcs.yml` first, then those of plugins |
| `saved(id)` | `true` for an NPC of `npcs.yml` |
| `spawn(npc)` | shows the NPC of a plugin until `unsubscribe()` or until PrismarinLobby stops, it is never written into `npcs.yml`. Throws `IllegalArgumentException` for an id that is taken or for an action, equipment slot, pose, entity type or skin that cannot be read, and `IllegalStateException` off the main thread. When `/lobbynpc reload` brings the same id into the file, the file wins |
| `entity(id)` | the figure while its chunk is loaded, for example to play an animation on it |
| `npcOf(entity)` | the id of the NPC an entity belongs to (figure or floating text), so other plugins can leave these entities alone |
| `skin(player)`, `skin(name)` | the skin of an online player right away, or of any player name: online players without a lookup, everyone else from Mojang off the main thread; empty when there is none |

`LobbyNpc` is a record: `id` (`[a-z0-9][a-z0-9-]{0,31}`, lowercased), `position` (`Position(world, x, y, z, yaw, pitch)`, `Position.of(location)`), `group` (a group of `servers.yml` whose numbers the text shows, empty for none), `name` (`%name%`: a text or a message key, empty shows the display name of the group), `skin` (`Skin(player, value, signature)` with the base64 value of a `textures` property; `Skin.player(name)` alone is only fetched for NPCs of `npcs.yml`), `entity` (empty for a mannequin, or a living entity such as `villager`), `pose` (`standing`, `crouching`, `swimming`, `fall_flying`, `sleeping`), `lookAtPlayers`, `equipment` (`head`, `chest`, `legs`, `feet`, `hand`, `off-hand` to an item name), `lines` (language to lines, `EVERY_LANGUAGE` for all other languages, empty for the default lines) and `actions` (`LobbyNpcClick` to actions in the format of the lobby's custom items). `of(id, position)` and `at(id, location)` create one that looks at players and does nothing on a click; `withGroup`, `withName`, `withSkin`, `withEntity`, `withPose`, `withLookAtPlayers`, `withEquipment`, `withLines`, `withActions`, `withPosition` and `withLocation` return changed copies. `actionsFor(click)` falls back from a shift click to the plain one.

| Event | Fires | Notes |
| --- | --- | --- |
| `LobbyNpcClickEvent(player, npc, click)` | the lobby server, main thread, when a player clicks an NPC | cancellable, before the actions of the NPC run. `click()` is `RIGHT_CLICK`, `LEFT_CLICK`, `SHIFT_RIGHT_CLICK` or `SHIFT_LEFT_CLICK`, `left()` and `sneaking()` say the same. Fires at most once per player and click cooldown, also for NPCs without actions |

## Lobby parkour and jump pads

The parkour courses and jump pads of PrismarinLobby (see [`lobby.md`](modules/lobby.md#parkour)) have their API in `net.prismarin.lobby.api`. Add `PrismarinLobby` to `depend` or `softdepend` and get the service through the lobby:

```java
LobbyApi.service().flatMap(LobbyService::parkour).ifPresent(parkour -> {
    parkour.courses().forEach(course -> log(course.id() + " ready " + course.ready() + ", stat "
            + course.bestTimeKey()));
    parkour.run(player.getUniqueId()).ifPresent(run -> log(run.course() + " " + run.checkpoint() + "/"
            + run.checkpoints() + " after " + run.elapsedMillis() + " ms"));
    parkour.bestTime(player.getUniqueId(), "jungle").thenAccept(best -> best.ifPresent(this::show));
    parkour.bestTimes("jungle", StatPeriod.WEEKLY, 10).thenAccept(this::showTop);
    parkour.record("jungle").ifPresent(record -> log(record.name() + " " + record.value()));
});
prismarin.events().subscribe(ParkourStartEvent.class, event -> {
    if (arenas.inQueue(event.player())) {
        event.setCancelled(true);
    }
});
prismarin.events().subscribe(ParkourFinishEvent.class, event -> {
    if (event.courseRecord()) {
        event.reward(event.reward().plus(Reward.currency("gems", 5L)));
    }
});
prismarin.events().subscribe(JumpPadLaunchEvent.class, event -> event.velocity(event.velocity().multiply(1.5)));
```

`LobbyService.parkour()` is empty while the lobby feature `parkour` is off; the `ParkourService` is also in the `ServicesManager`. Best times are ordinary stats, so `prismarin.stats()` reads them as well: `parkour.<course>` (milliseconds, lowest first) and `parkour.<course>.completions`.

| Call | What it does |
|:---|:---|
| `courses()`, `course(id)` | `ParkourCourseInfo(id, name, world, checkpoints, ready, hologram, fallY, firstReward, bestReward, bestCooldown, goals, bestTimeKey, completionsKey)`; `goals` are `ParkourGoal(timeMillis, reward)`, fastest first, `reachedBy(time)` says whether a time earns one |
| `run(player)`, `running(player)` | `ParkourRunInfo(player, course, checkpoint, checkpoints, elapsedMillis, atStart)` of the active run |
| `cancel(player)` | ends the run of the player with the reason `PLUGIN` (main thread) |
| `bestTime(player, course)` | `CompletableFuture<OptionalLong>` with the best time in milliseconds, empty without a finish or without `modules.stats` |
| `bestTimes(course, period, size)` | the fastest times of a period as `LeaderboardEntry` list, names with nicks like every top list |
| `record(course)` | the course record known on this server |

| Event | Fires | Notes |
| --- | --- | --- |
| `ParkourStartEvent(player, course, restart)` | the lobby backend, main thread, before a run starts or starts again | cancellable; `restart()` is true for the restart item, `/parkour restart` and the start plate after a checkpoint |
| `ParkourCheckpointEvent(player, course, checkpoint, checkpoints, elapsedMillis)` | the lobby backend, main thread | a checkpoint was reached in order |
| `ParkourFinishEvent` | the lobby backend, main thread, after the time and the reward claims were stored and before the reward is paid | `timeMillis()`, `previousBest()`, `personalBest()`, `courseRecord()`, `firstCompletion()`, `bestRewarded()` (`rewards.best` is in the payout, its cooldown was free), `reachedGoals()` (goal times this run reached for the first time, their rewards are in the payout); `reward()` and `reward(Reward)` read and replace the whole payout. Without `modules.stats` the best time flags are false and only time goals pay |
| `ParkourCancelEvent(player, course, reason, elapsedMillis)` | the lobby backend, main thread | `reason`: `LEFT`, `FLIGHT`, `RIPTIDE`, `EFFECT` (a blocked potion effect), `GAMEMODE`, `TELEPORT`, `WORLD`, `DEATH`, `QUIT`, `OTHER_COURSE`, `COURSE_CHANGED`, `SHUTDOWN`, `PLUGIN` |
| `JumpPadLaunchEvent(player, pad, kind, velocity)` | the lobby backend, main thread, before the launch | cancellable; `pad()` is the id of the pad or the combination, `kind()` `PLACED` or `BLOCKS`, `velocity()` returns a copy, `velocity(Vector)` replaces the launch |

## Message bus, locale and branding

```java
prismarin.messageBus().subscribe("bedwars:queue", message -> handle(message.payloadJson()));
prismarin.messageBus().publish("bedwars:queue", "{\"arena\":\"castle\"}");
Component line = prismarin.locale().format("%brand_prefix%<gray>Ready</gray>");
```

Without Redis the bus only reaches the same server.

## How backend calls reach the proxy

Forwarded services (reports, templates, maintenance, notifications, the audit log on unshared storage) send a `network-request` on the plugin channel `prismarin:moderation` through a player online on that server; the proxy answers with `network-answer` through the same player. When nobody is online and Redis is on, the request goes over the message bus channel `prismarin:network` and the answer comes back on `prismarin:network-answer`.

- The proxy only accepts requests from a `ServerConnection`, never from a client, and only when the carrying player is the one named in the message.
- Every body is validated on the proxy (names, lengths, permissions, scopes); a refused call answers with a readable error that ends up as the future's exception.
- Messages stay below 30 000 bytes. Long lists (`open()`, `latest`) are cut and carry `truncated: true`.
- Calls time out after five seconds. Punishing a player prefers another player as carrier, because a ban disconnects the target.
- A call about one player (joining or leaving a queue, his vote stats, pending votes and votes cast for him, clan lookups and actions, his JoinMes) travels through that player himself, and filing a report travels through the reporter, so another player who switches servers cannot take it with him. When that player leaves the server before the answer arrives, the call fails with a `CarrierLeftException`; `QueueService.join` answers `FAILED` then. A player who just joined (before the proxy registered `prismarin:moderation` for him) or who is quitting cannot carry anything, so his calls go through another player or the bus then, also from `PlayerJoinEvent` and `PlayerQuitEvent` handlers, and fail with `NoRouteException` when there is neither. `VoteService.claim` avoids the claimer and goes through another player or the bus, because the proxy marks the votes claimed before it answers and a claimer who switches servers or quits meanwhile would lose them; he carries it himself only when nobody else is online and Redis is off. A call that goes over the bus reaches every proxy; one that needs its player on the proxy (queue joins, leaves and positions, `VoteService.claim`, clan actions, JoinMe checks, creations, previews and joins, the announcement choice) is answered only by the proxy that player is connected to (a queue leave or positions call also by a proxy he disconnected from that still keeps his place for `reconnect-grace-seconds`, so `QueueService.leave` from `PlayerQuitEvent` reaches such a place when it goes over the bus, while through another player on another proxy the place stays until `reconnect-grace-seconds` ends; when he reconnected through another proxy meanwhile, either proxy can answer such a call; without such a place, for example with `reconnect-grace-seconds: 0`, the call can run into the time limit) and runs into the time limit when he is on none, so the votes of a claim stay in the ledger then. A call over the bus that changes shared data (audit entries, reports, template punishments, clan management, votes cast, JoinMe cancels) runs on exactly one proxy, preferably the one its player is connected to, also when that player is offline. When Redis cannot take the claim for it, the proxy of its player still runs it, an audit entry is written by every proxy, and any other such call runs into the time limit (see [`shared.md`](modules/shared.md)).
- A backend without players and without a connection to Redis cannot reach the proxy: notifications return `NO_ROUTE`, audit entries stay local, the other calls fail with `NoRouteException`.

## Events

Subscribe with `prismarin.events().subscribe(Type.class, handler)` and keep the `Subscription` to unsubscribe in `onDisable`. Handlers run on the thread that fires the event, often an I/O thread.

| Event | Package | Fires on |
|:---|:---|:---|
| `ProfileLoadedEvent`, `ProfileUnloadedEvent` | `profile` | the server that loaded or saved the profile |
| `BalanceChangedEvent` | `economy` | the server that booked the transaction |
| `ServerChangedEvent` | `player` | the proxy for every switch, a backend when a player arrives there |
| `LocaleChangedEvent` | `player` | proxy and backends |
| `NickChangedEvent` | `nick` | the backend that changed the nick |
| `XpGainedEvent`, `LevelChangedEvent` | `level` | the server that changed the profile, on that thread |
| `VanishChangedEvent` | `vanish` | the backend, main thread |
| `StaffModeChangedEvent` | `staff` | the backend |
| `PunishmentIssuedEvent`, `PunishmentRevokedEvent` | `moderation` | the server that issued or revoked it, usually the proxy |
| `ReportFiledEvent` | `moderation` | the proxy, relayed to backends with players |
| `ReportMergedEvent`, `ReportClaimedEvent`, `ReportReleasedEvent`, `ReportClosedEvent` | `moderation` | the proxy |
| `ChatFilteredEvent` | `moderation` | the server that filtered the message: the backend for public chat, the proxy for private and party messages; cancellable |
| `ChatFilterEscalatedEvent`, `BannedAltJoinEvent` | `moderation` | the proxy |
| `MentionEvent` (cancellable) | `mention` | the backend of the chat message, on the async chat thread, once per mentioned player before the highlight, the sound and the action bar |
| `FriendRequestEvent`, `FriendAddedEvent`, `FriendRemovedEvent` | `social` | the proxy |
| `ClanCreatedEvent`, `ClanDisbandedEvent`, `ClanRenamedEvent`, `ClanMemberJoinedEvent`, `ClanMemberLeftEvent`, `ClanRoleChangedEvent`, `ClanColorChangedEvent`, `ClanAccessChangedEvent`, `ClanDataChangedEvent`, `ClanInviteEvent` | `social` | the proxy, relayed to every backend with players |
| `ClanCreateEvent`, `ClanJoinEvent`, `ClanDisbandEvent`, `ClanChatEvent` (cancellable) | `social` | the proxy before the change; `ClanChatEvent` also reaches backends after delivery |
| `PartyCreatedEvent`, `PartyInviteEvent`, `PartyJoinedEvent`, `PartyLeftEvent`, `PartyRoleChangedEvent`, `PartySettingsChangedEvent`, `PartyDisbandedEvent` | `social` | the proxy, and backends with a member or invitee online |
| `QueueJoinedEvent`, `QueueLeftEvent` (reason `LEFT`, `SWITCHED_SERVER`, `DISCONNECTED`, `OTHER_QUEUE`, `SENT_ELSEWHERE`, `PARTY_CHANGED`, `CLEARED`, `FAILED`, `MAINTENANCE`), `QueueSentEvent`, `QueuePausedEvent` | `queue` | the proxy, relayed to every backend with players |
| `QueueJoinEvent`, `QueueSendEvent` (cancellable) | `queue` | the proxy before a player is put into a queue (also when he is sent right away) and before a unit is sent |
| `AnnouncementSendEvent` (cancellable), `AnnouncementSentEvent`, `AnnouncementVisibilityChangedEvent` | `announcement` | the proxy, before and after an announcement goes out, and when a player switches them off or on |
| `ProfileSettingChangedEvent` | `profile` | the proxy when it changed the announcement choice of a player, relayed to the server he is on (only PRISMARIN's own changes are relayed) |
| `MaintenanceChangedEvent` | `admin` | every proxy that learns of the change |
| `MaintenancePhaseEvent` | `admin` | every proxy that learns of the change, and every backend (without Redis only with a player online) |
| `StaffAlertEvent` | `admin` | the proxy |
| `PrismarinReloadedEvent`, `UpdateAvailableEvent` | `admin` | the server that reloaded or found the update |
| `StatChangedEvent`, `StatRecordEvent` | `stats` | the server that changed the stat |
| `DailyRewardClaimedEvent`, `DailyStreakBrokenEvent` | `reward` | the backend that paid the reward |
| `AfkChangedEvent`, `PlaytimeMilestoneEvent`, `PlaytimeBreakEvent`, `PlaytimeKickEvent` (the last three cancellable) | `playtime` | the backend the player is on, main thread |
| `VoteReceivedEvent` | `reward` | the proxy, relayed to backends with players |
| `VoteRewardGivenEvent` | `reward` | the backend that handed the reward out |
| `JoinMeCreatedEvent`, `JoinMeExpiredEvent` | `joinme` | the proxy, relayed to backends with players |
| `JoinMeCreateEvent`, `JoinMeJoinEvent` (cancellable) | `joinme` | the backend of the player, then the proxy |
| `JoinMeArrivedEvent` | `joinme` | the backend the player arrived on |
| `JoinMePreviewEvent` | `joinme` | the backend of the creator, then the proxy |
| `CosmeticPurchaseEvent`, `CosmeticEquipEvent`, `CosmeticEffectEvent` (cancellable) | `cosmetics` | the backend, main thread, before the change or the effect |
| `CosmeticUnlockedEvent`, `CosmeticUnequippedEvent` | `cosmetics` | the backend that stored the change |
| `TeleportStartEvent` (cancellable), `TeleportedEvent` | `teleport` | the backend, main thread: before a home, warp or spawn teleport on the source server, after it on the server the player arrived on |
| `HomeSetEvent` (cancellable), `HomeDeletedEvent` | `home` | the backend, main thread, before a home is created or changed and after it was deleted |
| `WarpSetEvent` (cancellable), `WarpDeletedEvent` | `warp` | the backend that changes the warp, main thread, before a warp is created or changed and after it was deleted |
| `SpawnSetEvent`, `SpawnClearedEvent` | `spawn` | the backend, main thread, after a spawn was set or removed |
| `LobbyNpcClickEvent` (cancellable) | `net.prismarin.lobby.api` of PrismarinLobby | the lobby server, main thread, before the actions of the clicked NPC |
| `ParkourStartEvent` (cancellable), `ParkourCheckpointEvent`, `ParkourFinishEvent`, `ParkourCancelEvent`, `JumpPadLaunchEvent` (cancellable) | `net.prismarin.lobby.api` (PrismarinLobby) | the lobby backend, main thread, see [Lobby parkour and jump pads](#lobby-parkour-and-jump-pads) |

## The example plugin

`example-paper` is built with the project but not part of `dist`. It depends only on the API and Paper:

| Class | Shows |
|:---|:---|
| `ExamplePlugin` | getting `Prismarin`, wiring, cleaning up subscriptions |
| `PlayerLookup` | `resolve`, `displayName`, `rank`, party and friend lookups |
| `Rewards` | `economy().deposit` and XP through `profiles().modify` |
| `StatsStore`, `Stats` | a typed collection in `storage()` |
| `StatsDisplay` | a player attribute and a rank source |
| `NetworkStats` | counting a win and a game through `stats()` (pushed stats), a weekly top list, a stat definition and the game metadata of `example` |
| `ArenaStats` | a registered pull source for the game `arena` that reads `StatsStore`, with its own game metadata; its values are mirrored for leaderboards |
| `Moderation` | filing a report, previewing and applying a template, audit entry plus staff alert |
| `EventLog` | `ProfileLoadedEvent`, `BalanceChangedEvent`, `NickChangedEvent`, `ReportFiledEvent`, `ServerChangedEvent`, `StatRecordEvent`, `VoteRewardGivenEvent` |
| `RoundState` | setting the game state |
| `Queueing` | joining a group queue with `/example queue <group>`, closing this server for the queue with `/example lock on`, `QueueSentEvent` and `QueueLeftEvent` |
| `ArenaJoinMe` | a JoinMe handler for arena worlds (placeholders `map` and `mode`, placing players next to the creator, refusing full arenas), `/example joinme` creating a JoinMe through the API, `JoinMeArrivedEvent` |
| `Cosmetics` | a plugin shape (`example-star`) and a cosmetic that uses it, a plugin tag (`example-tag`), no purchases while a round runs, trails and effects switched on for a round (`/example state running`), `/example cosmetic` playing the win effect, `CosmeticUnlockedEvent` |
| `ExampleCommand`, `Texts` | `/example ...` with texts in the player's language |

## Module documentation

- [`modules/api.md`](modules/api.md): class structure of `:api`
- [`modules/shared.md`](modules/shared.md): storage, message bus, network calls
- [`modules/core-paper.md`](modules/core-paper.md): backend features and their APIs
- [`modules/core-velocity.md`](modules/core-velocity.md): proxy features, reports, punishments, maintenance
- [`modules/lobby.md`](modules/lobby.md): the optional lobby
