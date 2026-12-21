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
