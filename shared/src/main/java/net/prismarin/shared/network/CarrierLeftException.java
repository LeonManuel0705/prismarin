// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

public final class CarrierLeftException extends IllegalStateException {

    public CarrierLeftException() {
        super("the carrier left");
    }
}
