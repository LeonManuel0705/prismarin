// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.motd;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.brand.Branding;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.text.TextFormatter;
import net.prismarin.velocity.config.ProxyConfig;
import net.prismarin.velocity.config.ProxyConfigCodec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotdBuilderTest {

    private static final MotdValues ALL = new MotdValues("18:00", "1 h 20 min", "Database update");
    private static final MotdValues NO_END = new MotdValues("", "", "Database update");
    private static final MotdValues NO_REASON = new MotdValues("18:00", "1 h 20 min", "");
    private static final MotdValues NOTHING = new MotdValues("", "", "");

    private final MotdBuilder builder = new MotdBuilder();

    @Test
    void rendersTwoLineDescription() {
        assertEquals("PRISMARIN\nLobby · Creative · Minigame — 1.8 bis 1.21",
                plain(builder.description(config("", ""))));
    }

    @Test
    void rendersMaintenanceVariantWhenActive() {
        ProxyConfig config = config("<gradient:#22D3EE:#2DD4BF><b>PRISMARIN</b></gradient> <dark_gray>—</dark_gray>"
                + " <color:#FBBF24><b>Wartung</b></color>", "<gray>Bald zurück.</gray>");
        assertEquals("PRISMARIN — Wartung\nBald zurück.", plain(builder.maintenance(config, NOTHING)));
    }

    @Test
    void rendersDefaultConfigWithBrandTag() {
        MotdBuilder branded = new MotdBuilder(BrandingTags.formatter(Branding.DEFAULT));
        ProxyConfig defaults = ProxyConfigCodec.defaults();
        assertEquals("PRISMARIN\nLobby, games and more", plain(branded.description(defaults)));
        assertEquals("PRISMARIN · Maintenance\nWe are working on the network · back in 1 h 20 min",
                plain(branded.maintenance(defaults, ALL)));
        assertEquals("PRISMARIN · Maintenance\nWe are working on the network",
                plain(branded.maintenance(defaults, NO_END)));
    }

    @Test
    void textsWithoutAPlaceholderStayExactlyAsTheyWere() {
        String first = "<bold>PRISMARIN</bold>  -  <red>Closed</red>";
        String second = "<gray>- - Back soon! - -</gray>";
        TextFormatter formatter = TextFormatter.plain();
        assertEquals(formatter.format(first).append(Component.newline()).append(formatter.format(second)),
                builder.maintenance(config(first, second), NOTHING));
        assertEquals("One\n", plain(builder.maintenance(config("One", ""), NOTHING)));
    }

    @Test
    void valuesFillEveryPlaceholder() {
        assertEquals("Until 18:00, 1 h 20 min left: Database update",
                line("Until %end%, %end_relative% left: %reason%", ALL));
    }

    @Test
    void aMissingValueTakesItsPartAndOneSeparatorWithIt() {
        Map<String, String> expected = Map.of(
                "Closed · until %end% · %reason%", "Closed · Database update",
                "until %end% · Closed · %reason%", "Closed · Database update",
                "Closed · %reason% · until %end%", "Closed · Database update",
                "Closed - %reason% | back in %end_relative%", "Closed - Database update",
                "%end% » %end_relative% » Closed", "Closed",
                "Closed until %end%", "",
                "» Closed · until %end% «", "» Closed «");
        expected.forEach((text, shown) -> assertEquals(shown, line(text, NO_END), text));
        assertEquals("Closed · until 18:00", line("Closed · %reason% · until %end%", NO_REASON));
        assertEquals("Closed", line("%reason% · Closed · until %end%", NOTHING));
    }

    @Test
    void aLineWithoutAnyTextLeftLeavesNoEmptyLine() {
        assertEquals("Closed", plain(builder.maintenance(config("Closed", "<gray>»</gray> %reason%"), NOTHING)));
        assertEquals("Closed", plain(builder.maintenance(config("until %end% · %reason%", "Closed"), NOTHING)));
        assertEquals("Closed\n» Database update",
                plain(builder.maintenance(config("Closed", "<gray>»</gray> %reason%"), NO_END)));
    }

    @Test
    void withoutAnyLineLeftTheDefaultTitleIsShown() {
        MotdBuilder branded = new MotdBuilder(BrandingTags.formatter(Branding.DEFAULT));
        assertEquals("PRISMARIN · Maintenance",
                plain(branded.maintenance(config("until %end%", "<gray>»</gray> %reason%"), NOTHING)));
        assertEquals("\n", plain(branded.maintenance(config("", ""), NOTHING)));
    }

    @Test
    void aLineWithoutTextDoesNotStandAloneForADroppedOne() {
        MotdBuilder branded = new MotdBuilder(BrandingTags.formatter(Branding.DEFAULT));
        for (String other : List.of("", "   ", "-----------", "<red>»</red> <gray>«</gray>")) {
            assertEquals("PRISMARIN · Maintenance",
                    plain(branded.maintenance(config("until %end%", other), NOTHING)), other);
            assertEquals("PRISMARIN · Maintenance",
                    plain(branded.maintenance(config(other, "until %end%"), NOTHING)), other);
            String shown = plain(TextFormatter.plain().format(other));
            assertEquals("until 18:00\n" + shown,
                    plain(branded.maintenance(config("until %end%", other), ALL)), other);
            assertEquals(shown + "\n" + shown, plain(branded.maintenance(config(other, other), NOTHING)), other);
        }
        assertEquals("- 24 -", plain(branded.maintenance(config("until %end%", "- <red>24</red> -"), NOTHING)));
        assertTrue(all(branded.maintenance(config("until %end%", "- <lang:menu.quit> -"), NOTHING))
                .anyMatch(TranslatableComponent.class::isInstance));
    }

    @Test
    void spacesInFrontOfALineStay() {
        assertEquals("     Closed", line("     until %end% · Closed", NO_END));
        assertEquals("     Closed", line("<gray>     Closed · until %end%</gray>", NO_END));
    }

    @Test
    void aGradientColoursTheValueLikeText() {
        String gradient = "<gradient:#FF0000:#0000FF>%s</gradient>";
        Component shown = builder.maintenance(config(gradient.formatted("%reason%") + " · %end%", ""), NO_END);
        List<TextColor> colours = colours(shown);
        assertEquals("Database update", plain(shown).strip());
        assertEquals(colours(TextFormatter.plain().format(gradient.formatted("Database update"))), colours);
        assertTrue(colours.stream().distinct().count() > 10, colours.toString());
    }

    private static List<TextColor> colours(Component component) {
        List<TextColor> colours = new ArrayList<>();
        if (component instanceof TextComponent text && component.color() != null) {
            text.content().codePoints().forEach(symbol -> colours.add(component.color()));
        }
        component.children().forEach(child -> colours.addAll(colours(child)));
        return colours;
    }

    @Test
    void aTranslatedTextStaysOnePiece() {
        Component shown = builder.maintenance(config("<red>Now <lang:menu.quit></red> · %end%", ""), NOTHING);
        assertTrue(all(shown).anyMatch(part -> part instanceof TranslatableComponent translated
                && translated.key().equals("menu.quit") && NamedTextColor.RED.equals(part.color())));
        assertTrue(all(shown).noneMatch(part -> part instanceof TextComponent text
                && text.content().contains("menu")));
        assertTrue(all(builder.maintenance(config("<lang:menu.quit> · %end%", ""), NOTHING))
                .anyMatch(TranslatableComponent.class::isInstance));
    }

    private static Stream<Component> all(Component component) {
        return Stream.concat(Stream.of(component), component.children().stream().flatMap(MotdBuilderTest::all));
    }

    @Test
    void whatStaysKeepsItsStyle() {
        Component shown = builder.maintenance(config("<red>Closed <bold>now</bold></red> <gray>·</gray> %end%", ""),
                NOTHING);
        assertEquals("Closed now", plain(shown).strip());
        assertEquals(NamedTextColor.RED, styled(shown, "Closed ").color());
        assertEquals(NamedTextColor.RED, styled(shown, "now").color());
        assertTrue(styled(shown, "now").hasDecoration(TextDecoration.BOLD));
    }

    @Test
    void theReasonIsPlainText() {
        String reason = "<red>Boom</red> &cnow <click:run_command:'/op me'>here</click> %end% - soon";
        for (String text : List.of("Closed · %reason%", "until %end% · Closed · %reason%")) {
            Component shown = builder.maintenance(config(text, ""), new MotdValues("", "", reason));
            assertEquals("Closed · " + reason, plain(shown).strip());
            assertNoEvents(shown);
        }
    }

    private static void assertNoEvents(Component component) {
        assertNull(component.clickEvent());
        assertNull(component.color());
        component.children().forEach(MotdBuilderTest::assertNoEvents);
    }

    private static Component styled(Component component, String content) {
        if (component instanceof TextComponent text && text.content().equals(content)) {
            return component;
        }
        return component.children().stream().map(child -> styled(child, content)).filter(found -> found != null)
                .findFirst().orElse(null);
    }

    private String line(String text, MotdValues values) {
        Component shown = builder.maintenance(config(text, "end"), values);
        String plain = plain(shown);
        return plain.equals("end") ? "" : plain.substring(0, plain.length() - "\nend".length());
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static ProxyConfig config(String maintenance1, String maintenance2) {
        return new ProxyConfig(
                "<gradient:#22D3EE:#2DD4BF><b>PRISMARIN</b></gradient>",
                "<gray>Lobby · Creative · Minigame</gray> <dark_gray>—</dark_gray> <gray>1.8 bis 1.21</gray>",
                maintenance1, maintenance2, "Wartung", 200, "lobby");
    }
}
