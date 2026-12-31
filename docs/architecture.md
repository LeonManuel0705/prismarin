# Architecture

PRISMARIN is a Gradle 9 monorepo (Kotlin DSL) for Java 21 (`options.release = 21`), group `net.prismarin`. The version is set once in `gradle.properties`.

## Modules

| Module | Role | Ships as |
| --- | --- | --- |
| `:api` | Platform neutral contracts: interfaces, records and events | embedded in `PrismarinCore.jar` and `PrismarinVelocity.jar` |
| `:shared` | Implementations both platforms use: config, storage, message bus, locale, text, server status, moderation, social, stats and more | embedded the same way |
| `:core-paper` | Core plugin for every Paper backend | `dist/PrismarinCore.jar` |
| `:core-velocity` | Core plugin for the Velocity proxy | `dist/PrismarinVelocity.jar` |
| `:lobby-paper` | Optional lobby, runs on top of PrismarinCore | `dist/PrismarinLobby.jar` |
| `:example-paper` | Example plugin that uses only the API | built, not shipped |
| `build-logic` | Convention plugin `prismarin.java`: Java 21, repositories, JUnit 5, the split into unit and integration tests | included build |

```mermaid
graph BT
    api["api<br/>(Adventure and Gson compileOnly)"]
    shared["shared<br/>(Configurate, storage drivers, Lettuce)"]
    corepaper["core-paper<br/>(Paper API, Guice, LuckPerms, Vault, PlaceholderAPI compileOnly)"]
    corevelocity["core-velocity<br/>(Velocity API compileOnly, Shadow)"]
    lobby["lobby-paper<br/>(Paper API compileOnly)"]
    example["example-paper<br/>(Paper API compileOnly)"]

    shared -->|api| api
    corepaper -->|implementation, embedded| api
    corepaper -->|implementation, embedded| shared
    corevelocity -->|implementation, shaded| api
    corevelocity -->|implementation, shaded| shared
    lobby -.->|compileOnly| api
    lobby -.->|compileOnly| shared
    lobby -.->|compileOnly| corepaper
    example -.->|compileOnly| api
```

Solid edges end up in the jar of the dependent module. Dashed edges are compile dependencies only: `lobby-paper` and `example-paper` get those classes at runtime from the PrismarinCore plugin classloader.

## Runtime topology

A Velocity proxy runs PrismarinVelocity, every Paper backend runs PrismarinCore, lobby servers add PrismarinLobby. Each server reads its own `config.yml`; `servers.yml` lists the servers, their groups and properties.

```mermaid
graph TD
    P((Players)) --> V["Velocity proxy<br/>PrismarinVelocity.jar"]

    subgraph Backends [Paper backends]
        L["lobby<br/>PrismarinCore + PrismarinLobby"]
        G["game servers<br/>PrismarinCore + any game plugin"]
    end

    V --> L
    V --> G

    DB[("Shared storage<br/>MySQL, MariaDB or MongoDB")]
    R[("Redis<br/>message bus")]

    V -.-> DB
    L -.-> DB
    G -.-> DB
    V -.-> R
    L -.-> R
    G -.-> R
```

`storage.mode` picks the storage per server (`shared/config/ConfigLoader`, classes in `shared/storage`):

- **LOCAL** (default): `JsonFileProfileRepository` and `JsonFileDocumentStore` write JSON files in the plugin folder, with striped locks and atomic moves, and keep a copy that survives a power cut (`SafeFiles`). Nothing is shared between servers.
- **SQLITE**: `SqlProfileRepository` and `SqlDocumentStore` on one SQLite file per server. Nothing is shared.
- **MYSQL** and **MARIADB**: the same SQL classes over a HikariCP pool. Shared by every server that points at the same database.
- **MONGO**: `MongoProfileRepository` and `MongoDocumentStore`. Shared as well.

The message bus is `LocalMessageBus` (in process only) or, with `redis.enabled: true`, `RedisMessageBus` (Lettuce pub/sub). It pings Redis every 10 seconds and opens a new connection when one hears nothing for 35 seconds (`RedisSilence`), so a Redis host that vanished without a word does not leave a server deaf. Redis carries heartbeats with TPS, MSPT, memory and uptime, `/netexec`, network wide events and the state of maintenance for the backends. Most proxy features work without it: backends reach the proxy's services (reports, punishments, social, profile settings and more) with `network-request` and `network-answer` messages, sent as plugin messages on the `prismarin:moderation` channel through an online player, or over Redis when it is connected. The proxy marks every message on that channel as handled, so it is never forwarded, and reads it only when it comes from a backend connection. It does so before anything else starts (`ModerationChannelGuard`), so clients stay off the channel also when PRISMARIN could not start on the proxy. A backend relies on that and believes what arrives there, so every proxy in front of it needs PRISMARIN, see [Every proxy needs PRISMARIN](modules/core-paper.md#every-proxy-needs-prismarin). A network with several proxies needs Redis and shared storage (`MYSQL`, `MARIADB` or `MONGO`) for a ban, a mute or a kick to reach a player on another proxy at once, see [Punishments with several proxies](modules/core-velocity.md#punishments-with-several-proxies).

Game states travel in the heartbeat and in the backend's server list MOTD (`prismarin:<STATE>:<text>`, see `shared/status/GameStateParser`), so lobbies see them without Redis. Server switches go through the connector (`prismarin.connector()`, `shared/status/QueueingConnector`): a trip to a group or a full server goes into the proxy's queue when the queue runs, otherwise the backend picks the server itself and sends the player over the `BungeeCord` plugin channel, which Velocity understands (`core/network/PaperConnectorTransport`). The lobby navigator uses the same connector, only the staff menu `/network` connects directly.

## Libraries and classloaders

1. **Paper.** `core-paper/src/main/resources/plugin.yml` lists Guice, Configurate, the MongoDB driver, Lettuce, HikariCP, MariaDB Connector/J and sqlite-jdbc under `libraries:`. Paper downloads them from Maven Central on the first start and puts them on the plugin classloader, so they are not in the jar. `:api`, `:shared` and bStats (relocated to `net.prismarin.libs.bstats`) are embedded into `PrismarinCore.jar` through the `includedProjects` configuration of the shadow jar (`core-paper/build.gradle.kts`).
2. **Plugins on top of PrismarinCore** (`lobby-paper`, `example-paper`). They declare `depend: [PrismarinCore]` and compile against the core modules with `compileOnly`. At runtime Paper's `PluginClassLoader` delegates to the classloaders of their dependencies, so the jars stay small and see exactly the same classes (Guice singletons, `CoreApi`) as the core.
3. **Velocity.** The shadow jar contains `:api`, `:shared`, Configurate, HikariCP, MariaDB Connector/J, jar-relocator and bStats, relocated to `net.prismarin.libs.*` so they never clash with the libraries Velocity bundles. SQLite, the MongoDB driver and the Redis client (Lettuce with Netty, Reactor and Reactive Streams) are left out: `velocity/library/RuntimeLibraries` downloads only what the configuration needs into `plugins/prismarin-core/libraries/`, checks every file against the SHA-256 in `prismarin-libraries.txt` (generated at build time from the Gradle configurations `sqliteLibraries`, `mongoLibraries` and `redisLibraries`), and relocates the Redis client once into `libraries/relocated`, so it matches the relocated references in the jar. A mirror can be set with `-Dprismarin.libraryRepository` or `PRISMARIN_LIBRARY_REPOSITORY`.

The `dist` task of the root build collects the three jars in `dist/` as `PrismarinCore.jar`, `PrismarinLobby.jar` and `PrismarinVelocity.jar`.

Other plugins reach every service through the public API, `PrismarinProvider.get()` (on Paper also through the `ServicesManager`). Paper plugins use `net.prismarin.core.CoreApi` for the sidebar, tab list, chat, menus and settings. Only modules of this repo use its injector: PrismarinCore registers its Guice injector there in `onEnable` and removes it in `onDisable`, and a dependent plugin builds a child injector with its own bindings, `CoreApi.get().injector().createChildInjector(...)` (see `lobby/LobbyPlugin` and `LobbyModule`).

## Threading

- **Executor.** `CoreModule` binds one `ExecutorService` from `Executors.newVirtualThreadPerTaskExecutor()` as a singleton; the proxy creates its own in `PrismarinVelocityPlugin`. Storage and file work runs as `CompletableFuture` on it, never on the server main thread.
- **Main thread.** The Bukkit API is not touched from async threads. After a future completes, code jumps back with `Bukkit.getScheduler().runTask(plugin, ...)`. Sending messages through Adventure audiences is thread safe.
- **Login.** `AsyncPlayerPreLoginEvent` is the only place that blocks on a future: `ConnectionListener` waits up to 10 seconds for the profile and refuses the login with `join.profile-error` when it fails.
- **Periodic work.** Online profiles are saved every 5 minutes (the task only starts async saves). The sidebar of each player updates every 10 ticks and his tab list every 100 ticks, both from cached data on the main thread and spread over those ticks, so no tick carries all players. Teams, titles and lines are only sent when they changed. The heartbeat goes out every 100 ticks, the server list ping refresh runs async every 200 ticks.
- **Shutdown.** `PrismarinCorePlugin.onDisable` saves all online profiles with a 15 second timeout, then closes storage, message bus and executor. On Velocity, `onProxyShutdown` stops the platform, gives the executor up to 5 seconds to finish what it is writing (the presence of the players who were just disconnected, the audit log) and then closes message bus and storage.

## Profile data flow

```mermaid
sequenceDiagram
    participant S as Player
    participant A as Paper auth thread
    participant CL as ConnectionListener
    participant PS as ProfileServiceImpl
    participant VT as Virtual thread
    participant R as ProfileRepository<br/>(JSON, SQL or Mongo)
    participant MT as Main thread

    S->>A: Login
    A->>CL: AsyncPlayerPreLoginEvent
    CL->>PS: load(uuid, name)
    PS->>VT: supplyAsync
    VT->>R: find(uuid)
    alt No profile yet
        VT->>R: upsert(PlayerProfile.create)
    else Profile exists
        VT->>VT: setName, setLastSeen
    end
    VT->>PS: cache.put(uuid, profile)
    PS-->>CL: Future.get (10 s timeout)
    Note over CL: Error or timeout: login refused<br/>with "join.profile-error"
    MT->>CL: PlayerJoinEvent
    CL->>PS: getCached(uuid), take the client locale
    Note over MT: Gameplay (sidebar, items, menus)<br/>reads only the cache
    loop every 5 minutes
        MT->>PS: save(profile) async
    end
    MT->>CL: PlayerQuitEvent
    CL->>PS: unload(uuid)
    PS->>VT: setLastSeen, upsert, evict from the cache
```

With a shared storage several servers hold a copy of the same profile, for a moment even two at once while a player switches servers. Before every save `ProfileServiceImpl` therefore reads the stored profile again and takes over the level, XP, language, settings and balances that changed there since it last read or wrote them (`ProfileBaseline`); what this server changed itself wins. `LoginSessions` counts the connections of an account, so a second login that is refused or replaces the first one does not unload the profile of the player who stays, and a connection that ends before the join does.

Writes for offline players go through `ProfileService.modify` (cache hit or storage fallback, then upsert). Economy transactions bypass the profile cache and work atomically on the repository (`incrementCurrency` with `INSUFFICIENT_FUNDS` and `PROFILE_NOT_LOADED` results); `ProfileServiceImpl` listens to `BalanceChangedEvent` and writes the new balance into the cache, whichever plugin booked it. When the storage fails during a booking nobody knows whether it was booked, so the cached balance is read again after 1, 5 and 20 seconds until the storage answers (`UnclearBookingEvent`, `BalanceRefresh`). It takes `ProfileSettingChangedEvent` into the cache the same way: when the proxy changes a profile setting (for example `announcements.hidden` through `/announcements toggle`), it sends it as the `network-event` `profile-setting` to the player's server, so that server's next save does not overwrite it with its older copy.
