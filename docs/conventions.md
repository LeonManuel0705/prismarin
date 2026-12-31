# Code conventions

This is how the code base is written. A pull request that follows these points is quick to review; if one of them gets in your way, say so in the pull request.

## Build and toolchain

- Every module applies the convention plugin `prismarin.java` from `build-logic`: Java 21 (`options.release = 21`), UTF-8, JUnit Platform and `-XX:+EnableDynamicAgentLoading` for Mockito on new JDKs.
- The version is set once, in `gradle.properties`.
- Dependency and plugin versions come from the version catalog `gradle/libs.versions.toml`, module build files carry no version numbers.
- Repositories are declared once in `build-logic/src/main/kotlin/prismarin.java.gradle.kts`: Maven Central and PaperMC, plus CodeMC (VaultUnlocked), extendedclip (PlaceholderAPI) and JitPack (NuVotifier), the last three limited to their own groups.
- Libraries the platform or another plugin provides at runtime (Paper API, Velocity API, Adventure, Gson, LuckPerms, VaultUnlocked, PlaceholderAPI, NuVotifier) are `compileOnly`, and `testImplementation` where a test needs them.
- Integration tests carry `@Tag("integration")` and run in the separate `integrationTest` task. They start databases with Testcontainers, so they need Docker; CI runs them on every push (`.github/workflows/ci.yml`).

## Comments

Every Java file starts with the same two lines that name the author and the license. Copy them from another file of the module: `api` and `example-paper` are MIT, everything else is GPL 3.0.

Names and small methods should carry the meaning, so there are few comments in the code. A comment is welcome where the reason behind a line is not obvious, like a workaround for a Paper quirk. Longer explanations belong in [`docs/api.md`](api.md) and [`docs/modules/`](modules/), which describe the public API.

## Texts

- Every string a player sees lives in the locale files, never in Java code. `messages_de.yml` and `messages_en.yml` always have the same keys and the same placeholders.
- Texts are MiniMessage plus `&` colour codes (`&a`, `&l`, `&r`), hex as `&#RRGGBB` or `&x&R&R&G&G&B&B`, and `§` instead of `&`. `TextFormatter` in `:shared` converts them, and everything rendered goes through it (`LocaleService.render` and `LocaleService.format`).
- Placeholders are written as `%name%` (`<name>` still works, but bundled texts always use `%name%`). Unknown `%x%` stay as they are, so PlaceholderAPI can resolve them later. Values go in as `Placeholder.unparsed` (raw text) or `Placeholder.component`; text a player typed is never parsed as MiniMessage.
- The bundled language files are the fallback: a key missing in the operator's file comes from the jar.
- At runtime `YamlLocaleService` tries the player's language, then `locale.default` from the config (`en` unless changed), then the bundled English, then shows the key itself. The player's language is the one chosen in the profile, otherwise the client's.
- Paper modules without their own `LocaleService` (like `lobby-paper`) keep their keys in the locale files of `core-paper` under a module prefix (`lobby.*`).
- Player texts use simple glyphs like `◆ ● »`, no emojis and no em dashes inside sentences.

## Brand

- The brand is configuration: `branding.name`, `primary-color`, `accent-color`, `prefix`, `success-prefix` and `error-prefix` in `config.yml`, the record `Branding` in the API. `Branding.DEFAULT` is the PRISMARIN brand.
- Texts reach the brand only through tags: `%brand%`, `%brand_prefix%`, `%success_prefix%`, `%error_prefix%`, `<brand_primary>` and `<brand_accent>`. No bundled text names PRISMARIN directly, so a network can rename everything.
- Success and failure show in the colour of the sentence instead of ticks or crosses.

## Features

- Every feature can be switched off, keeps its settings in YAML, has a public interface in `:api` with events for its changes, and a section in `docs/modules`.
- A switched off command or subcommand disappears everywhere: help, tab completion and menus.
- YAML files written by PRISMARIN explain every option in comments. `YamlComments` writes them. A line that leaves such a comment after a release goes to the `RETIRED` list of its file.
- YAML files are saved only through `YamlFiles.save`, which keeps the comments of the owner and replaces the file at once. Configurate would drop them (see [`shared.md`](modules/shared.md#saving-yaml-files)).

## Threads on Paper

- No I/O on the main thread. Database, file and network work runs as `CompletableFuture` on the virtual thread executor (`Executors.newVirtualThreadPerTaskExecutor()`, a singleton `ExecutorService` in the core injector).
- Code on that executor never holds `synchronized` around a call to the storage or the network, it takes a `ReentrantLock`. On Java 21 a virtual thread that waits inside a monitor keeps its carrier thread, and after as many of them as the machine has cores nothing runs on the executor any more. `StorageLocksTest` checks the classes with such a lock.
- The Bukkit API is only touched on the main thread, apart from documented safe calls (Adventure `sendMessage`, the scheduler). After a future completes, code returns with `Bukkit.getScheduler().runTask(plugin, ...)`; `EconomyCommand.handleTransfer` and `LanguageMenu` show the pattern.
- `AsyncPlayerPreLoginEvent` is the one place that waits for a future (on the auth thread, with a timeout, otherwise the login is refused). Gameplay code reads the profile cache (`ProfileService.getCached`).
- Shutdown waits for open saves with a timeout (`PrismarinCorePlugin.flushProfiles`) and closes resources in reverse start order.
- `MessageBus` handlers run on any thread and switch to the main thread before they touch Bukkit. The chat event is async, so it never touches worlds or entities.

## A new Paper module on PrismarinCore

This is for modules inside this repository. They use internal classes, so they are under GPL 3.0. Your own plugin uses the [public API](api.md) and can have any license.

1. Add `include(":<name>-paper")` to `settings.gradle.kts` and a `build.gradle.kts` like the one of `lobby-paper`:

```kotlin
plugins {
    id("prismarin.java")
}

dependencies {
    compileOnly(project(":api"))
    compileOnly(project(":shared"))
    compileOnly(project(":core-paper"))
    compileOnly(libs.paper.api)
    compileOnly(libs.guice)
}

tasks.processResources {
    inputs.property("version", version)
    filesMatching("plugin.yml") {
        expand("version" to version)
    }
}
```

   Without `inputs.property("version", version)` the build cache keeps a `plugin.yml` with the old version after a version change.

2. In `plugin.yml`: `depend: [PrismarinCore]`, `api-version: "1.21"`, `version: "${version}"`, and every command and permission declared. No `libraries:` entries, because the core hosts them and its plugin classloader provides `api`, `shared` and `core-paper` at runtime.
3. In `onEnable`, build a child injector and get everything through it:

```java
injector = CoreApi.get().injector().createChildInjector(new MyModule(this));
```

   Bind your own services in the `AbstractModule`. Core services (`ProfileService`, `LocaleService`, `EconomyService`, `MenuService`, `SidebarManager`, `MessageBus`, `ExecutorService`, `MiniMessage`) come from the parent.
4. In `onDisable`, undo your registrations in reverse order (`unsubscribe()` on the `Subscription` of `SidebarService.register` and the like) and drop references. Core resources belong to the core and stay open.
5. Add every text key with the module prefix to both `messages_de.yml` and `messages_en.yml` in `core-paper/src/main/resources`.
6. Add a `from(...)` block to the `dist` task of the root build, so the jar lands in `dist/`.

## Other patterns

- Config files use Configurate YAML and write their defaults on the first start or copy a bundled seed (`ConfigLoader`, `YamlServerDirectory`, `LocationsFile`).
- Records for immutable data, `sealed interface` for parse and result types (`EconomyCommandParser.Result`).
- Parsing and calculation stay apart from Bukkit, so they can be unit tested (`EconomyCommandParser`, `TeamSortKeys`, `XpProgressBar`, `MenuLayout`).
- Tests use JUnit 5 and Mockito. New logic classes come with tests; classes bound to Bukkit stay thin.
