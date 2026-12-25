// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.maintenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.admin.MaintenanceOverview;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.admin.MaintenanceWindow;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.api.server.ServerGroup;
import net.prismarin.core.bridge.PrismarinPlaceholders;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.shared.text.LoreWrap;
import org.bukkit.permissions.Permissible;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaintenanceLabelsTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final MaintenanceTarget SERVER = MaintenanceTarget.server("bw-1");
    private static final MaintenanceTarget OTHER = MaintenanceTarget.server("bw-2");
    private static final MaintenanceTarget GROUP = MaintenanceTarget.group("bedwars");
    private static final NetworkServer BEDWARS = network("bw-1", "bedwars");
    private static final Permissible NOBODY = viewer();

    @TempDir
    Path folder;

    private MaintenanceOverview overview = MaintenanceOverview.EMPTY;
    private MaintenanceLabels labels;

    @BeforeEach
    void setUp() {
        ServerDirectory directory = directory(List.of(BEDWARS, network("bw-2", "bedwars"),
                network("lobby", "lobby")));
        labels = new MaintenanceLabels(new YamlLocaleService(folder, "en",
                BrandingTags.formatter(Branding.DEFAULT)), directory, () -> overview,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static NetworkServer network(String name, String group) {
        return new NetworkServer(name, name, "localhost", 25565, group, Map.of());
    }

    private static ServerDirectory directory(List<NetworkServer> known) {
        return new ServerDirectory() {
            @Override
            public List<NetworkServer> servers() {
                return known;
            }

            @Override
            public List<ServerGroup> groups() {
                return List.of(new ServerGroup("empty", "Empty", Map.of()));
            }

            @Override
            public Optional<NetworkServer> byName(String name) {
                return known.stream().filter(server -> server.name().equalsIgnoreCase(name)).findFirst();
            }
        };
    }

    private static MaintenanceWindow window(MaintenanceTarget target, String kind, String reason, Duration start,
                                            Duration end, boolean blockOnly) {
        return new MaintenanceWindow(target.id() + start + kind, target, kind, reason, NOW.plus(start),
                Optional.ofNullable(end).map(NOW::plus), "Leon", !start.isPositive(), blockOnly);
    }

    private static MaintenanceWindow active(MaintenanceTarget target, Duration left) {
        return window(target, "", "", Duration.ofMinutes(-5), left, false);
    }

    private static MaintenanceWindow planned(MaintenanceTarget target, Duration start) {
        return window(target, "", "", start, null, false);
    }

    private static MaintenanceWindow plugin(MaintenanceTarget target) {
        return window(target, "", "Reset", Duration.ofMinutes(-1), null, true);
    }

    private static Permissible viewer(String... granted) {
        Permissible viewer = mock(Permissible.class);
        when(viewer.isPermissionSet(anyString())).thenAnswer(call -> Set.of(granted).contains(call.getArgument(0)));
        when(viewer.hasPermission(anyString())).thenAnswer(call -> Set.of(granted).contains(call.getArgument(0)));
        return viewer;
    }

    private void show(MaintenanceWindow... windows) {
        overview = new MaintenanceOverview(List.of(windows));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private List<String> card(Locale locale, Permissible viewer) {
        return labels.card(locale, BEDWARS, viewer).stream().map(MaintenanceLabelsTest::plain).toList();
    }

    private Optional<String> server() {
        return labels.server(Locale.ENGLISH, BEDWARS).map(MaintenanceLabelsTest::plain);
    }

    private Optional<String> group() {
        return labels.group(Locale.ENGLISH, "bedwars").map(MaintenanceLabelsTest::plain);
    }

    @Test
    void everyPhaseHasItsTextInBothLanguages() {
        show(planned(SERVER, Duration.ofSeconds(8 * 60 - 20)));
        assertEquals(List.of("Maintenance in 8 min", ""), card(Locale.ENGLISH, NOBODY));
        assertEquals(List.of("Wartung in 8 min", ""), card(Locale.GERMAN, NOBODY));

        show(active(SERVER, Duration.ofSeconds(80 * 60 - 1)));
        assertEquals(List.of("In maintenance, 1 h 20 min left", ""), card(Locale.ENGLISH, NOBODY));
        assertEquals(List.of("In Wartung, noch 1 h 20 min", ""), card(Locale.GERMAN, NOBODY));

        show(active(SERVER, null));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, NOBODY));
        assertEquals(List.of("In Wartung", ""), card(Locale.GERMAN, NOBODY));
    }

    @Test
    void germanDaysAfterInAreDative() {
        show(planned(SERVER, Duration.ofHours(51)));
        assertEquals(List.of("Wartung in 2 Tagen 3 h", ""), card(Locale.GERMAN, NOBODY));
        assertEquals(List.of("Maintenance in 2 days 3 h", ""), card(Locale.ENGLISH, NOBODY));
        show(active(SERVER, Duration.ofHours(51)));
        assertEquals(List.of("In Wartung, noch 2 Tage 3 h", ""), card(Locale.GERMAN, NOBODY));
    }

    @Test
    void whatRunsComesBeforeWhatIsPlanned() {
        show(planned(SERVER, Duration.ofMinutes(8)), active(MaintenanceTarget.NETWORK, null));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, NOBODY));
        assertEquals(Optional.of("In maintenance"), server());
    }

    @Test
    void withoutAReadModelNothingIsAdded() {
        assertEquals(List.of(), card(Locale.ENGLISH, viewer("prismarin.maintenance.bypass")));
        assertEquals(Optional.empty(), server());
        assertEquals(Optional.empty(), group());
    }

    @Test
    void theLobbyShowsOnlyWhatRuns() {
        show(planned(SERVER, Duration.ofMinutes(8)), planned(GROUP, Duration.ofMinutes(9)));
        assertEquals(Optional.empty(), server());
        assertEquals(Optional.empty(), group());
    }

    @Test
    void theReasonIsPlainTextAndWrapped() {
        String tags = "<red>Boom</red> <click:run_command:'/op'>x</click>";
        show(window(SERVER, "", "§c" + tags, Duration.ofMinutes(-5), null, false));
        List<Component> lines = labels.card(Locale.ENGLISH, BEDWARS, NOBODY);
        assertEquals("Reason » " + tags, String.join(" ", lines.subList(1, lines.size() - 1).stream()
                .map(MaintenanceLabelsTest::plain).toList()));
        lines.forEach(MaintenanceLabelsTest::assertNoClick);

        show(window(SERVER, "", "Database update ".repeat(12) + "x".repeat(80), Duration.ofMinutes(5), null, false));
        List<String> wrapped = card(Locale.ENGLISH, NOBODY);
        assertTrue(wrapped.size() > 6, wrapped.toString());
        wrapped.forEach(line -> assertTrue(line.length() <= LoreWrap.WIDTH, line));
        assertTrue(wrapped.get(1).startsWith("Reason » Database"), wrapped.toString());
    }

    private static void assertNoClick(Component component) {
        assertNull(component.clickEvent());
        component.children().forEach(MaintenanceLabelsTest::assertNoClick);
    }

    @Test
    void aReasonOfColourCodesOnlyLeavesNoLine() {
        show(window(SERVER, "", " §c §l", Duration.ofMinutes(-5), null, false));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, NOBODY));
    }

    @Test
    void staffWhoMayJoinReadThatTheyHaveAccess() {
        List<String> open = List.of("In maintenance", "● You have access", "");
        List<String> closed = List.of("In maintenance", "");
        show(window(SERVER, "event", "", Duration.ofMinutes(-5), null, false));
        for (String node : List.of("bypass", "join.event", "join.event.server.bw-1", "join.event.group.bedwars")) {
            assertEquals(open, card(Locale.ENGLISH, viewer("prismarin.maintenance." + node)), node);
        }
        for (String node : List.of("join.update", "join.event.server.bw-2", "join.event.group.lobby")) {
            assertEquals(closed, card(Locale.ENGLISH, viewer("prismarin.maintenance." + node)), node);
        }

        show(window(SERVER, "event", "", Duration.ofMinutes(5), null, false));
        assertEquals(List.of("Maintenance in 5 min", ""),
                card(Locale.ENGLISH, viewer("prismarin.maintenance.bypass")));
    }

    @Test
    void accessNeedsEveryClosureOpen() {
        Permissible joiner = viewer("prismarin.maintenance.join.event");
        MaintenanceWindow event = window(SERVER, "event", "", Duration.ofMinutes(-5), null, false);
        show(event, plugin(GROUP));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, joiner));
        show(event, active(MaintenanceTarget.NETWORK, null));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, joiner));
        show(event, active(OTHER, null));
        assertEquals(List.of("In maintenance", "● You have access", ""), card(Locale.ENGLISH, joiner));
    }

    @Test
    void anOperatorWithoutTheNodeIsNotPromisedAccess() {
        Permissible operator = mock(Permissible.class);
        when(operator.hasPermission(anyString())).thenReturn(true);
        show(active(SERVER, null));
        assertEquals(List.of("In maintenance", ""), card(Locale.ENGLISH, operator));
    }

    @Test
    void aGroupIsClosedAsAWholeOrWithAllItsServers() {
        show(active(SERVER, Duration.ofMinutes(30)));
        assertEquals(Optional.empty(), group());

        show(active(SERVER, Duration.ofMinutes(30)), active(OTHER, Duration.ofMinutes(10)));
        assertEquals(Optional.of("In maintenance, 10 min left"), group());

        show(active(GROUP, Duration.ofMinutes(30)));
        assertEquals(Optional.of("In maintenance, 30 min left"), group());

        show(active(MaintenanceTarget.NETWORK, null));
        assertEquals(Optional.of("In maintenance"), group());
    }

    @Test
    void aClosureByAPluginIsNoMaintenance() {
        show(plugin(SERVER), plugin(GROUP), plugin(MaintenanceTarget.NETWORK));
        assertEquals(List.of(), card(Locale.ENGLISH, NOBODY));
        assertEquals(Optional.empty(), server());
        assertEquals(Optional.empty(), group());
        assertEquals("", placeholder("maintenance"));
        assertEquals("", placeholder("maintenance_bw-1"));

        show(active(SERVER, null), plugin(OTHER));
        assertEquals(Optional.empty(), group());

        show(plugin(SERVER), active(GROUP, Duration.ofMinutes(5)));
        assertEquals(Optional.of("In maintenance, 5 min left"), server());
    }

    private String placeholder(String params) {
        return new PrismarinPlaceholders(null, null, null, MaintenanceLabelsTest::plain, labels)
                .resolve(null, params);
    }

    @Test
    void placeholdersAnswerForTheNetworkAServerAndAGroup() {
        assertEquals("", placeholder("maintenance"));
        assertEquals("", placeholder("maintenance_bw-1"));
        assertEquals("", placeholder("maintenance_bedwars"));
        assertEquals("", placeholder("maintenance_empty"));
        assertNull(placeholder("maintenance_unknown"));

        show(active(SERVER, Duration.ofMinutes(80)));
        assertEquals("", placeholder("maintenance"));
        assertEquals("In maintenance, 1 h 20 min left", placeholder("maintenance_BW-1"));
        assertEquals("", placeholder("maintenance_bedwars"));

        show(planned(GROUP, Duration.ofMinutes(8)));
        assertEquals("Maintenance in 8 min", placeholder("maintenance_bw-2"));
        assertEquals("Maintenance in 8 min", placeholder("maintenance_bedwars"));

        show(planned(MaintenanceTarget.NETWORK, Duration.ofMinutes(8)));
        assertEquals("Maintenance in 8 min", placeholder("maintenance"));
        show(active(MaintenanceTarget.NETWORK, null));
        assertEquals("In maintenance", placeholder("maintenance"));
    }

    @Test
    void withoutMaintenanceLabelsThePlaceholderIsUnknown() {
        assertNull(new PrismarinPlaceholders(null, null, null, MaintenanceLabelsTest::plain, null)
                .resolve(null, "maintenance"));
    }
}
