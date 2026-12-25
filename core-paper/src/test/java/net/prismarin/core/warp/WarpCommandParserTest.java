// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.Optional;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.warp.WarpCommandParser.Bad;
import net.prismarin.core.warp.WarpCommandParser.BadName;
import net.prismarin.core.warp.WarpCommandParser.BadValue;
import net.prismarin.core.warp.WarpCommandParser.Edit;
import net.prismarin.core.warp.WarpCommandParser.Usage;
import org.junit.jupiter.api.Test;

class WarpCommandParserTest {

    @Test
    void warpWithoutANameOpensTheMenu() {
        assertInstanceOf(WarpCommandParser.Menu.class, WarpCommandParser.warp(args()));
        assertInstanceOf(WarpCommandParser.Menu.class, WarpCommandParser.warps(args()));
        assertEquals(new Usage("warps"), WarpCommandParser.warps(args("shop")));
    }

    @Test
    void warpWithANameTeleportsAndKeepsTheHiddenFlagAtTheEnd() {
        assertEquals(new WarpCommandParser.Teleport("shop", false), WarpCommandParser.warp(args("Shop")));
        assertEquals(new WarpCommandParser.Teleport("shop", true), WarpCommandParser.warp(args("shop", "--UNSAFE")));
        assertEquals(new Usage("warp"), WarpCommandParser.warp(args("--unsafe", "shop")));
        assertEquals(new Usage("warp"), WarpCommandParser.warp(args("a", "b")));
        assertEquals(new BadName("a.b"), WarpCommandParser.warp(args("a.b")));
        assertEquals(new BadName("_shop"), WarpCommandParser.warp(args("_shop")));
    }

    @Test
    void setwarpNeedsOneFreeName() {
        assertEquals(new WarpCommandParser.Create("shop"), WarpCommandParser.setwarp(args("SHOP")));
        assertEquals(new WarpCommandParser.Reserved("edit"), WarpCommandParser.setwarp(args("Edit")));
        assertEquals(new BadName("x".repeat(25)), WarpCommandParser.setwarp(args("x".repeat(25))));
        assertEquals(new Usage("setwarp"), WarpCommandParser.setwarp(args()));
        assertEquals(new Usage("setwarp"), WarpCommandParser.setwarp(args("a", "b")));
    }

    @Test
    void delwarpAsksFirstAndTakesTheHiddenConfirmation() {
        assertEquals(new WarpCommandParser.Delete("shop", false), WarpCommandParser.delwarp(args("Shop")));
        assertEquals(new WarpCommandParser.Delete("shop", true),
                WarpCommandParser.delwarp(args("shop", "--confirm")));
        assertEquals(new Usage("delwarp"), WarpCommandParser.delwarp(args("shop", "yes")));
        assertEquals(new Usage("delwarp"), WarpCommandParser.delwarp(args()));
        assertEquals(new BadName("a b"), WarpCommandParser.delwarp(args("a b")));
    }

    @Test
    void editWithoutANameOpensTheAdminMenu() {
        assertInstanceOf(WarpCommandParser.AdminMenu.class, WarpCommandParser.warp(args("edit")));
        assertInstanceOf(WarpCommandParser.AdminMenu.class, WarpCommandParser.warp(args("EDIT")));
        assertEquals(new WarpCommandParser.EditMenu("shop"), WarpCommandParser.warp(args("edit", "Shop")));
        assertEquals(new BadName("a.b"), WarpCommandParser.warp(args("edit", "a.b")));
        assertEquals(new Usage("edit"), WarpCommandParser.warp(args("edit", "shop", "colour", "red")));
    }

    @Test
    void theIconComesFromTheHandOrAMaterial() {
        assertEquals(edit(new WarpCommandParser.Icon(Optional.empty())), parse("icon"));
        assertEquals(edit(new WarpCommandParser.Icon(Optional.empty())), parse("icon", "HAND"));
        assertEquals(edit(new WarpCommandParser.Icon(Optional.of("EMERALD"))), parse("icon", "minecraft:emerald"));
        assertEquals(new BadValue(Bad.ICON, "red bed!"), parse("icon", "red bed!"));
        assertEquals(new Usage("icon"), parse("icon", "a", "b"));
    }

    @Test
    void categoryAndPermissionCanBeCleared() {
        assertEquals(edit(new WarpCommandParser.Category(Optional.of("shops"))), parse("category", "Shops"));
        assertEquals(edit(new WarpCommandParser.Category(Optional.empty())), parse("category", "none"));
        assertEquals(edit(new WarpCommandParser.Category(Optional.empty())), parse("category", "-"));
        assertEquals(new BadValue(Bad.CATEGORY, "a.b"), parse("category", "a.b"));
        assertEquals(new Usage("category"), parse("category"));
        assertEquals(edit(new WarpCommandParser.Permission(Optional.of("server.vip"))),
                parse("permission", "Server.VIP"));
        assertEquals(edit(new WarpCommandParser.Permission(Optional.empty())), parse("permission", "NONE"));
        assertEquals(new BadValue(Bad.PERMISSION, "a/b"), parse("permission", "a/b"));
        assertEquals(new Usage("permission"), parse("permission", "a", "b"));
    }

    @Test
    void theCostTakesAnAmountACurrencyOrTheDefault() {
        assertEquals(edit(new WarpCommandParser.Cost(50, Optional.empty())), parse("cost", "50"));
        assertEquals(edit(new WarpCommandParser.Cost(0, Optional.of("gems"))), parse("cost", "0", "Gems"));
        assertEquals(edit(new WarpCommandParser.CostDefault()), parse("cost", "Default"));
        assertEquals(new BadValue(Bad.AMOUNT, "-5"), parse("cost", "-5"));
        assertEquals(new BadValue(Bad.AMOUNT, "lots"), parse("cost", "lots"));
        assertEquals(new BadValue(Bad.AMOUNT, "1000000001"), parse("cost", "1000000001"));
        assertEquals(new BadValue(Bad.CURRENCY, "gold coins!"), parse("cost", "5", "gold coins!"));
        assertEquals(new Usage("cost"), parse("cost"));
        assertEquals(new Usage("cost"), parse("cost", "1", "coins", "x"));
    }

    @Test
    void rulesHaveTheirOwnSubcommands() {
        assertEquals(edit(new WarpCommandParser.RulesMode(WarpRules.Mode.WHITELIST)),
                parse("rules", "mode", "Whitelist"));
        assertEquals(new BadValue(Bad.MODE, "greylist"), parse("rules", "mode", "greylist"));
        assertEquals(edit(new WarpCommandParser.RulesAdd("group:lobby")), parse("rules", "add", "Group:Lobby"));
        assertEquals(edit(new WarpCommandParser.RulesAdd("*/world_nether")), parse("rules", "add", "*/world_nether"));
        assertEquals(new BadValue(Bad.PLACE, "a/b/c"), parse("rules", "add", "a/b/c"));
        assertEquals(new BadValue(Bad.PLACE, "group:"), parse("rules", "add", "group:"));
        assertEquals(edit(new WarpCommandParser.RulesRemove("lobby")), parse("rules", "remove", "LOBBY"));
        assertEquals(edit(new WarpCommandParser.RulesClear()), parse("rules", "clear"));
        assertEquals(edit(new WarpCommandParser.RulesDefault()), parse("rules", "default"));
        assertEquals(new Usage("rules"), parse("rules"));
        assertEquals(new Usage("rules"), parse("rules", "add"));
        assertEquals(new Usage("rules"), parse("rules", "swap", "x"));
    }

    @Test
    void nameAndDescriptionTakeTheRestOfTheLine() {
        assertEquals(edit(new WarpCommandParser.DisplayName("<gold>Big Shop")), parse("name", "<gold>Big", "Shop"));
        assertEquals(edit(new WarpCommandParser.DisplayName("")), parse("name", "none"));
        assertEquals(edit(new WarpCommandParser.Description("Buy and sell")),
                parse("description", "Buy", "and", "sell"));
        assertEquals(edit(new WarpCommandParser.Description("")), parse("description", "-"));
        assertEquals(new Usage("name"), parse("name"));
        assertEquals(new BadValue(Bad.LENGTH, "257"), parse("description", "x".repeat(257)));
        assertEquals(edit(new WarpCommandParser.DisplayName("Shop")),
                WarpCommandParser.change("shop", "NAME", args("Shop")));
    }

    @Test
    void renameTakesOneFreeName() {
        assertEquals(new WarpCommandParser.Rename("shop", "market"), parse("rename", "Market"));
        assertEquals(new WarpCommandParser.Rename("shop", "market"),
                WarpCommandParser.change("shop", "RENAME", args("market")));
        assertEquals(new Usage("rename"), parse("rename"));
        assertEquals(new Usage("rename"), parse("rename", "big", "market"));
        assertEquals(new BadName("big.market"), parse("rename", "big.market"));
        assertEquals(new WarpCommandParser.Reserved("edit"), parse("rename", "Edit"));
        assertEquals(new Usage("edit"), parse("renames", "market"));
    }

    private static WarpCommandParser.Result parse(String... rest) {
        String[] all = new String[rest.length + 2];
        all[0] = "edit";
        all[1] = "shop";
        System.arraycopy(rest, 0, all, 2, rest.length);
        return WarpCommandParser.warp(all);
    }

    private static Edit edit(WarpCommandParser.Change change) {
        return new Edit("shop", change);
    }

    private static String[] args(String... values) {
        return values;
    }
}
