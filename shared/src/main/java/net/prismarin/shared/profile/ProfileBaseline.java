// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.profile;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileSettingChangedEvent;

record ProfileBaseline(String locale, int level, long xp, Map<String, String> settings,
                       Map<String, String> announced) {

    ProfileBaseline {
        settings = Map.copyOf(settings);
        announced = Map.copyOf(announced);
    }

    static ProfileBaseline of(PlayerProfile profile) {
        synchronized (profile) {
            return new ProfileBaseline(profile.getLocale(), profile.getLevel(), profile.getXp(),
                    new HashMap<>(profile.getSettings()), Map.of());
        }
    }

    ProfileBaseline with(ProfileSettingChangedEvent event) {
        Map<String, String> known = new HashMap<>(announced);
        known.put(event.key(), event.value());
        return new ProfileBaseline(locale, level, xp, settings, known);
    }

    // A server saves the whole profile. Without this step it would write its older copy over a level, a setting or
    // a language that another server stored since this one read the profile.
    void takeOver(PlayerProfile profile, PlayerProfile stored) {
        synchronized (profile) {
            if (profile.getLevel() == level && profile.getXp() == xp) {
                profile.setProgress(stored.getLevel(), stored.getXp(), "");
            }
            if (profile.getLocale().equals(locale)) {
                profile.setLocale(stored.getLocale());
            }
        }
        Set<String> keys = new HashSet<>(settings.keySet());
        keys.addAll(stored.getSettings().keySet());
        for (String key : keys) {
            String before = settings.get(key);
            String now = stored.getSettings().get(key);
            if (!Objects.equals(before, now)) {
                profile.getSettings().compute(key, (name, here) ->
                        Objects.equals(here, before) || heard(name, here) ? now : here);
            }
        }
    }

    // An event says what the proxy changed. Without a shared storage it is the only word of it, so the value has to
    // stay in the profile and be saved, but it is no change of this server either.
    private boolean heard(String key, String value) {
        return announced.containsKey(key) && announced.get(key).equals(value == null ? "" : value);
    }

    static void takeOverBalances(PlayerProfile profile, Map<Currency, Long> before, PlayerProfile stored) {
        synchronized (profile) {
            stored.balances().forEach((currency, value) -> {
                if (profile.balance(currency) == before.getOrDefault(currency, 0L)) {
                    profile.balance(currency, value);
                }
            });
        }
    }
}
