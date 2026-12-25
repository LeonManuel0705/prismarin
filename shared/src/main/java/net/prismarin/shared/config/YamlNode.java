// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

// A key or a list item with the notes above it and, in `below`, the notes at the end of its section.
final class YamlNode {

    private static final Pattern ITEM_NOTE = Pattern.compile("\\s*#+\\s*-(\\s.*)?");

    private final YamlNode parent;
    private final boolean item;
    private final String key;
    private final int start;
    private final int line;
    private final int column;
    private final List<YamlNode> children = new ArrayList<>();
    private final List<String> above = new ArrayList<>();
    private final List<String> below = new ArrayList<>();
    private YamlValue value;

    YamlNode(YamlNode parent, boolean item, String key, int start, int line, int column) {
        this.parent = parent;
        this.item = item;
        this.key = key;
        this.start = start;
        this.line = line;
        this.column = column;
    }

    YamlNode parent() {
        return parent;
    }

    boolean item() {
        return item;
    }

    int start() {
        return start;
    }

    int line() {
        return line;
    }

    int column() {
        return column;
    }

    List<YamlNode> children() {
        return children;
    }

    List<String> above() {
        return above;
    }

    List<String> below() {
        return below;
    }

    YamlValue value() {
        return value;
    }

    void value(YamlValue value) {
        this.value = value;
    }

    String name() {
        if (parent == null) {
            return "";
        }
        String section = parent.name();
        String own = item ? "-" : key;
        return section.isEmpty() ? own : section + "." + own;
    }

    String label() {
        if (!item) {
            return key;
        }
        return value == null || value.text() == null || value.isNull() ? null : YamlValue.plain(value.text());
    }

    boolean empty() {
        return children.isEmpty() && value != null && value.isNull();
    }

    boolean closedBy(int column, boolean item) {
        return parent != null && (this.column > column || this.column == column && (!item || this.item));
    }

    YamlNode ownerOf(String note) {
        int indent = YamlValue.indent(note);
        YamlNode owner = this;
        while (owner.column >= indent && !(owner.column == indent && owner.lists(note))) {
            owner = owner.parent;
        }
        return owner;
    }

    private boolean lists(String note) {
        return !item && value != null && value.isNull() && ITEM_NOTE.matcher(note).matches()
                && (children.isEmpty() || children.getFirst().item && children.getFirst().column == column);
    }
}
