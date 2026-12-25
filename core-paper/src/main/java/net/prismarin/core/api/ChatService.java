// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api;

import java.util.Set;
import net.prismarin.api.event.Subscription;

public interface ChatService {

    Set<String> RESERVED_PLACEHOLDERS = Set.of("prefix", "name", "suffix", "message", "brand", "brand_prefix",
            "success_prefix", "error_prefix", "brand_primary", "brand_accent");

    Subscription register(ChatDecorator decorator, int priority);

    default Subscription register(ChatDecorator decorator) {
        return register(decorator, 0);
    }
}
