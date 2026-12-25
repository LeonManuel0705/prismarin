// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.compat;

import com.velocitypowered.api.command.CommandSource;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;

@FunctionalInterface
public interface CommandRoutes {

    CommandRoutes ALL = (viewer, command) -> Optional.of(command);

    Optional<String> route(CommandSource viewer, String command);

    default boolean runs(CommandSource viewer, String label) {
        return route(viewer, "/" + label).isPresent();
    }

    default String label(List<String> names) {
        String first = "/" + names.getFirst();
        return route(null, first).orElse(first);
    }

    default Component click(Component text, CommandSource viewer, String command) {
        return route(viewer, command).map(run -> text.clickEvent(ClickEvent.runCommand(run))).orElse(text);
    }

    default Component suggest(Component text, CommandSource viewer, String command) {
        return route(viewer, command).map(run -> text.clickEvent(ClickEvent.suggestCommand(run))).orElse(text);
    }
}
