package net.prismarin.shared.config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.stream.Stream;

final class YamlNotes {

    private YamlNotes() {
        throw new AssertionError();
    }

    static List<String> carry(List<String> from, List<String> to) {
        YamlOutline old = new YamlOutline(from);
        YamlOutline fresh = new YamlOutline(to);
        Map<String, Queue<YamlOutline.Node>> known = new HashMap<>();
        old.nodes().forEach(node -> known.computeIfAbsent(node.path(), path -> new ArrayDeque<>()).add(node));
        List<String> out = new ArrayList<>(old.top());
        if (!out.isEmpty() && !out.getLast().isBlank()) {
            out.add("");
        }
        int copied = 0;
        YamlValue before = null;
        for (YamlOutline.Node node : fresh.nodes()) {
            YamlOutline.Node own = Stream.concat(Stream.of(node.path()), node.items().stream()).map(known::get)
                    .filter(Objects::nonNull).map(Queue::poll).filter(Objects::nonNull).findFirst().orElse(null);
            out.addAll(to.subList(copied, node.line()));
            if (own != null) {
                place(out, own.above(), own.indent(), node.indent(), before);
            }
            for (int index = node.line(); index <= node.value().last(); index++) {
                boolean noted = own != null && own.value().note() != null && index == node.value().noteLine();
                out.add(noted ? to.get(index) + own.value().note() : to.get(index));
            }
            copied = node.value().last() + 1;
            before = node.value();
        }
        out.addAll(to.subList(copied, to.size()));
        place(out, old.end(), 0, 0, before);
        return out;
    }

    // Below a | or > text a comment that stands as far to the right as the text would become a part of it.
    private static void place(List<String> out, List<String> notes, int from, int to, YamlValue before) {
        boolean open = before != null && before.open();
        for (String note : notes) {
            if (note.isBlank()) {
                if (!open) {
                    out.add("");
                }
                continue;
            }
            open = false;
            int indent = YamlValue.indent(note);
            boolean moved = from != to && indent == from
                    || before != null && before.block() > 0 && indent >= before.block();
            out.add(moved ? " ".repeat(to) + note.stripLeading() : note);
        }
    }
}
