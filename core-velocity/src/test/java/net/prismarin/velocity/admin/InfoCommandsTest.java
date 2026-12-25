// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.shared.admin.AuditLog;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.messaging.RedisMessageBus;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InfoCommandsTest {

    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private final ProxyServer proxy = mock(ProxyServer.class);
    private final Player admin = mock(Player.class);
    private final VanishRegistry vanish = new VanishRegistry();
    private AdminContext context;

    private static final class Keys implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public String raw(String key, Locale locale) {
            return key;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }

    @BeforeEach
    void setUp() {
        when(admin.getUniqueId()).thenReturn(ADMIN);
        when(proxy.getPlayer(ADMIN)).thenReturn(Optional.of(admin));
        context = new AdminContext(proxy, null, new ProxyMessages(new Keys(), Locale.ENGLISH,
                new PlayerLocaleRegistry()), vanish, null, null, null, null, null);
    }

    private static Player staff(Set<String> permissions) {
        Player staff = mock(Player.class);
        when(staff.getUniqueId()).thenReturn(UUID.randomUUID());
        when(staff.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.getArgument(0)));
        return staff;
    }

    @Test
    void aVanishedPlayerLooksOfflineInPlayerInfoForStaffWhoCannotSeeHim() {
        vanish.update(ADMIN, true, 1);

        assertTrue(InfoCommands.visibleOnline(context, staff(Set.of("prismarin.staff.pinfo")), ADMIN).isEmpty());
        assertEquals(Optional.of(admin), InfoCommands.visibleOnline(context,
                staff(Set.of("prismarin.staff.pinfo", VanishRegistry.SEE_PERMISSION)), ADMIN));
    }

    private final RedisMessageBus bus = mock(RedisMessageBus.class);
    private final AuditLog audit = mock(AuditLog.class);
    private final CommandSource console = mock(CommandSource.class);

    private void netexec() {
        CoreConfig config = mock(CoreConfig.class);
        when(config.redisEnabled()).thenReturn(true);
        CoreServices services = mock(CoreServices.class);
        when(services.config()).thenReturn(config);
        when(services.messageBus()).thenReturn(bus);
        when(services.audit()).thenReturn(audit);
        when(console.hasPermission("prismarin.staff.netexec")).thenReturn(true);
        SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
        when(invocation.source()).thenReturn(console);
        when(invocation.arguments()).thenReturn(new String[] {"all", "say", "hi"});
        InfoCommands.netExec(new AdminContext(proxy, services, new ProxyMessages(new Keys(), Locale.ENGLISH,
                new PlayerLocaleRegistry()), vanish, null, null, null, null, null)).execute(invocation);
    }

    @Test
    void netexecSendsNothingWhileRedisIsNotConnected() {
        netexec();

        verify(console).sendMessage(Component.text("netexec.not-connected"));
        verify(bus, never()).send(anyString(), anyString());
        verifyNoInteractions(audit);
    }

    @Test
    void netexecIsRecordedOnceRedisHasTheCommand() {
        CompletableFuture<Long> sent = new CompletableFuture<>();
        when(bus.connected()).thenReturn(true);
        when(bus.send(InfoCommands.NETEXEC_CHANNEL, "{\"target\":\"all\",\"command\":\"say hi\",\"actor\":\"Console\"}"))
                .thenReturn(sent);

        netexec();
        verify(console, never()).sendMessage(any(Component.class));
        verifyNoInteractions(audit);

        sent.complete(2L);
        verify(console).sendMessage(Component.text("netexec.sent"));
        verify(audit).record("Console", "netexec", "all", "say hi");
    }

    @Test
    void netexecSaysWhenItIsUnclearWhetherTheCommandArrived() {
        CompletableFuture<Long> silent = new CompletableFuture<>();
        when(bus.connected()).thenReturn(true);
        when(bus.send(anyString(), anyString())).thenReturn(silent,
                CompletableFuture.failedFuture(new IllegalStateException("connection reset")));

        netexec();
        verify(console, after(1_000L).never()).sendMessage(any(Component.class));
        verify(console, timeout(5_000L)).sendMessage(Component.text("netexec.unclear"));
        assertTrue(silent.isCompletedExceptionally());

        netexec();
        verify(console, times(2)).sendMessage(Component.text("netexec.unclear"));
        verifyNoInteractions(audit);
    }

    @Test
    void netexecAnswersInBothLanguages() throws IOException {
        Map<String, String> german = PunishmentMessagesTest.texts("messages_de.yml", "netexec");
        Map<String, String> english = PunishmentMessagesTest.texts("messages_en.yml", "netexec");

        assertEquals(english.keySet(), german.keySet());
        assertTrue(english.keySet().containsAll(Set.of("not-connected", "unclear")));
    }

    @Test
    void aVisiblePlayerIsShownOnline() {
        assertEquals(Optional.of(admin), InfoCommands.visibleOnline(context, staff(Set.of()), ADMIN));
    }

    @Test
    void bansAndMutesAreAnsweredInTheLanguageOfTheViewer() throws IOException {
        Map<String, String> german = PunishmentMessagesTest.texts("messages_de.yml", "info");
        Map<String, String> english = PunishmentMessagesTest.texts("messages_en.yml", "info");

        assertEquals("ja", german.get("yes"));
        assertEquals("nein", german.get("no"));
        assertEquals("yes", english.get("yes"));
        assertEquals("no", english.get("no"));
        assertEquals(german.keySet(), english.keySet());
        assertEquals("info.yes", PlainTextComponentSerializer.plainText().serialize(
                InfoCommands.answer(context, staff(Set.of()), true)));
        assertEquals("info.no", PlainTextComponentSerializer.plainText().serialize(
                InfoCommands.answer(context, staff(Set.of()), false)));
    }

    @Test
    void balancesAreGroupedTheWayTheViewerWritesNumbers() {
        Currency coins = new Currency("coins");
        Currency gems = new Currency("gems");
        EconomyService economy = mock(EconomyService.class);
        when(economy.currencies()).thenReturn(List.of(coins, gems));
        PlayerProfile profile = PlayerProfile.create(ADMIN, "Admin", "de");
        profile.balance(coins, 1_234_567L);
        profile.balance(gems, 12L);

        assertEquals("coins 1.234.567, gems 12", InfoCommands.balances(economy, profile, Locale.GERMAN));
        assertEquals("coins 1,234,567, gems 12", InfoCommands.balances(economy, profile, Locale.ENGLISH));
    }
}
