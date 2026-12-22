package net.prismarin.shared.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
            List<String> original = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> updated = annotate(original, header, comments, retired);
            if (!updated.equals(original)) {
                Files.write(file, updated, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<String> annotate(List<String> lines, List<String> header, Map<String, List<String>> comments) {
        return annotate(lines, header, comments, List.of());
    }

    public static List<String> annotate(List<String> lines, List<String> header, Map<String, List<String>> comments,
                                        List<String> retired) {
        Set<String> old = retired.stream().map(line -> COMMENT + line).collect(Collectors.toSet());
        List<String> out = new ArrayList<>();
        int read = 0;
        for (YamlOutline.Node node : new YamlOutline(lines).nodes()) {
            List<String> notes = lines.subList(read, node.line());
            boolean known = node.items().isEmpty() && comments.containsKey(node.name());
            renew(out, read == 0 ? titled(notes, header, old) : notes,
                    block(known ? comments.get(node.name()) : List.of(), node.indent()), old, node.indent() == 0);
            read = node.value().last() + 1;
            out.addAll(lines.subList(node.line(), read));
        }
        List<String> rest = lines.subList(read, lines.size());
        out.addAll(read == 0 ? titled(rest, header, old) : rest);
        return out;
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
                              boolean spaced) {
        Found found = find(notes, block, old);
        int place = found.place() < 0 ? notes.size() : found.place();
        List<String> renewed = new ArrayList<>(found.others());
        renewed.addAll(place, block);
        out.addAll(renewed.subList(0, place));
        if (spaced && !renewed.equals(notes) && !block.isEmpty() && !out.isEmpty() && !out.getLast().isBlank()) {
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
