// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.storage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.economy.EconomyResult;
import net.prismarin.api.profile.PlayerProfile;

public interface ProfileRepository {

    Optional<PlayerProfile> find(UUID uuid);

    List<UUID> ids();

    void save(PlayerProfile profile);

    EconomyResult incrementCurrency(UUID uuid, Currency currency, long delta, boolean allowNegative);

    EconomyResult setCurrency(UUID uuid, Currency currency, long value);
}
