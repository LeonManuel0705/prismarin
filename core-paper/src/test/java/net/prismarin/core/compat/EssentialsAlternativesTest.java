// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class EssentialsAlternativesTest {

    private final List<LogRecord> records = new ArrayList<>();
    private final Logger logger = logger();

    @Test
    void essentialsNoLongerForwardsItsCommandsToPrismarin() {
        FakeEssentials essentials = new FakeEssentials();
        Plugin core = plugin("PrismarinCore");
        Plugin lobby = plugin("PrismarinLobby");

        assertTrue(EssentialsAlternatives.forget(essentials, List.of(core, lobby), logger));

        assertEquals(List.of(core, lobby), essentials.handler.removed);
        assertTrue(records.isEmpty());
    }

    @Test
    void aDifferentEssentialsOnlyLogs() {
        assertFalse(EssentialsAlternatives.forget(new Object(), List.of(plugin("PrismarinCore")), logger));
        assertFalse(EssentialsAlternatives.forget(new BrokenEssentials(), List.of(plugin("PrismarinCore")), logger));

        assertEquals(2, records.size());
        assertEquals(Level.WARNING, records.getFirst().getLevel());
        assertTrue(records.getFirst().getMessage().contains("overridden-commands"));
    }

    @Test
    void theEssentialsFamilyIsKnownByItsMainClass() {
        assertTrue(EssentialsAlternatives.family("com.earth2me.essentials.Essentials"));
        assertTrue(EssentialsAlternatives.family("com.earth2me.essentials.spawn.EssentialsSpawn"));
        assertTrue(EssentialsAlternatives.family("net.essentialsx.discord.EssentialsDiscord"));
        assertFalse(EssentialsAlternatives.family("com.Zrips.CMI.CMI"));
        assertFalse(EssentialsAlternatives.family(null));
    }

    private Logger logger() {
        Logger created = Logger.getAnonymousLogger();
        created.setUseParentHandlers(false);
        created.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return created;
    }

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }

    public static final class FakeEssentials {

        private final FakeHandler handler = new FakeHandler();

        public FakeHandler getAlternativeCommandsHandler() {
            return handler;
        }
    }

    public static final class FakeHandler {

        private final List<Plugin> removed = new ArrayList<>();

        public void removePlugin(Plugin plugin) {
            removed.add(plugin);
        }
    }

    public static final class BrokenEssentials {

        public Object getAlternativeCommandsHandler() {
            return null;
        }
    }
}
