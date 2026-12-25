// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class MentionMatcher {

    private static final char AT = '@';

    private static final Comparator<Claim> BY_START = Comparator.comparingInt(claim -> claim.span().start());
    private static final Comparator<Claim> LONGEST_FIRST = Comparator.comparingInt(Claim::length).reversed()
            .thenComparingInt(claim -> claim.everyone() ? 0 : 1)
            .thenComparing(BY_START);

    private final MentionRules rules;

    public MentionMatcher(MentionRules rules) {
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    public MentionScan scan(String text, UUID sender, List<MentionCandidate> candidates, boolean everyoneAllowed) {
        Objects.requireNonNull(sender, "sender");
        if (text == null || text.isBlank()) {
            return MentionScan.NONE;
        }
        List<Claim> visible = new ArrayList<>();
        List<Claim> hidden = new ArrayList<>();
        for (MentionCandidate candidate : candidates) {
            List<Claim> pass = candidate.hidden() && !candidate.id().equals(sender) ? hidden : visible;
            for (MentionSpan span : occurrences(text, candidate.name(), false)) {
                pass.add(new Claim(candidate, span, candidate.name().length()));
            }
        }
        if (everyoneAllowed && rules.everyoneEnabled() && !rules.everyoneWord().isEmpty()) {
            for (MentionSpan span : occurrences(text, rules.everyoneWord(), true)) {
                visible.add(new Claim(null, span, rules.everyoneWord().length()));
            }
        }
        List<Claim> shown = select(visible, List.of());
        List<Claim> secret = select(hidden, shown);
        List<MentionSpan> everyone = shown.stream().filter(Claim::everyone).map(Claim::span).toList();
        Map<UUID, List<MentionSpan>> named = new LinkedHashMap<>();
        Map<UUID, MentionCandidate> owners = new HashMap<>();
        collect(shown, sender, named, owners);
        collect(secret, sender, named, owners);
        List<MentionTarget> targets = new ArrayList<>();
        named.forEach((id, spans) -> targets.add(new MentionTarget(id, merge(spans, everyone), true,
                owners.get(id).hidden())));
        if (!everyone.isEmpty()) {
            Set<UUID> reached = new HashSet<>(named.keySet());
            for (MentionCandidate candidate : candidates) {
                if (candidate.enabled() && !candidate.id().equals(sender) && reached.add(candidate.id())) {
                    targets.add(new MentionTarget(candidate.id(), everyone, false, candidate.hidden()));
                }
            }
        }
        return new MentionScan(targets, everyone);
    }

    private List<MentionSpan> occurrences(String text, String name, boolean atOnly) {
        int length = name.length();
        if (name.isBlank() || length > text.length()) {
            return List.of();
        }
        List<MentionSpan> found = new ArrayList<>();
        for (int start = 0; start + length <= text.length(); start++) {
            int end = start + length;
            if (!text.regionMatches(true, start, name, 0, length)
                    || end < text.length() && wordChar(text.charAt(end))) {
                continue;
            }
            if (start > 0 && text.charAt(start - 1) == AT) {
                int at = start - 1;
                if (at == 0 || !wordChar(text.charAt(at - 1))) {
                    found.add(new MentionSpan(at, end));
                }
            } else if (!atOnly && !rules.requireAt() && length >= rules.minLength()
                    && (start == 0 || !wordChar(text.charAt(start - 1)))) {
                found.add(new MentionSpan(start, end));
            }
        }
        return found;
    }

    private void collect(List<Claim> claims, UUID sender, Map<UUID, List<MentionSpan>> named,
                         Map<UUID, MentionCandidate> owners) {
        for (Claim claim : claims) {
            MentionCandidate owner = claim.owner();
            if (owner == null || !owner.enabled() || owner.id().equals(sender)) {
                continue;
            }
            List<MentionSpan> spans = named.get(owner.id());
            if (spans != null) {
                spans.add(claim.span());
            } else if (named.size() < rules.maxTargets()) {
                named.put(owner.id(), new ArrayList<>(List.of(claim.span())));
                owners.put(owner.id(), owner);
            }
        }
    }

    private static List<Claim> select(List<Claim> claims, List<Claim> taken) {
        List<Claim> sorted = new ArrayList<>(claims);
        sorted.sort(LONGEST_FIRST);
        List<Claim> chosen = new ArrayList<>();
        for (Claim claim : sorted) {
            if (free(claim, taken) && free(claim, chosen)) {
                chosen.add(claim);
            }
        }
        chosen.sort(BY_START);
        return chosen;
    }

    private static boolean free(Claim claim, List<Claim> taken) {
        for (Claim other : taken) {
            if (other.span().overlaps(claim.span())) {
                return false;
            }
        }
        return true;
    }

    private static List<MentionSpan> merge(List<MentionSpan> spans, List<MentionSpan> everyone) {
        if (everyone.isEmpty()) {
            return spans;
        }
        List<MentionSpan> merged = new ArrayList<>(spans);
        merged.addAll(everyone);
        merged.sort(Comparator.comparingInt(MentionSpan::start));
        return merged;
    }

    private static boolean wordChar(char character) {
        return Character.isLetterOrDigit(character) || character == '_';
    }

    private record Claim(MentionCandidate owner, MentionSpan span, int length) {

        private boolean everyone() {
            return owner == null;
        }
    }
}
