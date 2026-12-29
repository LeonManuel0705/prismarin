// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.config;

import java.nio.charset.CharacterCodingException;
import java.nio.file.AccessDeniedException;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.internal.snakeyaml.error.Mark;
import org.spongepowered.configurate.yaml.internal.snakeyaml.error.MarkedYAMLException;

public final class YamlProblem {

    private static final int MAX_CAUSES = 16;
    private static final String UNREADABLE = "it is not valid YAML";

    private YamlProblem() {
        throw new AssertionError();
    }

    // The parser quotes the broken line, which may hold a password, so only its place and a known cause are named.
    public static String describe(Throwable failure) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSES; depth++) {
            if (cause instanceof SerializationException) {
                return cause.getMessage();
            }
            if (cause instanceof CharacterCodingException) {
                return "it is not saved as UTF-8";
            }
            if (cause instanceof AccessDeniedException) {
                return "the server is not allowed to read it";
            }
            if (cause instanceof MarkedYAMLException marked) {
                Mark mark = marked.getProblemMark();
                return (mark == null ? UNREADABLE : "line " + (mark.getLine() + 1) + " is not valid YAML")
                        + (mark != null && indentedByTab(mark) ? ", use spaces instead of a tab"
                                : hint(String.valueOf(marked.getProblem())));
            }
            cause = cause.getCause();
        }
        return UNREADABLE;
    }

    private static boolean indentedByTab(Mark mark) {
        int[] text = mark.getBuffer();
        for (int i = Math.max(0, mark.getPointer() - mark.getColumn()); i < text.length; i++) {
            if (text[i] == '\t') {
                return true;
            }
            if (text[i] != ' ') {
                return false;
            }
        }
        return false;
    }

    private static String hint(String problem) {
        if (problem.contains("cannot start any token")) {
            return ", put a text that begins with a character such as % or @ in quotes";
        }
        if (problem.contains("mapping values are not allowed")) {
            return ", check the spaces in front of it and put a text with a colon in quotes";
        }
        if (problem.contains("expected <block end>")) {
            return ", check the spaces in front of it and its quotes";
        }
        if (problem.contains("could not find expected ':'")) {
            return ", a colon is missing there or in the line before";
        }
        if (problem.contains("unexpected end of stream")) {
            return ", a quote is not closed";
        }
        if (problem.contains("expected ',' or")) {
            return ", a bracket is not closed";
        }
        return "";
    }
}
