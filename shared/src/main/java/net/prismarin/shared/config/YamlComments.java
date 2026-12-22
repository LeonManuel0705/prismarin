package net.prismarin.shared.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class YamlComments {

    public static final List<String> TEXT_HELP = List.of(
            "Every text accepts MiniMessage tags such as <red>, <bold> or <gradient:#22D3EE:#2DD4BF>,",
            "classic colour codes such as &a, &l or &r, and hex colours written as &#22D3EE or <#22D3EE>.",
            "Placeholders are written as %name%, for example %player%, %brand% or %brand_prefix%.",
            "%success_prefix% and %error_prefix% start messages that confirm a command or report a problem.");

    private static final String COMMENT = "# ";
    private static final String SEPARATOR = "#";

    private YamlComments() {
        throw new AssertionError();
    }

    public static void apply(Path file, List<String> header, Map<String, List<String>> comments) {
        apply(file, header, comments, List.of());
    }

    public static void apply(Path file, List<String> header, Map<String, List<String>> comments,
                             List<String> retired) {
        try {
            if (!Files.exists(file)) {
                return;
            }
            String text = Files.readString(file);
            String annotated = annotate(text, header, comments, retired);
            if (!annotated.equals(text)) {
                YamlFiles.write(file, annotated);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Comes back unchanged when the comments would change a value or the text cannot be read.
    public static String annotate(String text, List<String> header, Map<String, List<String>> comments,
                                  List<String> retired) {
        List<String> lines = YamlFiles.lines(text);
        List<String> annotated = annotate(lines, header, comments, retired);
        if (annotated.equals(lines)) {
            return text;
        }
        String updated = YamlFiles.join(annotated);
        if (!text.isEmpty() && !text.endsWith("\n")) {
            updated = updated.substring(0, updated.length() - System.lineSeparator().length());
        }
        return YamlFiles.sameValues(updated, text) ? updated : text;
    }

    public static List<String> annotate(List<String> lines, List<String> header, Map<String, List<String>> comments) {
        return annotate(lines, header, comments, List.of());
    }

    public static List<String> annotate(List<String> lines, List<String> header, Map<String, List<String>> comments,
                                        List<String> retired) {
        Set<String> old = retired.stream().map(line -> COMMENT + line).collect(Collectors.toSet());
        List<String> out = new ArrayList<>();
        int read = 0;
        int open = -1;
        for (YamlNode node : new YamlOutline(lines).nodes()) {
            if (node.line() >= read) {
                int start = read == 0 ? 0 : node.start();
                out.addAll(lines.subList(read, start));
                List<String> notes = lines.subList(start, node.line());
                boolean known = comments.containsKey(node.name());
                renew(out, read == 0 ? titled(notes, header, old) : notes,
                        block(known ? comments.get(node.name()) : List.of(), node.column()), old,
                        node.column() == 0, start == open);
                read = node.line() + 1;
                out.add(lines.get(node.line()));
            }
            open = node.value() != null && node.value().open() ? node.value().last() + 1 : -1;
        }
        List<String> rest = lines.subList(read, lines.size());
        out.addAll(read == 0 ? titled(rest, header, old) : rest);
        return withoutLeftovers(out, comments);
    }

    // An owner who deletes a key often leaves its comment behind, and the key comes back with a new one.
    private static List<String> withoutLeftovers(List<String> lines, Map<String, List<String>> comments) {
        List<YamlNode> nodes = new YamlOutline(lines).nodes();
        Map<String, List<String>> present = nodes.stream().map(YamlNode::name).distinct()
                .filter(name -> !comments.getOrDefault(name, List.of()).isEmpty())
                .collect(Collectors.toMap(name -> name, name -> block(comments.get(name), 0)));
        List<String> out = new ArrayList<>();
        int read = 0;
        for (YamlNode node : nodes) {
            if (node.line() >= read) {
                int start = Math.max(read, node.start());
                out.addAll(lines.subList(read, start));
                leave(out, lines.subList(start, node.line()), present.getOrDefault(node.name(), List.of()),
                        present.values());
                read = node.line();
            }
        }
        int end = nodes.isEmpty() ? lines.size() : Math.max(read, nodes.getLast().value().last() + 1);
        out.addAll(lines.subList(read, end));
        leave(out, lines.subList(end, lines.size()), List.of(), present.values());
        return out;
    }

    private static void leave(List<String> out, List<String> notes, List<String> own,
                              Collection<List<String>> blocks) {
        int index = 0;
        while (index < notes.size()) {
            int from = index;
            int size = blocks.stream().filter(block -> from + block.size() <= notes.size()
                    && IntStream.range(0, block.size()).allMatch(line -> {
                        String note = notes.get(from + line).strip();
                        return note.equals(block.get(line).strip()) && (note.equals(SEPARATOR) || !own.contains(note));
                    })).mapToInt(List::size).max().orElse(0);
            if (size == 0) {
                out.add(notes.get(index++));
                continue;
            }
            index += size;
            if (index < notes.size() && notes.get(index).isBlank() && (out.isEmpty() || out.getLast().isBlank())) {
                index++;
            }
        }
    }

    private static List<String> block(List<String> comment, int indent) {
        String pad = " ".repeat(indent);
        return comment.stream().map(text -> pad + (text.isEmpty() ? SEPARATOR : COMMENT + text)).toList();
    }

    private static List<String> titled(List<String> notes, List<String> header, Set<String> old) {
        List<String> block = block(header, 0);
        Found found = find(notes, block, old);
        List<String> out = new ArrayList<>(found.others());
        if (found.place() < 0 && !block.isEmpty()) {
            out.addFirst("");
        }
        out.addAll(Math.max(0, found.place()), block);
        return out;
    }

    private static void renew(List<String> out, List<String> notes, List<String> block, Set<String> old,
                              boolean spaced, boolean open) {
        Found found = find(notes, block, old);
        int place = found.place() < 0 ? notes.size() : found.place();
        List<String> renewed = new ArrayList<>(found.others());
        renewed.addAll(place, block);
        out.addAll(renewed.subList(0, place));
        // An empty line right below a |+ text would become a part of it.
        if (spaced && !open && !renewed.equals(notes) && !block.isEmpty() && !out.isEmpty()
                && !out.getLast().isBlank()) {
            out.add("");
        }
        out.addAll(renewed.subList(place, renewed.size()));
    }

    // Only lines known as ours are taken away, whatever else stands between them is a note of the owner.
    private static Found find(List<String> notes, List<String> block, Set<String> old) {
        Set<String> ours = block.stream().map(String::strip).filter(line -> !line.equals(SEPARATOR))
                .collect(Collectors.toSet());
        ours.addAll(old);
        List<Integer> places = IntStream.range(0, notes.size()).filter(index -> ours.contains(notes.get(index).strip()))
                .boxed().toList();
        if (places.isEmpty()) {
            return new Found(-1, notes);
        }
        int first = places.getFirst();
        int last = places.getLast();
        List<String> others = IntStream.range(0, notes.size()).filter(index -> !places.contains(index)
                && !(index > first && index < last && notes.get(index).strip().equals(SEPARATOR)))
                .mapToObj(notes::get).toList();
        return new Found(first, others);
    }

    private record Found(int place, List<String> others) {
    }
}
