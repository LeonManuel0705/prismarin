package net.prismarin.shared.config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class YamlOutline {

    record Node(String path, String name, List<String> items, int line, int indent, YamlValue value,
                List<String> above) {
    }

    private record Frame(int indent, String path, String name, boolean item) {
    }

    private static final Pattern MARKER = Pattern.compile("(---|\\.\\.\\.)(\\s.*)?|%.*");
    private static final Frame ROOT = new Frame(-1, "", "", false);
    private static final String KEY = "\nkey ";
    private static final String ITEM = "\nitem ";
    private static final String TEXT = "\ntext ";

    private final List<String> lines;
    private final List<Node> nodes = new ArrayList<>();
    private final List<String> top = new ArrayList<>();
    private final Deque<Frame> frames = new ArrayDeque<>();
    private final Map<String, Integer> items = new HashMap<>();
    private List<String> notes = new ArrayList<>();

    YamlOutline(List<String> lines) {
        this.lines = lines;
        boolean started = false;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (isNote(line)) {
                notes.add(line);
            } else if (!MARKER.matcher(line).matches()) {
                if (!started) {
                    moveToTop(lastBlank());
                }
                started = true;
                index = read(index);
            }
        }
        if (!started) {
            moveToTop(notes.size());
        }
    }

    private static boolean isNote(String line) {
        return line.isBlank() || line.stripLeading().startsWith("#");
    }

    List<Node> nodes() {
        return nodes;
    }

    List<String> top() {
        return top;
    }

    List<String> end() {
        return notes;
    }

    private int read(int index) {
        String line = lines.get(index);
        int indent = YamlValue.indent(line);
        int column = indent;
        Frame parent = ROOT;
        List<String> begun = new ArrayList<>();
        while (YamlValue.isMark(line, column, '-')) {
            parent = enter(column, true);
            begun.add(parent.path() + ITEM + items.merge(parent.path(), 1, Integer::sum));
            frames.push(new Frame(column, begun.getLast(), parent.name(), true));
            column = YamlValue.skipSpaces(line, column + 1);
            if (column == line.length()) {
                return index;
            }
            if (line.charAt(column) == '#') {
                notes.add(" ".repeat(indent) + line.substring(column));
                return index;
            }
        }
        int colon = YamlValue.keyEnd(line, column);
        String path = null;
        String name = null;
        if (colon >= 0) {
            Frame above = enter(column, false);
            String key = YamlValue.plain(line.substring(column, colon).strip());
            path = above.path() + KEY + key;
            name = above.name().isEmpty() ? key : above.name() + "." + key;
            frames.push(new Frame(column, path, name, false));
        }
        int owner = parent().indent();
        YamlValue value = YamlValue.read(lines, index, colon < 0 ? column : colon + 1, owner, notes);
        if (colon < 0 && !begun.isEmpty()) {
            path = value.text().isEmpty() ? begun.getLast() : parent.path() + TEXT + YamlValue.plain(value.text());
        }
        if (path != null) {
            nodes.add(new Node(path, name, begun, index, indent, value, notes));
            notes = new ArrayList<>();
        } else if (value.note() != null) {
            notes.add(" ".repeat(indent) + value.note().strip());
        }
        return value.last();
    }

    private int lastBlank() {
        int end = notes.size();
        while (end > 0 && !notes.get(end - 1).isBlank()) {
            end--;
        }
        return end;
    }

    private void moveToTop(int count) {
        List<String> moved = notes.subList(0, count);
        top.addAll(moved);
        moved.clear();
    }

    private Frame enter(int column, boolean item) {
        while (!frames.isEmpty() && (frames.peek().indent() > column
                || frames.peek().indent() == column && (!item || frames.peek().item()))) {
            frames.pop();
        }
        return parent();
    }

    private Frame parent() {
        return frames.isEmpty() ? ROOT : frames.peek();
    }
}
