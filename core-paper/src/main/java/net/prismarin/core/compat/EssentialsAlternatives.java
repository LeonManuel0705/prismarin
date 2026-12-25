// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.compat;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;

public final class EssentialsAlternatives {

    public static final String ESSENTIALS = "Essentials";

    private static final List<String> PACKAGES = List.of("com.earth2me.essentials.", "net.essentialsx.");

    private EssentialsAlternatives() {
        throw new AssertionError();
    }

    public static boolean family(String mainClass) {
        return mainClass != null && PACKAGES.stream().anyMatch(mainClass::startsWith);
    }

    public static boolean forget(Object essentials, Collection<? extends Plugin> plugins, Logger logger) {
        try {
            Object handler = essentials.getClass().getMethod("getAlternativeCommandsHandler").invoke(essentials);
            Method remove = handler.getClass().getMethod("removePlugin", Plugin.class);
            for (Plugin plugin : plugins) {
                remove.invoke(handler, plugin);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            logger.log(Level.WARNING, "EssentialsX may still run PRISMARIN's command when one of its own commands is"
                    + " used under a name PRISMARIN left to it. List those names under overridden-commands in the"
                    + " config.yml of EssentialsX to stop that.", e);
            return false;
        }
    }
}
