// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.profile;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.prismarin.api.economy.BalanceChangedEvent;
import net.prismarin.api.economy.Currency;
import net.prismarin.api.event.EventBus;
import net.prismarin.api.level.LevelChangedEvent;
import net.prismarin.api.level.LevelProgress;
import net.prismarin.api.level.XpGainedEvent;
import net.prismarin.api.profile.PlayerProfile;
import net.prismarin.api.profile.ProfileLoadedEvent;
import net.prismarin.api.profile.ProfileService;
import net.prismarin.api.profile.ProfileSettingChangedEvent;
import net.prismarin.api.profile.ProfileUnloadedEvent;
import net.prismarin.shared.economy.UnclearBookingEvent;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.shared.storage.ProfileRepository;

public final class ProfileServiceImpl implements ProfileService {

    private final ProfileRepository repository;
    private final String defaultLocale;
    private final ExecutorService executor;
    private final EventBus events;
    private final PlayerNames names;
    private final ConcurrentHashMap<UUID, PlayerProfile> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ProfileBaseline> baselines = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, CompletableFuture<Void>> chains = new ConcurrentHashMap<>();
    private final PlayerProfile.ProgressListener progress = this::publishProgress;

    public ProfileServiceImpl(ProfileRepository repository, String defaultLocale, ExecutorService executor,
                              EventBus events) {
        this(repository, defaultLocale, executor, events, null);
    }

    public ProfileServiceImpl(ProfileRepository repository, String defaultLocale, ExecutorService executor,
                              EventBus events, DocumentStore documents) {
        this(repository, defaultLocale, executor, events, documents, BalanceRefresh.PAUSES);
    }

    ProfileServiceImpl(ProfileRepository repository, String defaultLocale, ExecutorService executor, EventBus events,
                       DocumentStore documents, List<Duration> refreshPauses) {
        this.names = documents == null ? null : new PlayerNames(documents);
        this.repository = repository;
        this.defaultLocale = defaultLocale;
        this.executor = executor;
        this.events = events;
        events.subscribe(BalanceChangedEvent.class, event -> getCached(event.uuid())
                .ifPresent(profile -> profile.balance(event.currency(), event.newBalance())));
        events.subscribe(ProfileSettingChangedEvent.class, event -> getCached(event.player()).ifPresent(profile -> {
            event.applyTo(profile.getSettings());
            baselines.computeIfPresent(event.player(), (player, baseline) -> baseline.with(event));
        }));
        BalanceRefresh balances = new BalanceRefresh(this::refreshBalances, executor, refreshPauses);
        events.subscribe(UnclearBookingEvent.class, event -> balances.later(event.player()));
    }

    @Override
    public CompletableFuture<PlayerProfile> load(UUID uuid, String name) {
        return ordered(uuid, () -> {
            PlayerProfile online = cache.get(uuid);
            if (online != null) {
                refresh(online);
            }
            PlayerProfile profile = online != null ? online : repository.find(uuid).orElse(null);
            boolean created = profile == null;
            if (created) {
                profile = PlayerProfile.create(uuid, name, defaultLocale);
                repository.save(profile);
            }
            if (online == null) {
                baselines.put(uuid, ProfileBaseline.of(profile));
            }
            if (!created) {
                profile.setName(name);
                profile.setLastSeen(Instant.now());
            }
            track(profile);
            cache.put(uuid, profile);
            if (names != null) {
                names.remember(uuid, name);
            }
            events.publish(new ProfileLoadedEvent(profile, created));
            return profile;
        });
    }

    @Override
    public Optional<PlayerProfile> getCached(UUID uuid) {
        return Optional.ofNullable(cache.get(uuid));
    }

    @Override
    public CompletableFuture<Optional<PlayerProfile>> find(UUID uuid) {
        PlayerProfile cached = cache.get(uuid);
        if (cached != null) {
            return CompletableFuture.completedFuture(Optional.of(cached));
        }
        return CompletableFuture.supplyAsync(() -> repository.find(uuid).map(this::track), executor);
    }

    @Override
    public CompletableFuture<Optional<UUID>> lookup(String name) {
        Optional<UUID> online = cache.values().stream()
                .filter(profile -> profile.getName().equalsIgnoreCase(name))
                .map(PlayerProfile::getUuid)
                .findFirst();
        if (online.isPresent() || names == null) {
            return CompletableFuture.completedFuture(online);
        }
        return CompletableFuture.supplyAsync(() -> names.lookup(name), executor);
    }

    public void rememberName(UUID uuid, String name) {
        if (names != null) {
            executor.execute(() -> names.remember(uuid, name));
        }
    }

    @Override
    public CompletableFuture<Void> save(PlayerProfile profile) {
        return ordered(profile.getUuid(), () -> {
            refresh(profile);
            store(profile);
            return null;
        });
    }

    @Override
    public CompletableFuture<Void> unload(UUID uuid) {
        return ordered(uuid, () -> {
            PlayerProfile profile = cache.get(uuid);
            if (profile == null) {
                return null;
            }
            try {
                refresh(profile);
                profile.setLastSeen(Instant.now());
                store(profile);
            } finally {
                cache.remove(uuid, profile);
                baselines.remove(uuid);
            }
            events.publish(new ProfileUnloadedEvent(profile));
            return null;
        });
    }

    @Override
    public CompletableFuture<PlayerProfile> modify(UUID uuid, Consumer<PlayerProfile> action) {
        return ordered(uuid, () -> {
            PlayerProfile profile = cache.get(uuid);
            if (profile == null) {
                profile = repository.find(uuid)
                        .orElseThrow(() -> new IllegalStateException("no profile stored for " + uuid));
            } else {
                refresh(profile);
            }
            track(profile);
            action.accept(profile);
            store(profile);
            return profile;
        });
    }

    private void refresh(PlayerProfile profile) {
        ProfileBaseline baseline = baselines.get(profile.getUuid());
        if (baseline == null || cache.get(profile.getUuid()) != profile) {
            return;
        }
        Map<Currency, Long> balances = profile.balances();
        repository.find(profile.getUuid()).ifPresent(stored -> {
            profile.progressListener(null);
            try {
                baseline.takeOver(profile, stored);
            } finally {
                track(profile);
            }
            ProfileBaseline.takeOverBalances(profile, balances, stored);
        });
    }

    private void refreshBalances(UUID uuid) {
        PlayerProfile profile = cache.get(uuid);
        if (profile == null) {
            return;
        }
        Map<Currency, Long> before = profile.balances();
        repository.find(uuid).ifPresent(stored -> ProfileBaseline.takeOverBalances(profile, before, stored));
    }

    private void store(PlayerProfile profile) {
        ProfileBaseline written = ProfileBaseline.of(profile);
        repository.save(profile);
        if (cache.get(profile.getUuid()) == profile) {
            baselines.put(profile.getUuid(), written);
        }
    }

    private PlayerProfile track(PlayerProfile profile) {
        profile.progressListener(progress);
        return profile;
    }

    private void publishProgress(PlayerProfile profile, LevelProgress before, LevelProgress after, long xpAdded,
                                 String reason) {
        if (xpAdded > 0L) {
            events.publish(new XpGainedEvent(profile.getUuid(), xpAdded, reason, before, after));
        }
        if (before.level() != after.level()) {
            events.publish(new LevelChangedEvent(profile.getUuid(), before.level(), after.level(), reason));
        }
    }

    private <T> CompletableFuture<T> ordered(UUID uuid, Supplier<T> task) {
        CompletableFuture<T> result = new CompletableFuture<>();
        CompletableFuture<Void> tail = chains.compute(uuid, (key, previous) -> {
            CompletableFuture<Void> base = previous == null ? CompletableFuture.completedFuture(null) : previous;
            return base.handleAsync((unused, error) -> {
                try {
                    result.complete(task.get());
                } catch (Throwable throwable) {
                    result.completeExceptionally(throwable);
                }
                return null;
            }, executor);
        });
        tail.whenComplete((unused, error) -> chains.remove(uuid, tail));
        return result;
    }
}
