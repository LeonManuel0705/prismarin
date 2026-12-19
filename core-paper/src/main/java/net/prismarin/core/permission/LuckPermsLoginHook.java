package net.prismarin.core.permission;

import java.util.Optional;
import java.util.UUID;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.util.Tristate;

final class LuckPermsLoginHook {

    Optional<Boolean> check(UUID player, String permission) {
        User user = LuckPermsProvider.get().getUserManager().getUser(player);
        if (user == null) {
            return Optional.empty();
        }
        Tristate value = user.getCachedData().getPermissionData().checkPermission(permission);
        return value == Tristate.UNDEFINED ? Optional.empty() : Optional.of(value.asBoolean());
    }
}
