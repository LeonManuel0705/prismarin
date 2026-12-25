// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class YamlNotesTest {

    private static String carry(String old, String fresh) {
        String carried = String.join("\n", YamlNotes.carry(old.lines().toList(), fresh.lines().toList())) + "\n";
        assertEquals(carried, String.join("\n", YamlNotes.carry(carried.lines().toList(), fresh.lines().toList()))
                + "\n", "a second save changes nothing");
        return carried;
    }

    @Test
    void commentsBlankLinesAndTheEndStayWhereTheyWere() {
        assertEquals("""
                # Our network

                # ask Leon first
                server-id: lobby  # the old one

                # two lines
                #   indented
                storage: # shared
                  mode: LOCAL
                  # mode: MONGO
                  pool: 8
                modules:
                  new: true

                # redis: later
                """, carry("""
                # Our network

                # ask Leon first
                server-id: lobby  # the old one

                # two lines
                #   indented
                storage: # shared
                  mode: LOCAL
                  # mode: MONGO
                  pool: 8

                # redis: later
                """, """
                server-id: lobby
                storage:
                  mode: LOCAL
                  pool: 8
                modules:
                  new: true
                """));
    }

    @Test
    void commentsGoAwayWithTheirKeyAndTheTopStays() {
        assertEquals("""
                # Top

                b: 2
                # c
                c:
                  # d
                  d: 1
                """, carry("""
                # Top

                # a
                a: 1 # one
                # c
                c:
                  # e
                  e: 1
                  # d
                  d: 1
                b: 2
                """, """
                b: 2
                c:
                  d: 1
                """));
    }

    @Test
    void theSameKeyInEveryListItemKeepsItsOwnComment() {
        assertEquals("""
                sites:
                - name: one
                  url: a
                # second
                - name: two
                  # url of two
                  url: b # b
                # third
                - name: three
                # fourth
                - name: four
                """, carry("""
                sites:
                  - name: one
                  # second
                  - name: two
                    # url of two
                    url: b # b
                  - # third
                    name: three
                  -
                    # fourth
                    name: four
                """, """
                sites:
                - name: one
                  url: a
                - name: two
                  url: b
                - name: three
                - name: four
                """));
    }

    @Test
    void listItemsAreFoundByTextAndOccurrence() {
        assertEquals("""
                economy:
                  currencies:
                  # first
                  - coins
                  - gems # shiny: yes
                      # far right
                  # again
                  - coins
                  - a long
                    text # wrapped
                other:
                - coins
                """, carry("""
                economy:
                  currencies:
                    # first
                    - "coins"
                    # gone
                    - points
                    - 'gems' # shiny: yes
                      # far right
                    # again
                    - coins
                    - a long text # wrapped
                other: [coins]
                """, """
                economy:
                  currencies:
                  - coins
                  - gems
                  - coins
                  - a long
                    text
                other:
                - coins
                """));
    }

    @Test
    void itemsThatAreWrittenDifferentlyAreFoundByTheirPlace() {
        assertEquals("""
                - 7 # seven
                # two
                - true
                - 1.5 # price
                - 1110 # evening
                # last
                - c
                """, carry("""
                - 07 # seven
                -
                # two
                - yes
                - 1.50 # price
                - 18:30 # evening
                # last
                - c
                """, """
                - 7
                - true
                - 1.5
                - 1110
                - c
                """));
        assertEquals("- c # c\n- d\n", carry("- a # a\n- c # c\n", "- c\n- d\n"),
                "a place whose old item was found elsewhere stays without a note");
        assertEquals("# empty\n- ''\n# list\n- - a\n- b\n", carry("- # none\n# empty\n- ''\n# list\n- [a]\n- b\n",
                "- ''\n- - a\n- b\n"));
    }

    @Test
    void aPathIsFoundWithoutRegardToCase() {
        assertEquals("""
                npcs:
                  # the shop
                  shop: # by the gate
                    # sells
                    Name: a
                  # upper
                  SHOP:
                    Name: b
                """, carry("""
                npcs:
                  # the shop
                  Shop: # by the gate
                    # sells
                    name: a
                  # upper
                  SHOP:
                    name: b
                """, """
                npcs:
                  shop:
                    Name: a
                  SHOP:
                    Name: b
                """));
    }

    @Test
    void aKeyWithoutAValueKeepsItsPlaceAndItsNotes() {
        String old = """
                # first
                first: # none
                # stats
                stats:
                  shown: 5
                  # best ones
                  featured:
                  # - wins

                  # a list
                  games: ~
                    # - bedwars

                # numbers
                metrics:
                    # enabled: true

                # last
                last: 1
                """;
        assertEquals(old.replace("last: 1", "last: 1\nnew: 1"), carry(old, """
                stats:
                  shown: 5
                last: 1
                new: 1
                """));
        assertEquals("""
                # first
                first: # none
                # stats
                stats:
                  shown: 5
                  # best ones
                  featured:
                  - kills
                  # - wins

                  # a list
                  games: ~
                    # - bedwars

                # last
                last: 1

                # numbers
                metrics:
                  enabled: false
                  # enabled: true
                """, carry(old, """
                stats:
                  shown: 5
                  featured:
                  - kills
                last: 1
                metrics:
                  enabled: false
                """));
    }

    @Test
    void aSectionWithEntriesCommentedOutGetsNoBraces() {
        assertEquals("""
                actions: # none yet
                  # kick:
                  #   icon: BARRIER
                reasons:
                # - chat
                b: 1
                """, carry("""
                actions: # none yet
                  # kick:
                  #   icon: BARRIER
                reasons:
                # - chat
                b: 1
                """, """
                actions: {}
                reasons: []
                b: 1
                """));
        assertEquals("""
                actions: {}
                  # kick:
                pads: {}
                """, carry("""
                actions: {}
                  # kick:
                pads:
                """, """
                actions: {}
                pads: {}
                """));
        String deep = "a:\n  b:\n  # - x\n  c: 1\n";
        assertEquals(deep, carry("a:\n b:\n # - x\n c: 1\n", "a:\n  b: []\n  c: 1\n"));
    }

    @Test
    void aTextWithBracesOrEmptyLinesStaysWhole() {
        assertEquals("a: x []\n  # - x\nb: 1\n", carry("a:\n  # - x\nb: 1\n", "a: x []\nb: 1\n"));
        assertEquals("a: |-\n  give {}\n\n  give []\n# - x\nb: 1\n", carry("a:\n  # - x\nb: 1\n",
                "a: |-\n  give {}\n\n  give []\nb: 1\n"));
    }

    @Test
    void aSectionOfKeysWithoutValuesStays() {
        String old = """
                reports: # none yet
                  # buttons
                  menu-actions:
                    # kick: kick %player%
                """;
        assertEquals(old, carry(old, "reports: {}\n"));
        assertEquals("a:\n  # b: 1\n", carry("a:\n  # b: 1\n", "{}\n"));
        for (String value : List.of("a: 5\n", "a: x {}\n", "a:\n- 5\n", "a:\n  c: 5\n")) {
            assertEquals(value, carry("a:\n-\n", value));
        }
        for (String value : List.of("a: 5\n", "a: x {}\n", "a:\n- 5\n")) {
            assertEquals(value, carry("a:\n  b:\n", value));
        }
        for (String text : List.of("a: |\n", "a: !!str\n")) {
            assertEquals("b: 1\n", carry(text + "b: 1\n", "b: 1\n"));
        }
        assertEquals("a:\n- c: 1\n  b:\n    # b\n", carry("a:\n  - b:\n      # b\n    c: 1\n", "a:\n- c: 1\n"));
    }

    @Test
    void notesAtTheEndOfASectionStayInIt() {
        String old = """
                permissions:
                  trust-operators: true
                  # only on the test server
                # reports
                reports:
                    entries:
                    - clan
                    # - party
                    size: 5
                      # five is enough
                gone: 1
                """;
        assertEquals("""
                permissions:
                  trust-operators: true
                  strict: false
                  # only on the test server
                staff-list:
                  commands: []
                # reports
                reports:
                  entries:
                  - clan
                  - friends
                  # - party
                  sort: name
                  size: 5
                      # five is enough
                  color: red
                """, carry(old, """
                permissions:
                  trust-operators: true
                  strict: false
                staff-list:
                  commands: []
                reports:
                  entries:
                  - clan
                  - friends
                  sort: name
                  size: 5
                  color: red
                """));
        assertEquals("a:\n- x\n# - old\nnew: 1\nb: 1\n", carry("a:\n# - old\nb: 1\n", "a:\n- x\nnew: 1\nb: 1\n"));
        assertEquals("a:\n- x\nnew: 1\n# - old\nb: 1\n", carry("a:\n  - x\n# - old\nb: 1\n",
                "a:\n- x\nnew: 1\nb: 1\n"));
        assertEquals("""
                a:
                  b:
                    c: 1
                    new: 1
                  new: 1
                  # b is over
                    # further in
                  # a is over
                new: 1
                """, carry("""
                a:
                  b:
                    c: 1
                  # b is over
                    # further in
                  # a is over
                """, """
                a:
                  b:
                    c: 1
                    new: 1
                  new: 1
                new: 1
                """));
    }

    @Test
    void whatLooksLikeACommentInsideAValueIsNone() {
        String fresh = """
                a: |-
                  # one
                  text # two

                    # three
                b: 'x # y'
                c: '#22D3EE'
                d: a#b
                e: 'it''s # f'
                f: "\\"# g"
                g: 'one # two'
                h: x
                i: |2-
                    x
                  # y
                j: |-
                  # z
                  x
                """;
        assertEquals(fresh.replace("d: a#b", "d: a#b  # real").replace("h: x", "# h\nh: x"), carry("""
                a: |-
                    # one
                    text # two

                      # three
                b: "x # y"
                c: "#22D3EE"
                d: a#b  # real
                e: 'it''s
                  # f'
                f: "\\"#
                  g"
                g: >-
                  one
                  # two
                # h
                h: x
                i: |2-
                    x
                  # y
                j: &mark !!str |-
                    # z
                    x
                """, fresh));
    }

    @Test
    void commentsBehindLongValuesStayBehindThem() {
        assertEquals("""
                a: one
                  two # a
                b: |- # b
                  one
                  two
                c: 'one
                  two' # c
                d: # d
                - x
                e: {} # e
                f: 'x' # f
                g: one
                  two
                  # h
                h: 'x' # x
                # i
                # ii
                i: x # iii
                """, carry("""
                a: one two # a
                b: "one\\ntwo" # b
                c: "one two" # c
                d: [x] # d
                e: {   } # e
                f: x\t# f
                g: one
                  two
                  # h
                h: 'x'# x
                i: # i
                  # ii
                  x # iii
                """, """
                a: one
                  two
                b: |-
                  one
                  two
                c: 'one
                  two'
                d:
                - x
                e: {}
                f: 'x'
                g: one
                  two
                h: 'x'
                i: x
                """));
    }

    @Test
    void commentsInsideFlowListsStandAboveTheKey() {
        assertEquals("""
                # first
                # it's ]
                # last
                a: # a
                - it's
                - 'y # z]'
                b: 1
                """, carry("""
                a: [ # first
                  it's, # it's ]
                  "y # z]"
                  # last
                  ] # a
                b: 1
                """, """
                a:
                - it's
                - 'y # z]'
                b: 1
                """));
    }

    @Test
    void aFlowMapInAListKeepsItsComments() {
        assertEquals("""
                a:
                # one
                - b: 1 # c
                  c: 2
                - - x # nested
                """, carry("""
                a:
                  # one
                  - {b: 1, c: 2} # c
                  -
                    - x # nested
                """, """
                a:
                - b: 1
                  c: 2
                - - x
                """));
    }

    @Test
    void quotedKeysAreTheSameKey() {
        assertEquals("""
                # one
                bw-1: 1
                # two
                'a: b': 2
                # three
                it's "x": 3
                # four
                it's: 4
                """, carry("""
                # one
                "bw-1": 1
                # two
                "a: b": 2
                # three
                "it's \\"x\\"": 3
                # four
                'it''s': 4
                """, """
                bw-1: 1
                'a: b': 2
                it's "x": 3
                it's: 4
                """));
    }

    @Test
    void aCommentNeverBecomesPartOfATextAboveIt() {
        assertEquals("""
                a: |+
                  one

                # far right
                b: |-
                  two

                # end
                """, carry("""
                a: "one\\n\\n"

                      # far right
                b: "two"

                    # end
                """, """
                a: |+
                  one

                b: |-
                  two
                """));
        for (String old : List.of("a: |+\n  x\n\n# a\n\nc: 1\n", "a: |+\n  x\n\nb:\n\nc: 1\n")) {
            assertEquals(old, carry(old, "a: |+\n  x\n\nc: 1\n"));
        }
    }

    @Test
    void aFileWithoutKeysKeepsItsCommentsAtTheTop() {
        assertEquals("a: 1\n", carry("", "a: 1\n"));
        assertEquals("# mine\n\na: 1\n", carry("# mine\n", "a: 1\n"));
        assertEquals("# mine\n\n{}\n# end\n", carry("# mine\n\n---\na: 1\n# end\n", "{}\n"));
        assertEquals("# mine\n\nb: 1\n", carry("---\n# mine\n\na: 1\n", "b: 1\n"));
        assertEquals("a: 1\n# mine\n", carry("{a: 1} # mine\n", "a: 1\n"));
        assertEquals("a: 1 # one\n", carry("--- # start\na: 1 # one\n", "a: 1\n"));
    }

    @Test
    void linesThatAreNoKeyKeepTheirNotes() {
        assertEquals("# a\na:\nb: 1\n# b\n# one\nc: 2\n", carry("# a\na:\n? b # b\n: 1 # one\nc: 2\n",
                "b: 1\nc: 2\n"));
    }

    @Test
    void windowsLineEndsAndTabsInCommentsStayOut() {
        assertEquals(List.of("# a\tb", "a: 1 # c\td"), YamlNotes.carry("# a\tb\r\na: 1 # c\td\r\n".lines().toList(),
                List.of("a: 1")));
    }
}
