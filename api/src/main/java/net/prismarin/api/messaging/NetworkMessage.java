// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper, https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: MIT
package net.prismarin.api.messaging;

public record NetworkMessage(String id, String channel, String sourceServer, long timestamp, String payloadJson) {
}
