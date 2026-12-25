// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.milkbowl.vault.economy.Economy;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.core.CoreModules;
import net.prismarin.core.ModuleState;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.command.BalanceCommand;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.config.SqlSettings;
import net.prismarin.shared.locale.YamlLocaleService;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompatibilityListenerTest {

    @TempDir
    Path data;

    private final PrismarinCorePlugin plugin = mock(PrismarinCorePlugin.class);
    private final Server server = mock(Server.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final CommandMap commands = mock(CommandMap.class);
    private final Player online = mock(Player.class);
    private final Plugin essentials = plugin("Essentials");
    private final Map<String, Command> known = new HashMap<>();
    private final List<RegisteredServiceProvider<Economy>> legacy = new ArrayList<>();
    private final List<RegisteredServiceProvider<net.milkbowl.vault2.economy.Economy>> modern = new ArrayList<>();
    private final List<Runnable> nextTick = new ArrayList<>();
    private Compatibility compatibility;
    private YamlLocaleService locale;

    @BeforeEach
    void setUp() throws IOException {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getLogger()).thenReturn(logger);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(server.getServicesManager()).thenReturn(services);
        when(server.getCommandMap()).thenReturn(commands);
        when(commands.getKnownCommands()).thenReturn(known);
        doReturn(List.of(online)).when(server).getOnlinePlayers();
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(invocation -> {
            nextTick.add(invocation.getArgument(1, Runnable.class));
            return null;
        });
        when(services.getRegistrations(Economy.class)).thenAnswer(invocation -> List.copyOf(legacy));
        when(services.getRegistrations(net.milkbowl.vault2.economy.Economy.class))
                .thenAnswer(invocation -> List.copyOf(modern));
        doAnswer(invocation -> {
            Object provider = invocation.getArgument(1);
            legacy.removeIf(registration -> registration.getProvider() == provider);
            modern.removeIf(registration -> registration.getProvider() == provider);
            return null;
        }).when(services).unregister(any(Class.class), any());
        Files.writeString(data.resolve("messages_en.yml"), """
                hint:
                  nick: "<gray>Turn it off with</gray> <color:#22D3EE>/nick auto</color>"
                """);
        locale = new YamlLocaleService(data, "en");
    }

    @Test
    void anEconomyOnTheLegacyApiAloneMakesPrismarinLeaveBothApis() {
        legacy.add(provider(Economy.class, plugin, ServicePriority.Lowest));
        modern.add(provider(net.milkbowl.vault2.economy.Economy.class, plugin, ServicePriority.Lowest));
        legacy.add(provider(Economy.class, essentials, ServicePriority.Normal));

        listener(CompatibilityMode.AUTO).onServerLoad(mock(ServerLoadEvent.class));

        assertTrue(modern.isEmpty());
        assertEquals(List.of(essentials), legacy.stream().map(RegisteredServiceProvider::getPlugin).toList());
        assertEquals(Map.of("Essentials", List.of(CoreModules.VAULT)), compatibility.overview().modulesLeft());
    }

    @Test
    void anotherEconomyLeavesNoSecondOneBehindTheMomentItRegisters() {
        legacy.add(provider(Economy.class, plugin, ServicePriority.Lowest));
        modern.add(provider(net.milkbowl.vault2.economy.Economy.class, plugin, ServicePriority.Lowest));
        CompatibilityListener listener = listener(CompatibilityMode.AUTO);
        RegisteredServiceProvider<Economy> other = provider(Economy.class, essentials, ServicePriority.Normal);
        legacy.add(other);

        ServiceRegisterEvent event = mock(ServiceRegisterEvent.class);
        doReturn(other).when(event).getProvider();
        List<String> warnings = warnings();
        listener.onServiceRegister(event);
        tick();

        assertTrue(modern.isEmpty());
        assertEquals(List.of(other), legacy);
        assertEquals(List.of("Essentials registers on Vault only, so plugins that only use the VaultUnlocked API"
                + " find no economy"), warnings);
    }

    @Test
    void anEconomyThatRegistersAfterTheStartAlsoTakesTheBalanceCommands() {
        when(plugin.getName()).thenReturn(CommandLabels.CORE_PLUGIN);
        legacy.add(provider(Economy.class, plugin, ServicePriority.Lowest));
        CompatibilityListener listener = listener(CompatibilityMode.AUTO, CompatibilityMode.AUTO);
        BalanceCommand balance = new BalanceCommand("balance", List.of("bal"), Currency.COINS, plugin,
                mock(ProfileService.class), mock(EconomyService.class), locale, mock(CoreConfig.class));
        known.put("prismarincore:balance", balance);
        known.put("prismarincore:bal", balance);
        known.put("balance", balance);
        known.put("bal", balance);
        register("CMI", "bal", false);
        listener.onServerLoad(mock(ServerLoadEvent.class));
        tick();
        tick();
        assertSame(balance, known.get("balance"));
        assertEquals(Map.of("bal", "prismarincore:bal"), compatibility.routes());

        RegisteredServiceProvider<Economy> other = provider(Economy.class, essentials, ServicePriority.Normal);
        legacy.add(other);
        ServiceRegisterEvent event = mock(ServiceRegisterEvent.class);
        doReturn(other).when(event).getProvider();
        listener.onServiceRegister(event);

        assertEquals(List.of(other), legacy);
        assertFalse(known.containsValue(balance));
        assertEquals(Map.of(), compatibility.routes());
        assertTrue(compatibility.overview().commandsLeft().isEmpty());
        verify(online, atLeastOnce()).updateCommands();
    }

    @Test
    void theVaultOnlyWarningWaitsUntilTheOtherEconomyHasRegisteredEverywhere() {
        List<String> warnings = warnings();
        legacy.add(provider(Economy.class, plugin, ServicePriority.Lowest));
        modern.add(provider(net.milkbowl.vault2.economy.Economy.class, plugin, ServicePriority.Lowest));
        CompatibilityListener listener = listener(CompatibilityMode.AUTO);
        RegisteredServiceProvider<Economy> other = provider(Economy.class, essentials, ServicePriority.Normal);
        legacy.add(other);
        ServiceRegisterEvent event = mock(ServiceRegisterEvent.class);
        doReturn(other).when(event).getProvider();

        listener.onServiceRegister(event);
        modern.add(provider(net.milkbowl.vault2.economy.Economy.class, essentials, ServicePriority.Normal));
        tick();

        assertEquals(List.of(), warnings);
    }

    @Test
    void keepStaysTheEconomyOnEveryApi() {
        legacy.add(provider(Economy.class, plugin, ServicePriority.High));
        modern.add(provider(net.milkbowl.vault2.economy.Economy.class, plugin, ServicePriority.High));
        legacy.add(provider(Economy.class, essentials, ServicePriority.Normal));

        listener(CompatibilityMode.KEEP).onServerLoad(mock(ServerLoadEvent.class));

        assertEquals(1, modern.size());
        assertEquals(2, legacy.size());
        assertEquals(Map.of("Essentials", List.of(CoreModules.VAULT)), compatibility.overview().kept());
    }

    @Test
    void aDataPackReloadGetsATakenBackNameBackOneTickLater() {
        Command other = register("EazyNick", "nick", true);
        Command own = register("PrismarinCore", "nick", false);
        CompatibilityListener listener = listener(CompatibilityMode.KEEP);
        listener.onServerLoad(mock(ServerLoadEvent.class));
        tick();
        tick();
        assertSame(own, known.get("nick"));

        known.put("nick", other);
        listener.onResourcesReloaded(mock(ServerResourcesReloadedEvent.class));
        assertSame(other, known.get("nick"));
        tick();
        assertSame(own, known.get("nick"));
        tick();

        assertEquals(Map.of("EazyNick", List.of("/nick")), compatibility.overview().kept());
        assertTrue(compatibility.overview().notKept().isEmpty());
        verify(online, times(2)).updateCommands();
    }

    @Test
    void aNameOverriddenAfterTheTakeBackIsReportedAsNotKeptAndHintsNameTheWayToPrismarin() {
        Command other = register("EazyNick", "nick", true);
        register("PrismarinCore", "nick", false);
        CompatibilityListener listener = listener(CompatibilityMode.KEEP);
        List<String> hints = new ArrayList<>();
        compatibility.whenSettled(() -> hints.add(compatibility.typed("nick")));
        listener.onServerLoad(mock(ServerLoadEvent.class));
        tick();
        known.put("nick", other);
        assertTrue(hints.isEmpty());

        tick();

        assertEquals(List.of("prismarincore:nick"),
                compatibility.overview().notKept().get("EazyNick").stream().map(LabelClaim::fallback).toList());
        assertEquals(List.of("/prismarincore:nick"), hints);
        assertEquals("<gray>Turn it off with</gray> <color:#22D3EE>/prismarincore:nick auto</color>",
                locale.raw("hint.nick", Locale.ENGLISH));
    }

    @Test
    void namesThatStayWithPrismarinLeaveTextsAlone() {
        register("PrismarinCore", "nick", true);
        listener(CompatibilityMode.AUTO).onServerLoad(mock(ServerLoadEvent.class));
        tick();
        tick();

        assertEquals("<gray>Turn it off with</gray> <color:#22D3EE>/nick auto</color>",
                locale.raw("hint.nick", Locale.ENGLISH));
        verify(online, never()).updateCommands();
    }

    private CompatibilityListener listener(CompatibilityMode mode) {
        return listener(mode, CompatibilityMode.KEEP);
    }

    private CompatibilityListener listener(CompatibilityMode mode, CompatibilityMode economyCommands) {
        CoreConfig config = new CoreConfig("lobby", CoreConfig.StorageMode.LOCAL, "", "", false, "", 0, "", "de",
                Branding.DEFAULT, List.of(Currency.COINS), Currency.COINS, Map.of(), Map.of(), true,
                SqlSettings.DEFAULT);
        CompatibilitySettings settings = new CompatibilitySettings(Map.of(CoreModules.VAULT, mode, CoreModules.NICK,
                mode, CoreModules.ECONOMY_COMMANDS, economyCommands), false, List.of());
        ModuleState modules = ModuleState.compute(config, settings, name -> false);
        compatibility = new Compatibility(modules);
        return new CompatibilityListener(plugin, compatibility, modules, locale);
    }

    private List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        plugin.getLogger().addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel() == Level.WARNING) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return warnings;
    }

    private void tick() {
        List<Runnable> due = List.copyOf(nextTick);
        nextTick.clear();
        due.forEach(Runnable::run);
    }

    private Command register(String owner, String name, boolean plain) {
        Command command = new Owned(plugin(owner), name);
        known.put(owner.toLowerCase(Locale.ROOT) + ":" + name, command);
        if (plain) {
            known.put(name, command);
        }
        return command;
    }

    private static <T> RegisteredServiceProvider<T> provider(Class<T> service, Plugin owner, ServicePriority priority) {
        return new RegisteredServiceProvider<>(service, mock(service), priority, owner);
    }

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        when(plugin.isEnabled()).thenReturn(true);
        return plugin;
    }

    private static final class Owned extends Command implements PluginIdentifiableCommand {

        private final Plugin plugin;

        Owned(Plugin plugin, String name) {
            super(name);
            this.plugin = plugin;
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }

        @Override
        public Plugin getPlugin() {
            return plugin;
        }
    }
}
