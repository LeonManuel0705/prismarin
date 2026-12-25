// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.Prismarin;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.compat.Compatibility;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.home.HomeStore;
import net.prismarin.core.importer.EssentialsImport;
import net.prismarin.core.importer.ImportHost;
import net.prismarin.core.importer.ImportLedger;
import net.prismarin.core.spawn.SpawnStore;
import net.prismarin.core.warp.WarpStore;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismarinCommandTest {

    private static final String IMPORT = "prismarin.admin.import";
    private static final String INFO = "prismarin.admin.info";

    @TempDir
    Path directory;

    private final List<String> said = new ArrayList<>();
    private final List<Runnable> started = new ArrayList<>();
    private final CommandSender sender = mock(CommandSender.class);
    private Set<String> granted = Set.of();
    private PrismarinCommand command;

    @BeforeEach
    void setUp() {
        when(sender.hasPermission(anyString())).thenAnswer(invocation -> granted.contains(
                invocation.<String>getArgument(0)));
        doAnswer(invocation -> said.add(PlainTextComponentSerializer.plainText()
                .serialize(invocation.getArgument(0)))).when(sender).sendMessage(any(Component.class));
        ExecutorService executor = mock(ExecutorService.class);
        doAnswer(invocation -> started.add(invocation.getArgument(0))).when(executor).execute(any());
        CoreConfig config = new CoreConfig("survival-1", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "en",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        ModuleState modules = ModuleState.compute(config, CompatibilitySettings.DEFAULT, plugin -> false);
        LocaleService locale = new YamlLocaleService(directory.resolve("texts"), "en");
        JsonFileDocumentStore documents = new JsonFileDocumentStore(directory);
        EssentialsImport essentials = new EssentialsImport(mock(ImportHost.class), config,
                CompatibilitySettings.DEFAULT, mock(ServerDirectory.class), new HomeStore(documents),
                new WarpStore(documents), new SpawnStore(documents), new ImportLedger(documents), locale, executor);
        command = new PrismarinCommand(mock(PrismarinCorePlugin.class), mock(Prismarin.class), config, modules, locale,
                executor, null, mock(ProfileService.class), new Compatibility(modules), essentials);
    }

    @Test
    void theImportPermissionAloneIsEnough() {
        granted = Set.of(IMPORT);

        run("import", "essentials", "--dry-run");

        assertEquals(1, started.size());
        assertEquals(List.of(), said);
        assertEquals(List.of("import"), complete(""));
        assertEquals(List.of("essentials"), complete("import", ""));
        assertEquals(List.of("--again"), complete("import", "essentials", "--dry-run", ""));
    }

    @Test
    void theInfoPermissionDoesNotImport() {
        granted = Set.of(INFO);

        run("import", "essentials");

        assertEquals(List.of(), started);
        assertEquals(1, said.size());
        assertEquals(List.of("compat", "info", "migrate"), complete(""));
        assertEquals(List.of(), complete("import", ""));
    }

    @Test
    void theImportPermissionShowsNothingElse() {
        granted = Set.of(IMPORT);

        run("info");

        assertEquals(1, said.size());
        assertEquals(List.of(), complete("migrate", ""));
    }

    @Test
    void aTypoShowsTheUsage() {
        granted = Set.of(IMPORT);

        run("import", "essentials", "--dryrun");
        run("import");

        assertEquals(List.of(), started);
        assertEquals(2, said.size());
        assertTrue(said.getFirst().contains("/prismarin import essentials [--dry-run] [--again]"), said.getFirst());
    }

    private void run(String... args) {
        command.onCommand(sender, mock(Command.class), "prismarin", args);
    }

    private List<String> complete(String... args) {
        return command.onTabComplete(sender, mock(Command.class), "prismarin", args);
    }
}
