// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.admin.NoticeText;
import net.prismarin.api.event.Subscription;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.stats.Leaderboard;
import net.prismarin.api.stats.LeaderboardEntry;
import net.prismarin.api.stats.StatDefinition;
import net.prismarin.api.stats.StatFormat;
import net.prismarin.api.stats.StatGame;
import net.prismarin.api.stats.StatOrder;
import net.prismarin.api.stats.StatPeriod;
import net.prismarin.api.stats.StatsApi;
import net.prismarin.api.stats.StatsService;
import net.prismarin.core.locale.ConfiguredText;
import net.prismarin.shared.config.CoreConfig;

@Singleton
public final class ParkourStats {

    public static final String GAME_TEXT = "lobby.parkour.stat.game";
    public static final String BEST_TEXT = "lobby.parkour.stat.best";
    public static final String COMPLETIONS_TEXT = "lobby.parkour.stat.completions";

    static final String GAME_ICON = "HEAVY_WEIGHTED_PRESSURE_PLATE";
    static final String GAME_COLOR = "#34d399";
    static final int GAME_ORDER = 15;

    public record Stored(long bestBefore, long completionsBefore) {
    }

    private final LocaleService locale;
    private final ConfiguredText texts;
    private final CoreConfig config;
    private final List<Subscription> definitions = new ArrayList<>();
    private final Map<String, LeaderboardEntry> records = new ConcurrentHashMap<>();

    @Inject
    public ParkourStats(LocaleService locale, ConfiguredText texts, CoreConfig config) {
        this.locale = locale;
        this.texts = texts;
        this.config = config;
    }

    public Optional<StatsService> service() {
        return StatsApi.service();
    }

    public void define(Collection<ParkourCourse> courses) {
        undefine();
        Optional<StatsService> stats = service();
        if (stats.isEmpty()) {
            return;
        }
        List<String> featured = courses.stream().limit(StatGame.MAX_FEATURED).map(ParkourCourse::bestTimeKey)
                .toList();
        definitions.add(stats.get().defineGame(StatGame.of(ParkourCourse.GAME).withName(NoticeText.of(GAME_TEXT))
                .withIcon(GAME_ICON).withColor(GAME_COLOR).withOrder(GAME_ORDER).withFeatured(featured)));
        for (ParkourCourse course : courses) {
            definitions.add(stats.get().define(new StatDefinition(course.bestTimeKey(), name(course, BEST_TEXT),
                    StatFormat.MILLIS, StatOrder.LOWEST, true, false)));
            definitions.add(stats.get().define(new StatDefinition(course.completionsKey(),
                    name(course, COMPLETIONS_TEXT), StatFormat.NUMBER, StatOrder.HIGHEST, true, false)));
        }
    }

    public void undefine() {
        definitions.forEach(Subscription::unsubscribe);
        definitions.clear();
    }

    public CompletableFuture<Stored> store(UUID player, ParkourCourse course, long time) {
        Optional<StatsService> stats = service();
        if (stats.isEmpty()) {
            return CompletableFuture.failedFuture(new IllegalStateException("the stats module is off"));
        }
        StatsService service = stats.get();
        return service.top(course.bestTimeKey(), StatPeriod.ALL_TIME, 1)
                .<Void>handle((top, error) -> {
                    if (top != null) {
                        top.entry(1).ifPresent(entry -> offer(course.id(), entry));
                    }
                    return null;
                })
                .thenCompose(known -> service.record(player, course.bestTimeKey(), time))
                .thenCompose(best -> service.increment(player, course.completionsKey())
                        .thenApply(finishes -> new Stored(best.previous(), finishes.previous())));
    }

    public CompletableFuture<Void> loadRecords(Collection<ParkourCourse> courses) {
        Optional<StatsService> stats = service();
        if (stats.isEmpty() || courses.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<?>[] loads = courses.stream()
                .map(course -> stats.get().top(course.bestTimeKey(), StatPeriod.ALL_TIME, 1)
                        .thenAccept(top -> top.entry(1).ifPresent(entry -> offer(course.id(), entry))))
                .toArray(CompletableFuture[]::new);
        return CompletableFuture.allOf(loads);
    }

    public Optional<LeaderboardEntry> record(String course) {
        return course == null ? Optional.empty() : Optional.ofNullable(records.get(course.toLowerCase(Locale.ROOT)));
    }

    public OptionalLong recordTime(String course) {
        return record(course).map(entry -> OptionalLong.of(entry.value())).orElse(OptionalLong.empty());
    }

    public void offer(String course, LeaderboardEntry entry) {
        if (entry.value() > 0L) {
            records.merge(course, entry, (current, candidate) -> candidate.value() < current.value()
                    || candidate.value() == current.value() && candidate.player().equals(current.player())
                    ? candidate : current);
        }
    }

    public void forget(String course) {
        records.remove(course);
    }

    public void forgetMissing(Collection<ParkourCourse> courses) {
        records.keySet().removeIf(id -> courses.stream().noneMatch(course -> course.id().equals(id)));
    }

    public CompletableFuture<OptionalLong> best(UUID player, String course) {
        Optional<StatsService> stats = service();
        if (stats.isEmpty() || !ParkourCourse.validId(course)) {
            return CompletableFuture.completedFuture(OptionalLong.empty());
        }
        String key = ParkourCourse.bestTimeKey(course);
        return stats.get().stats(player).thenApply(values -> values.has(key) ? OptionalLong.of(values.value(key))
                : OptionalLong.empty());
    }

    public OptionalLong cachedBest(UUID player, String course) {
        String key = ParkourCourse.bestTimeKey(course);
        return service().flatMap(stats -> stats.cached(player))
                .filter(values -> values.has(key))
                .map(values -> OptionalLong.of(values.value(key)))
                .orElse(OptionalLong.empty());
    }

    public CompletableFuture<List<LeaderboardEntry>> top(String course, StatPeriod period, int size) {
        Optional<StatsService> stats = service();
        if (stats.isEmpty() || !ParkourCourse.validId(course)) {
            return CompletableFuture.completedFuture(List.of());
        }
        return stats.get().top(ParkourCourse.bestTimeKey(course), period, size).thenApply(Leaderboard::entries);
    }

    private NoticeText name(ParkourCourse course, String key) {
        Map<String, String> templates = new LinkedHashMap<>();
        templates.put(NoticeText.ANY_LANGUAGE, template(key, Locale.forLanguageTag(config.defaultLocale()), course));
        for (String language : locale.languages()) {
            if (templates.size() >= NoticeText.MAX_LANGUAGES) {
                break;
            }
            if (NoticeText.LANGUAGE.matcher(language).matches()) {
                templates.putIfAbsent(language, template(key, Locale.forLanguageTag(language), course));
            }
        }
        try {
            return NoticeText.of(templates);
        } catch (IllegalArgumentException e) {
            return NoticeText.of(course.id());
        }
    }

    private String template(String key, Locale language, ParkourCourse course) {
        String shown = MiniMessage.miniMessage().escapeTags(PlainTextComponentSerializer.plainText()
                .serialize(texts.render(course.name(), language, null)));
        return locale.raw(key, language).replace("%course%", shown.isBlank() ? course.id() : shown);
    }
}
