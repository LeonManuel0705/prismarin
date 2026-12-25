// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.motd;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.prismarin.shared.text.TextFormatter;
import net.prismarin.velocity.config.ProxyConfig;
import net.prismarin.velocity.config.ProxyConfigCodec;

public final class MotdBuilder {

    private final TextFormatter formatter;
    private final String fallback = ProxyConfigCodec.defaults().maintenanceMotdLine1();

    public MotdBuilder() {
        this(TextFormatter.plain());
    }

    public MotdBuilder(TextFormatter formatter) {
        this.formatter = formatter;
    }

    public Component description(ProxyConfig config) {
        return lines(Stream.of(config.motdLine1(), config.motdLine2()).map(line -> formatter.format(line)));
    }

    public Component maintenance(ProxyConfig config, MotdValues values) {
        List<String> texts = List.of(config.maintenanceMotdLine1(), config.maintenanceMotdLine2());
        List<Component> shown = texts.stream().map(line -> MotdLine.render(formatter, line, values))
                .flatMap(Optional::stream).toList();
        boolean dropped = shown.size() < texts.size();
        return dropped && shown.stream().noneMatch(MotdBuilder::readable) ? formatter.format(fallback)
                : lines(shown.stream());
    }

    private static boolean readable(Component line) {
        return !(line instanceof TextComponent text)
                || text.content().codePoints().anyMatch(Character::isLetterOrDigit)
                || line.children().stream().anyMatch(MotdBuilder::readable);
    }

    private static Component lines(Stream<Component> lines) {
        return lines.reduce((first, second) -> first.append(Component.newline()).append(second))
                .orElse(Component.empty());
    }
}
