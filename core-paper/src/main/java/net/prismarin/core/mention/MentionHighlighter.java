// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class MentionHighlighter {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private MentionHighlighter() {
        throw new AssertionError();
    }

    public static Component highlight(Component message, List<MentionSpan> spans, Function<String, Component> style) {
        if (spans.isEmpty()) {
            return message;
        }
        List<MentionSpan> sorted = spans.stream().sorted(Comparator.comparingInt(MentionSpan::start)).toList();
        return new Walk(sorted, style).visit(message);
    }

    private static final class Walk {

        private final List<MentionSpan> spans;
        private final Function<String, Component> style;
        private int offset;

        private Walk(List<MentionSpan> spans, Function<String, Component> style) {
            this.spans = spans;
            this.style = style;
        }

        private Component visit(Component component) {
            List<Component> pieces = component instanceof TextComponent text ? split(text.content()) : skip(component);
            List<Component> children = new ArrayList<>(pieces);
            for (Component child : component.children()) {
                children.add(visit(child));
            }
            if (pieces.isEmpty()) {
                return component.children(children);
            }
            return Component.text("", component.style()).children(children);
        }

        private List<Component> skip(Component component) {
            offset += PLAIN.serialize(component.children(List.of())).length();
            return List.of();
        }

        private List<Component> split(String content) {
            int start = offset;
            int end = start + content.length();
            offset = end;
            List<Component> pieces = new ArrayList<>();
            int cursor = start;
            for (MentionSpan span : spans) {
                int from = Math.max(span.start(), cursor);
                int to = Math.min(span.end(), end);
                if (from >= to) {
                    continue;
                }
                if (cursor < from) {
                    pieces.add(Component.text(content.substring(cursor - start, from - start)));
                }
                pieces.add(style.apply(content.substring(from - start, to - start)));
                cursor = to;
            }
            if (!pieces.isEmpty() && cursor < end) {
                pieces.add(Component.text(content.substring(cursor - start)));
            }
            return pieces;
        }
    }
}
