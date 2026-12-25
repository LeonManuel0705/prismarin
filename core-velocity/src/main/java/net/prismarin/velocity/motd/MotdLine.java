// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.motd;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.shared.text.TextFormatter;

final class MotdLine {

    private static final String END = "end";
    private static final String END_RELATIVE = "end_relative";
    private static final String REASON = "reason";
    // Unicode assigns no characters to these, so they never occur in a text of proxy.yml.
    private static final Map<String, String> MARKS =
            Map.of(END, "\uFDD0", END_RELATIVE, "\uFDD1", REASON, "\uFDD2");

    private record Glyph(Component content, Style style) {

        String text() {
            return content instanceof TextComponent text ? text.content() : "";
        }

        boolean solid() {
            return !(content instanceof TextComponent);
        }
    }

    private record Word(List<Glyph> gap, List<Glyph> glyphs) {

        boolean separator() {
            return glyphs.stream().allMatch(glyph -> !glyph.solid() && !MARKS.containsValue(glyph.text())
                    && glyph.text().codePoints().noneMatch(Character::isLetterOrDigit));
        }
    }

    private record Part(boolean separator, List<Word> words) {

        boolean needs(List<String> marks) {
            return words.stream().flatMap(word -> word.glyphs().stream())
                    .anyMatch(glyph -> marks.contains(glyph.text()));
        }
    }

    private MotdLine() {
        throw new AssertionError();
    }

    static Optional<Component> render(TextFormatter formatter, String text, MotdValues given) {
        Map<String, String> values = Map.of(END, given.end(), END_RELATIVE, given.left(), REASON, given.reason());
        List<String> missing = MARKS.keySet().stream().filter(name -> values.get(name).isEmpty()).map(MARKS::get)
                .toList();
        Component marked = formatter.format(text, resolvers(marks(values)));
        List<Word> words = words(marked);
        List<Part> parts = parts(words);
        if (parts.stream().noneMatch(part -> part.needs(missing))) {
            return Optional.of(formatter.format(text, resolvers(values)));
        }
        List<Word> kept = without(parts, missing);
        if (kept.isEmpty()) {
            return Optional.empty();
        }
        List<Glyph> line = new ArrayList<>(words.getFirst().gap());
        line.addAll(kept.getFirst().glyphs());
        kept.stream().skip(1).forEach(word -> {
            line.addAll(word.gap());
            line.addAll(word.glyphs());
        });
        return Optional.of(join(filled(line, values), marked.style()));
    }

    // One mark per character, so that a gradient colours the value like any other text.
    private static Map<String, String> marks(Map<String, String> values) {
        Map<String, String> marks = new HashMap<>();
        MARKS.forEach((name, mark) -> {
            String value = values.get(name);
            marks.put(name, mark.repeat(Math.max(1, value.codePointCount(0, value.length()))));
        });
        return marks;
    }

    private static List<Word> without(List<Part> parts, List<String> missing) {
        List<Part> kept = new ArrayList<>();
        boolean text = false;
        boolean skip = false;
        for (Part part : parts) {
            if (part.separator()) {
                if (!skip) {
                    kept.add(part);
                }
                skip = false;
            } else if (!part.needs(missing)) {
                kept.add(part);
                text = true;
            } else if (text) {
                kept.removeLast();
            } else {
                skip = true;
            }
        }
        return text ? kept.stream().flatMap(part -> part.words().stream()).toList() : List.of();
    }

    private static List<Part> parts(List<Word> words) {
        List<Part> parts = new ArrayList<>();
        for (Word word : words) {
            if (parts.isEmpty() || parts.getLast().separator() != word.separator()) {
                parts.add(new Part(word.separator(), new ArrayList<>()));
            }
            parts.getLast().words().add(word);
        }
        return parts;
    }

    private static List<Word> words(Component line) {
        List<Glyph> glyphs = new ArrayList<>();
        collect(line, Style.empty(), glyphs);
        List<Word> words = new ArrayList<>();
        List<Glyph> gap = new ArrayList<>();
        boolean open = false;
        for (Glyph glyph : glyphs) {
            if (!glyph.solid() && glyph.text().isBlank()) {
                gap.add(glyph);
                open = false;
                continue;
            }
            if (!open) {
                words.add(new Word(gap, new ArrayList<>()));
                gap = new ArrayList<>();
                open = true;
            }
            words.getLast().glyphs().add(glyph);
        }
        return words;
    }

    private static void collect(Component component, Style inherited, List<Glyph> glyphs) {
        Style style = inherited.merge(component.style());
        if (component instanceof TextComponent text) {
            text.content().codePoints().forEach(symbol ->
                    glyphs.add(new Glyph(Component.text(Character.toString(symbol)), style)));
        } else {
            glyphs.add(new Glyph(component.children(List.of()), style));
        }
        component.children().forEach(child -> collect(child, style, glyphs));
    }

    private static List<Glyph> filled(List<Glyph> line, Map<String, String> values) {
        Map<String, Integer> used = new HashMap<>();
        return line.stream().map(glyph -> MARKS.keySet().stream()
                .filter(name -> MARKS.get(name).equals(glyph.text())).findFirst().map(name -> {
                    int[] symbols = values.get(name).codePoints().toArray();
                    int index = used.merge(name, 1, Integer::sum) - 1;
                    return new Glyph(Component.text(Character.toString(symbols[index % symbols.length])),
                            glyph.style());
                }).orElse(glyph)).toList();
    }

    private static Component join(List<Glyph> glyphs, Style root) {
        TextComponent.Builder line = Component.text().style(root);
        StringBuilder run = new StringBuilder();
        for (int index = 0; index < glyphs.size(); index++) {
            Glyph glyph = glyphs.get(index);
            if (glyph.solid()) {
                line.append(glyph.content().style(glyph.style()));
                continue;
            }
            run.append(glyph.text());
            if (index + 1 == glyphs.size() || glyphs.get(index + 1).solid()
                    || !glyphs.get(index + 1).style().equals(glyph.style())) {
                line.append(Component.text(run.toString(), glyph.style()));
                run.setLength(0);
            }
        }
        return line.build();
    }

    private static TagResolver[] resolvers(Map<String, String> values) {
        return values.entrySet().stream().map(value -> Placeholder.unparsed(value.getKey(), value.getValue()))
                .toArray(TagResolver[]::new);
    }
}
