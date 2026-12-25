// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class YamlComments {

    public static final List<String> TEXT_HELP = List.of(
            "Every text accepts MiniMessage tags such as <red>, <bold> or <gradient:#22D3EE:#2DD4BF>,",
            "classic colour codes such as &a, &l or &r, and hex colours written as &#22D3EE or <#22D3EE>.",
            "Placeholders are written as %name%, for example %player%, %brand% or %brand_prefix%.",
            "%success_prefix% and %error_prefix% start messages that confirm a command or report a problem.");

    private static final Logger LOGGER = Logger.getLogger(YamlComments.class.getName());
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
        } catch (AccessDeniedException e) {
            LOGGER.warning("The comments in " + file.getFileName() + " could not be updated because the file is read"
                    + " only, its settings work all the same");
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
        List<YamlNode> nodes = new YamlOutline(lines).nodes();
        Map<String, List<String>> known = nodes.stream().map(YamlNode::name).distinct()
                .filter(name -> !String.join("", comments.getOrDefault(name, List.of())).isEmpty())
                .collect(Collectors.toMap(name -> name, name -> block(comments.get(name), 0)));
        List<String> out = new ArrayList<>();
        int read = 0;
        int open = -1;
        YamlNode before = null;
        for (YamlNode node : nodes) {
            if (node.line() >= read) {
                int start = read == 0 ? 0 : node.start();
                out.addAll(lines.subList(read, start));
                List<String> own = block(comments.getOrDefault(node.name(), List.of()), node.column());
                List<String> notes = withoutLeftovers(lines.subList(start, node.line()),
                        near(known, before, node.parent()), own, read == 0 || start == open);
                renew(out, read == 0 ? titled(notes, header, old) : notes, own, old, node.column() == 0, start == open);
                read = node.line() + 1;
                out.add(lines.get(node.line()));
            }
            open = node.value() != null && node.value().open() ? node.value().last() + 1 : -1;
            before = node;
        }
        int end = before == null ? 0 : before.value().last() + 1;
        out.addAll(lines.subList(read, end));
        List<String> rest = withoutLeftovers(lines.subList(end, lines.size()), near(known, before, null), List.of(),
                end == open);
        out.addAll(end == 0 ? titled(rest, header, old) : rest);
        return out;
    }

    // The comments of the sections that end or go on behind a key, the longest first. In any other section the same
    // text is a note of the owner, who copied an entry together with its comments.
    private static List<List<String>> near(Map<String, List<String>> known, YamlNode before, YamlNode section) {
        Set<String> sections = new HashSet<>(Set.of(section == null ? "" : section.name()));
        for (YamlNode node = before; node != null && node != section; node = node.parent()) {
            sections.add(node.name());
        }
        return known.entrySet().stream()
                .filter(entry -> sections.contains(entry.getKey().substring(0, Math.max(0,
                        entry.getKey().lastIndexOf('.')))))
                .map(Map.Entry::getValue).sorted(Comparator.comparing(block -> -block.size())).toList();
    }

    // An owner who deletes a key often leaves its comment behind, and the key comes back with a new one.
    private static List<String> withoutLeftovers(List<String> notes, List<List<String>> known, List<String> own,
                                                 boolean open) {
        List<String> left = new ArrayList<>(notes);
        for (List<String> block : known) {
            for (int place = at(own, block) < 0 ? at(left, block) : -1; place >= 0; place = at(left, block)) {
                left.subList(place, place + block.size()).clear();
                while (place < left.size() && left.get(place).isBlank()
                        && (place == 0 ? open : left.get(place - 1).isBlank())) {
                    left.remove(place);
                }
            }
        }
        return left;
    }

    private static int at(List<String> notes, List<String> block) {
        return Collections.indexOfSubList(notes.stream().map(String::strip).toList(), block);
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
