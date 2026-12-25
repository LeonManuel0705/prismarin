// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.remote;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.plugin.Plugin;

public final class CommandOwners {

    public enum Owner {
        NONE,
        PRISMARIN,
        OTHER
    }

    private static final String PRISMARIN_PACKAGE = "net.prismarin.";

    private CommandOwners() {
        throw new AssertionError();
    }

    public static Owner owner(Command command, Predicate<Plugin> prismarin) {
        if (!(command instanceof PluginIdentifiableCommand identifiable)) {
            return Owner.NONE;
        }
        Plugin plugin = identifiable.getPlugin();
        if (plugin == null || !plugin.isEnabled()) {
            return Owner.NONE;
        }
        return prismarin.test(plugin) ? Owner.PRISMARIN : Owner.OTHER;
    }

    public static Set<String> owned(Collection<String> labels, Function<String, Owner> lookup) {
        Set<String> owned = new TreeSet<>();
        for (String label : labels) {
            if (lookup.apply(label) == Owner.OTHER) {
                owned.add(label);
            }
        }
        return owned;
    }

    public static boolean prismarin(Plugin plugin) {
        return plugin.getClass().getName().startsWith(PRISMARIN_PACKAGE);
    }
}
