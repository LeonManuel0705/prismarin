// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.permission;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.core.PrismarinCorePlugin;
import org.bukkit.Server;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

@Singleton
public final class LoginPermissions {

    public interface Lookup {
        Optional<Boolean> check(UUID player, String permission);
    }

    private final Server server;
    private final Lookup lookup;

    @Inject
    public LoginPermissions(PrismarinCorePlugin plugin) {
        this(plugin.getServer(), plugin.getServer().getPluginManager().getPlugin("LuckPerms") != null
                ? new LuckPermsLoginHook()::check
                : (player, permission) -> Optional.empty());
    }

    public LoginPermissions(Server server, Lookup lookup) {
        this.server = server;
        this.lookup = lookup;
    }

    public boolean hasAny(UUID player, Collection<String> permissions) {
        Boolean operator = null;
        for (String permission : permissions) {
            Optional<Boolean> known = lookup.check(player, permission);
            if (known.isPresent()) {
                if (known.get()) {
                    return true;
                }
                continue;
            }
            if (operator == null) {
                operator = server.getOperators().stream().anyMatch(op -> player.equals(op.getUniqueId()));
            }
            if (grantedByDefault(permission, operator)) {
                return true;
            }
        }
        return false;
    }

    private boolean grantedByDefault(String node, boolean operator) {
        Permission permission = server.getPluginManager().getPermission(node);
        PermissionDefault value = permission == null ? Permission.DEFAULT_PERMISSION : permission.getDefault();
        return value.getValue(operator);
    }
}
