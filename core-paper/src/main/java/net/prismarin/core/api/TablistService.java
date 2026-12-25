// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import net.prismarin.api.event.Subscription;

public interface TablistService {

    Subscription register(TablistContributor contributor, int priority);

    default Subscription register(TablistContributor contributor) {
        return register(contributor, 0);
    }

    void refresh();
}
