// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.velocity.compat.CommandRoutes;
import net.prismarin.velocity.maintenance.MaintenancePlan.Answer;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;

final class MaintenanceReplies {

    private final MaintenanceTexts texts;
    private final MaintenanceAccess access;
    private final CommandRoutes routes;

    MaintenanceReplies(MaintenanceTexts texts, MaintenanceAccess access, CommandRoutes routes) {
        this.texts = texts;
        this.access = access;
        this.routes = routes;
    }

    void ownAccess(CommandSource source, MaintenanceEntry entry) {
        if (source instanceof Player player && !access.allowed(player, entry)) {
            texts.send(player, "maintenance.no-access", Placeholder.component("add", routes.click(
                    texts.render(player, "maintenance.no-access-add"), player,
                    "/maintenance add " + player.getUsername())));
        }
    }

    void opened(CommandSource source, MaintenanceTarget target, Result result) {
        MaintenanceEntry entry = result.entry().orElseThrow();
        switch (result.answer()) {
            case STARTED -> source.sendMessage(texts.detailed(source, "maintenance.started", entry, false,
                    texts.target(source, target)));
            case SCHEDULED -> source.sendMessage(texts.detailed(source, "maintenance.planned", entry, false,
                    texts.target(source, target), texts.moment(source, "start", entry.startAt()),
                    texts.until(source, "left", entry.startAt())));
            case ALREADY_PLANNED -> send(source, "maintenance.already-planned", target, command(target, "cancel"),
                    texts.moment(source, "start", entry.startAt()));
            default -> send(source, "maintenance.already-active", target, command(target, "off"));
        }
        if (result.changed()) {
            ownAccess(source, entry);
        }
    }

    void extended(CommandSource source, MaintenanceTarget target, Result result) {
        switch (result.answer()) {
            case EXTENDED -> send(source, "maintenance.extended", target,
                    texts.moment(source, "end", result.entry().orElseThrow().endAt()));
            case NO_END -> send(source, "maintenance.no-end", target, command(target, "off"));
            default -> send(source, "maintenance.nothing", target);
        }
    }

    void ended(CommandSource source, MaintenanceTarget target, Result result) {
        if (result.answer() == Answer.CANCELLED) {
            send(source, "maintenance.cancelled", target);
            return;
        }
        if (result.answer() == Answer.NOTHING) {
            send(source, "maintenance.nothing", target);
            return;
        }
        Optional<MaintenanceTarget> outer = stillClosedBy(target, result.book());
        if (outer.isPresent()) {
            send(source, "maintenance.ended-still", target, texts.target(source, "closed", outer.get()));
        } else {
            send(source, "maintenance.ended", target);
        }
    }

    void cancelled(CommandSource source, MaintenanceTarget target, Result result) {
        switch (result.answer()) {
            case CANCELLED -> send(source, "maintenance.cancelled", target);
            case ALREADY_ACTIVE -> send(source, "maintenance.cancel-active", target, command(target, "off"));
            default -> send(source, "maintenance.nothing-planned", target);
        }
    }

    void granted(CommandSource source, MaintenanceRequest.Grant grant, Result result) {
        access(source, result.answer() == Answer.DONE ? "maintenance.access-added" : "maintenance.access-known",
                grant.player(), grant.target());
    }

    void revoked(CommandSource source, MaintenanceRequest.Revoke revoke, Result result) {
        access(source, result.answer() == Answer.DONE ? "maintenance.access-removed" : "maintenance.access-unknown",
                revoke.player(), revoke.target());
    }

    void problem(CommandSource source, MaintenanceRequest.Problem problem) {
        texts.send(source, problem.key(), problem.values().entrySet().stream()
                .map(value -> Placeholder.unparsed(value.getKey(), value.getValue())).toArray(TagResolver[]::new));
    }

    void status(CommandSource source, MaintenanceBook book) {
        List<MaintenanceEntry> entries = new ArrayList<>(book.closing());
        book.entries().values().stream().filter(MaintenanceEntry::planned).forEach(entries::add);
        if (entries.isEmpty()) {
            texts.send(source, "maintenance.status-none");
            return;
        }
        texts.send(source, "maintenance.status-header");
        for (MaintenanceEntry entry : entries) {
            source.sendMessage(line(source, entry));
        }
    }

    void access(CommandSource source, MaintenanceBook book) {
        if (book.access().isEmpty()) {
            texts.send(source, "maintenance.access-none");
            return;
        }
        texts.send(source, "maintenance.access-header",
                Placeholder.unparsed("count", String.valueOf(book.access().size())));
        for (MaintenanceGrant grant : book.access()) {
            access(source, "maintenance.access-entry", grant.name(), grant.target());
        }
    }

    private Component line(CommandSource source, MaintenanceEntry entry) {
        TagResolver target = texts.target(source, entry.target());
        Component line = entry.active() ? texts.render(source, "maintenance.status-active", target)
                : texts.render(source, "maintenance.status-planned", target,
                        texts.moment(source, "start", entry.startAt()), texts.until(source, "left", entry.startAt()));
        if (entry.ends()) {
            line = line.append(texts.render(source, "maintenance.status-end",
                    texts.moment(source, "end", entry.endAt()), texts.left(source, "left", entry.endAt())));
        }
        if (entry.blockOnly()) {
            line = line.append(texts.render(source, "maintenance.status-block"));
        }
        if (!entry.kind().isEmpty()) {
            line = line.append(texts.render(source, "maintenance.status-kind",
                    Placeholder.unparsed("kind", entry.kind())));
        }
        String reason = MaintenanceTexts.reason(entry);
        return reason.isEmpty() ? line : line.append(texts.render(source, "maintenance.status-reason",
                Placeholder.unparsed("reason", reason)));
    }

    private void access(CommandSource source, String key, String player, Optional<MaintenanceTarget> target) {
        texts.send(source, key, Placeholder.unparsed("player", player), target
                .map(found -> texts.target(source, found))
                .orElseGet(() -> Placeholder.component("target", texts.render(source, "maintenance.name-all"))));
    }

    private Optional<MaintenanceTarget> stillClosedBy(MaintenanceTarget target, MaintenanceBook book) {
        return book.closing().stream().map(MaintenanceEntry::target)
                .filter(other -> other.isNetwork() ? !target.isNetwork()
                        : target.isServer() && access.covers(other, target.name()))
                .findFirst();
    }

    private void send(CommandSource source, String key, MaintenanceTarget target, TagResolver... values) {
        List<TagResolver> resolvers = new ArrayList<>(List.of(values));
        resolvers.add(texts.target(source, target));
        texts.send(source, key, resolvers.toArray(TagResolver[]::new));
    }

    private static TagResolver command(MaintenanceTarget target, String action) {
        String words = target.isNetwork() ? "" : target.id().replace(':', ' ') + " ";
        return Placeholder.unparsed("command", "/maintenance " + words + action);
    }
}
