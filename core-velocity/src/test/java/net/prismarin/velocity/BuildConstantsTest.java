// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BuildConstantsTest {

    @Test
    void theVersionComesFromTheBuild() {
        assertTrue(BuildConstants.VERSION.matches("\\d+\\.\\d+\\.\\d+(-.+)?"), BuildConstants.VERSION);
    }
}
