// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

final class YamlNotes {

    private static final String NO_KEYS = "{}";

    private final List<String> from;
    private final List<String> to;
    private final List<String> out = new ArrayList<>();
    private int block = Integer.MAX_VALUE;
    private boolean open;

    private YamlNotes(List<String> from, List<String> to) {
        this.from = from;
        this.to = to;
    }

    static List<String> carry(List<String> from, List<String> to) {
        YamlNotes notes = new YamlNotes(from, to);
        YamlNode old = new YamlOutline(from).root();
        notes.out.addAll(old.above());
        if (!old.above().isEmpty() && !old.above().getLast().isBlank()) {
            notes.out.add("");
        }
        old.above().clear();
        notes.write(old, new YamlOutline(to).root(), null);
        return notes.out;
    }

    private void write(YamlNode own, YamlNode node, String behind) {
        List<YamlNode> children = node.children();
        boolean shared = !children.isEmpty() && children.getFirst().line() == node.line() && node.item();
        Map<YamlNode, YamlNode> known = match(own == null ? List.of() : own.children(), children);
        Map<YamlNode, List<YamlNode>> kept = kept(own != null && isMap(node) ? own.children() : List.of(), known);
        String note = own == null || own.value() == null || own.value().note() == null ? behind : own.value().note();
        int column = !children.isEmpty() ? children.getFirst().column() : node.parent() == null ? 0 : node.column() + 2;
        if (own != null) {
            place(own.above(), own.column(), node.parent() == null ? 0 : YamlValue.indent(to.get(node.line())));
        }
        if (!shared) {
            copy(node, note, !kept.isEmpty() || own != null && own.empty() && hasNotes(own.below()));
            keep(kept.get(null), column);
        }
        for (YamlNode child : children) {
            boolean first = shared && child == children.getFirst();
            write(known.get(child), child, first ? note : null);
            keep(first ? kept.get(null) : null, column);
            keep(known.containsKey(child) ? kept.get(known.get(child)) : null, column);
        }
        if (own != null) {
            boolean moved = !children.isEmpty() && !own.below().isEmpty();
            List<String> below = children.isEmpty() && own.empty()
                    ? shifted(own.below(), node.column() - own.column()) : own.below();
            place(below, moved ? childColumn(own) : -1, children.isEmpty() ? Math.max(0, node.column()) : column);
        }
    }

    private boolean isMap(YamlNode node) {
        return node.children().isEmpty() ? node.value() != null && node.value().text() == null
                && to.get(node.line()).endsWith(NO_KEYS) : !node.children().getFirst().item();
    }

    // An owner who takes the # away again must not end up with entries below a {} or [].
    private static boolean hasNotes(List<String> notes) {
        return notes.stream().anyMatch(note -> !note.isBlank());
    }

    private static int childColumn(YamlNode own) {
        return own.children().isEmpty() ? own.below().stream().filter(note -> !note.isBlank()).findFirst()
                .map(YamlValue::indent).orElse(-1) : own.children().getFirst().column();
    }

    private static Map<YamlNode, YamlNode> match(List<YamlNode> old, List<YamlNode> fresh) {
        Map<YamlNode, YamlNode> known = new HashMap<>();
        Set<YamlNode> left = new LinkedHashSet<>(old);
        pair(known, left, fresh, (own, node) -> node.label() != null && node.label().equals(own.label()));
        pair(known, left, fresh, (own, node) -> !node.item() && node.label().equalsIgnoreCase(own.label()));
        List<YamlNode> places = old.stream().filter(own -> own.item() && !own.empty()).toList();
        for (int place = 0; place < Math.min(places.size(), fresh.size()); place++) {
            YamlNode node = fresh.get(place);
            if (node.item() && !known.containsKey(node) && left.remove(places.get(place))) {
                known.put(node, places.get(place));
            }
        }
        return known;
    }

    private static void pair(Map<YamlNode, YamlNode> known, Set<YamlNode> left, List<YamlNode> fresh,
                             BiPredicate<YamlNode, YamlNode> same) {
        for (YamlNode node : fresh) {
            if (!known.containsKey(node)) {
                left.stream().filter(own -> own.item() == node.item() && same.test(own, node)).findFirst()
                        .ifPresent(own -> {
                            left.remove(own);
                            known.put(node, own);
                        });
            }
        }
    }

    // Configurate leaves out a key without a value, so its own lines are kept behind the key they followed.
    private static Map<YamlNode, List<YamlNode>> kept(List<YamlNode> old, Map<YamlNode, YamlNode> known) {
        Set<YamlNode> found = new HashSet<>(known.values());
        Map<YamlNode, List<YamlNode>> kept = new HashMap<>();
        YamlNode before = null;
        for (YamlNode child : old) {
            if (found.contains(child)) {
                before = child;
            } else if (!child.item() && child.empty()) {
                kept.computeIfAbsent(before, key -> new ArrayList<>()).add(child);
            }
        }
        return kept;
    }

    private void keep(List<YamlNode> nodes, int column) {
        for (YamlNode node : nodes == null ? List.<YamlNode>of() : nodes) {
            place(node.above(), node.column(), column);
            out.add(" ".repeat(column) + from.get(node.line()).substring(node.column()));
            open = false;
            List<String> rest = new ArrayList<>(from.subList(node.line() + 1, node.value().last() + 1));
            rest.addAll(node.below());
            out.addAll(shifted(rest, column - node.column()));
        }
    }

    private static List<String> shifted(List<String> lines, int shift) {
        return lines.stream().map(line -> line.isBlank() ? "" : " ".repeat(Math.max(0, YamlValue.indent(line) + shift))
                + line.stripLeading()).toList();
    }

    // The rendered text has no flow values but {} and [], both leave when something is written below them.
    private void copy(YamlNode node, String note, boolean keeps) {
        YamlValue value = node.value();
        if (value == null) {
            return;
        }
        boolean cut = keeps && value.text() == null;
        for (int index = node.line(); index <= value.last(); index++) {
            String line = to.get(index);
            if (cut) {
                line = line.substring(0, line.length() - NO_KEYS.length()).stripTrailing();
            }
            if (!line.isEmpty() || !cut) {
                out.add(note != null && index == value.noteLine() ? line + note : line);
            }
        }
        block = value.block() > 0 ? value.block() : Integer.MAX_VALUE;
        open = value.open();
    }

    // Below a | or > text a comment that stands as far to the right as the text would become a part of it.
    private void place(List<String> notes, int from, int to) {
        for (String note : notes) {
            if (note.isBlank()) {
                if (!open) {
                    out.add("");
                }
                continue;
            }
            open = false;
            int indent = YamlValue.indent(note);
            boolean moved = from != to && indent == from || indent >= block;
            out.add(moved ? " ".repeat(to) + note.stripLeading() : note);
        }
    }
}
