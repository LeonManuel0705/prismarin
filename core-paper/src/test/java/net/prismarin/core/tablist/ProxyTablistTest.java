// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.tablist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.configuration.ServerConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.compat.Compatibility;
import net.prismarin.core.compat.CompatibilityMode;
import org.bukkit.Server;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProxyTablistTest {

    private final List<Runnable> later = new ArrayList<>();
    private final List<String> logged = new ArrayList<>();
    private final TablistManager tablist = mock(TablistManager.class);
    private final ModuleState modules = mock(ModuleState.class);
    private final Server server = mock(Server.class);
    private final PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
    private Compatibility compatibility;
    private ProxyTablist proxy;

    @BeforeEach
    void setUp() {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                logged.add(line.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(logger);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskLater(any(), any(Runnable.class), anyLong())).thenAnswer(call -> {
            later.add(call.getArgument(1));
            return null;
        });
        create(CompatibilityMode.AUTO);
    }

    private void create(CompatibilityMode mode) {
        when(modules.mode(CoreModules.TABLIST)).thenReturn(mode);
        compatibility = new Compatibility(modules);
        proxy = new ProxyTablist(plugin, tablist, compatibility, modules);
    }

    private void join() {
        proxy.onJoin(mock(PlayerJoinEvent.class));
    }

    private void patienceEnds() {
        List.copyOf(later).forEach(Runnable::run);
    }

    @Test
    void nothingIsSentWhileTheProxyMayStillNameItsTabListPlugin() {
        proxy.start();
        join();
        verify(tablist, never()).start();

        proxy.proxySays("TAB");
        patienceEnds();

        verify(tablist, never()).start();
        assertEquals(Map.of("TAB on the proxy", List.of(CoreModules.TABLIST)),
                compatibility.overview().modulesLeft());
        assertEquals(List.of("Module tablist is off because TAB is installed on the proxy (set compatibility.tablist to"
                + " keep to keep it)"), logged);
    }

    @Test
    void aProxyWithoutATabListPluginStartsTheTabListAtOnce() {
        proxy.start();
        join();
        proxy.proxySays("");
        proxy.proxySays("");
        patienceEnds();

        verify(tablist, times(1)).start();
        assertTrue(compatibility.overview().empty());
        assertEquals(List.of(), logged);
    }

    @Test
    void anOlderProxySaysNothingAndTheTabListStarts() {
        proxy.start();
        join();
        proxy.proxySays(null);

        verify(tablist, times(1)).start();
    }

    @Test
    void withoutAProxyThatAnswersTheTabListStartsAfterAMoment() {
        proxy.start();
        join();
        join();
        assertEquals(1, later.size());
        patienceEnds();

        verify(tablist, times(1)).start();
    }

    @Test
    void aServerThatPlayersJoinDirectlyDoesNotWait() {
        when(server.getOnlineMode()).thenReturn(true);
        when(server.getServerConfig()).thenReturn(mock(ServerConfiguration.class));

        proxy.start();

        verify(tablist, times(1)).start();
    }

    @Test
    void theTabListComesAndGoesWithThePluginOnTheProxy() {
        proxy.start();
        join();
        proxy.proxySays("");
        proxy.proxySays("Velocitab");
        verify(tablist, times(1)).leave();

        proxy.proxySays(null);
        proxy.proxySays("Velocitab");
        verify(tablist, times(1)).start();
        assertEquals(1, logged.size());

        proxy.proxySays("");
        verify(tablist, times(2)).start();
        assertTrue(compatibility.overview().empty());
        assertEquals("Velocitab is no longer on the proxy, the module tablist is on again", logged.getLast());
    }

    @Test
    void keepWinsOverThePluginOnTheProxy() {
        create(CompatibilityMode.KEEP);
        proxy.start();
        proxy.proxySays("TAB");

        verify(tablist, times(1)).start();
        verify(tablist, never()).leave();
        assertEquals(Map.of("TAB on the proxy", List.of(CoreModules.TABLIST)), compatibility.overview().kept());
        assertEquals(List.of(), logged);
    }
}
