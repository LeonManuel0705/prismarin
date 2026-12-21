package net.prismarin.velocity.config;

import java.nio.file.Path;
import java.util.Optional;

public final class ProxyConfigStore {

    private final Path file;
    private final ProxyConfig config;

    public ProxyConfigStore(Path file) {
        this(file, ProxyConfigCodec.load(file));
    }

    public ProxyConfigStore(Path file, ProxyConfig config) {
        this.file = file;
        this.config = config;
    }

    public ProxyConfig config() {
        return config;
    }

    public Optional<Boolean> legacySwitch() {
        return ProxyConfigCodec.legacySwitch(file);
    }

    public void dropLegacySwitch() {
        ProxyConfigCodec.dropLegacySwitch(file);
    }
}
