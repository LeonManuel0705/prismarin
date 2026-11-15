package net.prismarin.velocity.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyService;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.profile.PlayerProfile;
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
