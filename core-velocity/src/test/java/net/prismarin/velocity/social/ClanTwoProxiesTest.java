// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.social;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.messaging.MessageBus;
import net.prismarin.api.social.Clan;
import net.prismarin.api.social.ClanRights;
import net.prismarin.api.social.ClanRole;
import net.prismarin.api.social.SocialResult;
import net.prismarin.shared.event.SimpleEventBus;
import net.prismarin.shared.messaging.RedisMessageBus;
import net.prismarin.shared.platform.CoreServices;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.JsonFileDocumentStore;
import net.prismarin.shared.text.TextFormatter;
import net.prismarin.velocity.admin.ModerationChannel;
import net.prismarin.velocity.admin.NickDirectory;
import net.prismarin.velocity.admin.VanishRegistry;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.slf4j.helpers.NOPLogger;

class ClanTwoProxiesTest {

    private static final class Node {

        private final ClanManager clans = new ClanManager(ClanRights.DEFAULT);
        private final ClanService service;

        private Node(DocumentStore documents, MessageBus bus) {
            CoreServices services = mock(CoreServices.class);
            when(services.events()).thenReturn(new SimpleEventBus());
            when(services.formatter()).thenReturn(TextFormatter.plain());
            VanishRegistry vanish = new VanishRegistry();
            PlayerLocaleRegistry locales = new PlayerLocaleRegistry();
            SocialContext context = new SocialContext(new Object(), mock(ProxyServer.class), NOPLogger.NOP_LOGGER,
                    services, new ProxyMessages(mock(LocaleService.class), Locale.ENGLISH, locales),
                    SocialSettings.standard(), new SocialStore(documents), vanish, new NickDirectory(null),
                    new ModerationChannel(vanish, locales), Runnable::run, false, false, false, true);
            service = new ClanService(context, clans, new ClanStore(documents, bus));
        }
    }

    @TempDir
    Path folder;

    private final UUID leader = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();
    private final UUID steve = UUID.randomUUID();
    private final RedisMessageBus redis = mock(RedisMessageBus.class);
    private boolean down;
    private DocumentStore documents;
    private Node first;
    private Node second;
    private UUID clan;

    @BeforeEach
    void setUp() {
        JsonFileDocumentStore files = new JsonFileDocumentStore(folder);
        documents = (DocumentStore) Proxy.newProxyInstance(DocumentStore.class.getClassLoader(),
                new Class<?>[]{DocumentStore.class}, (proxy, method, arguments) -> {
                    if (down) {
                        throw new IllegalStateException("the storage is down");
                    }
                    try {
                        return method.invoke(files, arguments);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        first = new Node(documents, null);
        clan = first.service.createClan(leader, "Nightowls", "OWL").join().clan().orElseThrow().id();
        assertEquals(SocialResult.SUCCESS, first.service.addMember(clan, alex, ClanRole.MEMBER).join().result());
        assertEquals(SocialResult.SUCCESS, first.service.addMember(clan, steve, ClanRole.MEMBER).join().result());
        second = new Node(documents, redis);
        assertEquals(3, second.clans.clan(clan).orElseThrow().size());
    }

    private Optional<Clan> stored() {
        return new ClanStore(documents, null).load(clan);
    }

    private static Player player(UUID uuid, String name) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getUsername()).thenReturn(name);
        return player;
    }

    @Test
    void aProxyThatMissedAKickDoesNotBringTheMemberBack() {
        first.service.removeMember(clan, alex).join();

        assertEquals(SocialResult.SUCCESS, second.service.setColor(clan, "aqua").join().result());

        assertFalse(stored().orElseThrow().contains(alex));
        assertEquals("aqua", stored().orElseThrow().color());
        assertEquals(Optional.empty(), second.clans.clanOf(alex));
        assertEquals("aqua", second.clans.clan(clan).orElseThrow().color());
    }

    @Test
    void aProxyThatMissedTheEndOfAClanDoesNotBringItBack() {
        first.service.disbandClan(clan).join();

        second.service.arrived(player(alex, "Alexander"));

        assertEquals(Optional.empty(), stored());
        assertEquals(Optional.empty(), second.clans.clan(clan));
        assertEquals(Optional.empty(), second.clans.clanOf(alex));
    }

    @Test
    void aFormerLeaderCannotEndTheClanOnAProxyThatMissedTheChange() {
        first.service.setRole(clan, alex, ClanRole.LEADER).join();

        second.service.disbandConfirmed(player(leader, "Leon")).join();

        assertEquals(alex, stored().orElseThrow().leader());
        assertEquals(alex, second.clans.clan(clan).orElseThrow().leader());

        second.service.disbandClan(clan).join();
        assertEquals(Optional.empty(), stored());
        assertEquals(Optional.empty(), second.clans.clan(clan));
    }

    @Test
    void aChangeTheStorageDidNotTakeIsWrittenWithTheNextOne() {
        down = true;
        assertEquals(SocialResult.FAILED, first.service.removeMember(clan, steve).join().result());
        assertEquals(SocialResult.FAILED, first.service.setRole(clan, alex, ClanRole.MODERATOR).join().result());
        down = false;
        second.service.setData(clan, "wars:points", "7").join();

        first.service.setColor(clan, "aqua").join();

        for (Clan now : List.of(stored().orElseThrow(), first.clans.clan(clan).orElseThrow())) {
            assertEquals(List.of(leader, alex), now.memberIds());
            assertEquals(Optional.of(ClanRole.MODERATOR), now.role(alex));
            assertEquals(Optional.of("7"), now.data("wars:points"));
            assertEquals("aqua", now.color());
        }
    }

    @Test
    void afterAGapOfRedisAllClansAreReadAgain() {
        ArgumentCaptor<Runnable> back = ArgumentCaptor.forClass(Runnable.class);
        verify(redis).onResubscribe(eq(ClanStore.CHANNEL), back.capture());
        verify(redis).subscribe(eq(ClanStore.CHANNEL), any());
        UUID eve = UUID.randomUUID();
        UUID larks = first.service.createClan(eve, "Larks", "LRK").join().clan().orElseThrow().id();
        first.service.removeMember(clan, alex).join();

        back.getValue().run();

        assertEquals(Optional.of(larks), second.clans.clanOf(eve).map(Clan::id));
        assertEquals(List.of(leader, steve), second.clans.clan(clan).orElseThrow().memberIds());

        first.service.disbandClan(clan).join();
        back.getValue().run();

        assertEquals(Optional.empty(), second.clans.clanOf(leader));
        assertTrue(second.clans.clan(larks).isPresent());
    }
}
