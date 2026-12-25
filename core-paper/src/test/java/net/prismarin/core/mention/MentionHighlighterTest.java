// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class MentionHighlighterTest {

    private static final Function<String, Component> GOLD = text -> Component.text(text, NamedTextColor.GOLD);
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void onlyTheMentionTurnsGold() {
        Component message = Component.text("hi @Leon!", NamedTextColor.GRAY);

        Component highlighted = MentionHighlighter.highlight(message, List.of(new MentionSpan(3, 8)), GOLD);

        assertEquals("hi @Leon!", PLAIN.serialize(highlighted));
        assertEquals(List.of(run("hi ", NamedTextColor.GRAY), run("@Leon", NamedTextColor.GOLD),
                run("!", NamedTextColor.GRAY)), runs(highlighted));
    }

    @Test
    void formattedPartsKeepTheirStyleAroundTheMention() {
        Component message = Component.text("hi ", NamedTextColor.GRAY)
                .append(Component.text("@Le", NamedTextColor.RED))
                .append(Component.text("on rocks").hoverEvent(HoverEvent.showText(Component.text("tip"))));

        Component highlighted = MentionHighlighter.highlight(message, List.of(new MentionSpan(3, 8)), GOLD);

        assertEquals("hi @Leon rocks", PLAIN.serialize(highlighted));
        assertEquals(List.of(run("hi ", NamedTextColor.GRAY), run("@Le", NamedTextColor.GOLD),
                run("on", NamedTextColor.GOLD), run(" rocks", NamedTextColor.GRAY)), runs(highlighted));
        Component tail = highlighted.children().get(1);
        assertEquals(HoverEvent.showText(Component.text("tip")), tail.hoverEvent());
    }

    @Test
    void everySpanIsHighlightedAndTheTextBetweenStays() {
        Component message = Component.text("Leon and @Leon");

        Component highlighted = MentionHighlighter.highlight(message,
                List.of(new MentionSpan(9, 14), new MentionSpan(0, 4)), GOLD);

        assertEquals(List.of(run("Leon", NamedTextColor.GOLD), run(" and ", null),
                run("@Leon", NamedTextColor.GOLD)), runs(highlighted));
    }

    @Test
    void partsThatAreNoTextAreSkippedByTheirLength() {
        Component message = Component.text("a ").append(Component.translatable("block.minecraft.stone"))
                .append(Component.text(" Leon"));
        String plain = PLAIN.serialize(message);
        int start = plain.indexOf("Leon");

        Component highlighted = MentionHighlighter.highlight(message, List.of(new MentionSpan(start, start + 4)),
                GOLD);

        assertEquals(plain, PLAIN.serialize(highlighted));
        assertEquals(List.of(run("a ", null), run(" ", null), run("Leon", NamedTextColor.GOLD)), runs(highlighted));
    }

    @Test
    void withoutSpansTheMessageStaysTheSame() {
        Component message = Component.text("hello");

        assertSame(message, MentionHighlighter.highlight(message, List.of(), GOLD));
    }

    private static String run(String text, TextColor color) {
        return text + "|" + (color == null ? "none" : color.asHexString());
    }

    private static List<String> runs(Component component) {
        List<String> runs = new ArrayList<>();
        collect(component, null, runs);
        return runs;
    }

    private static void collect(Component component, TextColor inherited, List<String> runs) {
        TextColor color = component.color() == null ? inherited : component.color();
        if (component instanceof TextComponent text && !text.content().isEmpty()) {
            runs.add(run(text.content(), color));
        }
        for (Component child : component.children()) {
            collect(child, color, runs);
        }
    }
}
