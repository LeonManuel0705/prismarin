// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

final class YamlOutline {

    private static final Pattern MARKER = Pattern.compile("(---|\\.\\.\\.)(\\s.*)?|%.*");

    private final List<String> lines;
    private final YamlNode root = new YamlNode(null, false, null, 0, 0, -1);
    private final List<YamlNode> nodes = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private YamlNode last = root;
    private int start;

    YamlOutline(List<String> lines) {
        this.lines = lines;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                notes.add(line);
                continue;
            }
            if (!MARKER.matcher(line).matches()) {
                index = read(index);
            }
            start = index + 1;
        }
        settle(node -> true);
        root.below().addAll(notes);
        if (nodes.isEmpty() && root.value() == null) {
            root.above().addAll(root.below());
            root.below().clear();
        }
    }

    YamlNode root() {
        return root;
    }

    List<YamlNode> nodes() {
        return nodes;
    }

    private int read(int index) {
        String line = lines.get(index);
        int column = YamlValue.indent(line);
        YamlNode node = null;
        while (YamlValue.isMark(line, column, '-')) {
            node = begin(index, column, true, null);
            column = YamlValue.skipSpaces(line, column + 1);
        }
        int colon = column < line.length() ? YamlValue.keyEnd(line, column) : -1;
        if (colon >= 0) {
            node = begin(index, column, false, YamlValue.plain(line.substring(column, colon).strip()));
            return read(node, index, colon + 1);
        }
        if (node == null && column > last.column() && (last == root || last.value().isNull())) {
            node = last;
            String pad = " ".repeat(Math.max(0, node.column()));
            if (node.value() != null) {
                note(node.above(), node.value(), node.column());
            }
            notes.forEach(note -> last.above().add(note.isBlank() ? note : pad + note.stripLeading()));
            notes.clear();
        }
        if (node != null) {
            return read(node, index, column);
        }
        YamlValue unknown = YamlValue.read(lines, index, column, last.column(), notes);
        note(notes, unknown, column);
        return unknown.last();
    }

    private int read(YamlNode node, int index, int column) {
        YamlValue value = YamlValue.read(lines, index, column, node.column(), node.above());
        if (node == root) {
            note(node.below(), value, 0);
        } else if (node.item() && value.isNull()) {
            note(node.above(), value, node.column());
        } else {
            node.value(value);
            return value.last();
        }
        node.value(value.withoutNote());
        return value.last();
    }

    private static void note(List<String> notes, YamlValue value, int column) {
        if (value.note() != null) {
            notes.add(" ".repeat(Math.max(0, column)) + value.note().strip());
        }
    }

    private YamlNode begin(int line, int column, boolean item, String key) {
        settle(node -> node.closedBy(column, item));
        if (nodes.isEmpty()) {
            List<String> top = notes.subList(0, afterLastBlank());
            root.above().addAll(top);
            top.clear();
        }
        YamlNode parent = last;
        while (parent.closedBy(column, item)) {
            parent = parent.parent();
        }
        last = new YamlNode(parent, item, key, start, line, column);
        last.above().addAll(notes);
        notes.clear();
        parent.children().add(last);
        nodes.add(last);
        return last;
    }

    // Notes that stand deeper than the next key belong to the end of the section that this key closes.
    private void settle(Predicate<YamlNode> closed) {
        YamlNode owner = last;
        int settled = 0;
        for (int index = 0; index < notes.size(); index++) {
            if (notes.get(index).isBlank()) {
                continue;
            }
            owner = owner.ownerOf(notes.get(index));
            if (!closed.test(owner)) {
                break;
            }
            owner.below().addAll(notes.subList(settled, index + 1));
            settled = index + 1;
        }
        notes.subList(0, settled).clear();
    }

    private int afterLastBlank() {
        int end = notes.size();
        while (end > 0 && !notes.get(end - 1).isBlank()) {
            end--;
        }
        return end;
    }
}
