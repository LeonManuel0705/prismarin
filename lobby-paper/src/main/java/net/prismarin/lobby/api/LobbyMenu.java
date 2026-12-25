// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.api;

public enum LobbyMenu {
    NAVIGATOR("navigator"),
    PROFILE("profile"),
    LOBBY_SELECTOR("lobbies"),
    LANGUAGES("languages"),
    FRIENDS("friends"),
    PARTY("party"),
    CLAN("clan"),
    SETTINGS("settings"),
    NICK_TOOL("nick");

    private final String id;

    LobbyMenu(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
