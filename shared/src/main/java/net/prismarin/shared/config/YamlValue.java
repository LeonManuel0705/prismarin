// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// `note` is the comment behind the value with the spaces in front of it and stands on `noteLine`. `text` is empty
// without a value and null for a flow list or map. `block` is the indentation of a | or > text and 0 for every other
// value, `open` marks a text that keeps the empty lines below it.
record YamlValue(int last, int noteLine, String note, String text, int block, boolean open) {

    private record Spot(int line, int column) {
    }

    private static final Pattern NULL = Pattern.compile("|~|null|Null|NULL");
    private static final Pattern ESCAPE = Pattern.compile("\\\\(u[0-9A-Fa-f]{4}|x[0-9A-Fa-f]{2}|.)");

    boolean isNull() {
        return text != null && block == 0 && NULL.matcher(text).matches();
    }

    YamlValue withoutNote() {
        return new YamlValue(last, noteLine, null, text, block, open);
    }

    static YamlValue read(List<String> lines, int index, int start, int owner, List<String> notes) {
        String line = lines.get(index);
        int end = start;
        int column = skipSpaces(line, start);
        boolean tagged = false;
        while (column < line.length() && (line.charAt(column) == '&' || line.charAt(column) == '!')) {
            tagged |= line.charAt(column) == '!';
            end = column;
            while (end < line.length() && !isSpace(line, end)) {
                end++;
            }
            column = skipSpaces(line, end);
        }
        if (column == line.length() || line.charAt(column) == '#') {
            return ended(lines, new Spot(index, end), tagged ? "''" : "");
        }
        Spot first = new Spot(index, column);
        return switch (line.charAt(column)) {
            case '|', '>' -> block(lines, first, owner);
            case '"', '\'' -> {
                Spot last = quoted(lines, first);
                yield ended(lines, last, text(lines, first, last));
            }
            case '[', '{' -> ended(lines, flow(lines, first, notes), null);
            default -> folded(lines, first, owner);
        };
    }

    static int keyEnd(String line, int column) {
        char first = line.charAt(column);
        if (first == '"' || first == '\'') {
            Spot end = quoted(List.of(line), new Spot(0, column));
            int colon = skipSpaces(line, end.column());
            return end.line() == 0 && isMark(line, colon, ':') ? colon : -1;
        }
        if ("[{|>#".indexOf(first) >= 0) {
            return -1;
        }
        int note = note(line, column);
        for (int index = column + 1; index < (note < 0 ? line.length() : note); index++) {
            if (isMark(line, index, ':')) {
                return index;
            }
        }
        return -1;
    }

    // Quotes and line breaks may change when a file is written again, so they do not count.
    static String plain(String text) {
        String plain = text;
        if (text.length() > 1 && text.startsWith("'")) {
            plain = text.substring(1, text.length() - 1).replace("''", "'");
        } else if (text.length() > 1 && text.startsWith("\"")) {
            plain = ESCAPE.matcher(text.substring(1, text.length() - 1)).replaceAll(YamlValue::unescaped);
        }
        return plain.replaceAll("\\s", "");
    }

    static boolean isMark(String line, int column, char mark) {
        return column < line.length() && line.charAt(column) == mark
                && (column + 1 == line.length() || isSpace(line, column + 1));
    }

    static int skipSpaces(String line, int column) {
        int next = column;
        while (next < line.length() && isSpace(line, next)) {
            next++;
        }
        return next;
    }

    static int indent(String line) {
        int indent = 0;
        while (indent < line.length() && line.charAt(indent) == ' ') {
            indent++;
        }
        return indent;
    }

    private static YamlValue ended(List<String> lines, Spot end, String text) {
        if (end.line() == lines.size()) {
            return new YamlValue(end.line() - 1, end.line() - 1, null, text, 0, false);
        }
        String line = lines.get(end.line());
        int column = skipSpaces(line, end.column());
        boolean noted = column < line.length() && line.charAt(column) == '#';
        String note = noted ? " ".repeat(Math.max(1, column - end.column())) + line.substring(column) : null;
        return new YamlValue(end.line(), end.line(), note, text, 0, false);
    }

    private static YamlValue block(List<String> lines, Spot first, int owner) {
        String line = lines.get(first.line());
        int end = first.column() + 1;
        int indent = 0;
        boolean open = false;
        while (end < line.length() && !isSpace(line, end)) {
            open |= line.charAt(end) == '+';
            if (Character.isDigit(line.charAt(end))) {
                indent = owner + line.charAt(end) - '0';
            }
            end++;
        }
        int last = first.line();
        int row = last + 1;
        for (; row < lines.size(); row++) {
            String next = lines.get(row);
            if (next.isBlank()) {
                continue;
            }
            if (indent == 0) {
                indent = Math.max(owner + 1, indent(next));
            }
            if (indent(next) < indent) {
                break;
            }
            last = row;
        }
        String text = String.join("", lines.subList(first.line() + 1, last + 1));
        String note = ended(lines, new Spot(first.line(), end), "").note();
        return new YamlValue(open ? row - 1 : last, first.line(), note, text, Math.max(1, indent), open);
    }

    private static YamlValue folded(List<String> lines, Spot first, int owner) {
        StringBuilder text = new StringBuilder();
        Spot end = first;
        for (int row = first.line(); row < lines.size(); row++) {
            String line = lines.get(row);
            boolean further = row > first.line();
            if (further && line.isBlank()) {
                continue;
            }
            if (further && (indent(line) <= owner || line.stripLeading().startsWith("#"))) {
                break;
            }
            int start = further ? indent(line) : first.column();
            int note = note(line, start);
            String part = (note < 0 ? line : line.substring(0, note)).stripTrailing();
            text.append(part.substring(start));
            end = new Spot(row, part.length());
            if (note >= 0) {
                break;
            }
        }
        return ended(lines, end, text.toString());
    }

    private static Spot quoted(List<String> lines, Spot first) {
        char quote = lines.get(first.line()).charAt(first.column());
        int column = first.column() + 1;
        for (int row = first.line(); row < lines.size(); row++) {
            String line = lines.get(row);
            while (column < line.length()) {
                char letter = line.charAt(column);
                boolean escape = quote == '"' ? letter == '\\'
                        : letter == quote && column + 1 < line.length() && line.charAt(column + 1) == quote;
                if (letter == quote && !escape) {
                    return new Spot(row, column + 1);
                }
                column += escape ? 2 : 1;
            }
            column = 0;
        }
        return new Spot(lines.size(), 0);
    }

    private static Spot flow(List<String> lines, Spot first, List<String> notes) {
        int row = first.line();
        int column = first.column();
        int depth = 0;
        boolean fresh = true;
        while (row < lines.size()) {
            String line = lines.get(row);
            if (column >= line.length() || line.charAt(column) == '#' && (column == 0 || isSpace(line, column - 1))) {
                if (column < line.length()) {
                    notes.add(" ".repeat(indent(lines.get(first.line()))) + line.substring(column));
                }
                row++;
                column = 0;
                continue;
            }
            char letter = line.charAt(column);
            if (fresh && (letter == '"' || letter == '\'')) {
                Spot end = quoted(lines, new Spot(row, column));
                row = end.line();
                column = end.column();
                fresh = false;
                continue;
            }
            column++;
            fresh = "[{,:".indexOf(letter) >= 0 || fresh && Character.isWhitespace(letter);
            depth += "[{".indexOf(letter) >= 0 ? 1 : "]}".indexOf(letter) >= 0 ? -1 : 0;
            if (depth == 0) {
                return new Spot(row, column);
            }
        }
        return new Spot(lines.size(), 0);
    }

    private static String text(List<String> lines, Spot first, Spot last) {
        StringBuilder text = new StringBuilder();
        for (int row = first.line(); row < Math.min(last.line() + 1, lines.size()); row++) {
            String line = lines.get(row);
            boolean folded = row < last.line();
            String part = line.substring(row == first.line() ? first.column() : 0,
                    folded ? line.length() : last.column()).strip();
            text.append(folded && part.endsWith("\\") ? part.substring(0, part.length() - 1) : part);
        }
        return text.toString();
    }

    private static String unescaped(MatchResult escape) {
        String code = escape.group(1);
        if (code.length() > 1) {
            return Matcher.quoteReplacement(Character.toString(Integer.parseInt(code.substring(1), 16)));
        }
        return "ntr".contains(code) ? " " : Matcher.quoteReplacement(code);
    }

    private static int note(String line, int column) {
        for (int index = column + 1; index < line.length(); index++) {
            if (line.charAt(index) == '#' && isSpace(line, index - 1)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean isSpace(String line, int column) {
        return line.charAt(column) == ' ' || line.charAt(column) == '\t';
    }
}
