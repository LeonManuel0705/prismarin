// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.api.settings;

public final class SettingUnavailableException extends RuntimeException {

    public SettingUnavailableException(String message) {
        super(message, null, false, false);
    }
}
