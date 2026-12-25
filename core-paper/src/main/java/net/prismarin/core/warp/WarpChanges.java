// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.core.warp.WarpCommandParser.Category;
import net.prismarin.core.warp.WarpCommandParser.Change;
import net.prismarin.core.warp.WarpCommandParser.Cost;
import net.prismarin.core.warp.WarpCommandParser.CostDefault;
import net.prismarin.core.warp.WarpCommandParser.Description;
import net.prismarin.core.warp.WarpCommandParser.DisplayName;
import net.prismarin.core.warp.WarpCommandParser.Icon;
import net.prismarin.core.warp.WarpCommandParser.Permission;
import net.prismarin.core.warp.WarpCommandParser.RulesAdd;
import net.prismarin.core.warp.WarpCommandParser.RulesClear;
import net.prismarin.core.warp.WarpCommandParser.RulesDefault;
import net.prismarin.core.warp.WarpCommandParser.RulesMode;
import net.prismarin.core.warp.WarpCommandParser.RulesRemove;

public final class WarpChanges {

    private static final String KEY = "warps.edit.";

    private WarpChanges() {
        throw new AssertionError();
    }

    public static UnaryOperator<Warp> operator(Change change, WarpRules general, String defaultCurrency,
                                               UUID actor) {
        UnaryOperator<Warp> step = switch (change) {
            case Icon icon -> warp -> warp.withIcon(icon.material().orElse(""));
            case Category category -> warp -> warp.withCategory(category.id().orElse(""));
            case Permission permission -> warp -> warp.withPermission(permission.node().orElse(""));
            case Cost cost -> warp -> warp.withCost(new WarpCost(cost.amount(),
                    cost.currency().orElse(defaultCurrency)));
            case CostDefault ignored -> warp -> warp.withCost(null);
            case RulesMode mode -> warp -> warp.withRules(own(warp, general).withMode(mode.mode()));
            case RulesAdd add -> warp -> fits(own(warp, general), add.place())
                    ? warp.withRules(own(warp, general).with(add.place())) : warp;
            case RulesRemove remove -> warp -> own(warp, general).contains(remove.place())
                    ? warp.withRules(own(warp, general).without(remove.place())) : warp;
            case RulesClear ignored -> warp -> warp.withRules(own(warp, general).cleared());
            case RulesDefault ignored -> warp -> warp.withRules(null);
            case DisplayName name -> warp -> warp.withDisplayName(name.text());
            case Description description -> warp -> warp.withDescription(description.text());
        };
        return warp -> {
            Warp changed = step.apply(warp);
            return changed.equals(warp) ? warp : changed.withUpdatedBy(actor);
        };
    }

    public static String message(Change change, Warp before, Warp after, WarpRules general) {
        return KEY + switch (change) {
            case Icon ignored -> "icon";
            case Category category -> category.id().isEmpty() ? "category-none" : "category";
            case Permission permission -> permission.node().isEmpty() ? "permission-none" : "permission";
            case Cost cost -> cost.amount() == 0L ? "cost-free" : "cost";
            case CostDefault ignored -> "cost-default";
            case RulesMode ignored -> nowhere(after) ? "rules-nowhere" : "rules-mode";
            case RulesAdd add -> own(before, general).contains(add.place()) && before.rules().isPresent()
                    ? "rules-listed" : "rules-added";
            case RulesRemove remove -> own(before, general).contains(remove.place()) ? "rules-removed"
                    : "rules-not-listed";
            case RulesClear ignored -> nowhere(after) ? "rules-nowhere" : "rules-cleared";
            case RulesDefault ignored -> "rules-default";
            case DisplayName name -> name.text().isEmpty() ? "name-reset" : "name";
            case Description description -> description.text().isEmpty() ? "description-none" : "description";
        };
    }

    public static boolean fits(WarpRules rules, String place) {
        return rules.contains(place) || rules.places().size() < WarpRules.MAX_PLACES;
    }

    public static boolean full(Change change, Warp warp, WarpRules general) {
        return change instanceof RulesAdd add && !fits(own(warp, general), add.place());
    }

    public static Optional<String> unknownCurrency(Change change, String defaultCurrency, Predicate<String> known) {
        if (!(change instanceof Cost cost) || cost.currency().isEmpty() && cost.amount() == 0L) {
            return Optional.empty();
        }
        String id = cost.currency().orElse(defaultCurrency);
        return known.test(id) ? Optional.empty() : Optional.of(id);
    }

    static WarpRules own(Warp warp, WarpRules general) {
        return warp.rules().orElse(general);
    }

    private static boolean nowhere(Warp warp) {
        return warp.rules().map(rules -> rules.mode() == WarpRules.Mode.WHITELIST && rules.places().isEmpty())
                .orElse(false);
    }
}
