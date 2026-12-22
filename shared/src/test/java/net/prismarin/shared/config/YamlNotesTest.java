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
                """, carry("""
                sites:
                  - name: one
                  # second
                  - name: two
                    # url of two
                    url: b # b
                  - # third
                    name: three
                """, """
                sites:
                - name: one
                  url: a
                - name: two
                  url: b
                - name: three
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
    }

    @Test
    void aFileWithoutKeysKeepsItsCommentsAtTheTop() {
        assertEquals("a: 1\n", carry("", "a: 1\n"));
        assertEquals("# mine\n\na: 1\n", carry("# mine\n", "a: 1\n"));
        assertEquals("# mine\n\n{}\n# end\n", carry("# mine\n\n---\na: 1\n# end\n", "{}\n"));
        assertEquals("# mine\n\nb: 1\n", carry("---\n# mine\n\na: 1\n", "b: 1\n"));
        assertEquals("a: 1\n# mine\n", carry("{a: 1} # mine\n", "a: 1\n"));
    }

    @Test
    void windowsLineEndsAndTabsInCommentsStayOut() {
        assertEquals(List.of("# a\tb", "a: 1 # c\td"), YamlNotes.carry("# a\tb\r\na: 1 # c\td\r\n".lines().toList(),
                List.of("a: 1")));
    }
}
