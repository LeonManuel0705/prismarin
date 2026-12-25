// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongUnaryOperator;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.moderation.Durations;
import net.prismarin.velocity.maintenance.MaintenanceTransition.Type;

public final class MaintenancePlan {

    public enum Answer {
        SCHEDULED,
        STARTED,
        EXTENDED,
        ENDED,
        CANCELLED,
        DONE,
        ALREADY_ACTIVE,
        ALREADY_PLANNED,
        NO_END,
        NOTHING
    }

    public record Result(MaintenanceBook book, Answer answer, Optional<MaintenanceEntry> entry,
                         List<MaintenanceTransition> transitions) {

        public boolean changed() {
            return switch (answer) {
                case SCHEDULED, STARTED, EXTENDED, ENDED, CANCELLED, DONE -> true;
                case ALREADY_ACTIVE, ALREADY_PLANNED, NO_END, NOTHING -> false;
            };
        }
    }

    private MaintenancePlan() {
        throw new AssertionError();
    }

    public static Result open(MaintenanceBook book, MaintenanceOrder order, String actor, long now) {
        Optional<MaintenanceEntry> same = book.withId(order.id());
        if (same.isPresent()) {
            Answer standing = same.get().active() ? Answer.STARTED : Answer.SCHEDULED;
            return kept(book, repeats(same.get(), order, now) ? standing : Answer.NOTHING, same.get());
        }
        Optional<MaintenanceEntry> known = book.closing(order.target()).or(() -> book.entry(order.target()));
        if (known.isPresent()) {
            return kept(book, known.get().active() ? Answer.ALREADY_ACTIVE : Answer.ALREADY_PLANNED, known.get());
        }
        MaintenanceEntry entry = entry(order, actor, now);
        boolean immediate = entry.active();
        List<MaintenanceTransition> transitions =
                List.of(transition(immediate ? Type.STARTED : Type.SCHEDULED, entry, now, actor, false));
        return new Result(decide(book.with(put(book.entries(), entry), book.blocks(), transitions), order.target()),
                immediate ? Answer.STARTED : Answer.SCHEDULED, Optional.of(entry), transitions);
    }

    private static boolean repeats(MaintenanceEntry entry, MaintenanceOrder order, long now) {
        return !entry.blockOnly() && entry.target().equals(order.target()) && entry.kind().equals(order.kind())
                && entry.reason().equals(order.reason()) && entry.endAt() == order.endAt()
                && (entry.startAt() == order.startAt()
                || (entry.active() || entry.startAt() <= now) && order.startAt() <= now);
    }

    static MaintenanceEntry entry(MaintenanceOrder order, String actor, long now) {
        boolean immediate = order.startAt() <= now;
        return new MaintenanceEntry(order.id().isEmpty() ? id() : order.id(), order.target(), immediate, false,
                order.kind(), order.reason(), actor, immediate ? now : order.startAt(), order.endAt(), Set.of(),
                order.remote());
    }

    public static Result extend(MaintenanceBook book, MaintenanceTarget target, Duration by, String actor, long now) {
        return extend(book, target, end -> Durations.after(end, by), actor, now);
    }

    static Result extendTo(MaintenanceBook book, MaintenanceTarget target, long end, String actor, long now) {
        return extend(book, target, before -> end, actor, now);
    }

    private static Result extend(MaintenanceBook book, MaintenanceTarget target, LongUnaryOperator later,
                                 String actor, long now) {
        Optional<MaintenanceEntry> entry = book.entry(target);
        if (entry.isEmpty()) {
            return book.closing(target).map(block -> kept(book, Answer.NO_END, block))
                    .orElseGet(() -> nothing(book));
        }
        if (!entry.get().ends()) {
            return kept(book, Answer.NO_END, entry.get());
        }
        long end = later.applyAsLong(entry.get().endAt());
        if (end <= entry.get().endAt()) {
            return kept(book, Answer.NOTHING, entry.get());
        }
        MaintenanceEntry extended = entry.get().endingAt(end);
        return changed(book, put(book.entries(), extended), book.blocks(), Answer.EXTENDED, extended,
                List.of(transition(Type.EXTENDED, extended, now, actor, false)));
    }

    public static Result off(MaintenanceBook book, MaintenanceTarget target, String actor, long now) {
        return close(book, target, true, actor, now);
    }

    public static Result cancel(MaintenanceBook book, MaintenanceTarget target, String actor, long now) {
        Optional<MaintenanceEntry> planned = book.entry(target).filter(MaintenanceEntry::planned);
        if (planned.isEmpty()) {
            return book.closing(target).map(active -> kept(book, Answer.ALREADY_ACTIVE, active))
                    .orElseGet(() -> nothing(book));
        }
        return changed(book, without(book.entries(), target), book.blocks(), Answer.CANCELLED, planned.get(),
                List.of(transition(Type.CANCELLED, planned.get(), now, actor, false)));
    }

    static Result block(MaintenanceBook book, MaintenanceTarget target, String actor, long now) {
        Optional<MaintenanceEntry> closing = book.closing(target);
        if (closing.isPresent()) {
            return kept(decide(book, target), Answer.ALREADY_ACTIVE, closing.get());
        }
        MaintenanceEntry block = MaintenanceEntry.block(id(), target, actor, now);
        Result result = changed(book, book.entries(), put(book.blocks(), block), Answer.STARTED, block,
                List.of(transition(Type.STARTED, block, now, actor, false)));
        return new Result(decide(result.book(), target), result.answer(), result.entry(), result.transitions());
    }

    static Result unblock(MaintenanceBook book, MaintenanceTarget target, String actor, long now) {
        return close(book, target, false, actor, now);
    }

    static Result advance(MaintenanceBook book, String id, long now) {
        Optional<MaintenanceEntry> found = book.entries().values().stream()
                .filter(entry -> entry.id().equals(id)).findFirst();
        if (found.isEmpty()) {
            return nothing(book);
        }
        MaintenanceEntry entry = found.get();
        if (!due(entry, now)) {
            return kept(book, Answer.NOTHING, entry);
        }
        if (entry.ends() && entry.endAt() <= now) {
            return changed(book, without(book.entries(), entry.target()), book.blocks(), Answer.ENDED, entry,
                    List.of(transition(Type.ENDED, entry, now, entry.actor(), true)));
        }
        MaintenanceEntry started = entry.started();
        return changed(book, put(book.entries(), started), book.blocks(), Answer.STARTED, started,
                List.of(transition(Type.STARTED, started, now, entry.actor(), true)));
    }

    static boolean due(MaintenanceEntry entry, long now) {
        return entry.planned() && entry.startAt() <= now || entry.ends() && entry.endAt() <= now;
    }

    static Result claim(MaintenanceBook book, String id, String action) {
        Optional<MaintenanceEntry> entry = book.entries().values().stream()
                .filter(found -> found.id().equals(id) && !found.claims().contains(action)).findFirst();
        if (entry.isEmpty()) {
            return nothing(book);
        }
        boolean done = book.entries().values().stream()
                .anyMatch(other -> other.active() && other.claims().contains(action));
        MaintenanceEntry claimed = entry.get().claimed(action);
        return changed(book, put(book.entries(), claimed), book.blocks(), done ? Answer.NOTHING : Answer.DONE,
                claimed, List.of());
    }

    static Result unchanged(MaintenanceBook book) {
        return nothing(book);
    }

    static Result grant(MaintenanceBook book, MaintenanceGrant grant) {
        for (MaintenanceGrant known : book.access()) {
            if (known.isFor(grant.name(), grant.player()) && known.target().equals(grant.target())) {
                return nothing(book);
            }
        }
        List<MaintenanceGrant> grants = new ArrayList<>(book.access());
        grants.add(grant);
        return access(book, grants);
    }

    static Result revoke(MaintenanceBook book, String name, Optional<UUID> player,
                         Optional<MaintenanceTarget> target) {
        Optional<UUID> account = book.access().stream().anyMatch(grant -> grant.isFor(name, player)) ? player
                : Optional.empty();
        List<MaintenanceGrant> grants = book.access().stream().filter(grant -> !grant.isFor(name, account)
                || target.isPresent() && !target.equals(grant.target())).toList();
        return grants.size() == book.access().size() ? nothing(book) : access(book, grants);
    }

    static Result seen(MaintenanceBook book, String name, UUID player) {
        List<MaintenanceGrant> grants = book.access().stream().map(grant -> grant.belongsTo(player, name)
                ? new MaintenanceGrant(name, Optional.of(player), grant.target()) : grant).distinct().toList();
        return grants.equals(book.access()) ? nothing(book) : access(book, grants);
    }

    static MaintenanceBook importTargets(MaintenanceBook book, Collection<MaintenanceTarget> targets, long now) {
        if (book.targetsImported()) {
            return book;
        }
        Map<MaintenanceTarget, MaintenanceEntry> blocks = new LinkedHashMap<>(book.blocks());
        for (MaintenanceTarget target : targets) {
            if (book.closing(target).isEmpty()) {
                blocks.put(target, MaintenanceEntry.block(id(), target, "", now));
            }
        }
        return book.with(book.entries(), blocks, List.of()).imported();
    }

    static MaintenanceBook importNetwork(MaintenanceBook book, long now) {
        if (book.networkDecided() || book.closing(MaintenanceTarget.NETWORK).isPresent()) {
            return book;
        }
        return book.with(book.entries(), put(book.blocks(),
                MaintenanceEntry.block(id(), MaintenanceTarget.NETWORK, "", now)), List.of());
    }

    private static Result close(MaintenanceBook book, MaintenanceTarget target, boolean plannedToo, String actor,
                                long now) {
        Optional<MaintenanceEntry> entry = book.entry(target).filter(found -> plannedToo || found.active());
        Optional<MaintenanceEntry> block = Optional.ofNullable(book.blocks().get(target));
        if (entry.isEmpty() && block.isEmpty()) {
            return nothing(decide(book, target));
        }
        List<MaintenanceTransition> transitions = new ArrayList<>();
        entry.ifPresent(found -> transitions.add(transition(found.active() ? Type.ENDED : Type.CANCELLED, found, now,
                actor, false)));
        block.ifPresent(found -> transitions.add(transition(Type.ENDED, found, now, actor, false)));
        boolean ended = transitions.stream().anyMatch(transition -> transition.type() == Type.ENDED);
        MaintenanceBook next = book.with(entry.isPresent() ? without(book.entries(), target) : book.entries(),
                without(book.blocks(), target), transitions);
        return new Result(decide(next, target), ended ? Answer.ENDED : Answer.CANCELLED,
                entry.or(() -> block), List.copyOf(transitions));
    }

    private static MaintenanceBook decide(MaintenanceBook book, MaintenanceTarget target) {
        return target.isNetwork() ? book.decided() : book;
    }

    private static Result changed(MaintenanceBook book, Map<MaintenanceTarget, MaintenanceEntry> entries,
                                  Map<MaintenanceTarget, MaintenanceEntry> blocks, Answer answer,
                                  MaintenanceEntry entry, List<MaintenanceTransition> transitions) {
        return new Result(book.with(entries, blocks, transitions), answer, Optional.of(entry), transitions);
    }

    private static Result access(MaintenanceBook book, List<MaintenanceGrant> grants) {
        return new Result(book.withAccess(grants), Answer.DONE, Optional.empty(), List.of());
    }

    private static Result kept(MaintenanceBook book, Answer answer, MaintenanceEntry entry) {
        return new Result(book, answer, Optional.of(entry), List.of());
    }

    private static Result nothing(MaintenanceBook book) {
        return new Result(book, Answer.NOTHING, Optional.empty(), List.of());
    }

    private static MaintenanceTransition transition(Type type, MaintenanceEntry entry, long at, String actor,
                                                    boolean automatic) {
        return MaintenanceTransition.of(id(), type, entry, at, actor, automatic);
    }

    private static Map<MaintenanceTarget, MaintenanceEntry> put(Map<MaintenanceTarget, MaintenanceEntry> entries,
                                                                MaintenanceEntry entry) {
        Map<MaintenanceTarget, MaintenanceEntry> next = new LinkedHashMap<>(entries);
        next.put(entry.target(), entry);
        return next;
    }

    private static Map<MaintenanceTarget, MaintenanceEntry> without(Map<MaintenanceTarget, MaintenanceEntry> entries,
                                                                    MaintenanceTarget target) {
        Map<MaintenanceTarget, MaintenanceEntry> next = new LinkedHashMap<>(entries);
        next.remove(target);
        return next;
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }
}
