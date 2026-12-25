// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.util;

public final class BlockKeys {

    private static final long HORIZONTAL = 0x3FFFFFFL;
    private static final long VERTICAL = 0xFFFL;

    private BlockKeys() {
        throw new AssertionError();
    }

    public static long pack(int x, int y, int z) {
        return ((long) x & HORIZONTAL) << 38 | ((long) z & HORIZONTAL) << 12 | (long) y & VERTICAL;
    }
}
