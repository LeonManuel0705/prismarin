// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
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
