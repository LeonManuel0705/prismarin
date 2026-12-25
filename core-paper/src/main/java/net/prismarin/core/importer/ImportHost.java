// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.importer;

import java.nio.file.Path;
import java.util.logging.Logger;

public interface ImportHost {

    Path pluginsFolder();

    Path dataFolder();

    Logger logger();

    ImportWorlds worlds();

    boolean installed(String plugin);

    void imported();
}
