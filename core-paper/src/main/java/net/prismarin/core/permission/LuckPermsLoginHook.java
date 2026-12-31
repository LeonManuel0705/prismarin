// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.permission;

import java.util.Optional;
import java.util.UUID;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.Result;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.util.Tristate;

final class LuckPermsLoginHook {

    Optional<Boolean> check(UUID player, String permission) {
        User user = LuckPermsProvider.get().getUserManager().getUser(player);
        if (user == null) {
            return Optional.empty();
        }
        // Without a node of its own LuckPerms answers with the default for players who are no operators.
        Result<Tristate, Node> found = user.getCachedData().getPermissionData().queryPermission(permission);
        return found.node() == null ? Optional.empty() : Optional.of(found.result().asBoolean());
    }
}
