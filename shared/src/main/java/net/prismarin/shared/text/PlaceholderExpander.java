// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.text;

import java.util.UUID;

@FunctionalInterface
public interface PlaceholderExpander {

    PlaceholderExpander NONE = (viewer, text) -> text;

    String expand(UUID viewer, String text);
}
