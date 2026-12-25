// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.discord;

import java.util.List;

record DiscordEmbed(PerEvent<String> title, PerEvent<String> description, PerEvent<Integer> color,
                    List<Field> fields, PerEvent<String> footer, String image, String thumbnail) {

    record Field(String name, String value, boolean inline) {
    }

    DiscordEmbed {
        fields = List.copyOf(fields);
    }
}
