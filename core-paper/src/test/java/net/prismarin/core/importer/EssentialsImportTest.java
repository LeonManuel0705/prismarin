// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.home.Home;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.warp.WarpStore;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EssentialsImportTest {

    private static final UUID ALEX = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final ImportOptions NORMAL = new ImportOptions(false, false);
    private static final ImportOptions DRY = new ImportOptions(true, false);

    @TempDir
    Path directory;

    private final List<String> said = new ArrayList<>();
    private final Deque<Runnable> waiting = new ArrayDeque<>();
    private final Set<String> installed = new HashSet<>(Set.of("Essentials", "EssentialsSpawn"));
    private final Audience sender = new Audience() {
        @Override
        public void sendMessage(Component message) {
            said.add(PlainTextComponentSerializer.plainText().serialize(message));
        }
    };
    private Path plugins;
    private Path data;
    private DocumentStore documents;
    private EssentialsFolder folder;
    private final List<String> logged = new ArrayList<>();
    private boolean lobbyServer;
    private int refreshes;

    @BeforeEach
    void setUp() {
        plugins = directory.resolve("plugins");
        data = plugins.resolve("PrismarinCore");
        documents = new JsonFileDocumentStore(directory.resolve("storage"));
        folder = new EssentialsFolder(plugins);
    }

    @Test
    void theImportSaysWhatItDidAndWhatIsLost() throws IOException {
        folder.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("_x", 2))
                .warp("shop", EssentialsFolder.WORLD, "world", 3).warpPermissions(false)
                .spawn(EssentialsFolder.HUB, "spawn", 4);

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertSaid("Importing", "as survival-1");
        assertSaid("Homes: 2 new, 0 already there, 0 imported earlier, 0 skipped, players with new homes: 1");
        assertSaid("Warps: 1 new, 0 already there, 0 imported earlier, 0 skipped");
        assertSaid("Spawn: new in spawn");
        assertSaid("default-world in spawn.yml: spawn, so /spawn leads there from every world without its own spawn");
        assertSaid("Names that had to change: _x \u00bb x");
        assertSaid("Warps without a permission: 1. Everyone with prismarin.warps.use can use them");
        assertSaid("Import finished. You can restart the server now.",
                "Until then, change no homes, warps or spawn in EssentialsX.");
        assertSaid("balances, kits and mail are not imported", "Essentials");
        assertSaid("To keep EssentialsX, set homes, warps and spawn");
        assertTrue(said.stream().noneMatch(line -> line.contains("Storage is") || line.contains("servers.yml")
                || line.contains("without EssentialsX") || line.contains("--again")
                || line.contains("storage failures")), said.toString());
        assertEquals(1, refreshes);
        List<String> lists = lists();
        assertEquals(1, lists.size());
        assertTrue(lists.getFirst().matches("essentials-\\d{4}-\\d{2}-\\d{2}-\\d{6}\\.log"), lists.getFirst());
        List<String> lines = Files.readAllLines(data.resolve("imports").resolve(lists.getFirst()));
        assertTrue(lines.getFirst().startsWith("EssentialsX import on survival-1 from "), lines.getFirst());
        assertTrue(lines.contains("new: home _x of " + ALEX + " (Alex) as x at world 2 64 0"), lines.toString());
        assertTrue(lines.contains("new: warp shop at world 3 64 0"), lines.toString());
        assertTrue(lines.get(lines.size() - 3).startsWith("result: homes 2 new"), lines.toString());
        assertTrue(lines.get(lines.size() - 2).startsWith("warning: warps without a permission: 1, everyone with "),
                lines.toString());
        assertTrue(lines.getLast().startsWith("warning: balances, kits and mail are not imported"), lines.getLast());
    }

    @Test
    void aSecondRunNamesWhatCameEarlierAndWhatMovedSince() {
        folder.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("base", 2))
                .warp("shop", EssentialsFolder.WORLD, "world", 3).warpPermissions(false)
                .spawn(EssentialsFolder.HUB, "spawn", 4);
        EssentialsImport service = service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of());
        run(service, NORMAL);
        new HomeStore(documents).delete(ALEX, "base", home -> true);
        folder.user(ALEX, EssentialsFolder.home("home", 50), EssentialsFolder.home("base", 2));
        said.clear();

        run(service, NORMAL);

        assertSaid("Homes: 0 new, 0 already there, 1 imported earlier, 0 skipped");
        assertSaid("Warps: 0 new, 0 already there, 1 imported earlier, 0 skipped");
        assertSaid("Spawn: imported earlier, in spawn");
        assertSaid("Moved in EssentialsX since the import and not taken over: homes 1, warps 0");
        assertSaid("What was imported earlier stays as it is", "--again brings back what is missing");
        folder.spawn(EssentialsFolder.HUB, "spawn", 40);

        run(service, NORMAL);

        assertSaid("Spawn: moved in EssentialsX since the import, now in spawn, not taken over. "
                + "Set it with /setspawn");
    }

    @Test
    void theLobbyAsMainWorldStaysTheDefault() {
        lobbyServer = true;
        folder.spawn(EssentialsFolder.HUB, "spawn", 4);

        run(service("lobby-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertSaid("Spawn: new in spawn");
        assertSaid("default-world in spawn.yml stays empty. If /spawn should lead to spawn from every world without "
                + "its own spawn, enter that world there");
        assertFalse(Files.exists(data.resolve("spawn.yml")));
    }

    @Test
    void storageFailuresNeverEndWithAGoAhead() {
        folder.user(ALEX, EssentialsFolder.home("home", 1), EssentialsFolder.home("base", 2));
        DocumentStore working = documents;
        documents = mock(DocumentStore.class, delegatesTo(working));
        doThrow(new IllegalStateException("connection lost")).when(documents)
                .update(eq(ImportLedger.COLLECTION), any(), any());

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertSaid("Homes: 2 new");
        assertSaid("Not complete, storage failures: 2. Please run the import again.");
        assertTrue(said.stream().noneMatch(line -> line.contains("finished")), said.toString());

        said.clear();
        documents = working;
        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertSaid("Homes: 0 new, 2 already there, 0 imported earlier");
        assertSaid("Import finished.");
    }

    @Test
    void theClosingWarningsReachTheConsoleToo() throws IOException {
        installed.add("HuskHomes");
        folder.user(UUID.nameUUIDFromBytes(new byte[] {1}), EssentialsFolder.home("home", 1))
                .warp("shop", EssentialsFolder.WORLD, "world", 3).warpPermissions(false);
        List<String> warnings = List.of("many players have offline mode ids", "warps without a permission: 1",
                "even without EssentialsX, HuskHomes keeps", "balances, kits and mail are not imported");

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertSaid("Many players have offline mode ids.");
        List<String> lines = Files.readAllLines(data.resolve("imports").resolve(lists().getFirst()));
        for (String warning : warnings) {
            assertEquals(1, logged.stream().filter(line -> line.contains(warning)).count(), logged.toString());
            assertEquals(1, lines.stream().filter(line -> line.startsWith("warning: " + warning)).count(),
                    lines.toString());
        }

        logged.clear();
        service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()).start(mock(ConsoleCommandSender.class),
                Locale.ENGLISH, NORMAL);
        drain();

        assertEquals(1, logged.size());
        assertTrue(logged.getFirst().contains("; list in "), logged.getFirst());
    }

    @Test
    void aDryRunLeavesOnlyItsList() {
        folder.user(ALEX, EssentialsFolder.home("home", 1)).spawn(EssentialsFolder.HUB, "spawn", 4);

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), DRY);

        assertSaid("Dry run for", "nothing is changed");
        assertSaid("Homes: 1 new,");
        assertSaid("Dry run finished, nothing was changed.");
        assertEquals(0, refreshes);
        assertEquals(List.of(), documents.collections());
        assertFalse(Files.exists(data.resolve("homes.yml")));
        assertFalse(Files.exists(data.resolve("spawn.yml")));
        assertEquals(1, lists().size());
        assertTrue(lists().getFirst().endsWith("-dry-run.log"), lists().getFirst());
    }

    @Test
    void aServerWithoutItsOwnIdIsRefused() {
        folder.user(ALEX, EssentialsFolder.home("home", 1));

        for (String id : List.of("unknown", " Unknown ", "")) {
            said.clear();
            run(service(id, CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

            assertEquals(1, said.size());
            assertSaid("Set server-id in config.yml first");
        }
        assertEquals(List.of(), documents.collections());
        assertEquals(List.of(), lists());
    }

    @Test
    void localStorageAndAMissingServerAreNamed() {
        folder.user(ALEX, EssentialsFolder.home("home", 1));

        run(service("survival-9", CoreConfig.StorageMode.SQLITE, Map.of()), DRY);

        assertSaid("Storage is SQLITE", "on this server only", "set it up before the import");
        assertSaid("survival-9 is missing in servers.yml");
    }

    @Test
    void withoutTheFolderNothingStarts() throws IOException {
        Files.delete(plugins.resolve("Essentials"));

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertEquals(1, said.size());
        assertSaid("does not exist");
        assertEquals(List.of(), lists());
    }

    @Test
    void aBrokenSettingsFileStopsTheImport() throws IOException {
        folder.user(ALEX, EssentialsFolder.home("home", 1));
        Files.createDirectories(data);
        Files.writeString(data.resolve("homes.yml"), "scope: [\n");

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertEquals(1, said.size());
        assertSaid("homes.yml is no valid YAML");
        assertEquals(List.of(), documents.collections());
    }

    @Test
    void theHomesScopeAndLobbyWorldsComeFromTheFiles() throws IOException {
        lobbyServer = true;
        folder.user(ALEX, EssentialsFolder.home("home", 1)).spawn(EssentialsFolder.HUB, "spawn", 4);
        run(service("survival-2", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);
        Files.createDirectories(data);
        Files.writeString(data.resolve("homes.yml"), "scope: server\n");
        Files.writeString(data.resolve("spawn.yml"), "lobby-worlds:\n- spawn\n");
        said.clear();

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of()), NORMAL);

        assertEquals(List.of("home", "home"), new HomeStore(documents).all(ALEX).stream()
                .map(Home::name).toList());
        assertSaid("Spawn: spawn is a lobby world");
    }

    @Test
    void whatKeepsTheModulesOffIsNamed() {
        installed.add("HuskHomes");

        run(service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of("spawn", false)), NORMAL);

        assertSaid("Even without EssentialsX, HuskHomes keeps these modules off: homes, warps.");
        assertSaid("Switched off in config.yml: spawn.");
    }

    @Test
    void onlyOneImportRunsAtATime() {
        folder.user(ALEX, EssentialsFolder.home("home", 1));
        EssentialsImport service = service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of());

        service.start(sender, Locale.ENGLISH, NORMAL);
        service.start(sender, Locale.ENGLISH, NORMAL);

        assertEquals(1, waiting.size());
        assertSaid("An import is already running.");
        drain();
        service.start(sender, Locale.ENGLISH, NORMAL);
        assertEquals(1, waiting.size());
    }

    @Test
    void aShutdownEndsTheImportWithAHint() {
        folder.user(ALEX, EssentialsFolder.home("home", 1));
        EssentialsImport service = service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of());
        service.stop();

        run(service, NORMAL);

        assertSaid("Import stopped after 0 of 1 players. Run it again to finish it.");
        assertTrue(said.stream().noneMatch(line -> line.contains("finished.")), said.toString());
        assertEquals(0, refreshes);
        assertEquals(List.of(), documents.collections());
    }

    @Test
    void germanAdminsReadGerman() {
        folder.user(ALEX, EssentialsFolder.home("home", 1));
        EssentialsImport service = service("survival-1", CoreConfig.StorageMode.MYSQL, Map.of());

        service.start(sender, Locale.GERMAN, NORMAL);
        drain();

        assertSaid("Homes: 1 neu, 0 schon da, 0 fr\u00fcher importiert, 0 \u00fcbersprungen, "
                + "Spieler mit neuen Homes: 1");
        assertSaid("Import fertig. Du kannst den Server jetzt neu starten.");
    }

    private void run(EssentialsImport service, ImportOptions options) {
        service.start(sender, Locale.ENGLISH, options);
        drain();
    }

    private void drain() {
        while (!waiting.isEmpty()) {
            waiting.poll().run();
        }
        assertTrue(said.stream().noneMatch(line -> line.contains("%") || line.contains("</")), said.toString());
    }

    private void assertSaid(String... parts) {
        assertTrue(said.stream().anyMatch(line -> Stream.of(parts).allMatch(line::contains)),
                List.of(parts) + " in " + said);
    }

    private List<String> lists() {
        Path imports = data.resolve("imports");
        return Files.exists(imports) ? List.copyOf(EssentialsFolder.contents(imports).keySet()) : List.of();
    }

    private EssentialsImport service(String serverId, CoreConfig.StorageMode storage, Map<String, Boolean> modules) {
        CoreConfig config = new CoreConfig(serverId, storage, "", "", false, "", 0, "", "en", Branding.DEFAULT,
                List.of(Currency.COINS), Currency.COINS, modules, Map.of(), true, SqlSettings.DEFAULT);
        ExecutorService executor = mock(ExecutorService.class);
        doAnswer(invocation -> waiting.add(invocation.getArgument(0))).when(executor).execute(any());
        return new EssentialsImport(new Host(), config, CompatibilitySettings.DEFAULT, new Servers(),
                new HomeStore(documents), new WarpStore(documents), new SpawnStore(documents),
                new ImportLedger(documents), new YamlLocaleService(directory.resolve("texts"), "en",
                BrandingTags.formatter(Branding.DEFAULT)), executor);
    }

    private static final class Servers implements ServerDirectory {

        @Override
        public List<NetworkServer> servers() {
            return List.of();
        }

        @Override
        public Optional<NetworkServer> byName(String name) {
            return Set.of("survival-1", "survival-2").contains(name)
                    ? Optional.of(new NetworkServer(name, name, "127.0.0.1", 25566, "survival", Map.of()))
                    : Optional.empty();
        }
    }

    private final class Host implements ImportHost {

        @Override
        public Path pluginsFolder() {
            return plugins;
        }

        @Override
        public Path dataFolder() {
            return data;
        }

        @Override
        public Logger logger() {
            Logger logger = Logger.getAnonymousLogger();
            logger.setUseParentHandlers(false);
            logger.addHandler(new Handler() {
                @Override
                public void publish(LogRecord entry) {
                    logged.add(entry.getMessage());
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            });
            return logger;
        }

        @Override
        public ImportWorlds worlds() {
            return new ImportWorlds(List.of(new ImportWorlds.Loaded(EssentialsFolder.WORLD, "world"),
                    new ImportWorlds.Loaded(EssentialsFolder.HUB, "spawn")), lobbyServer, Set.of());
        }

        @Override
        public boolean installed(String plugin) {
            return installed.contains(plugin);
        }

        @Override
        public void imported() {
            refreshes++;
        }
    }
}
