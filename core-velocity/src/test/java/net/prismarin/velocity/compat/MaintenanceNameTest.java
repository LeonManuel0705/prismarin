// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.PluginDescription;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.maintenance.MaintenanceModule;
import net.prismarin.velocity.maintenance.MaintenanceScope;
import org.junit.jupiter.api.Test;
import org.slf4j.helpers.NOPLogger;

class MaintenanceNameTest {

    private static final MaintenanceScope ONLY_SERVERS = new MaintenanceScope(false, true);
    private static final MaintenanceScope BOTH = new MaintenanceScope(true, true);

    private final Object prismarin = new Object();
    private final Object kennytv = new Object();
    private final FakeCommandManager manager = new FakeCommandManager();
    private final SimpleCommand command = invocation -> { };

    private ProxyCommands commands(Map<String, CompatibilityMode> modes) {
        PluginDescription description = mock(PluginDescription.class);
        when(description.getId()).thenReturn("maintenance");
        when(description.getName()).thenReturn(Optional.of("Maintenance"));
        PluginContainer container = mock(PluginContainer.class);
        when(container.getDescription()).thenReturn(description);
        return new ProxyCommands(manager, prismarin, owner -> owner == kennytv ? Optional.of(container)
                : Optional.empty(), new BackendCommands(new ModerationChannel(new VanishRegistry(),
                new PlayerLocaleRegistry()), () -> 0L), new CompatibilitySettings(modes, true, List.of()),
                NOPLogger.NOP_LOGGER);
    }

    @Test
    void withOnlyTheServerSwitchTheNameStaysWithTheOtherPlugin() {
        manager.take(kennytv, "maintenance");
        ProxyCommands commands = commands(Map.of(ProxyModules.SERVER_MAINTENANCE, CompatibilityMode.KEEP));

        assertEquals(List.of(), MaintenanceModule.register(commands, ONLY_SERVERS, command, NOPLogger.NOP_LOGGER));

        assertSame(kennytv, manager.getCommandMeta("maintenance").getPlugin());
        assertEquals(Map.of("maintenance", "Maintenance"), commands.skipped());
        assertEquals(Map.of(), commands.takenBack());
    }

    @Test
    void withTheNetworkSwitchSetToKeepTheNameIsTakenBack() {
        manager.take(kennytv, "maintenance");
        ProxyCommands commands = commands(Map.of(ProxyModules.MAINTENANCE, CompatibilityMode.KEEP));

        assertEquals(List.of("maintenance"),
                MaintenanceModule.register(commands, BOTH, command, NOPLogger.NOP_LOGGER));

        assertSame(prismarin, manager.getCommandMeta("maintenance").getPlugin());
    }

    @Test
    void aFreeNameIsUsedWithEitherSwitch() {
        assertEquals(List.of("maintenance"), MaintenanceModule.register(commands(Map.of()), ONLY_SERVERS, command,
                NOPLogger.NOP_LOGGER));
        assertSame(prismarin, manager.getCommandMeta("maintenance").getPlugin());
    }
}
