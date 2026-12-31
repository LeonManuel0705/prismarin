# Module `:shared`

## Requirements

- Implements every `:api` contract without platform coupling, so it runs the same on Paper and Velocity.
- Four storage modes behind the same interfaces (`ProfileRepository`, `DocumentStore`): local JSON files and SQLite (standalone), MongoDB and MySQL/MariaDB (network).
- Two message bus variants: in process (LOCAL) and Redis pub/sub (cross server).
- A locale service with a fallback chain and a component cache; configuration loading through Configurate.
- Economy transactions are atomic, also under parallel access.

## Architecture

`java-library` module; exports `:api`, Configurate, Lettuce, the MongoDB driver, HikariCP, MariaDB Connector/J and sqlite-jdbc as `api` dependencies, Gson and Adventure stay `compileOnly` (both platforms ship them). Factories at the branching points: `MessageBusFactory` decides by `CoreConfig.redisEnabled()`, `ProfileStorage.create` picks the storage (`LOCAL`/`MONGO`/`MYSQL`/`SQLITE`). Every service takes its dependencies through the constructor and gets its executor passed in, on the platforms the virtual thread executor of the core.

## Class structure

```
net.prismarin.shared
├── config
│   ├── ConfigLoader             loads config.yml, writes the defaults on first start
│   ├── CoreConfig               record + enum StorageMode LOCAL/MONGO/MYSQL/SQLITE
│   ├── SqlSettings              record for storage.mysql.* and storage.sqlite.file
│   ├── PlatformSettings         metrics.enabled and update-check.* from config.yml
│   ├── LastWorking              the copy of a settings file from the last start, used while the file is broken
│   ├── YamlProblem              says what is wrong with a YAML file: the line and the usual mistakes
│   ├── YamlFiles                writes every YAML file: keeps the comments of the owner, atomic move
│   ├── YamlNotes                carries comments and blank lines from the old text over to the new one
│   ├── YamlOutline, YamlNode    the tree of keys and list items with the comments above them and at the end of a section
│   ├── YamlValue                where a value ends and its comment starts
│   ├── YamlComments             writes comments and a header into YAML files, replaces outdated blocks
│   └── ConfigComments           comments of config.yml that Paper and the proxy share
├── economy
│   ├── EconomyServiceImpl       delegates atomically to ProfileRepository.incrementCurrency
│   ├── UnclearBookingEvent      the storage failed during a booking, it may have booked or not
│   └── DisabledEconomyService   stand-in while systems.economy is false
├── event
│   └── SimpleEventBus           EventBus, handlers run on the publishing thread, failures are logged
├── level
│   └── ProfileLevelService      LevelService on top of ProfileService.modify, levels between 0 and MAX_LEVEL
├── locale
│   ├── YamlLocaleService        seeds messages_de/en.yml, flattens YAML to dotted keys,
│   │                            fallback chain language -> locale.default -> en -> key, component cache,
│   │                            an optional text filter over every text found
│   └── BrandingTags             %brand%, %brand_prefix%, %success_prefix%, %error_prefix%, <brand_primary>,
│                                <brand_accent> as TagResolver and TextFormatter
├── admin
│   ├── AuditLog                 collection "audit", record (fire and forget) and store (future)
│   ├── LocalAuditService        AuditService on top of AuditLog, checks action, actor and lengths
│   ├── ReportService, Report    collection "reports" on the proxy: filing, bundling, claims, closing, feedback
│   └── ReloadRegistry           ReloadService, parts one after another, failures per part in the ReloadResult
├── maintenance
│   ├── StopJob, StopJobs        stop commands for one game server: collection "maintenance-jobs", taken once,
│   │                            checked against the maintenance state
│   ├── StopWire                 the same over the bus channel prismarin:maintenance-stop without shared storage
│   └── MaintenanceNodes         the permissions that open a maintenance, per kind, server and group
├── messaging
│   ├── LocalMessageBus          in process pub/sub (CopyOnWriteArrayList per channel)
│   ├── MessageBusFactory        create(CoreConfig) -> Redis or local
│   ├── RedisMessageBus          Lettuce pub/sub, Gson envelope, separate pub and sub connections, connected(),
│   │                            send() for callers who need to know whether Redis has the message
│   └── RedisSilence             closes a connection that hears nothing, Lettuce then opens a new one
├── network                    calls from game servers to the proxy (see below)
│   ├── NetworkCalls             wire format network-request/-answer, actions, 30 000 byte limit, within(...)
│   ├── ApiJson                  Gson for API records (Duration as milliseconds), field readers with clear errors
│   ├── ProxyLink                call(action, body, avoid), callAs(player, ...) for calls about a player;
│   │                            orNoRoute(...) as fallback, noRoute(...) and carrierLeft(...) for errors
│   ├── Route                    picks the carrier: another player, then Redis, then the avoided player
│   ├── PendingCalls             open calls per route, time limit, cancelled when the carrier leaves
│   ├── RemoteDispatcher         proxy side: action -> API service -> answer, NoticeSink with the origin server
│   ├── RemoteAudit, RemoteMaintenance, RemoteNotifications, RemoteReports, RemoteTemplates, RemoteAlts,
│   │   RemoteVotes              backend side of the API services over a ProxyLink
│   ├── ClanCalls, QueueCalls, JoinMeCalls  clans, the queue and JoinMe over the same calls
│   ├── ModerationCatalog        cache of reasons, templates and the claim time; sends own entries again
│   ├── NetworkEvents            proxy events (reports, votes, queue, clans, JoinMe, profile settings) as
│   │                            network-event to the game servers
│   ├── MaintenanceWire          maintenance events and the view for the game servers, over Redis or as network-event
│   ├── MaintenanceMirror        game server side: publishes each event once, keeps the current view
│   ├── MaintenanceView, MaintenancePlans  what a proxy sends about its state, the body of maintenance-plan
│   └── NoRouteException, CarrierLeftException, RemoteCallException
├── platform
│   ├── StartWait                waits up to 60 s for MySQL/MariaDB and Redis when the first connection of a start
│   │                            fails, a wrong password or an unknown database still ends the start at once
│   ├── StartFailure             a reason not to start that the owner can remove, logged as one line
│   ├── CoreServices             builds storage, event bus, locale, profiles, economy, message bus, punishments,
│   │                            reports, audit and DataStorage for Paper and the proxy
│   └── SimplePrismarin          record behind PrismarinProvider
├── player
│   ├── PlayerSnapshots          NetworkPlayer from live data, profile and stored presence
│   └── PlayerWire               player-query, player-answer and player-state between proxy and game servers
├── profile
│   ├── ProfileServiceImpl       ConcurrentHashMap cache, load/save/unload/modify on virtual threads
│   ├── BalanceRefresh           reads the balance again 1, 5 and 20 seconds after an unclear booking
│   └── PlayerNames              collection "names": lowercase name -> UUID for lookup(name)
├── queue
│   ├── QueueCodec, QueueEvents  JSON of the queue and its network events (see below)
│   └── QueuedTeleports          collection "pending-teleports": removes a pending teleport through a left queue, keeps it valid for a retry
├── server
│   └── YamlServerDirectory      servers.yml with servers, groups and properties
├── social
│   ├── ClanCodec, PartyCodec    JSON of clans, parties, rights and the tag format
│   ├── ClanChanges, PartyChanges  events from comparing two states
│   ├── ClanEvents               clan events as network-event to the game servers
│   ├── ClanColors, ClanTagFormat  colour names and the format of the clan tag
│   └── FriendDocuments          collections "friends" and "presence"
├── status
│   ├── NetworkStatusService     ServerStatusService from ping and heartbeat (channel prismarin:heartbeat)
│   ├── MinecraftPinger, GameStateParser  server list ping and the game state from the MOTD
│   ├── SelectingConnector, QueueingConnector, ServerSelector, LobbySelector  picking a server and connecting
│   └── SimpleGameStateService, Heartbeat
├── text
│   ├── TextFormatter            MiniMessage with %name% placeholders, & codes and PlaceholderExpander
│   ├── LegacyColors             & and § codes, &#RRGGBB and &x hex to MiniMessage, strip for § codes in plain text
│   ├── LoreWrap                 breaks a component into lines of a menu, keeps the styles
│   ├── DurationText             a duration in at most two units, with the unit names of a message file, and how it is rounded
│   ├── PrefixStyle              last colour of a prefix, a prefix without the separator at its end
│   ├── Numbers                  numbers with digit grouping in the player's language
│   └── TimeAgo                  time spans for "X ago" and "X left"
├── update
│   └── UpdateChecker, Versions  UpdateService over the GitHub releases, version comparison
└── storage
    ├── ProfileStorage           picks repository + DocumentStore by storage.mode, closes client/pool
    ├── ProfileRepository        find / ids / save / incrementCurrency(uuid, currency, delta, allowNegative) /
    │                            setCurrency
    ├── JsonFileProfileRepository  profiles/<uuid>.json, 64 lock stripes, atomic move of a temp file, a broken file is set aside
    ├── SafeFiles                a copy of every JSON file that survives a power cut, written in the background
    ├── MongoProfileRepository     collection "profiles", findOneAndUpdate with a $gte filter against negative balances
    ├── SqlProfileRepository       tables prismarin_profiles + prismarin_balances, row lock per player
    ├── DocumentStore            save / find / findAll / entries / findBy(field, value) / delete / deleteIf /
    │                            update / collections
    ├── PluginDataStorage        the DataStorage of the API: namespaces of other plugins on the DocumentStore
    ├── PluginCollections        physical name ext_<namespace>_<collection>, owned(), in(store)
    ├── JsonFileDocumentStore      documents/<collection>/<hex(id)>.json; ids over 100 bytes as h<sha256>.json,
    │                              with the id next to it in h<sha256>.id
    ├── MongoDocumentStore         collection "documents_<collection>", raw text in body, fields as k/v pairs
    ├── SqlDocumentStore           table prismarin_documents, findBy filters in Java after a LIKE prefilter
    ├── SqlDatabase                HikariCP pool, dialect, transactions that are retried on deadlocks
    ├── StorageMigration         copies profiles, balances and every collection into another store
    └── StorageException           unchecked wrapper around SQLException
```

## Storage

| `storage.mode` | Profiles | Documents | Shared between servers |
| --- | --- | --- | --- |
| `LOCAL` | `JsonFileProfileRepository` | `JsonFileDocumentStore` | no |
| `SQLITE` | `SqlProfileRepository` | `SqlDocumentStore` | no, one file per server |
| `MONGO` | `MongoProfileRepository` | `MongoDocumentStore` | yes |
| `MYSQL` (alias `MARIADB`) | `SqlProfileRepository` | `SqlDocumentStore` | yes |

All implementations keep the same semantics. The SQL classes and every `DocumentStore` run against the shared contract tests `ProfileRepositoryContract` and `DocumentStoreContract`; JSON and Mongo profiles keep their own tests with the same cases:

- `save` writes balances only when a profile is created; after that only `incrementCurrency` and `setCurrency` change balances.
- `incrementCurrency` is atomic in the database, refuses every underflow with `INSUFFICIENT_FUNDS` and the current balance when `allowNegative = false`, and saturates at `Long.MAX_VALUE` on overflow (JSON and SQL also at `Long.MIN_VALUE`).
- Without a profile `incrementCurrency` and `setCurrency` answer `PROFILE_NOT_LOADED` and create nothing.
- Collection names follow `[a-z0-9_-]{1,64}`, document ids have 1 to 128 characters and are exact and case sensitive. `findBy` compares a top level field whose primitive value, read as a string, equals the wanted value; `findAll` and `findBy` sort by the UTF-8 bytes of the id.

`update(collection, id, change)` is the atomic change of a document: `change` gets the stored text or `null` and returns the new text, or `null` for "write nothing"; the result is the text stored afterwards. JSON locks within the process, SQLite runs with `BEGIN IMMEDIATE`, MySQL/MariaDB lock the row with `SELECT ... FOR UPDATE` and create it with a plain `INSERT` (a key conflict when two servers create the document at the same moment is retried and then sees the new row), MongoDB replaces only while the text is still the one it read and otherwise tries again after a short random pause, up to 100 times. `change` can therefore run more than once and must not have side effects; whoever needs the result keeps the one from the last call. Stats, daily rewards and votes build on this, and `DocumentStoreContract` checks parallel counters and exactly one winner for parallel claims.

`deleteIf(collection, id, condition)` is the atomic removal: it deletes the document only when `condition` accepts the stored text and returns whether it did, with the same locks as `update` (MongoDB deletes only while the text is still the one it read and otherwise reads again, like `update`). `update` cannot delete, so whoever must not remove a document another server changed in the meantime uses this, for example a warp rename (the old name goes only while it is unchanged) or the proxy removing a pending teleport only while it still goes through the queue that was left. `DocumentStoreContract` checks that exactly one of several parallel `deleteIf` wins.

`collections()` names every collection with at least one document, sorted (JSON: the subfolders of `documents/`, SQL: `SELECT DISTINCT collection`, Mongo: collections with the prefix `documents_`). `StorageMigration` copies every collection `collections()` names, which includes the data of other plugins (`ext_`) from `Prismarin.storage()`.

### Storage for other plugins

`PluginDataStorage` keeps every collection of a plugin under `ext_<namespace>_<collection>`. Namespaces follow `[a-z0-9][a-z0-9-]{1,23}` without an underscore, collections `[a-z0-9][a-z0-9-]{0,31}`, and `prismarin` is reserved. Because no collection of PRISMARIN itself starts with `ext_` and a namespace cannot contain an underscore, no two plugins can end up with the same name. Every access runs on the executor of the core; invalid names and ids throw `IllegalArgumentException` right away.

SQL schema (created on start with `CREATE TABLE IF NOT EXISTS`):

| Table | Columns | Key |
| --- | --- | --- |
| `prismarin_profiles` | `uuid`, `name`, `first_join`, `last_seen` (epoch millis), `locale`, `level`, `xp`, `settings` (JSON text) | `uuid` |
| `prismarin_balances` | `uuid`, `currency`, `balance` (BIGINT) | `(uuid, currency)` |
| `prismarin_documents` | `collection`, `id` (UTF-8 bytes as VARBINARY/BLOB), `body` (raw text) | `(collection, id)` |

Dialects: MySQL/MariaDB use InnoDB with `utf8mb4`, `READ COMMITTED`, `SELECT ... FOR UPDATE` on the profile row as a lock per player and `INSERT ... ON DUPLICATE KEY UPDATE`. SQLite runs with a single pool connection, a WAL journal, `synchronous=NORMAL` and `BEGIN IMMEDIATE`, upserts go through `ON CONFLICT ... DO UPDATE`. Deadlocks (SQLState `40`) and key conflicts when two servers create a row at the same moment (`23`) get up to three attempts. For values made of `[A-Za-z0-9._:-]`, `findBy` fetches only matching candidates with `LIKE` and then filters exactly in Java; other values read the whole collection.

Drivers: MySQL and MariaDB both run through MariaDB Connector/J (`jdbc:mariadb://host:port/database`), which also talks to MySQL servers from 5.7 on; a `jdbc:mysql:` URL or `permitMysqlScheme` is not needed because the URL is built internally. Connector/J 4 checks TLS by default (`sslMode=verify-full`), which refuses the self signed certificate MySQL 8 comes with and every server without TLS, such as MariaDB before 11.4 out of the box. For a database on the same machine (`localhost`, `127.*`, `::1`) `MySqlOptions` therefore sets `sslMode=disable` and `allowPublicKeyRetrieval=true`, unless `storage.mysql.properties` holds a TLS option. Elsewhere the check stays on: against a MySQL server with a self signed certificate set `sslMode: trust`, against a server without TLS `sslMode: disable` (on MySQL 8 with `caching_sha2_password` also `allowPublicKeyRetrieval: true`). A connection refused for one of these reasons fails with a message that names the option (`MySqlOptionsTest`). A database that vanishes without closing its connections, after a power loss for example, is given up after 60 seconds without an answer (`socketTimeout`, for MongoDB `socketTimeoutMS` in the address) and 10 seconds without a connection (`connectTimeout`); both can be set in `storage.mysql.properties`. Errors of an unreachable database keep their reasons in the log but not the list of calls (`StorageException.outage`). The database itself has to exist, the plugin creates the tables.

## Calls from game servers to the proxy

The packages `network` and `admin` bring the API services that live on the proxy to the game servers: the audit log, maintenance, staff alerts, broadcasts, reports and punishment templates. A game server sends `network-request` (`id`, `action`, `body`) over `prismarin:moderation` with a player as carrier or, when nobody is online and Redis runs, over the bus channel `prismarin:network`. The proxy answers with `network-answer` (`id`, `ok`, `error` or `body`) through the same carrier, or over `prismarin:network-answer` with `to` set to the sender. A call about one player goes through `ProxyLink.callAs(player, ...)` and `Route.prefer`, so that player carries it himself while he is online on the server: the queue calls `queue-join`, `queue-leave` and `queue-positions`, the votes of a player (`vote-cast` by UUID, `vote-stats`, `vote-pending`), `clan-lookup` and `clan-act`, `report-file` (the reporter), the announcement choice and the JoinMe calls of the creator or the clicking player. Otherwise a player switching servers would take the call with him: the proxy answers through the carrier's current server, where nobody waits for it. When the carrier leaves before the answer, the call fails with `CarrierLeftException` (`ProxyLink.carrierLeft(error)`). `vote-claim` avoids the claimer: the proxy marks the votes claimed before it answers, so a claimer who switches servers or quits before the answer would fail the call with `CarrierLeftException` and lose those votes; another player or the bus carries it, and an answer over the bus goes to the server, not to a player. `report-file` avoids the reported player; like every avoided player he still carries the call when he is the only player online and Redis is off. On Paper only players who can carry a message take part at all (`PaperProxyLink`): Paper drops a plugin message to a player who does not listen on `prismarin:moderation` (the proxy registers the channel only after the join) or who is quitting (`Player.isConnected()` is already `false` in `PlayerQuitEvent`), so such a player leaves even his own calls to another player or the bus.

| Action | Body | Answer |
| --- | --- | --- |
| `audit-record`, `audit-latest` | `actor`, `action`, `target`, `details`, or `target`, `limit` | `{}`, or `entries`, `truncated` |
| `maintenance-state`, `maintenance-set` | `{}`, or `kind` (`network`, `server`, `group`), `name`, `active`, `actor` | `state`, or `changed` |
| `maintenance-list` | `{}` | `windows` (as in the view below), `truncated` |
| `maintenance-plan` | `change` (`schedule`, `extend`, `cancel`, `end`), `kind`, `name`, `actor`; for `schedule` also `operation` (UUID), `maintenance-kind`, `reason`, `start`, `end`, for `extend` `end`, both as epoch milliseconds | `changed` |
| `staff-alert`, `staff-chat`, `broadcast` | `alert` (`StaffAlert`), `chat` (`StaffChat`), `broadcast` (`Broadcast`) | `delivery` |
| `moderation-catalog` | `{}` | `reports`, `templates`, `reasons`, `claim-millis`, `template-list` |
| `report-file`, `report-open`, `report-find`, `report-claim`, `report-release`, `report-close` | `reporter`, `reporter-name`, `target`, `reason`, `id`, `staff`, `verdict` | `submission`, `reports`, `report` |
| `reason-register`, `reason-unregister`, `template-register`, `template-unregister` | `reason`, `template` or `id` | `{}` |
| `template-preview`, `template-punish` | `target`, `template`, `actor`, `note` | `preview`, or `punishment` |
| `alts-find` | `player` | `alts` (`AltAccount`s), `truncated` |
| `vote-sites`, `vote-cast`, `vote-stats`, `vote-pending`, `vote-claim` | `player`, `name`, `service`, `limit` | `sites`, `vote`, `stats`, `votes` (see [`core-velocity.md`](core-velocity.md#network-calls)) |
| `queue-join`, `queue-leave`, `queue-positions`, `queue-list`, `queue-manage` | `player`, `target`, `op` (`pause`, `resume`, `clear`, `send`, `joinable`, `closed`), `actor`, `server`, `joinable` | `status`, `server`, `position`, `left`, `positions`, `queues` or `queue`, `changed`, `count`, `player`, `servers` |
| `clan-lookup`, `clan-get`, `clan-find`, `clan-list`, `clan-act`, `clan-manage` | `player`, `clan`, `name`, `page`, `size`, `op`, `actor`, `target`, `tag`, `value` | `clan`, `clans`, `page`, `pages`, `total`, `truncated`, `result` |
| `joinme-check`, `joinme-create`, `joinme-preview`, `joinme-list`, `joinme-find`, `joinme-join`, `joinme-cancel` | `draft`, `viewer`, `id`, `player`, `creator` | `terms`, `result`, `joinmes`, `joinme`, `cancelled` (see [`core-velocity.md`](core-velocity.md#network-calls-and-channel)) |
| `announcement-choice`, `announcement-choose` | `player`, and `hidden` for a change | `allowed`, `hidden` (see [`core-velocity.md`](core-velocity.md#the-choice-from-a-backend)); `AnnouncementCalls` answers `allowed: false` for a choice it could not read |

Over the bus every proxy with Redis receives the request, every proxy that runs it answers, and the game server keeps the first answer. A call that only the proxy holding one player can run is therefore dispatched only there: `NetworkCalls.subject(request)` names that player, and a proxy he is not connected to drops the request without answering (`ProxyRemote`). `queue-leave` and `queue-positions` also run on a proxy he disconnected from while it keeps his place: a disconnected player keeps his place for `reconnect-grace-seconds` on the proxy he left, so a plugin that leaves the queue for him in `PlayerQuitEvent` reaches that place over the bus. A player who reconnects through another proxy keeps that old place there until `reconnect-grace-seconds` ends, and during that time a `queue-leave` or `queue-positions` can be answered by either proxy, because both run it. When he is on no proxy (and, for these two, no proxy keeps a place of his, for example with `reconnect-grace-seconds: 0`), the call runs into the time limit; a vote claim then leaves the votes in the ledger. These are the calls whose proxy needs the player connected to it or holds his queue place (every proxy keeps its own queues; a queue join, clan actions, JoinMes and the announcement choice answer `OFFLINE` or `UNAVAILABLE` on any other proxy) and the vote claim, which removes the votes it returns from the shared ledger, so several proxies would each remove a batch while the game server hands out only the first:

| Action | The player is read from |
| --- | --- |
| `queue-join`, `queue-leave`, `queue-positions`, `vote-claim`, `joinme-join`, `announcement-choice`, `announcement-choose` | `player` |
| `clan-act` | `actor` |
| `joinme-check`, `joinme-create`, `joinme-preview` | `draft.spot.creator` |

Calls that change shared data run on exactly one proxy (`NetworkCalls.once`): `audit-record`, `report-file`, `report-claim`, `report-release`, `report-close`, `template-punish`, `clan-manage`, `vote-cast` and `joinme-cancel`. Every proxy that gets one over the bus claims it with `MessageBus.claim` (Redis `SET NX` held for a minute, keyed by the sending server, the request id and the bus message id), and only the winner runs and answers it. When such a call names a player (`vote-cast`: `player`, `template-punish`: `target`, `joinme-cancel`: `creator`), the proxy he is connected to claims at once and every other proxy half a second later, so his own proxy runs it, and a vote for a player who is offline is still counted once. When Redis refuses or cannot take the claim while the bus itself still works (for example out of memory with `noeviction`, or a read only replica), every proxy logs it and falls back: the proxy the named player is connected to tries the claim once more after the other proxies had their turn (two handoffs, a second): when another proxy took the call meanwhile it stays with that one, and when the claim fails again this proxy runs the call without it, which runs it once as long as no other proxy could claim it (only a proxy whose Redis keeps failing while the others work can still run it a second time). `audit-record` runs on every proxy that got it, because an audit line twice is better than none. Every other call runs on no proxy and runs into the time limit: a vote, a punishment, a report, a clan change or a JoinMe cancel run twice would reward, punish, file or change twice, or answer the server with the error of the second run. `LocalMessageBus` wins every claim.

Every other action, and one of the scoped ones above whose player cannot be read, runs on every proxy as before. Staff alerts, staff chat, broadcasts, reason and template registrations and queue management stay on every proxy on purpose, because each proxy reaches its own players or keeps its own state. `maintenance-list` and `maintenance-state` are not answered over the bus by a proxy whose maintenance modules are both off, and without a shared storage neither are `maintenance-set` and `maintenance-plan`, so its refusal does not arrive before the answer of a proxy that has them on. When every proxy has them off the call runs into the time limit. `maintenance-set` and `maintenance-plan` run on every proxy only while each has its own storage; with `MYSQL` or `MONGO` they are claimed like the calls above, only by a proxy whose maintenance module is on (one without it waits two seconds and then answers with the refusal), and when the claim fails every such proxy makes the change, which is harmless because the second one finds nothing to do: a `schedule` carries the id of its maintenance, so a repeat finds itself and answers `changed: true` without a second event. `queue-list` shows the queues of the proxy that answers first (the queue is per proxy), `joinme-list` and `joinme-find` read the JoinMe registry that every proxy keeps in sync over the bus. A call through a player is unaffected, because only the proxy of its carrier gets it.

Every message stays below 30 000 bytes, longer lists are cut and carry `truncated`. Records are written with `ApiJson` and checked by their own constructors when they are read; errors go back as readable text and become a `RemoteCallException` for the caller. Without a way to the proxy the link throws `NoRouteException`: notifications then answer `Delivery.NO_ROUTE`, audit entries stay local.

The queue (`queue`): `QueueCalls` is the `QueueService` of the game servers and at the same time the dispatcher on the proxy, `QueueCodec` writes targets (`group:<name>`, `server:<name>`), positions, entries, overviews and results as JSON by hand, and `QueueEvents` carries `QueueJoinedEvent`, `QueueLeftEvent`, `QueueSentEvent` and `QueuePausedEvent` as `network-event` (through `NetworkEvents`). `QueueingConnector` (package `status`) wraps the `SelectingConnector`: `travel(player, target)` asks the queue and connects directly when there is no `QueueService` or the proxy refused the call with an error (`RemoteCallException`, above all "the queue is off on the proxy", which `QueueCalls.travel` turns into `DISABLED`). When the proxy cannot be reached or does not answer in time (`NoRouteException`, the time limit) the answer is `FAILED` and nothing else is tried. When the player left the server before the proxy answered, `travel` fails with the `CarrierLeftException` (the proxy may have sent him already; `QueueCalls.join` answers `FAILED` then); `connectToGroup` returns the server only when the player was sent right away. Before a direct connect it asks its `Door`, on the proxy the check for maintenance, which answers `MAINTENANCE`; `RemoteDispatcher` asks the same one for a `queue-join` while the queue is off. `SelectingConnector` leaves out servers under maintenance, and when a group has no other it names one of them, so the proxy decides who may join and tells the player why.

### Maintenance on the game servers

Every message is JSON with `type` `network-event`, `event` and the fields below, the same over the bus channel `prismarin:maintenance-news` and, without Redis, over `prismarin:moderation`. All times are milliseconds from the moment of sending, so the clocks of the servers do not matter.

| `event` | Direction | Fields |
| --- | --- | --- |
| `maintenance-phase` | proxy to server | `id` (of the change), `maintenance-id`, `phase` (`scheduled`, `started`, `extended`, `ended`, `cancelled`), `target` (`network`, `server:<name>`, `group:<name>`), `kind`, `reason`, `starts-in`, `ends-in` (missing without an end), `age`, `actor`, `automatic`, `block-only` |
| `maintenance-view` | proxy to server | `proxy`, `shared` (whether all proxies have one state), `revision`, `windows[]` (`id`, `target`, `kind`, `reason`, `actor`, `active`, `block-only`, `starts-in`, `ends-in`), `truncated` |
| `maintenance-query` | server to proxy, only over the bus | none, a server that starts asks for the view |
| `maintenance-look` | proxy to server | none, there may be stop commands for you in the storage |

A `maintenance-id` or `actor` that is missing counts as empty.

`MaintenanceMirror` passes a `MaintenancePhaseEvent` on once per `id` (it remembers 1000) and never from a view, so a join, a reload or a reconnect repeats nothing. `:core-paper` publishes it on the main thread. `current()` is the `MaintenanceOverview` of the last view. What is past its end is left out. Which view counts:

| Storage | Redis | `current()` |
| --- | --- | --- |
| shared (`MYSQL`, `MONGO`) | with or without | the view with the highest revision. Every proxy sends the whole state, also one with only one of the maintenance modules |
| each proxy its own (`LOCAL`, `SQLITE`) | yes | the views of all proxies together |
| each proxy its own (`LOCAL`, `SQLITE`) | no | the last view that arrived. Two proxies with different maintenances take turns, so use Redis or a shared storage with more than one proxy |

Views are told apart by the `server-id` of the proxy in its `config.yml`, so every proxy needs its own. The proxies repeat the view every 30 seconds, without Redis only to servers with players. With Redis one that stays away for two minutes is dropped, so a network whose proxies are gone does not show a maintenance forever. A game server of 1.1 decodes none of these events and ignores them.

`StopJobs` holds at most one job per server (`maintenance`, `server`, `commands`, `actor`, `expires`, `state` `pending`, `taken`, `done`, `refused` or `over`, `note`). `take` changes `pending` to `taken` in one `DocumentStore.update`, so a restart in between runs nothing twice, and of two that take at the same moment one gets it. `stands` reads `maintenance/state` and only agrees when that maintenance is active and carries the claim `stop:<server>`. Without a shared storage the same record travels over `prismarin:maintenance-stop`, the answer with the new `state` too; it expires after 30 seconds there, and a server that gets it later answers `refused`. What the commands are for is described in [`core-velocity.md`](core-velocity.md#stop-commands).

### Punishments between proxies

`moderation/PunishmentBus` is the channel `prismarin:punishments`. `CoreServices` creates it only with Redis and a shared storage (`MYSQL`, `MONGO`), on game servers and proxies, and hands it out as `punishmentBus()`. It turns `PunishmentIssuedEvent` and `PunishmentRevokedEvent` into the messages `issued` and `lifted`, which carry `punishment` (the id), `player` and `type`, plus `address: true` for an IP ban, never the address or its hash. Every message has the `origin` of its sender, who ignores it, and an answer has `to`. The proxies also send each other the questions `look` and `kick` with the answers `seen` and `kicked`, built like the network calls (`PendingCalls`, `NetworkCalls.answer`). `claim(id)` takes a kick or a warning for one proxy. What the proxy does with all this: [`core-velocity.md`](core-velocity.md#punishments-with-several-proxies).

## Events

None. `MessageBus` handlers are called on any thread (the Redis dispatch thread, or the publishing thread with LOCAL), so consumers switch to the main thread themselves.

## Commands

None.

## Permissions

None.

## Configuration

`ConfigLoader` reads `config.yml` (created with these defaults when it does not exist):

| Key | Default | Meaning |
| --- | --- | --- |
| `server-id` | `unknown` | unique id of the server, the source in `NetworkMessage.sourceServer` |
| `storage.mode` | `LOCAL` | `LOCAL` (JSON files), `SQLITE`, `MONGO` or `MYSQL` (alias `MARIADB`), not case sensitive |
| `storage.mongo.uri` | `mongodb://localhost:27017` | Mongo connection |
| `storage.mongo.database` | `prismarin` | Mongo database name |
| `storage.mysql.host` | `localhost` | MySQL/MariaDB host |
| `storage.mysql.port` | `3306` | MySQL/MariaDB port |
| `storage.mysql.database` | `prismarin` | database name, has to exist |
| `storage.mysql.username` | `prismarin` | user |
| `storage.mysql.password` | `""` | password, put it in quotes |
| `storage.mysql.pool-size` | `8` | maximum connections per server in the HikariCP pool |
| `storage.mysql.properties` | `{}` | extra driver options of Connector/J, for example `sslMode: trust` |
| `storage.sqlite.file` | `prismarin.db` | SQLite file, relative to the plugin folder or absolute |
| `redis.enabled` | `false` | `true` switches to `RedisMessageBus` |
| `redis.host` | `localhost` | Redis host |
| `redis.port` | `6379` | Redis port |
| `redis.password` | `""` | optional password |
| `locale.default` | `en` | locale of new profiles and console senders, and the fallback for missing keys, after it comes the bundled English |

Resources: `:shared` ships no language files of its own. `YamlLocaleService` seeds `messages_de.yml` and `messages_en.yml` from the jar of the platform (`core-paper`, `core-velocity`); the two files under `src/test/resources` only belong to `YamlLocaleServiceTest`.

## Tests

Unit (the default `test` task):

- `ProfileLevelServiceTest`: XP, setting and moving levels, limits, offline profiles, order of `XpGainedEvent` and `LevelChangedEvent`.
- `EconomyServiceImplTest`: reading balances, deposit and withdraw delegation, `INSUFFICIENT_FUNDS`, refusing amounts that are not positive, an answer that was lost.
- `LastWorkingTest` (9) and `YamlProblemTest` (3): a broken or emptied file with and without a copy, a wrong storage mode, a file that comes back; the messages, which never quote the file.
- `YamlLocaleServiceTest`: seeding, flattening to dotted keys, fallback language → `locale.default` → English → key, placeholder resolvers, the text filter (PrismarinCore uses it to name the label that still reaches its commands; a missing key comes back unchanged).
- `LocalMessageBusTest`: publish/subscribe, envelope fields, channel isolation, close.
- `RedisMessageBusTest` (8, against `FakeRedisServer`, a small server on 127.0.0.1): whether the bus is connected, a sent message is answered by Redis, one the caller gave up is not sent after a reconnect, an outage is logged once, a host that vanished without closing its connections is noticed and the subscriptions come back, a subscription that is back after a gap says so (`onResubscribe`), a quiet network keeps its connections, messages of other programs are ignored.
- `StorageExceptionTest` (2) and `MongoStorageTest` (2): what an outage writes to the log, and the time limit for MongoDB.
- `JsonFileProfileRepositoryTest`: round trip, upsert, atomic increments, protection against negative balances, missing profile, broken files that come back from their copy or are set aside, bookings that do not wait for the disk.
- `SafeFilesTest`: who waits for the disk and who does not, merged writes, a save during a background write, deleted files, a full disk.
- `SqliteProfileRepositoryTest`: `ProfileRepositoryContract` against SQLite plus reopening the file and an idempotent schema.
- `JsonFileDocumentStoreTest` and `SqliteDocumentStoreTest`: `DocumentStoreContract` (round trip, replacing, sorting, `findBy` rules, special characters, exact ids, validation, `update` and `deleteIf`) plus cases of each store (for JSON also long ids in `entries` and broken files with and without a copy).
- `ProfileStorageTest`: choice of the implementations and one shared SQLite file for profiles and documents.
- `StorageMigrationTest`: profiles, balances and every collection from JSON to SQLite, also documents with long ids and broken files that have a copy.
- `PluginDataStorageTest`: physical names fit every store and never hit core collections, namespaces are separate, lists and `findBy` raw and typed, validation before every access, migration takes `ext_` collections along.
- `NetworkCallsTest`, `PendingCallsTest`, `RouteTest`, `NetworkEventsTest`: wire format and refusal of broken messages, size limit, routes, time limit, event relay.
- `RemoteRoundTripTest` (17): every service once over JSON from the game server to the `RemoteDispatcher` and back, with the fallback without a route, switched off modules, refused registrations, recovery after a proxy restart and cut lists.
- `MaintenanceMirrorTest` (13): every field over the wire with a wrong clock, an event once however often it arrives, none from a view, an older revision, an end that passed, a view nobody repeats, proxies with a state of their own (the last view wins), a long list, what a newer proxy adds and an older one leaves out.
- `StopJobsTest` (8): a job taken once, also by two at the same time, one that is too old, withdrawn or taken before, an answer for another job, only an active maintenance that claimed this server, a broken document.
- `MaintenanceNodesTest` (4): the bypass, a kind, a server and a group, the whole network.
- `SelectingConnectorTest` (3): a server under maintenance is left out while another one is open, unless the player has access to it, a closed group still goes to the proxy.
- `RemoteAltsTest`, `ClanCallsTest`, `QueueCallsTest`, `QueueEventsTest`: the other calls and events over JSON.
- `PlayerCarriedCallsTest`: every call about one player names that player as carrier (queue, votes, clans, reports, JoinMe cancels), a vote claim avoids the claimer, calls about nobody in particular name no carrier.
- `CallSubjectsTest` (5): the calls the proxy runs only for a connected player name him as subject (read from the real bodies of `QueueCalls`, `RemoteVotes`, `ClanCalls`, `JoinMeCalls`, `AnnouncementCalls`), a vote cast for a player, a JoinMe cancel by its creator and a template punishment name that player and run once, only the calls that write shared data run on a single proxy, the calls any proxy can answer name nobody, an unreadable player leaves the call to every proxy.
- `QueuedTeleportsTest`: a pending teleport goes only with the queue it travels through, an unreadable one with any queue; a retry of that queue extends it to 10 minutes from the retry (never shortens it) and keeps its write time, one that already ran out, another queue, a missing or unreadable one stay untouched; a cancel with a cutoff leaves one written after it alone, one without write time counts as old.
- `YamlNotesTest` (20), `YamlFilesTest` (17) and `YamlCommentsTest` (23): saving YAML files, see [below](#saving-yaml-files).
- More unit tests: `ProfileServiceImplTest`, `SimpleEventBusTest`, `DisabledEconomyServiceTest`, `ConfigLoaderTest`, `BrandingTagsTest`, `LanguageFileRefreshTest`, `TextFormatterTest`, `EscapedPlaceholderTest`, `LegacyColorsTest`, `LoreWrapTest`, `DurationTextTest`, `PrefixStyleTest`, `NumbersTest`, `TimeAgoTest`, `AuditLogTest`, `ReportServiceTest`, `ReloadRegistryTest`, `DurationsTest`, `DocumentPunishmentServiceTest`, `PunishmentBusTest` (6: only a shared storage counts, only together with Redis, issued and lifted punishments reach the others with their id, player and type only and never the sender, an answer reaches only the proxy that asked, what is no object is ignored, a receiver that fails does not throw into the bus), `AltStoreTest`, `ClanCodecTest`, `ClanChangesTest`, `ClanTagFormatTest`, `PartyCodecTest`, `PartyChangesTest`, `FriendDocumentsTest`, `PlayerSnapshotsTest`, `PlayerWireTest`, `YamlServerDirectoryTest`, `GameStateParserTest`, `MinecraftPingerTest`, `NetworkStatusServiceTest`, `ServerSelectorTest`, `LobbySelectorTest`, `QueueingConnectorTest`, `UpdateCheckerTest`, `DailyScheduleTest`, `RewardConfigTest`, `RewardPlaceholdersTest`, `VoteRulesTest`.

Integration (`@Tag("integration")`, separate `integrationTest` task, CI only because Docker is not available locally):

- `RedisMessageBusIT` (Testcontainers Redis): pub/sub across instances.
- `MongoProfileRepositoryIT` (Testcontainers MongoDB): persistence and atomic currency updates.
- `MongoDocumentStoreIT` (Testcontainers MongoDB): `DocumentStoreContract`.
- `MariaDbStorageIT` (Testcontainers MariaDB 11.4) and `MySqlStorageIT` (Testcontainers MySQL 8.4 through the MariaDB driver): both contracts as `@Nested` classes against one container.

## Extension points

- A new storage backend is a new `ProfileRepository` and `DocumentStore` implementation plus a branch in `ProfileStorage.create` and `CoreConfig.StorageMode`; the contract tests `ProfileRepositoryContract` and `DocumentStoreContract` only need one more subclass.
- More SQL databases need a new `SqlDialect` (types, table options, upsert, lock clause) and a factory method in `SqlDatabase`.
- New cross server features use `MessageBus` with their own channel name and a Gson payload, the bus itself stays unchanged.
- More bundled languages: extend `BUNDLED_LANGUAGES` in `YamlLocaleService` and add `messages_<lang>.yml`.
- `ProfileServiceImpl` and `EconomyServiceImpl` take an executor from outside, for tests and shared pools.

## Broken settings files

A typo does not stop a server that has started before, except in the part `storage` of `config.yml`, and PRISMARIN never writes over a file it cannot read. The log names the file, the line and the usual mistakes (a tab, a text that begins with `%` or `@`, a quote that is not closed), never the line itself, because it may hold a password.

| File | A start with a broken file uses |
| --- | --- |
| `config.yml` of the core and the proxy | the settings of the last start. Without a copy PRISMARIN stays off, and so it does when the part `storage` has changed since, because the copy would open the old storage |
| `servers.yml`, `messages_<language>.yml`, `proxy.yml`, `admin.yml`, `punishments.yml`, `config.yml` and `locations.yml` of the lobby | the settings of the last start, otherwise the defaults. `locations.yml` has none, there no spawn is known |
| every other file | the defaults |

`LastWorking` keeps the copies in `.last-working/` next to the files and renews them with every start that can read the file. A `config.yml` counts as broken as well when `storage.mode` is no known mode. The folder can be deleted at any time; it may hold the same passwords as `config.yml`, so treat it like that file.

A file that is empty while its copy is not counts as broken too, because that is what a web panel leaves behind on a full disk. To get the defaults back, delete the file instead of emptying it. An empty file without a copy is a new installation.

## Files of the storage LOCAL

Profiles and documents are replaced in one step (temp file, then rename), so a crash of the server never leaves half a file. A power cut can still leave an empty one, because the disk writes the content later. `SafeFiles` keeps a copy next to every file for that case, `<file>.bak`, which is always complete on the disk.

- Saving a profile waits until its copy is on the disk.
- Bookings and documents do not wait, because a booking can come from the main thread. One background thread writes their copies within about a second and merges repeated writes of one file. The stop of the server writes what is left.
- The first change of a file after a start checks its copy first and waits for the disk when it is missing or old, for example after an update.
- A copy that cannot be written, for example because a virus scanner on Windows holds it, costs no save: the file itself is written through to the disk, and the copy follows later.
- A file that cannot be read (empty, zero bytes, no valid JSON) is replaced by its copy. It is kept as `<file>.broken`, and one warning names it.
- A profile without a usable copy is renamed to `profiles/<uuid>.json.broken`, and the player starts with a new one instead of being turned away. To use the old one again, repair it and rename it back while the player is offline.
- A document without a usable copy is kept as `<file>.broken` as well, before anything replaces it. `findAll` and `findBy` leave it out. `find`, `entries` and `update` pass its text on, so a warp with that name stays taken and a maintenance state that cannot be read does not open the network. To use it again, stop the server, repair it and rename it back.

Files ending in `.bak` or `.broken` are no profiles and no documents, `/prismarin migrate` leaves them out. A file deleted by hand does not come back from its copy.

## Saving YAML files

PRISMARIN saves a configuration node only through `YamlFiles.save(file, root)`. Configurate itself writes values only and would drop everything the owner noted in the file.

1. The node is rendered to text (block style, two spaces). `YamlFiles.text(file, root)` returns that text for `discord.yml`, which has its own way of replacing the file.
2. `YamlNotes` reads the file on disk as text and puts every comment and blank line back where it stood: directly above a key or a list item, behind its value, at the end of a section, at the top and at the end of the file. Comments of a key that is gone go with it.
3. The merged text has to load to exactly the same values as the rendered one, where a key without a value, `{}` and `[]` count as the same. If it does not, the file is written without comments and one warning is logged. The warning names the file and never its content.
4. When the text is the same as on disk, nothing is written. Otherwise a temporary file next to the target replaces it with an atomic move. When another program holds the file for a moment (a virus scanner or a backup on Windows), the move is tried again for up to 75 ms. A file that still cannot be replaced, or never can, for example a single file mounted into a container, is written in place. The old file is never deleted first, so a failed save leaves it as it was. A file of another user is replaced as long as the folder allows it. A read-only file fails with an `AccessDeniedException`, unless only its comments are out of date, then it stays as it is with one line in the log. No temporary file with a password in it stays behind.

The saved file always has the line ends of the platform.

What belongs to what:

- **A comment that is indented deeper than the next key belongs to the end of the section above it.** It is written behind the last line of that section, also when an update adds keys there, and it stays when the next key goes. A commented list item (`# - wins`) also counts as part of a list whose items stand at the column of their key. Every other comment belongs to the next key, blank lines go with the comment or key below them.
- **A key is found by its path**, first as it is written and then without regard to case, because some files write their ids in lower case. List items are found by their text, equal ones by their order, and the rest by their position (`- 07` comes back as `- 7`).
- **A key without a value stays.** Configurate leaves it out, so `YamlNotes` writes its own lines again behind the key they followed, with the comments above and below. This keeps a section whose entries are all commented out. When a later save gives the key a value, the comments stay with it. No `{}` or `[]` is written above commented out entries, so the owner only has to take the `#` away again.

`YamlComments.apply` then renews the comments of PRISMARIN. It only takes lines away that it knows as its own: those of the current comment, the retired lines a file passes along, and a complete comment that was left behind where a key was deleted, once the key is back at another place. That holds only inside the section of the key: above an entry that an owner copied from an example, the same comment stays. Everything else is a note of the owner and stays, also between a comment and its key. It compares the values and replaces the file the same way as `YamlFiles.save`. If a value would change or the file cannot be read, the file stays as it is, without a log line because that would come at every start. **When you change or remove a comment line that was part of a release, add the old line to the `RETIRED` list of that file**, otherwise it stays in the files of networks that update.

`ReleasedFile` (test fixtures of `:shared`) checks that. `ReleasedFilesTest` in `core-paper`, `core-velocity` and `lobby-paper` runs it over the files as 1.1.2 wrote them (`src/test/resources/1.1.2`): no old comment stays, a note above every key, at the end of every section, behind values and at the end of the file survives the update, and a second start changes nothing. Lines that left before 1.1.2 are listed in the same tests. They also refuse any other save of a configuration node and any class that works with YAML files and writes a file directly. The exceptions are named in `ReleasedFile`: `DiscordFile` replaces its file in its own way, `YamlLocaleService` writes language files.

## Chat filter engine

Package `net.prismarin.shared.chatfilter`, used by the Paper filter and the proxy filter:

| Class | Job |
| --- | --- |
| `ChatFilterSettings` | record of `chat-filter.yml` with `load(file, proxy)`, defaults, comments (`YamlComments`), problems for wrong values; `policy(rule)` for built-in and plugin rules |
| `ChatFilterEngine` | runs `flood`, `repeat`, `words`, `links`, `caps` and plugin rules; `check(text)` without state, `filter(message, bypassed)` with flood and repeat state per player and channel; `register`, `unregister`, `rules`, `forget` |
| `TextNormalizer` | folding (case, NFKD accents, `ß`, look-alikes), canonical words with leetspeak, trimming, simplified text for repeats |
| `WordMatcher` | words with wildcards and phrases, repeat tolerant patterns, joined single letters, regular expressions, allowed words; returns `Span`s in the original text |
| `LinkMatcher` | domains with a known ending or a scheme, IPv4, obfuscated dots mapped back to the original text, allowed domains with subdomains |
| `CapsCheck`, `ChatState` | share of capitals and softening; flood window and repeat history with edit distance |
| `Span` | start, end, detail; `merge`, `replace` |
| `ViolationCounter` | escalation counting per player and rule with a sliding window, returns the trigger with the last 20 evidence lines and starts again |
| `ChatViolation` | the `chat-violation` wire message between backend and proxy, `of(message, result, settings)`, `toJson`, `parse` with validation |

Texts of more than 1024 characters, such as books a plugin passes to `check`, are not cut off: words, patterns and links run over windows of at most 1024 characters that overlap by 256 to 512 characters and start at a word or a space, so the work per window stays bounded and no hit of up to 256 characters is lost at a cut. Patterns run on the whole text limited to the window (`Matcher.region` with transparent bounds), so anchors and lookarounds behave as on the whole text; a pattern gets 50 ms per text and is stopped for the rest of it when it needs more, a lookaround that reads further than 512 characters around a window only skips that window, and from the 17th combining mark in a row the patterns see U+20DD instead. A stopped pattern lets that text pass for this one pattern, the built-in rules always run completely; plugins should call `check` for books off the main thread. The built-in entries only run their pattern on words that can match at all (same first letter, same last letter for `*word`, the letter inside for `*word*`). The built-in word patterns use possessive quantifiers and fold doubled letters (`s{2,}+`), which keeps them linear. Caps, plugin rules, flood and repeat see the whole text.

Tests: `TextNormalizerTest`, `WordMatcherTest` (leetspeak, repeated letters, separators, phrases, wildcards, Scunthorpe, Niger, normal capital words), `LinkMatcherTest`, `ChatStateTest`, `ChatFilterEngineTest`, `ViolationCounterTest`, `ChatFilterSettingsTest`, `ChatViolationTest`.

## Alt account storage

`moderation/AltStore` keeps the collections `alt-accounts` and `alt-addresses` (see [`core-velocity.md`](core-velocity.md#alt-accounts)) with striped locks per document, bounded lists and a retention; `prune()` removes expired entries. `moderation/DocumentAltService` implements `AltService` on top of it and marks bans and mutes through `PunishmentService`. `network/RemoteAlts` is the backend side of the network call `alts-find`.

## Stats storage

`stats/DocumentStatsService` is the platform neutral `StatsService`. One document per player in `player-stats/<uuid>`:

```json
{"player":"<uuid>","name":"Leon","all":{"bedwars.wins":12},"at":{"bedwars.wins":1731400000000},
 "week":{"id":"2026-11-09","values":{"bedwars.wins":3},"at":{...}},"month":{"id":"2026-11","values":{...},"at":{...}}}
```

- Every change is one `DocumentStore.update` of that document (`StatUpdates.apply`, pure and tested), so parallel increments from several servers are never lost. A week or month bucket whose id is not the current one counts as 0 and is replaced on the next write, nothing has to run at the reset.
- `at` keeps when a value last changed and breaks ties: the player who reached a value first ranks higher (`TopList`), with `shared-ranks` equal values share a rank.
- Top lists: `top`, `rank` and the cached variants mark a list as wanted; `refresh()` (called by the platform every `refresh-seconds` while lists are wanted) reads the collection once, builds every wanted list, keeps `cache-size` entries plus the sorted values for ranks below and asks the platform for the shown names of the first 25 places. Lists nobody asked for in ten minutes are dropped. No call reads the whole collection by itself.
- `StatPeriods` turns an instant into period ids with the configured zone, reset time and first day of the week (`DayClock`).
- Pull sources (`StatSource`, one per game): `stats(player)` reads the document, asks every source in parallel with `Settings.sourceTimeoutMillis` (a failure or timeout is reported through `reportProblems` and skipped), and lays the source values over the stored ones (`StatSources.merge`, source keys are moved into their game). `StatSources.changes` picks the values of sources without own top lists that differ from the document, `mirror` writes them in one `DocumentStore.update` (`StatUpdates.mirror`, pure and tested): the all time value is set, a key seen for the first time does not count into the running week and month, later changes move them by the difference, period values a source answers itself are taken as they are, nothing is written when nothing changed, `StatChangedEvent` (type `SET`) fires per changed key. `mirror(player, values)` is public, the placeholder sync of `core-paper` uses it.
- Sources with `topLists()` answer `top` themselves; their lists are cached like the others (`StatSnapshot.listed`, ranks only for listed players), names go through the platform for nicks, periods the source does not list stay empty, and nothing is mirrored.
- Games: `game(id)` is `stats.yml` (`GameConfig`, field by field) over `defineGame` over the shared catalog over `StatGame.of(id)`; `games()` lists configured, registered, shared, defined and sourced games by `order`.
- `StatCatalog`: `define` and `defineGame` also save the entry to the collection `stat-catalog` (`stat.<key>`, `game.<id>`, off the main thread, only when it changed); `loadCatalog()` reads it, so servers without the plugin know its names, formats and games. Unregistering keeps the shared entry. `StorageMigration` moves the collection along.
- `StatNumbers` reads numbers out of placeholder texts (codes, tags and text around dropped, grouping and decimal separators with `auto`, `.` or `,`, `k`/`M`/`B`, clocks and `1h 2m` for time formats, two decimals for `decimal`).
- `ranks(values, keys, period)` gets the ranks of many keys from one read of the player.

Tests: `StatUpdatesTest` (also mirroring), `TopListTest`, `StatPeriodsTest`, `DocumentStatsServiceTest`, `DocumentStatsSourceTest` (games from config, plugins, catalog and sources; fallback names and formats; merging and mirroring of pull sources; source top lists; failing and slow sources; period values of sources; the shared catalog), `StatSourcesTest`, `StatNumbersTest`.

## Reward ledgers

- `time/DayClock` and `time/Streaks`: days in a zone with a reset time (wall clock, safe across daylight saving), streak steps with grace days. Tested in `DayClockTest` and `StreaksTest`.
- `reward/DailyLedger`: `daily-rewards/<uuid>`, one atomic claim per day (`DailyLedgerTest` runs parallel claims on one JSON store and on two SQLite pools on the same file).
- `reward/DailySchedule`: cycle, days, default and milestones.
- `reward/VoteLedger`: `vote-players/<uuid>` and `vote-queue/<id>`, counting, queueing, claiming by uuid and name with expiry, limit and size budget, pruning (`VoteLedgerTest`).
- `reward/VoteRules`: site rewards and milestones; `RewardConfig` reads and writes rewards from YAML; `RewardPlaceholders` fills `%name%` in commands and texts.
- `StorageMigration` copies profiles, balances and every document collection the source store has (`DocumentStore#collections()`), so friends, clans, cosmetics, nicks, alt tracking, stats, rewards, votes and plugin `ext_` collections all move along, including collections added in later versions.
- `network/RemoteVotes`: the backend's `VoteService`, claims in batches of `RemoteDispatcher.CLAIM_BATCH` (`RemoteVotesTest`); `NetworkEvents` relays `VoteReceivedEvent` as `vote-received`.
- `NetworkEvents` also carries `ProfileSettingChangedEvent` as `profile-setting` (`player`, `key`, `value`, an empty value removes the setting); the proxy sends it to the server of the player after changing one of his profile settings, and `ProfileServiceImpl` writes it into the cached profile on every platform (`NetworkEventsTest`, `ProfileServiceImplTest`).

## JoinMe and skin faces

`joinme/JoinMeCodec` writes `JoinMe`, `JoinMeSpot`, `JoinMeAudience`, `JoinMeDraft` (the game server's side of a creation), `JoinMeTerms` (the proxy's answer to a check), `JoinMeLook` (skin texture and face rows) and `JoinMeResult` as JSON and checks everything it reads: ids `[a-z0-9]{4,16}`, at most 16 placeholders with keys `[a-z0-9_]{1,32}` and values up to 96 characters without control characters, face rows 1 to 16 with up to 256 characters. `network/JoinMeCalls` carries the seven JoinMe calls: `joinme-preview` sends a draft and answers a result without a JoinMe, and a creation, a click and a cancel by the creator travel through the acting player (`ProxyLink.callAs` and `Route.prefer`). `NetworkEvents` relays `joinme-created` and `joinme-expired`. `JoinMeHandlerRegistry` picks handlers, `JoinMeRoute` and `ArrivalPlan` decide integration first, then the fallbacks, `JoinMePlaceholders` fills the placeholders (the standard ones cannot be overwritten by an integration).

`skin/SkinTextures` decodes a `textures` property and accepts only `textures.minecraft.net/texture/<hash>`, `FacePixels` reads the 8 x 8 face and blends the hat by alpha (an opaque hat on an old 64 x 32 skin is ignored, double size skins are scaled), `DefaultFaces` holds Steve and Alex, `SkinFaceService` downloads with `HttpClient`, caches by hash in memory and in `skin-faces/`, shares parallel downloads and falls back to the default face, `FaceRows` lays texts next to the face, `AccountIds` asks Mojang for the id of an account by its name (`AccountIdsTest`). Tests: `JoinMeCodecTest`, `JoinMeCallsTest` (also the preview call), `JoinMeHandlerRegistryTest`, `JoinMeFallbackTest`, `JoinMePlaceholdersTest`, `FacePixelsTest` (generated skins in `src/test/resources/skins`), `SkinTexturesTest`, `SkinFaceServiceTest`, `FaceRowsTest`.

## Cosmetic storage

- `cosmetics/CosmeticLedger`: one document `cosmetics/<uuid>` per player (`owned` with source and time, `equipped` per slot, `hidden`), every change is one atomic `DocumentStore.update` that only writes when something changed. Revoking takes the cosmetic off too. `CosmeticLedgerTest` grants the same cosmetic from two SQLite pools on one file in parallel and stores it once.
- `cosmetics/CosmeticActions`: purchase, unlock, revoke, equip, unequip and the viewer setting with the rules (unknown, category off, not owned unless permitted, already owned or worn, not for sale), the events and the refund. Storage work runs on the executor, the cancellable events on the platform's main thread executor.
- `cosmetics/CosmeticCatalog` (configured and plugin cosmetics, categories, rarities, menu order), `CosmeticCategory`, `ActiveSlots` (where a category shows), `ViewRules` (who sees particles), `CosmeticShapes` (built in shapes, plugin shapes, at most 200 points), `HatTextures` (head texture value, URL or hash to a texture hash, through `SkinTextures`).
- `cosmetics/EffectScheduler` (running kill and win effects: one frame per tick for their duration, a limit, rotation, cleanup, a task only while one runs), `ProjectileTrails` (projectiles with a trail: interval, lifetime, limit, landing, quit and chunk cleanup), `ParticleBudget` (particles per tick shared by trails and effects), `TickClock` (the task they start and stop), `KillTrigger` (when a kill plays the killer's effect), `EffectEntityRegistry` (entities that belong to effects, with a limit) and `HatSafety` (hats that would change the game are refused, replaced or disguised, every hat loses its armor attributes and enchantments). All without Bukkit, PrismarinCore drives them.

Tests: `CosmeticLedgerTest`, `CosmeticActionsTest`, `CosmeticCatalogTest`, `CosmeticShapesTest`, `EffectShapesTest`, `ActiveSlotsTest`, `ViewRulesTest`, `HatTexturesTest`, `EffectSchedulerTest`, `ProjectileTrailsTest`, `KillTriggerTest`, `EffectEntityRegistryTest`, `HatSafetyTest`.
