// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;
import net.prismarin.api.announcement.Announcement;

public final class AnnouncementRotation {

    private final Random random;
    private final Deque<String> bag = new ArrayDeque<>();
    private String lastId;
    private int nextIndex;

    public AnnouncementRotation(Random random) {
        this.random = random;
    }

    public static boolean due(int online, int minPlayers) {
        return online > 0 && online >= minPlayers;
    }

    public synchronized Optional<Announcement> next(List<Announcement> announcements, AnnouncementSettings settings,
                                                     int online, Predicate<Announcement> reachable) {
        if (announcements.isEmpty() || !due(online, settings.minPlayers())) {
            return Optional.empty();
        }
        return settings.order() == AnnouncementSettings.Order.RANDOM ? shuffled(announcements, reachable)
                : sequential(announcements, reachable);
    }

    private Optional<Announcement> sequential(List<Announcement> announcements, Predicate<Announcement> reachable) {
        int size = announcements.size();
        int start = start(announcements);
        for (int step = 0; step < size; step++) {
            int index = (start + step) % size;
            Announcement candidate = announcements.get(index);
            if (reachable.test(candidate)) {
                lastId = candidate.id();
                nextIndex = index + 1;
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private int start(List<Announcement> announcements) {
        if (lastId != null) {
            for (int index = 0; index < announcements.size(); index++) {
                if (announcements.get(index).id().equals(lastId)) {
                    return (index + 1) % announcements.size();
                }
            }
        }
        return Math.floorMod(nextIndex, announcements.size());
    }

    private Optional<Announcement> shuffled(List<Announcement> announcements, Predicate<Announcement> reachable) {
        Map<String, Announcement> byId = new LinkedHashMap<>();
        for (Announcement announcement : announcements) {
            byId.putIfAbsent(announcement.id(), announcement);
        }
        bag.removeIf(id -> !byId.containsKey(id));
        Optional<Announcement> picked = take(byId, reachable, false);
        if (picked.isEmpty()) {
            refill(byId.keySet());
            picked = take(byId, reachable, false);
        }
        if (picked.isEmpty()) {
            picked = take(byId, reachable, true);
        }
        picked.ifPresent(announcement -> lastId = announcement.id());
        return picked;
    }

    private Optional<Announcement> take(Map<String, Announcement> byId, Predicate<Announcement> reachable,
                                        boolean repeat) {
        Iterator<String> ids = bag.iterator();
        while (ids.hasNext()) {
            String id = ids.next();
            Announcement candidate = byId.get(id);
            if ((repeat || !id.equals(lastId)) && reachable.test(candidate)) {
                ids.remove();
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    private void refill(Collection<String> ids) {
        List<String> shuffled = new ArrayList<>(ids);
        Collections.shuffle(shuffled, random);
        if (shuffled.size() > 1 && shuffled.getFirst().equals(lastId)) {
            Collections.swap(shuffled, 0, 1 + random.nextInt(shuffled.size() - 1));
        }
        bag.clear();
        bag.addAll(shuffled);
    }
}
