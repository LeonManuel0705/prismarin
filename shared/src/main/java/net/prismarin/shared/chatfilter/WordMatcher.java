// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.chatfilter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class WordMatcher {

    private static final int MAX_JOINED = 24;
    private static final long PATTERN_BUDGET_NANOS = 50_000_000L;
    private static final Logger LOGGER = Logger.getLogger(WordMatcher.class.getName());
    private static final Set<String> SLOW = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAR = ConcurrentHashMap.newKeySet();

    enum Kind {
        WORD,
        PREFIX,
        SUFFIX,
        CONTAINS
    }

    record Token(int start, int end) {
    }

    private record Entry(String source, Kind kind, Pattern pattern, int length, char first, char last) {

        boolean matches(String canonical) {
            if (canonical.length() < length || !possible(canonical)) {
                return false;
            }
            Matcher matcher = pattern.matcher(canonical);
            return switch (kind) {
                case WORD -> matcher.matches();
                case PREFIX -> matcher.lookingAt();
                case SUFFIX, CONTAINS -> matcher.find();
            };
        }

        private boolean possible(String canonical) {
            return switch (kind) {
                case WORD, PREFIX -> canonical.charAt(0) == first;
                case SUFFIX -> canonical.charAt(canonical.length() - 1) == last;
                case CONTAINS -> canonical.indexOf(first) >= 0;
            };
        }
    }

    private record Phrase(String source, List<Pattern> words) {
    }

    private final List<Entry> entries;
    private final List<Phrase> phrases;
    private final List<Pattern> patterns;
    private final Set<String> allowed;

    private WordMatcher(List<Entry> entries, List<Phrase> phrases, List<Pattern> patterns, Set<String> allowed) {
        this.entries = List.copyOf(entries);
        this.phrases = List.copyOf(phrases);
        this.patterns = List.copyOf(patterns);
        this.allowed = Set.copyOf(allowed);
    }

    public static WordMatcher compile(List<String> words, List<String> regexes, List<String> allowed,
                                      List<String> problems) {
        List<Entry> entries = new ArrayList<>();
        List<Phrase> phrases = new ArrayList<>();
        for (String raw : words) {
            String trimmed = raw == null ? "" : raw.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            boolean leading = trimmed.startsWith("*");
            boolean trailing = trimmed.length() > 1 && trimmed.endsWith("*");
            String core = trimmed.substring(leading ? 1 : 0, trailing ? trimmed.length() - 1 : trimmed.length()).trim();
            List<String> parts = TextNormalizer.words(core).stream().map(TextNormalizer::canonical).toList();
            if (parts.isEmpty() || parts.stream().anyMatch(String::isEmpty)) {
                problems.add("words.list: '" + raw + "' has no letters and is skipped");
                continue;
            }
            if (parts.size() > 1) {
                phrases.add(new Phrase(trimmed, parts.stream().map(part -> pattern(part, Kind.WORD)).toList()));
                entries.add(entry(trimmed, String.join("", parts), Kind.WORD));
                continue;
            }
            Kind kind = leading && trailing ? Kind.CONTAINS : leading ? Kind.SUFFIX : trailing ? Kind.PREFIX : Kind.WORD;
            entries.add(entry(trimmed, parts.getFirst(), kind));
        }
        List<Pattern> patterns = new ArrayList<>();
        for (String regex : regexes) {
            if (regex == null || regex.isBlank()) {
                continue;
            }
            try {
                patterns.add(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            } catch (PatternSyntaxException e) {
                problems.add("words.patterns: '" + regex + "' is no valid regular expression: " + e.getDescription());
            }
        }
        Set<String> exempt = new HashSet<>();
        for (String word : allowed) {
            String canonical = word == null ? "" : TextNormalizer.canonical(word);
            if (!canonical.isEmpty()) {
                exempt.add(canonical);
            }
        }
        return new WordMatcher(entries, phrases, patterns, exempt);
    }

    public boolean empty() {
        return entries.isEmpty() && patterns.isEmpty();
    }

    public List<Span> find(String text) {
        return find(text, List.of(new int[] {0, text.length()}));
    }

    public List<Span> find(String whole, List<int[]> windows) {
        List<Span> found = new ArrayList<>();
        for (int[] window : windows) {
            tokens(whole, window[0], window[1], found);
        }
        if (!patterns.isEmpty()) {
            String view = Budget.view(whole);
            for (Pattern pattern : patterns) {
                scan(view, windows, pattern, System.nanoTime() + PATTERN_BUDGET_NANOS, found);
            }
        }
        return found;
    }

    private static void scan(String view, List<int[]> windows, Pattern pattern, long deadline, List<Span> found) {
        Budget budget = new Budget(view, deadline);
        try {
            for (int[] window : windows) {
                budget.limit(window[0] - Budget.MARGIN, window[1] + Budget.MARGIN);
                Matcher matcher = pattern.matcher(budget);
                matcher.region(window[0], window[1]).useTransparentBounds(true).useAnchoringBounds(false);
                try {
                    while (matcher.find()) {
                        if (matcher.end() > matcher.start()) {
                            found.add(new Span(matcher.start(), matcher.end(), pattern.pattern()));
                        }
                    }
                } catch (Budget.OutOfReach e) {
                    if (FAR.add(pattern.pattern())) {
                        LOGGER.warning("chat-filter.yml: words.patterns '" + pattern.pattern() + "' looks further"
                                + " than " + Budget.MARGIN + " characters around a part of a long text, it skips"
                                + " the parts where it does. Keep lookarounds short.");
                    }
                }
            }
        } catch (Budget.Exceeded e) {
            if (SLOW.add(pattern.pattern())) {
                LOGGER.warning("chat-filter.yml: words.patterns '" + pattern.pattern() + "' needed more than "
                        + PATTERN_BUDGET_NANOS / 1_000_000L + " ms on a text and was stopped for the rest of it."
                        + " On long texts such as books every .* or \\w+ followed by more pattern costs time for"
                        + " each part, so keep patterns short and anchored to words.");
            }
        } catch (StackOverflowError e) {
            if (SLOW.add(pattern.pattern())) {
                LOGGER.warning("chat-filter.yml: words.patterns '" + pattern.pattern() + "' ran too deep on a text"
                        + " and was stopped for the rest of it. Avoid repeated groups such as (?:a|b)*.");
            }
        }
    }

    private void tokens(String whole, int from, int to, List<Span> found) {
        String text = whole.substring(from, to);
        List<Span> spans = new ArrayList<>();
        List<Token> spaced = split(text, Character::isWhitespace);
        List<Token> parts = split(text, c -> Character.isWhitespace(c)
                || !Character.isLetterOrDigit(c) && !TextNormalizer.leet((char) c));
        Set<Token> seen = new HashSet<>();
        for (Token token : spaced) {
            if (seen.add(token)) {
                single(text, token, spans);
            }
        }
        for (Token token : parts) {
            if (seen.add(token)) {
                single(text, token, spans);
            }
        }
        joined(text, spaced, spans);
        phrases(text, parts, spans);
        for (Span span : spans) {
            found.add(new Span(span.start() + from, span.end() + from, span.detail()));
        }
    }

    static final class Budget implements CharSequence {

        static final int MARGIN = 512;
        static final int MARKS = 16;

        private final CharSequence text;
        private final long deadline;
        private int reads;
        private int low;
        private int high = Integer.MAX_VALUE;

        Budget(CharSequence text, long deadline) {
            this.text = text;
            this.deadline = deadline;
        }

        @Override
        public int length() {
            return text.length();
        }

        void limit(int from, int to) {
            low = from;
            high = to;
        }

        static String view(String text) {
            StringBuilder view = null;
            int run = 0;
            for (int index = 0; index < text.length(); index++) {
                if (Character.getType(text.charAt(index)) != Character.NON_SPACING_MARK) {
                    run = 0;
                    continue;
                }
                if (++run > MARKS) {
                    if (view == null) {
                        view = new StringBuilder(text);
                    }
                    view.setCharAt(index, '\u20DD');
                }
            }
            return view == null ? text : view.toString();
        }

        @Override
        public char charAt(int index) {
            if (index < low || index >= high) {
                throw new OutOfReach();
            }
            if ((++reads & 0x3FF) == 0 && System.nanoTime() > deadline) {
                throw new Exceeded();
            }
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new Budget(text.subSequence(start, end), deadline);
        }

        @Override
        public String toString() {
            return text.toString();
        }

        static final class Exceeded extends RuntimeException {

            Exceeded() {
                super(null, null, false, false);
            }
        }

        static final class OutOfReach extends RuntimeException {

            OutOfReach() {
                super(null, null, false, false);
            }
        }
    }

    private void single(String text, Token token, List<Span> spans) {
        int[] inner = TextNormalizer.trimmed(text, token.start(), token.end());
        String innerCanonical = inner[1] > inner[0] ? TextNormalizer.canonical(text.substring(inner[0], inner[1])) : "";
        String fullCanonical = TextNormalizer.canonical(text.substring(token.start(), token.end()));
        if (!innerCanonical.isEmpty() && !allowed.contains(innerCanonical)) {
            Entry entry = matching(innerCanonical);
            if (entry != null) {
                spans.add(new Span(inner[0], inner[1], entry.source()));
                return;
            }
        }
        if (!fullCanonical.isEmpty() && !fullCanonical.equals(innerCanonical) && !allowed.contains(fullCanonical)) {
            Entry entry = matching(fullCanonical);
            if (entry != null) {
                spans.add(new Span(token.start(), token.end(), entry.source()));
            }
        }
    }

    private void joined(String text, List<Token> spaced, List<Span> spans) {
        int index = 0;
        while (index < spaced.size()) {
            int end = index;
            while (end < spaced.size() && end - index < MAX_JOINED
                    && TextNormalizer.canonical(slice(text, spaced.get(end))).length() == 1) {
                end++;
            }
            if (end - index >= 2) {
                letters(text, spaced.subList(index, end), spans);
                index = end;
            } else {
                index++;
            }
        }
    }

    private void letters(String text, List<Token> run, List<Span> spans) {
        for (int from = 0; from < run.size(); from++) {
            StringBuilder word = new StringBuilder();
            for (int to = from; to < run.size(); to++) {
                word.append(TextNormalizer.canonical(slice(text, run.get(to))));
                if (to == from || allowed.contains(word.toString())) {
                    continue;
                }
                Entry entry = matching(word.toString());
                if (entry != null) {
                    spans.add(new Span(run.get(from).start(), run.get(to).end(), entry.source()));
                }
            }
        }
    }

    private void phrases(String text, List<Token> parts, List<Span> spans) {
        if (phrases.isEmpty()) {
            return;
        }
        List<String> words = new ArrayList<>(parts.size());
        for (Token token : parts) {
            int[] inner = TextNormalizer.trimmed(text, token.start(), token.end());
            words.add(inner[1] > inner[0] ? TextNormalizer.canonical(text.substring(inner[0], inner[1])) : "");
        }
        for (Phrase phrase : phrases) {
            int size = phrase.words().size();
            for (int start = 0; start + size <= words.size(); start++) {
                boolean all = true;
                for (int offset = 0; offset < size && all; offset++) {
                    all = phrase.words().get(offset).matcher(words.get(start + offset)).matches();
                }
                if (all) {
                    spans.add(new Span(parts.get(start).start(), parts.get(start + size - 1).end(), phrase.source()));
                }
            }
        }
    }

    private Entry matching(String canonical) {
        for (Entry entry : entries) {
            if (entry.matches(canonical)) {
                return entry;
            }
        }
        return null;
    }

    private static Entry entry(String source, String canonical, Kind kind) {
        return new Entry(source, kind, pattern(canonical, kind), canonical.length(), canonical.charAt(0),
                canonical.charAt(canonical.length() - 1));
    }

    static Pattern pattern(String canonical, Kind kind) {
        StringBuilder body = new StringBuilder();
        int[] codePoints = canonical.codePoints().toArray();
        for (int index = 0; index < codePoints.length; index++) {
            int count = 1;
            while (index + 1 < codePoints.length && codePoints[index + 1] == codePoints[index]) {
                count++;
                index++;
            }
            body.append(literal(codePoints[index])).append(count == 1 ? "++" : "{" + count + ",}+");
        }
        String first = codePoints.length == 0 ? "" : "(?<!" + literal(codePoints[0]) + ")";
        String regex = kind == Kind.SUFFIX ? first + "(?:" + body + ")$" : first + body;
        return Pattern.compile(regex);
    }

    private static String literal(int codePoint) {
        return Character.isLetter(codePoint) ? Character.toString(codePoint) : Pattern.quote(Character.toString(codePoint));
    }

    private static String slice(String text, Token token) {
        return text.substring(token.start(), token.end());
    }

    static List<Token> split(String text, IntPredicate separator) {
        List<Token> tokens = new ArrayList<>();
        int start = -1;
        for (int index = 0; index < text.length(); index++) {
            boolean split = separator.test(text.charAt(index));
            if (split && start >= 0) {
                tokens.add(new Token(start, index));
                start = -1;
            } else if (!split && start < 0) {
                start = index;
            }
        }
        if (start >= 0) {
            tokens.add(new Token(start, text.length()));
        }
        return tokens;
    }
}
