// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.warp;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.teleport.NetworkLocation;
import net.prismarin.api.warp.Warp;
import net.prismarin.api.warp.WarpCost;
import net.prismarin.api.warp.WarpRules;
import net.prismarin.api.warp.WarpService;
import net.prismarin.core.PrismarinCorePlugin;
import net.prismarin.core.warp.WarpCommandParser.Change;
import net.prismarin.shared.text.Numbers;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@Singleton
public final class WarpEditor {

    private final PrismarinCorePlugin plugin;
    private final PaperWarps warps;
    private final WarpTexts texts;

    @Inject
    public WarpEditor(PrismarinCorePlugin plugin, PaperWarps warps, WarpTexts texts) {
        this.plugin = plugin;
        this.warps = warps;
        this.texts = texts;
    }

    public boolean manages(CommandSender sender) {
        if (sender.hasPermission(WarpService.PERMISSION_MANAGE)) {
            return true;
        }
        texts.send(sender, "general.no-permission");
        return false;
    }

    public void handle(CommandSender sender, WarpCommandParser.Result parsed, Consumer<Warp> done) {
        switch (parsed) {
            case WarpCommandParser.Edit edit -> apply(sender, edit.name(), edit.change(), done);
            case WarpCommandParser.Rename rename -> rename(sender, rename.name(), rename.to(), done);
            case WarpCommandParser.BadValue bad -> bad(sender, bad);
            case WarpCommandParser.BadName bad -> texts.send(sender, "warps.invalid-name",
                    Placeholder.unparsed("warp", bad.name()));
            case WarpCommandParser.Reserved reserved -> texts.send(sender, "warps.reserved",
                    Placeholder.unparsed("warp", reserved.name()));
            case WarpCommandParser.Usage usage -> texts.send(sender, "warps.usage." + usage.key());
            default -> texts.send(sender, "warps.usage.edit");
        }
    }

    public void apply(CommandSender sender, String name, Change change, Consumer<Warp> done) {
        if (!manages(sender)) {
            return;
        }
        Optional<Change> resolved = resolve(sender, change);
        if (resolved.isEmpty()) {
            return;
        }
        WarpSettings settings = warps.settings();
        UUID actor = sender instanceof Player player ? player.getUniqueId() : null;
        Change ready = resolved.get();
        warps.edit(name, WarpChanges.operator(ready, settings.generalRules(), settings.teleport().currency(), actor),
                        actor)
                .whenComplete((outcome, error) -> main(sender, error, () -> {
                    switch (outcome.result()) {
                        case NOT_FOUND -> texts.send(sender, "warps.not-found", Placeholder.unparsed("warp", name));
                        case CANCELLED -> {
                        }
                        case CHANGED, UNCHANGED -> {
                            Warp before = outcome.before().orElseThrow();
                            Warp after = outcome.after().orElse(before);
                            Locale target = texts.language(sender);
                            WarpRules general = warps.settings().generalRules();
                            if (outcome.result() == PaperWarps.EditResult.UNCHANGED
                                    && WarpChanges.full(ready, before, general)) {
                                texts.send(sender, "warps.edit.rules-full", Placeholder.unparsed("warp", name),
                                        Placeholder.unparsed("max", String.valueOf(WarpRules.MAX_PLACES)));
                            } else {
                                texts.send(sender, WarpChanges.message(ready, before, after, general),
                                        texts.edited(after, place(ready), target));
                            }
                            done.accept(after);
                        }
                    }
                }));
    }

    public void move(Player player, String name, Consumer<Warp> done) {
        if (!manages(player)) {
            return;
        }
        NetworkLocation here = warps.here(player);
        warps.place(name, here, player.getUniqueId()).whenComplete((outcome, error) -> main(player, error, () -> {
            switch (outcome.result()) {
                case CREATED -> texts.send(player, "warps.set", Placeholder.unparsed("warp", name));
                case REPLACED -> texts.send(player, "warps.moved", Placeholder.unparsed("warp", name));
                case CANCELLED -> {
                    return;
                }
            }
            outcome.stored().ifPresent(done);
        }));
    }

    public void relocate(Player player, String name, Consumer<Warp> done) {
        if (!manages(player)) {
            return;
        }
        NetworkLocation here = warps.here(player);
        UUID actor = player.getUniqueId();
        warps.edit(name, warp -> warp.withLocation(here).withUpdatedBy(actor), actor)
                .whenComplete((outcome, error) -> main(player, error, () -> {
                    switch (outcome.result()) {
                        case NOT_FOUND -> texts.send(player, "warps.not-found", Placeholder.unparsed("warp", name));
                        case CANCELLED -> {
                        }
                        case CHANGED, UNCHANGED -> {
                            texts.send(player, "warps.moved", Placeholder.unparsed("warp", name));
                            outcome.after().or(outcome::before).ifPresent(done);
                        }
                    }
                }));
    }

    public void rename(CommandSender sender, String name, String to, Consumer<Warp> done) {
        if (!manages(sender)) {
            return;
        }
        UUID actor = sender instanceof Player player ? player.getUniqueId() : null;
        warps.rename(name, to, actor).whenComplete((outcome, error) -> main(sender, error, () -> {
            switch (outcome.result()) {
                case NOT_FOUND -> texts.send(sender, "warps.not-found", Placeholder.unparsed("warp", name));
                case NAME_TAKEN -> texts.send(sender, "warps.name-taken", Placeholder.unparsed("warp", to));
                case CHANGED -> texts.send(sender, "warps.edit.changed", Placeholder.unparsed("warp", name));
                case CANCELLED -> {
                }
                case RENAMED -> {
                    texts.send(sender, "warps.renamed", Placeholder.unparsed("old", name),
                            Placeholder.unparsed("warp", to));
                    outcome.after().ifPresent(done);
                }
            }
        }));
    }

    public void delete(CommandSender sender, String name, Runnable done) {
        if (!manages(sender)) {
            return;
        }
        UUID actor = sender instanceof Player player ? player.getUniqueId() : null;
        warps.delete(name, actor).whenComplete((deleted, error) -> main(sender, error, () -> {
            texts.send(sender, deleted ? "warps.deleted" : "warps.not-found", Placeholder.unparsed("warp", name));
            done.run();
        }));
    }

    private Optional<Change> resolve(CommandSender sender, Change change) {
        WarpSettings settings = warps.settings();
        switch (change) {
            case WarpCommandParser.Icon icon when icon.material().isEmpty() -> {
                if (!(sender instanceof Player player)) {
                    texts.send(sender, "general.players-only");
                    return Optional.empty();
                }
                Material hand = player.getInventory().getItemInMainHand().getType();
                if (hand.isAir() || !hand.isItem()) {
                    texts.send(sender, "warps.edit.hand-empty");
                    return Optional.empty();
                }
                return Optional.of(new WarpCommandParser.Icon(Optional.of(hand.name())));
            }
            case WarpCommandParser.Icon icon -> {
                Optional<Material> material = WarpMenu.known(icon.material().get());
                if (material.isEmpty()) {
                    texts.send(sender, "warps.edit.bad-icon", Placeholder.unparsed("value", icon.material().get()));
                    return Optional.empty();
                }
                return Optional.of(new WarpCommandParser.Icon(Optional.of(material.get().name())));
            }
            case WarpCommandParser.Category category when category.id().isPresent()
                    && settings.category(category.id().get()).isEmpty() -> {
                unknownCategory(sender, category.id().get());
                return Optional.empty();
            }
            case WarpCommandParser.Cost cost -> {
                Optional<String> unknown = WarpChanges.unknownCurrency(cost, settings.teleport().currency(),
                        warps.travel()::knownCurrency);
                unknown.ifPresent(id -> texts.send(sender, "warps.edit.unknown-currency",
                        Placeholder.unparsed("value", id)));
                return unknown.isPresent() ? Optional.empty() : Optional.of(change);
            }
            default -> {
                return Optional.of(change);
            }
        }
    }

    private void bad(CommandSender sender, WarpCommandParser.BadValue bad) {
        switch (bad.kind()) {
            case ICON -> texts.send(sender, "warps.edit.bad-icon", Placeholder.unparsed("value", bad.value()));
            case CATEGORY -> unknownCategory(sender, bad.value());
            case PERMISSION -> texts.send(sender, "warps.edit.bad-permission",
                    Placeholder.unparsed("value", bad.value()));
            case AMOUNT -> texts.send(sender, "warps.edit.bad-amount", Placeholder.unparsed("value", bad.value()),
                    Placeholder.unparsed("max", Numbers.format(WarpCost.MAX_AMOUNT, texts.language(sender))));
            case CURRENCY -> texts.send(sender, "warps.edit.unknown-currency",
                    Placeholder.unparsed("value", bad.value()));
            case MODE -> texts.send(sender, "warps.usage.rules");
            case PLACE -> texts.send(sender, "warps.edit.bad-place", Placeholder.unparsed("value", bad.value()));
            case LENGTH -> texts.send(sender, "warps.edit.too-long",
                    Placeholder.unparsed("max", String.valueOf(Warp.MAX_TEXT_LENGTH)));
        }
    }

    private void unknownCategory(CommandSender sender, String id) {
        String known = String.join(", ", warps.settings().categoryIds());
        if (known.isEmpty()) {
            texts.send(sender, "warps.edit.no-categories", Placeholder.unparsed("category", id));
        } else {
            texts.send(sender, "warps.edit.unknown-category", Placeholder.unparsed("category", id),
                    Placeholder.unparsed("categories", known));
        }
    }

    private static String place(Change change) {
        return switch (change) {
            case WarpCommandParser.RulesAdd add -> add.place();
            case WarpCommandParser.RulesRemove remove -> remove.place();
            default -> "";
        };
    }

    private void main(CommandSender sender, Throwable error, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            if (error != null) {
                plugin.getLogger().warning("A warp change failed: " + error);
                texts.send(sender, "warps.failed");
                return;
            }
            task.run();
        });
    }
}
