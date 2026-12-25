// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.mention;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MentionMatcherTest {

    private static final MentionRules DEFAULTS = new MentionRules(false, 3, 5, true, "everyone");
    private static final MentionCandidate WRITER = new MentionCandidate(id("Writer"), "Writer", false, false);

    @Test
    void aWholeNameIsFoundWithoutTheAt() {
        MentionScan scan = scan(DEFAULTS, "hey Leon, look", player("Leon"));

        assertEquals(List.of(id("Leon")), ids(scan));
        assertEquals(List.of(new MentionSpan(4, 8)), spans(scan, "Leon"));
        assertTrue(scan.targets().getFirst().named());
    }

    @Test
    void namesGluedToOtherLettersDigitsOrUnderscoresDoNotCount() {
        for (String text : List.of("Leonardo", "xLeon", "Leon_", "_Leon", "Leon2", "Leons Haus", "mail@Leon")) {
            assertTrue(scan(DEFAULTS, text, player("Leon")).empty(), text);
        }
    }

    @Test
    void punctuationAroundTheNameIsFine() {
        for (String text : List.of("(Leon)", "Leon!", "Leon's", "\"Leon\"", "Leon?", "...Leon...", "Leon:",
                "gg,Leon")) {
            MentionScan scan = scan(DEFAULTS, text, player("Leon"));
            int start = text.indexOf("Leon");
            assertEquals(List.of(new MentionSpan(start, start + 4)), spans(scan, "Leon"), text);
        }
    }

    @Test
    void theAtBelongsToTheMention() {
        assertEquals(List.of(new MentionSpan(3, 8)), spans(scan(DEFAULTS, "hi @Leon", player("Leon")), "Leon"));
        assertEquals(List.of(new MentionSpan(1, 6)), spans(scan(DEFAULTS, "@@Leon", player("Leon")), "Leon"));
        assertEquals(List.of(new MentionSpan(0, 5)), spans(scan(DEFAULTS, "@Leon: komm", player("Leon")), "Leon"));
    }

    @Test
    void caseDoesNotMatter() {
        assertEquals(List.of(new MentionSpan(0, 4)), spans(scan(DEFAULTS, "LEON?", player("Leon")), "Leon"));
        assertEquals(List.of(new MentionSpan(3, 8)), spans(scan(DEFAULTS, "yo @leon", player("Leon")), "Leon"));
        assertEquals(List.of(new MentionSpan(0, 6)), spans(scan(DEFAULTS, "swiftF hi",
                player("SwiftF")), "SwiftF"));
    }

    @Test
    void requireAtIgnoresThePlainName() {
        MentionRules rules = new MentionRules(true, 3, 5, true, "everyone");

        assertTrue(scan(rules, "Leon look", player("Leon")).empty());
        assertEquals(List.of(new MentionSpan(0, 5)), spans(scan(rules, "@Leon look", player("Leon")), "Leon"));
    }

    @Test
    void namesBelowTheMinimumLengthOnlyCountWithTheAt() {
        assertTrue(scan(DEFAULTS, "Al is here", player("Al")).empty());
        assertEquals(List.of(new MentionSpan(0, 3)), spans(scan(DEFAULTS, "@Al is here", player("Al")), "Al"));

        MentionRules strict = new MentionRules(false, 4, 5, true, "everyone");
        assertTrue(scan(strict, "Max power", player("Max")).empty());
        assertEquals(List.of(id("Max")), ids(scan(strict, "@Max power", player("Max"))));
        assertEquals(List.of(id("Mara")), ids(scan(strict, "Mara and Max", player("Max"), player("Mara"))));
    }

    @Test
    void theSenderIsNeverATarget() {
        MentionCandidate self = new MentionCandidate(id("Writer"), "Writer", false, true);

        assertTrue(new MentionMatcher(DEFAULTS).scan("I am Writer, @Writer", self.id(), List.of(self), true).empty());
        assertEquals(List.of(id("Leon")), ids(new MentionMatcher(DEFAULTS).scan("Writer and Leon", self.id(),
                List.of(self, player("Leon")), true)));
    }

    @Test
    void theSendersOwnNameIsNotPassedOnToAShorterName() {
        MentionCandidate self = new MentionCandidate(id(".Leon"), ".Leon", false, false);

        assertTrue(new MentionMatcher(DEFAULTS).scan("hi .Leon", self.id(), List.of(self, player("Leon")), false)
                .empty());
    }

    @Test
    void theLongestNameWinsOnOverlaps() {
        MentionCandidate leon = player("Leon");
        MentionCandidate leonie = player("Leonie");
        MentionCandidate bedrock = player(".Leon");

        assertEquals(List.of(id("Leonie")), ids(scan(DEFAULTS, "Leonie?", leon, leonie)));
        assertEquals(List.of(id("Leon")), ids(scan(DEFAULTS, "Leon?", leon, leonie)));
        assertEquals(List.of(id("Leon"), id("Leonie")), ids(scan(DEFAULTS, "Leon und Leonie", leonie, leon)));
        assertEquals(List.of(id(".Leon")), ids(scan(DEFAULTS, "hi .Leon", leon, bedrock)));
        assertEquals(List.of(new MentionSpan(3, 8)), spans(scan(DEFAULTS, "hi .Leon", leon, bedrock), ".Leon"));
        assertEquals(List.of(id("Leon")), ids(scan(DEFAULTS, "hi Leon", leon, bedrock)));
    }

    @Test
    void everyPlayerCountsOnceButEveryPlaceIsHighlighted() {
        MentionScan scan = scan(DEFAULTS, "Leon? Leon! @Leon", player("Leon"));

        assertEquals(1, scan.targets().size());
        assertEquals(List.of(new MentionSpan(0, 4), new MentionSpan(6, 10), new MentionSpan(12, 17)),
                spans(scan, "Leon"));
    }

    @Test
    void aNickedPlayerIsOnlyFoundByTheNick() {
        UUID leon = id("Leon");
        MentionCandidate nicked = new MentionCandidate(leon, "SwiftFox", false, true);

        assertTrue(scan(DEFAULTS, "is Leon here? @Leon", nicked).empty());
        MentionScan scan = scan(DEFAULTS, "gg SwiftFox", nicked);
        assertEquals(List.of(leon), ids(scan));
        assertEquals(List.of(new MentionSpan(3, 11)), scan.targets().getFirst().spans());
    }

    @Test
    void maxTargetsKeepsTheFirstNamesOfTheMessage() {
        MentionRules two = new MentionRules(false, 3, 2, true, "everyone");

        MentionScan scan = scan(two, "Carl, Anna, Bert and Carl", player("Anna"), player("Bert"), player("Carl"));

        assertEquals(List.of(id("Carl"), id("Anna")), ids(scan));
        assertEquals(2, spans(scan, "Carl").size());
    }

    @Test
    void hiddenPlayersNeverTakeTheSlotOfAVisiblePlayer() {
        MentionRules two = new MentionRules(false, 3, 2, true, "everyone");
        MentionCandidate anna = new MentionCandidate(id("Anna"), "Anna", true, true);

        assertEquals(List.of(id("Bert"), id("Carl")),
                ids(scan(two, "Anna Bert Carl", anna, player("Bert"), player("Carl"))));
        MentionScan roomy = scan(DEFAULTS, "Anna Bert Carl", anna, player("Bert"), player("Carl"));
        assertEquals(List.of(id("Bert"), id("Carl"), id("Anna")), ids(roomy));
        assertTrue(roomy.targets().getLast().hidden());
        assertFalse(roomy.targets().getFirst().hidden());
    }

    @Test
    void aHiddenPlayerChangesNothingForTheVisibleOnes() {
        MentionCandidate hidden = new MentionCandidate(id(".Leon"), ".Leon", true, true);
        MentionCandidate leon = player("Leon");

        MentionScan with = scan(DEFAULTS, "hi .Leon", hidden, leon);
        MentionScan without = scan(DEFAULTS, "hi .Leon", leon);

        assertEquals(without, with);
        assertEquals(List.of(id("Leon")), ids(with));
    }

    @Test
    void playersWithMentionsOffKeepTheirNameButAreNoTarget() {
        MentionCandidate leonie = new MentionCandidate(id("Leonie"), "Leonie", false, false);
        MentionRules one = new MentionRules(false, 3, 1, true, "everyone");

        assertTrue(scan(DEFAULTS, "Leonie", leonie, player("Leon")).empty());
        assertEquals(List.of(id("Bert")), ids(scan(one, "Leonie and Bert", leonie, player("Bert"))));
    }

    @Test
    void everyoneReachesEveryPlayerWithMentionsOn() {
        MentionCandidate anna = player("Anna");
        MentionCandidate bert = new MentionCandidate(id("Bert"), "Bert", false, false);
        MentionCandidate carl = new MentionCandidate(id("Carl"), "Carl", true, true);

        MentionScan scan = new MentionMatcher(DEFAULTS).scan("@everyone round starts", WRITER.id(),
                List.of(WRITER, anna, bert, carl), true);

        assertEquals(List.of(id("Anna"), id("Carl")), ids(scan));
        assertEquals(List.of(new MentionSpan(0, 9)), scan.everyone());
        scan.targets().forEach(target -> {
            assertFalse(target.named());
            assertEquals(List.of(new MentionSpan(0, 9)), target.spans());
        });
        assertTrue(scan.targets().getLast().hidden());
    }

    @Test
    void everyoneNeedsThePermissionTheSwitchAndTheAt() {
        MentionCandidate anna = player("Anna");
        MentionRules off = new MentionRules(false, 3, 5, false, "everyone");

        assertTrue(new MentionMatcher(DEFAULTS).scan("@everyone hi", WRITER.id(), List.of(WRITER, anna), false)
                .empty());
        assertTrue(new MentionMatcher(DEFAULTS).scan("hi everyone", WRITER.id(), List.of(WRITER, anna), true)
                .empty());
        assertTrue(new MentionMatcher(off).scan("@everyone hi", WRITER.id(), List.of(WRITER, anna), true).empty());
        assertTrue(new MentionMatcher(DEFAULTS).scan("@everyones", WRITER.id(), List.of(WRITER, anna), true)
                .empty());
    }

    @Test
    void everyoneIsNotLimitedByMaxTargets() {
        MentionRules one = new MentionRules(false, 3, 1, true, "everyone");

        MentionScan scan = new MentionMatcher(one).scan("@EVERYONE", WRITER.id(),
                List.of(WRITER, player("Anna"), player("Bert"), player("Carl")), true);

        assertEquals(List.of(id("Anna"), id("Bert"), id("Carl")), ids(scan));
    }

    @Test
    void aNamedPlayerAlsoGetsTheEveryoneHighlight() {
        MentionScan scan = new MentionMatcher(DEFAULTS).scan("@everyone and Anna", WRITER.id(),
                List.of(WRITER, player("Anna"), player("Bert")), true);

        assertEquals(List.of(id("Anna"), id("Bert")), ids(scan));
        assertTrue(scan.targets().getFirst().named());
        assertEquals(List.of(new MentionSpan(0, 9), new MentionSpan(14, 18)), spans(scan, "Anna"));
        assertFalse(scan.targets().getLast().named());
    }

    @Test
    void theEveryoneWordComesFromTheSettings() {
        MentionRules german = new MentionRules(false, 3, 5, true, "alle");
        List<MentionCandidate> players = List.of(WRITER, player("Anna"));

        assertEquals(List.of(id("Anna")), ids(new MentionMatcher(german).scan("@alle los", WRITER.id(), players,
                true)));
        assertTrue(new MentionMatcher(german).scan("@everyone los", WRITER.id(), players, true).empty());
    }

    @Test
    void aPlayerNamedLikeTheEveryoneWordIsStillMentionedWithoutThePermission() {
        MentionCandidate everyone = player("everyone");

        MentionScan scan = new MentionMatcher(DEFAULTS).scan("@everyone", WRITER.id(),
                List.of(WRITER, everyone, player("Anna")), false);

        assertEquals(List.of(id("everyone")), ids(scan));
        assertTrue(scan.everyone().isEmpty());
    }

    @Test
    void emptyTextFindsNothing() {
        assertTrue(scan(DEFAULTS, "", player("Leon")).empty());
        assertTrue(scan(DEFAULTS, "   ", player("Leon")).empty());
        assertTrue(scan(DEFAULTS, "Leon").empty());
    }

    private static MentionScan scan(MentionRules rules, String text, MentionCandidate... players) {
        List<MentionCandidate> candidates = new ArrayList<>();
        candidates.add(WRITER);
        candidates.addAll(List.of(players));
        return new MentionMatcher(rules).scan(text, WRITER.id(), candidates, false);
    }

    private static MentionCandidate player(String name) {
        return new MentionCandidate(id(name), name, false, true);
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private static List<UUID> ids(MentionScan scan) {
        return scan.targets().stream().map(MentionTarget::id).toList();
    }

    private static List<MentionSpan> spans(MentionScan scan, String name) {
        Optional<MentionTarget> target = scan.targets().stream().filter(found -> found.id().equals(id(name)))
                .findFirst();
        return target.map(MentionTarget::spans).orElse(List.of());
    }
}
