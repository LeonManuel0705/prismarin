// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.admin;

public enum Delivery {
    DELIVERED,
    NO_ROUTE;

    public boolean delivered() {
        return this == DELIVERED;
    }
}
