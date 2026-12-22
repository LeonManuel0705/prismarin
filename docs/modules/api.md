# Module `:api`

## Requirements

- Platform neutral contracts for every network service: no Paper, no Velocity, no Guice, no drivers.
- The only external dependencies are Adventure (`adventure-api`, `adventure-text-minimessage`) and Gson (for `TypedCollection`), both `compileOnly` because both platforms ship them.
- Published through JitPack (`jitpack.yml`) as `com.github.LeonManuel0705:prismarin:<tag>`; `:api:publishToMavenLocal` puts `net.prismarin:prismarin-api` with a sources jar into the local repository (`maven-publish`, publication `api`).
- Every I/O contract is asynchronous (`CompletableFuture`); the implementations live in `:shared`.
- This API is the contract for other plugins. Since 1.0 it does not break any more: new versions only add, released classes, methods and signatures stay.

The overview of every service with examples and coordinates is in [`docs/api.md`](../api.md).

## Getting started for other plugins

```java
Prismarin prismarin = PrismarinProvider.get();
Currency coins = prismarin.economy().primaryCurrency();
prismarin.economy().deposit(player.getUniqueId(), coins, 50);
prismarin.events().subscribe(BalanceChangedEvent.class, event -> log(event.newBalance()));
```

On Paper the instance is also in the ServicesManager (`Bukkit.getServicesManager().load(Prismarin.class)`). The plugin needs `depend: [PrismarinCore]` in its `plugin.yml`, on Velocity a dependency on `prismarin-core`.

## Class structure

```
net.prismarin.api
├── Prismarin                serverId, branding, profiles, economy, locale, messageBus, servers, serverStatus,
│                            gameState, connector, punishments, events, enabledSystems(), systemEnabled(name)
│                            players, friends, parties, clans, reports, punishmentTemplates, nicks, mentions, storage,
│                            audit, maintenance, notifications, reloads, updates, levels, vanish, staffMode,
│                            chatFilter, alts, stats, playtime, dailyRewards, votes, queue, announcements, joinMe,
│                            skinFaces, cosmetics, homes, warps, spawn (default methods over the holders below)
├── PrismarinSystems         ECONOMY, LEVELS, NETWORK_STATUS
├── PrismarinProvider        get(), isAvailable(); register/unregister only by the core plugins
├── admin
│   ├── AdminApi             holder of AuditService, MaintenanceService, NotificationService
│   ├── AuditService         record(actor, action, target, details), latest([target,] limit)
│   ├── AuditEntry           record, check(...) with limits, limit(n) at most 100
│   ├── MaintenanceService   state(), setNetwork, setServer, setGroup (answer whether something changed), overview(),
│   │                        schedule, extend, cancel, end (default methods, an older implementation fails the future)
│   ├── MaintenanceState     network, servers, groups, of(network, targets), blocks(server, group), targets()
│   ├── MaintenanceOverview  windows(), active(target), planned(target), closing(server, group), next(server, group),
│   │                        closingGroup(group, servers)
│   ├── MaintenanceWindow    Record (id, target, kind, reason, start, end, actor, active, blockOnly), planned(),
│   │                        covers(...), startsIn(now), left(now)
│   ├── MaintenanceTarget    Record (kind NETWORK/SERVER/GROUP, name), NETWORK, server(name), group(name), parse(id), id()
│   ├── MaintenanceSchedule  Record (id, target, kind, reason, start, end), of(target), withKind, withReason,
│   │                        startingAt, endingAt, MAX_DELAY, MAX_REASON
│   ├── MaintenancePhaseEvent, MaintenancePhase  SCHEDULED, STARTED, EXTENDED, ENDED, CANCELLED; id of the change,
│   │                        maintenanceId of the maintenance
│   ├── NotificationService  notifyStaff(StaffAlert), staffChat(StaffChat), broadcast(Broadcast) -> Delivery
│   ├── NoticeText           texts per language (tag, language, *, en) and placeholders as plain text
│   ├── StaffAlert, StaffChat, Broadcast, Delivery
│   ├── MaintenanceChangedEvent, StaffAlertEvent
│   ├── PlatformApi          holder of ReloadService and UpdateService
│   ├── ReloadService        register(name, Reloadable) -> Subscription, parts(), reloadAll() -> ReloadResult
│   ├── UpdateService        currentVersion(), available(), check() -> UpdateInfo
│   └── PrismarinReloadedEvent, UpdateAvailableEvent
├── announcement
│   ├── AnnouncementService  announcements, announcement(id), register -> Subscription, send(id), send(announcement),
│   │                        hidden, setHidden, toggle; SETTING_HIDDEN
│   ├── Announcement         Record (id, texts, display, servers, groups, permission, enabled, bossBar, title),
│   │                        BossBarOptions, TitleOptions, text(language, fallback), covers, permits, with...
│   ├── AnnouncementDisplay  CHAT, ACTION_BAR, BOSS_BAR, TITLE
│   ├── AnnouncementResult   Record (status SENT, NO_RECEIVERS, CANCELLED, UNKNOWN; receivers)
│   ├── AnnouncementTrigger  ROTATION, COMMAND, API
│   ├── AnnouncementSendEvent  cancellable, receivers and placeholders can be changed, proxy only
│   ├── AnnouncementSentEvent, AnnouncementVisibilityChangedEvent
│   └── AnnouncementApi      holder behind Prismarin.announcements()
├── brand
│   └── Branding             Record (name, primaryColor, accentColor, prefix, successPrefix, errorPrefix), DEFAULT,
│                            gradient(), title()
├── economy
│   ├── Currency             Record (id), COINS and GEMS by default, of(id), messageKey()
│   ├── EconomyResult        Record (success, newBalance, failureReason), UNKNOWN_CURRENCY, SYSTEM_DISABLED
│   ├── EconomyService       enabled(), currencies(), primaryCurrency(), currency(id), atomic balance/deposit/withdraw/set
│   └── BalanceChangedEvent  after every successful transaction (DEPOSIT, WITHDRAW, SET)
├── event
│   ├── EventBus             subscribe(type, handler) -> Subscription, publish(event)
│   ├── PrismarinEvent       marker
│   ├── Cancellable          isCancelled(), setCancelled(cancelled) for cancellable events
│   └── Subscription         unsubscribe()
├── level
│   ├── LevelService         progress, find, addXp, setLevel, addLevels, requirement; REASON_PLUGIN, REASON_COMMAND
│   ├── LevelProgress        Record (level, xp, required), remaining(), fraction(), requirement(level), MAX_LEVEL
│   ├── LevelChange          Record (player, before, after, xpAdded, reason), levelChanged(), levelledUp()
│   ├── LevelChangedEvent    level went up or down (any cause)
│   ├── XpGainedEvent        XP was added (before, after, reason)
│   └── LevelApi             holder behind Prismarin.levels()
├── home
│   ├── HomeService          homes, home, set, delete, limit, teleport; PERMISSION_USE, PERMISSION_OTHERS,
│   │                        PERMISSION_BYPASS_RULES, LIMIT_PREFIX, PERMISSION_UNLIMITED
│   ├── Home                 Record (name, location, icon), normalize, validName, named, with...; DEFAULT_NAME
│   ├── HomeSetResult        CREATED, REPLACED, LIMIT_REACHED, CANCELLED
│   ├── HomeSetEvent         cancellable, main thread, before a home is created or changed
│   ├── HomeDeletedEvent     main thread, after a home was deleted
│   └── HomeApi              holder behind Prismarin.homes()
├── warp
│   ├── WarpService          warps, warp, set, delete, teleport; PERMISSION_USE, PERMISSION_MANAGE,
│   │                        PERMISSION_BYPASS_RULES
│   ├── Warp                 Record (name, displayName, description, location, icon, category, permission,
│   │                        cost, rules, createdBy, updatedBy), normalize, validName, reserved, with...
│   ├── WarpCost             Record (amount, currency), the own price of a warp
│   ├── WarpRules            Record (mode, places), the own rules of a warp; with, without, withMode, cleared
│   ├── WarpSetResult        CREATED, REPLACED, CANCELLED
│   ├── WarpSetEvent         cancellable, main thread, before a warp is created or changed
│   ├── WarpDeletedEvent     main thread, after a warp was deleted
│   └── WarpApi              holder behind Prismarin.warps()
├── locale
│   └── LocaleService        render(key, locale, resolvers), raw(key, locale), format(text, resolvers)
├── mention
│   ├── MentionService       enabled(uuid), setEnabled(uuid, enabled), toggle(uuid), PERMISSION_EVERYONE
│   ├── MentionEvent         cancellable, once per mentioned player before the effects; everyone, hidden, ping
│   └── MentionApi           holder behind Prismarin.mentions()
├── messaging
│   ├── MessageBus           publish/subscribe/close/serverId, claim (once per key across servers), JSON payloads
│   └── NetworkMessage       record envelope
├── moderation
│   ├── ModerationApi        holders behind reports(), punishmentTemplates(), chatFilter(), alts()
│   ├── ChatFilterService    check(text), filter(ChatMessage), rules(), registerRule, unregisterRule
│   ├── ChatFilterRule       id(), check(ChatMessage) -> Optional<ChatFilterMatch>, ID pattern
│   ├── ChatMessage          sender, senderName, channel (PUBLIC, PRIVATE, PARTY, TEXT or own), text
│   ├── ChatFilterMatch      rule, action, detail, text; block, warn, log, replace, as(action)
│   ├── ChatFilterAction     BLOCK, REPLACE, WARN, LOG
│   ├── ChatFilterResult     original, text, blocked, matches; clean, changed, warned, blocking, rules
│   ├── ChatFilteredEvent    cancellable, on the server that filtered the message
│   ├── ChatFilterEscalatedEvent  proxy, a rule reached its escalation threshold
│   ├── AltService           alts(uuid), bannedAlts(uuid), related(first, second)
│   ├── AltAccount           uuid, name, firstSeen, lastSeen, sharedAddresses, banned, muted
│   ├── BannedAltJoinEvent   proxy, an account sharing an address with a banned one joined
│   └── Punishment, Report and template types (see core-velocity.md)
├── nick
│   ├── NickService          isNicked, shownNick, realName, nick, nickRandom, unnick, autoNick, round markers
│   ├── NickApi              holder behind Prismarin.nicks()
│   ├── NickResult           status and name
│   └── NickChangedEvent
├── player
│   ├── PlayerService        players(): online, find, findAll, findByRealName, locale, displayName, rank, canSee,
│   │                        resolve, resolveOnline, suggestions, attributes, party/friend links
│   ├── NetworkPlayer        snapshot: real name, nick, locale, server, world, online, vanished, rank, realRank, level
│   ├── RankDisplay          label, prefix, suffix, nameColor, chatColor, weight, NONE
│   ├── RankSource, RankSources  rank sources of other plugins with a priority, behind players().ranks()
│   ├── ViewerRules          pure nick and vanish rules for names, ranks, resolution and suggestions
│   ├── PlayerAttribute      extension point for per player data of other plugins
│   ├── PlayerAttributes     registry: register -> Subscription, value(s), profileLine(s)
│   ├── PlayerApi            holder behind Prismarin.players()
│   ├── ServerChangedEvent   player switched or joined a server
│   └── LocaleChangedEvent   chosen language changed
├── playtime
│   ├── PlaytimeService      playtime, cached, rank, session, afk, markActive, group, groupKey, milestones,
│   │                        reachedMilestones, afkAfter, requiredKinds, countedKinds, breakReminders,
│   │                        kickAfter, kickOptions (with setters); GAME, TOTAL, AFK, SETTING_BREAKS, SETTING_KICK
│   ├── ActivityKind         KEYS, LOOK, CHAT, COMMANDS, CLICKS
│   ├── Playtime             Record (player, total, weekly, monthly, afk, today, todayAfk, groups), group(id),
│   │                        topGroups(n), none()
│   ├── PlaytimeSession      Record (player, startedAt, playedSeconds, afkSeconds, afk, lastActivity,
│   │                        streakStartedAt), streakSeconds(now)
│   ├── PlaytimeMilestone    Record (hours, reward), seconds(), reachedBy(seconds)
│   ├── AfkChangedEvent      player became AFK or is active again
│   ├── PlaytimeMilestoneEvent  cancellable, before the reward is paid, reward(...) replaces it
│   ├── PlaytimeBreakEvent   cancellable, before a break reminder, message(...) replaces it
│   ├── PlaytimeKickEvent    cancellable, before the auto-kick, moment LIMIT or REJOIN
│   └── PlaytimeApi          holder behind Prismarin.playtime()
├── profile
│   ├── PlayerProfile        uuid, name, firstJoin, lastSeen, locale, balances per Currency, level, xp, settings,
│   │                        progress(), addXp(amount, reason), setLevel(level, reason), setProgress(...)
│   ├── ProfileService       load/getCached/find/lookup/save/unload/modify
│   ├── ProfileLoadedEvent   after loading (created = first join)
│   ├── ProfileUnloadedEvent after saving and unloading
│   └── ProfileSettingChangedEvent  setting changed by another server (key, value, empty removes), lands in the
│                            cached profile
├── queue
│   ├── QueueService         join, leave, positions, position, size, queues, queue, pause, resume, clear, sendNext,
│   │                        joinable(server, joinable), closedServers
│   ├── QueueTarget          Record (kind GROUP/SERVER, name), group(name), server(name), parse("group:x"), id()
│   ├── QueueResult          Record (status, server, position), sent(), waiting()
│   ├── QueueStatus          SENT, QUEUED, ALREADY_QUEUED, ALREADY_THERE, NOT_LEADER, UNKNOWN_TARGET, NO_SERVER,
│   │                        OFFLINE, CANCELLED, DISABLED, FAILED, MAINTENANCE
│   ├── QueuePosition        Record (target, owner, party, position, size, players, priority, paused, joinedAt, online)
│   ├── QueueInfo, QueueEntry  overview of a queue and one entry in it
│   ├── QueueJoinedEvent, QueueLeftEvent (Reason), QueueSentEvent, QueuePausedEvent
│   ├── QueueJoinEvent, QueueSendEvent  cancellable, proxy only
│   └── QueueApi             holder behind Prismarin.queue(), BYPASS_PERMISSION
├── server
│   ├── NetworkServer        Record (name, displayName, host, port, group, properties), GROUP_LOBBY, GROUP_DEFAULT
│   ├── ServerGroup          Record (name, displayName, properties)
│   ├── ServerDirectory      servers(), byName(name), byGroup(group), groups(), group(name)
│   ├── ServerStatus         online, players, maxPlayers, latencyMillis, version, prismarin, tps, mspt, RAM, uptime
│   ├── ServerStatusService  statuses(), status(name), refresh()
│   ├── GameState, GameStateService  game state of this server, state(state[, text]), reset()
│   └── NetworkConnector     connect(player, server), pick(group), connectToGroup(player, group)
├── reward
│   ├── RewardApi            holder of DailyRewardService and VoteService, handlers()
│   ├── Reward               Record (currencies, xp, levels, commands, messages, custom), EMPTY, plus(), factories
│   ├── RewardContext        Record (source daily/vote/playtime, player, name, streak, detail)
│   ├── RewardHandler, RewardHandlers  own rewards by id, global()
│   ├── DailyRewardService   status, cached, claim, reward(streak), cycle
│   ├── DailyStatus, DailyClaim (Result CLAIMED/ALREADY_CLAIMED)
│   ├── DailyRewardClaimedEvent, DailyStreakBrokenEvent
│   ├── VoteService          sites, vote(name|uuid, service), stats, pending, claim
│   ├── Vote, VoteSite, VoteStats
│   └── VoteReceivedEvent, VoteRewardGivenEvent
├── social
│   ├── SocialApi            holder behind Prismarin.friends(), parties() and clans()
│   ├── FriendService        areFriends, friends, friendIds, sendRequest, remove; FriendInfo
│   ├── PartyService         partyOf, party, lookup, together, roleOf, invite, join, leave, kick, promote, demote,
│   │                        transfer, disband, warp, changeSettings
│   ├── Party, PartyMember, PartyRole, PartySettings, PartyAccess, PartyAction, PartyRules
│   ├── ClanService          lookups, actions as a player and management without role checks (see docs/api.md)
│   ├── Clan, ClanMember, ClanRole, ClanRights, ClanRules, ClanAction, ClanAccess, ClanPage, ClanResult, ClanData
│   ├── SocialResult         result of every action, success(), id(), byId(id)
│   ├── friend, party and clan events after the change
│   └── ClanCreateEvent, ClanJoinEvent, ClanDisbandEvent, ClanChatEvent  cancellable, on the proxy
├── spawn
│   ├── SpawnService         spawn(server, world), set, clear, teleport; PERMISSION_USE, PERMISSION_SET
│   ├── SpawnSetEvent        Record (spawn), main thread, after a spawn was set
│   ├── SpawnClearedEvent    Record (server, world), main thread, after a spawn was removed
│   └── SpawnApi             holder behind Prismarin.spawn()
├── staff
│   ├── StaffModeService     active, enter, leave, toggle, nickIncluded, vanishIncluded
│   ├── StaffModeChangedEvent
│   └── StaffModeApi         holder behind Prismarin.staffMode()
├── stats
│   ├── StatsApi             holder behind Prismarin.stats()
│   ├── StatsService         increment, set, record, stats, cached, top, cachedTop, rank, cachedRank, periods,
│   │                        periodId, definition(s), define, format, game(id), games(), defineGame,
│   │                        registerSource, source(game)
│   ├── StatKeys             [a-z0-9][a-z0-9.-]{0,63}, game(key), humanize(key), gameId, gameName, inGame
│   ├── StatPeriod, StatOrder, StatFormat (number, plain, duration, millis, decimal, guess(key))
│   ├── StatDefinition       Record (key, name, format, order, inStats, inProfile)
│   ├── StatGame             Record (id, name, icon, color, order, featured), of, withName, withIcon, ...
│   ├── StatSource           pull source: game, values(player[, period]), periods, topLists, top, of(game, fn)
│   ├── PlayerStats, StatChange, Leaderboard, LeaderboardEntry
│   └── StatChangedEvent, StatRecordEvent
├── storage
│   ├── DataStorage          namespace(name) -> DataNamespace
│   ├── DataNamespace        collection(name) raw, collection(name, type[, Gson]) typed
│   ├── DataCollection       save, find, delete, list, findBy, ids, exists (all asynchronous)
│   ├── TypedCollection      Gson mapping on top of a DataCollection
│   ├── StorageNames         rules for namespaces, collections and ids
│   └── StorageApi           holder behind Prismarin.storage()
├── teleport
│   ├── NetworkLocation      Record (server, world, x, y, z, yaw, pitch), onServer, blockX/Y/Z, withPosition
│   ├── TeleportKind         HOME, WARP, SPAWN; id(), byId
│   ├── TeleportStartEvent   cancellable, main thread of the source server, before rules, cost and warmup
│   └── TeleportedEvent      Record (player, kind, name, location, switchedServer), main thread of the target
└── vanish
    ├── VanishService        vanished, vanishedPlayers, level, canSee, vanish, reveal, toggle
    ├── VanishChangedEvent   Record (player, vanished, level, cause COMMAND/STAFF_MODE/JOIN/PLUGIN)
    └── VanishApi            holder behind Prismarin.vanish()
```

## Switched off systems

When `economy` is off, `economy()` returns a stand-in: `enabled()` is `false`, `currencies()` is empty, `primaryCurrency()` throws `IllegalStateException` and every transaction fails with `SYSTEM_DISABLED`. Plugins check `systemEnabled(PrismarinSystems.ECONOMY)` first.

## Events

Events run synchronously on the thread that fires them; for profiles and the economy that is an I/O thread. Switch to the main thread before touching Bukkit or Velocity. A handler that throws does not stop the others. Events belong to the server where the change happened; PRISMARIN relays some proxy events (reports, clans, parties, the queue, votes, JoinMe, profile settings) to the game servers, see the table under Events in [`docs/api.md`](../api.md#events-3).

## Levels and XP

`PrismarinProvider.get().levels()` returns an `Optional<LevelService>`. It is empty while `systems.levels` is `false` in `config.yml`, so a game plugin rewards XP in one line and does nothing on networks without levels:

```java
Prismarin prismarin = PrismarinProvider.get();
prismarin.levels().ifPresent(levels -> levels.addXp(player.getUniqueId(), 50, "bedwars-win"));

prismarin.levels().ifPresent(levels -> levels.addXp(winner, 250, "bedwars-win").thenAccept(change -> {
    if (change.levelledUp()) {
        Bukkit.getScheduler().runTask(plugin, () -> celebrate(winner, change.after().level()));
    }
}));

LevelProgress progress = prismarin.levels().flatMap(levels -> levels.progress(uuid)).orElse(LevelProgress.of(0, 0));
long missing = progress.remaining();
double bar = progress.fraction();
long nextStep = prismarin.levels().map(levels -> levels.requirement(progress.level())).orElse(0L);
```

| Method | Meaning |
| --- | --- |
| `progress(uuid)` | level, XP and requirement of a player whose profile is loaded on this server, synchronous |
| `find(uuid)` | the same for any stored player, as a future |
| `addXp(uuid, amount, reason)` | adds XP and levels up as often as the XP allows. Negative amounts fail with `IllegalArgumentException` |
| `setLevel(uuid, level, reason)` | sets the level and resets the XP to 0, like `/level <player> set` |
| `addLevels(uuid, levels, reason)` | adds or (negative) removes whole levels and keeps the XP |
| `requirement(level)` | XP needed from `level` to the next one: `500 + level * 250` |

Writes go through `ProfileService.modify`, so they work for offline players too and complete off the main thread with a `LevelChange` (progress before and after). Levels stay between 0 and `LevelProgress.MAX_LEVEL`. The reason is free text for statistics (`bedwars-win`, `quest`), blank means `plugin`, the `/level` command uses `command`.

Events on the `EventBus`, published on the thread that changed the profile (usually an I/O thread):

| Event | When |
| --- | --- |
| `XpGainedEvent(player, amount, reason, before, after)` | XP was added, `levelledUp()` tells whether a level was reached |
| `LevelChangedEvent(player, previousLevel, level, reason)` | the level changed for any reason, after the XP event of the same change |

They fire for every change of a profile handed out by the profile service: the `LevelService`, the `/level` command and direct calls of `PlayerProfile.addXp`, `setLevel` or `setProgress` on a cached or modified profile. `setXp` alone fires nothing. The level service exists on Paper and on the proxy.

```java
prismarin.events().subscribe(LevelChangedEvent.class, event -> {
    if (event.levelledUp()) {
        Bukkit.getScheduler().runTask(plugin, () -> rewards.give(event.player(), event.level()));
    }
});
```

## Vanish and staff mode

Both are platform neutral interfaces with the Paper implementation of `PrismarinCore`; on the proxy `vanish()` and `staffMode()` are empty. Details and examples are in the Paper section of `core-paper.md`.

- `PrismarinProvider.get().vanish()`: `Optional<VanishService>`, empty when the `vanish` module is off.
- `PrismarinProvider.get().staffMode()`: `Optional<StaffModeService>`, empty when the staff mode is off.
- `VanishChangedEvent` and `StaffModeChangedEvent` fire on the main thread.

## Tests

`StatModelTest`, `StatGameTest` (fallback names, game metadata, guessed formats, lambda sources), `PlayerProfileTest`, `CurrencyTest`, `BrandingTest`, `ViewerRulesTest`, `NetworkPlayerTest`, `PlayerAttributesTest`, `PlayerProfileProgressTest` (progress listener rules), `LevelProgressTest`, `VanishApiTest` (holders, toggle defaults, event level), `StorageNamesTest`, `TypedCollectionTest`, `NoticeTextTest`, `AdminModelTest`, `QueueTargetTest` (targets, ids, results), `PlaytimeModelTest` (group order, milestones, events, holder), `AnnouncementModelTest` (normalising, text fallback, targets, negated permissions, options, events, toggle), `ProfileSettingChangedEventTest`, `MentionApiTest`, `ChatFilterModelTest`, `PunishmentTest`, `ReportModelTest`, `RewardModelTest`, `RankSourcesTest`, `ClanRulesTest`, `PartyRulesTest`, `HomeModelTest` (home names, locations, home and teleport events, holder), `WarpModelTest` (warp names, reserved names, prices, rules, events, holder), `SpawnModelTest` (spawn events, holder, permissions).

## Homes and teleports

`net.prismarin.api.home`: `HomeService` (behind `Prismarin.homes()`, holder `HomeApi`, only on Paper while `modules.homes` is on), `Home`, `HomeSetResult` and the events `HomeSetEvent` (cancellable) and `HomeDeletedEvent`, both on the main thread. `net.prismarin.api.teleport`: `NetworkLocation`, `TeleportKind` and the events `TeleportStartEvent` (cancellable) and `TeleportedEvent`, shared by homes, warps and spawn. Usage in [`docs/api.md`](../api.md#homes-and-teleports). Tests: `HomeModelTest`.

## Warps

`net.prismarin.api.warp`: `WarpService` (behind `Prismarin.warps()`, holder `WarpApi`, only on Paper while `modules.warps` is on), `Warp` with `WarpCost` and `WarpRules`, `WarpSetResult` and the events `WarpSetEvent` (cancellable) and `WarpDeletedEvent`, both on the main thread. Warps are shared by the whole network, teleports to them use `TeleportKind.WARP`. Usage in [`docs/api.md`](../api.md#warps). Tests: `WarpModelTest`.

## Spawn

`net.prismarin.api.spawn`: `SpawnService` (behind `Prismarin.spawn()`, holder `SpawnApi`, only on Paper while `modules.spawn` is on) with `spawn(server, world)`, `set`, `clear` and `teleport`, and the events `SpawnSetEvent` and `SpawnClearedEvent`, both on the main thread after the change. A spawn is a `NetworkLocation`, one per server and world. Usage in [`docs/api.md`](../api.md#spawn). Tests: `SpawnModelTest`.

## JoinMe and skin faces

`net.prismarin.api.joinme`: `JoinMeService` (behind `Prismarin.joinMe()`, holder `JoinMeApi`), `JoinMe`, `JoinMeSpot`, `JoinMeAudience`, `JoinMeRequest`, `JoinMeResult`, `JoinMeHandler`, `JoinMeScope` (`server`, `groups`, `worlds`, `when`), `JoinMeArrival`, `JoinMeOutcome` and the events `JoinMeCreateEvent`, `JoinMeCreatedEvent`, `JoinMeJoinEvent`, `JoinMeArrivedEvent`, `JoinMeExpiredEvent`, `JoinMePreviewEvent` (placeholders and face rows of a `/joinme preview`, never cancellable). `JoinMeService.preview(uuid)` and `preview(JoinMeRequest)` send the broadcast only to the creator. `net.prismarin.api.skin`: `SkinFaces` (behind `Prismarin.skinFaces()`, holder `SkinFaceApi`) and `ChatFace`. Usage in [`docs/api.md`](../api.md#joinme). Tests: `JoinMeModelTest`, `ChatFaceTest`.

## Announcements

`net.prismarin.api.announcement`: `AnnouncementService` (behind `Prismarin.announcements()`, holder `AnnouncementApi`, only on the proxy), `Announcement` with `BossBarOptions` and `TitleOptions`, `AnnouncementDisplay`, `AnnouncementResult`, `AnnouncementTrigger` and the events `AnnouncementSendEvent` (cancellable, receivers and extra placeholders), `AnnouncementSentEvent`, `AnnouncementVisibilityChangedEvent`. `net.prismarin.api.profile.ProfileSettingChangedEvent` carries a profile setting the proxy changed to the server the player is on. Usage in [`docs/api.md`](../api.md#announcements). Tests: `AnnouncementModelTest`, `ProfileSettingChangedEventTest`.

## Cosmetics

`net.prismarin.api.cosmetics`: `CosmeticService` (behind `Prismarin.cosmetics()`, holder `CosmeticApi`), `Cosmetic`, `CosmeticSlot` (`TRAIL`, `AURA`, `HAT`, `PROJECTILE_TRAIL`, `KILL_EFFECT`, `WIN_EFFECT`, `TAG` or own ids), `CosmeticLook` with `CosmeticParticles`, `CosmeticHat` and `CosmeticTag` (the text of a tag), `CosmeticService#tag(player, viewer)` for the tag a viewer sees, `CosmeticPrice`, `CosmeticRarity`, `CosmeticRenderer`, `CosmeticFrame`, `CosmeticPoint`, `CosmeticSpot`, `CosmeticViewFilter`, `PlayerCosmetics`, `OwnedCosmetic`, `CosmeticSource`, `CosmeticResult`, the effect kinds `CosmeticEffectKind` and `CosmeticEffectFrame` (`CosmeticParticles` carries `kind`, `duration` and `variant`), `CosmeticApi.effectEntity(uuid)` and the events `CosmeticPurchaseEvent`, `CosmeticEquipEvent`, `CosmeticEffectEvent` (all cancellable, the last with its `Trigger`), `CosmeticUnlockedEvent`, `CosmeticUnequippedEvent`. Usage in [`docs/api.md`](../api.md#cosmetics). Tests: `CosmeticModelTest`.
