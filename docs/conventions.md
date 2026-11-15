# Code conventions

Binding for every module in this repository. A deviation counts as a review finding.

## Build and toolchain

- Gradle Kotlin DSL with the convention plugin `prismarin.java` from `build-logic` in every module: `options.release = 21`, UTF-8, JUnit Platform, `-XX:+EnableDynamicAgentLoading` for Mockito on new JDKs.
- The version is set once, in `gradle.properties`.
- Dependencies and plugin versions only through the version catalog `gradle/libs.versions.toml`, no version literals in module build files.
- Repositories are declared once in `build-logic/src/main/kotlin/prismarin.java.gradle.kts`: Maven Central and PaperMC, plus CodeMC (VaultUnlocked), extendedclip (PlaceholderAPI) and JitPack (NuVotifier), each of the last three limited to its own group.
- Libraries the platform or another plugin provides at runtime (Paper API, Velocity API, Adventure, Gson, LuckPerms, VaultUnlocked, PlaceholderAPI, NuVotifier) are always `compileOnly`, and `testImplementation` in tests where needed.
- Integration tests carry `@Tag("integration")` and run only in the separate `integrationTest` task. They need Docker for Testcontainers and run in CI (`.github/workflows/ci.yml`), never locally.

## No comments

- No inline comments, no TODOs, no placeholders, no empty methods, no commented out code. Code explains itself through names and small methods.
- No JavaDoc either, not even in `:api`. The API is described in `docs/api.md` and `docs/modules/`.

## Locale and texts

- Every string a player sees lives in the locale files, never in Java code. `messages_de.yml` and `messages_en.yml` are both complete and always have identical key sets and the same placeholders.
- The format is MiniMessage plus `&` colour codes (`&a`, `&l`, `&r`), hex as `&#RRGGBB` or `&x&R&R&G&G&B&B`, and `§` instead of `&`. `TextFormatter` in `:shared` does the conversion, and everything rendered goes through it (`LocaleService.render` and `LocaleService.format`).
- Placeholders are written as `%name%`. `<name>` keeps working, but bundled texts always use `%name%`. Unknown `%x%` stay as they are, so PlaceholderAPI can resolve them later. In code, values go in as `Placeholder.unparsed` (raw text) or `Placeholder.component`; text a player typed is never parsed as MiniMessage.
- The bundled language files are the fallback: when a key is missing in the operator's file, the text from the jar applies.
- Fallback chain at runtime (`YamlLocaleService`): the player's language, then `locale.default` from the config (`en` unless changed), then the key itself.
- The player's language comes from the profile cache first (`PlayerLocales.of(player, profiles)`: the language chosen in the profile, otherwise the client's), the console uses `locale.default`.
- Paper modules without their own `LocaleService` (like `lobby-paper`) keep their keys in the locale files of `core-paper` under a module prefix (`lobby.*`).
- Player texts use no em dashes inside sentences and no emojis. Simple Unicode glyphs like `◆ ● »` are fine.

## Brand

- The brand is configuration, not code: `branding.name`, `primary-color`, `accent-color`, `prefix`, `success-prefix` and `error-prefix` in `config.yml`, as the record `Branding` in the API. `Branding.DEFAULT` is the PRISMARIN brand.
- Texts use the brand only through tags: `%brand%` (bold name in the brand gradient), `%brand_prefix%` (chat prefix for information), `%success_prefix%` (a command worked, light green text), `%error_prefix%` (a problem, light red text), and `<brand_primary>` and `<brand_accent>` as colours. No text names `PRISMARIN` directly.
- Success and failure show in the colour of the sentence, not through ticks or crosses.

## Features

- Every feature can be switched off, has its settings in YAML instead of hard coded lists, a public interface in `:api` with events for its changes, and a section in `docs/modules` with an example.
- A switched off command or subcommand does not show up anywhere: not in the help, not in tab completion, not in menus.
- YAML files written by PRISMARIN carry comments that explain every option. Configurate drops comments when it saves, so they are added back through `YamlComments` after every save.

## Async rules (Paper)

- **Never I/O on the main thread.** Database, file and network access runs as `CompletableFuture` on the virtual thread executor (`Executors.newVirtualThreadPerTaskExecutor()`, bound as a singleton `ExecutorService` in the core injector).
- Do not touch the Bukkit API from async threads, except documented safe calls (Adventure `sendMessage`, the scheduler). After a future completes, jump back to the main thread with `Bukkit.getScheduler().runTask(plugin, ...)`; see `EconomyCommand.handleTransfer` and `LanguageMenu`.
- `AsyncPlayerPreLoginEvent` is the only place that blocks on a future (auth thread, with a timeout, otherwise the login is refused). Gameplay code reads only the synchronous profile cache (`ProfileService.getCached`).
- Shutdown paths wait for open saves with a timeout (`PrismarinCorePlugin.flushProfiles`) and then close resources in reverse start order.
- `MessageBus` handlers arrive on any thread: hop to the main thread before touching Bukkit.
- The chat event is async: no world or entity access from it.

## Module pattern: a new Paper module on PrismarinCore

1. **Create the module**: `include(":<name>-paper")` in `settings.gradle.kts`, and a `build.gradle.kts` like the one of `lobby-paper`:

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

   `inputs.property("version", version)` matters: without it the build cache keeps a `plugin.yml` with the old version after a version change.

2. **`plugin.yml`**: `depend: [PrismarinCore]`, `api-version: "1.21"`, `version: "${version}"`, and every command and permission declared. No `libraries:` entries: the core is the library host, and all classes of `api`, `shared` and `core-paper` come from the core's plugin classloader at runtime.
3. **Bootstrap**: build a child injector in `onEnable` and get everything through it:

```java
injector = CoreApi.get().injector().createChildInjector(new MyModule(this));
```

   Bind your own services in the `AbstractModule`. Core services (`ProfileService`, `LocaleService`, `EconomyService`, `MenuService`, `SidebarManager`, `MessageBus`, `ExecutorService`, `MiniMessage`) resolve from the parent automatically.
4. **Clean up**: `onDisable` in reverse order: undo registrations (`unsubscribe()` on the `Subscription` of `SidebarService.register` and the like), unregister channels, drop references. Never close core resources, they belong to the core.
5. **Texts**: add all keys with the module prefix to `core-paper/src/main/resources/messages_de.yml` **and** `messages_en.yml` (the key sets must stay identical).
6. **Distribution**: add a `from(...)` block to the `dist` task of the root build, so the jar ends up in `dist/`.

## Other rules

- Config files through Configurate YAML; write the defaults on the first start or copy a resource seed (patterns: `ConfigLoader`, `YamlServerDirectory`, `LocationsFile`).
- Records for immutable data, `sealed interface` for parse and result types (pattern: `EconomyCommandParser.Result`).
- Keep parsing and calculation apart from Bukkit, so they stay unit testable (`EconomyCommandParser`, `TeamSortKeys`, `XpProgressBar`, `MenuLayout`).
- Tests: JUnit 5 and Mockito. Every new pure logic class gets tests, classes bound to Bukkit stay thin.
