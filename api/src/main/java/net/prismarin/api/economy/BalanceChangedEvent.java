// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.economy;

import java.util.UUID;
import net.prismarin.api.event.PrismarinEvent;

public record BalanceChangedEvent(UUID uuid, Currency currency, Type type, long amount, long newBalance)
        implements PrismarinEvent {

    public enum Type {
        DEPOSIT,
        WITHDRAW,
        SET
    }
}
