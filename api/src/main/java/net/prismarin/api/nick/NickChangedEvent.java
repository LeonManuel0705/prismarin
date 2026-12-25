// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.nick;

import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record NickChangedEvent(UUID player, String realName, String previousName, String currentName, boolean nicked)
        implements PrismarinEvent {
}
