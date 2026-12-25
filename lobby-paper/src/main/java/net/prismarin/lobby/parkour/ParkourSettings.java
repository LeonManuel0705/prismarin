// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.parkour;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.prismarin.lobby.action.SoundSpec;

public record ParkourSettings(int timerTicks, boolean announceRecords, Hologram hologram, List<Item> items,
                             Map<String, String> sounds, List<String> blockedEffects) {

    public static final String CHECKPOINT_ITEM = "checkpoint";
    public static final String RESTART_ITEM = "restart";
    public static final String LEAVE_ITEM = "leave";

    public static final String START_SOUND = "start";
    public static final String CHECKPOINT_SOUND = "checkpoint";
    public static final String FINISH_SOUND = "finish";
    public static final String RECORD_SOUND = "record";
    public static final String FALL_SOUND = "fall";
    public static final String CANCEL_SOUND = "cancel";

    public static final int DEFAULT_TIMER_TICKS = 4;

    public static final List<Item> DEFAULT_ITEMS = List.of(
            new Item(CHECKPOINT_ITEM, true, 3, "HEAVY_WEIGHTED_PRESSURE_PLATE"),
            new Item(RESTART_ITEM, true, 4, "OAK_DOOR"),
            new Item(LEAVE_ITEM, true, 5, "RED_BED"));

    public static final Map<String, String> DEFAULT_SOUNDS = Map.of(
            START_SOUND, "block.note_block.pling 0.8 1.4",
            CHECKPOINT_SOUND, "entity.experience_orb.pickup 0.7 1.2",
            FINISH_SOUND, "ui.toast.challenge_complete 0.6 1.0",
            RECORD_SOUND, "entity.player.levelup 0.8 1.0",
            FALL_SOUND, "entity.enderman.teleport 0.6 1.2",
            CANCEL_SOUND, "block.note_block.bass 0.8 0.8");

    public static final List<String> SOUND_IDS = List.of(START_SOUND, CHECKPOINT_SOUND, FINISH_SOUND, RECORD_SOUND,
            FALL_SOUND, CANCEL_SOUND);

    public static final ParkourSettings DEFAULT = new ParkourSettings(DEFAULT_TIMER_TICKS, true, Hologram.DEFAULT,
            DEFAULT_ITEMS, DEFAULT_SOUNDS, ParkourEffects.DEFAULT_BLOCKED);

    public ParkourSettings {
        timerTicks = Math.clamp(timerTicks, 1, 20);
        hologram = hologram == null ? Hologram.DEFAULT : hologram;
        items = List.copyOf(items);
        sounds = Map.copyOf(sounds);
        blockedEffects = blockedEffects == null ? List.of() : List.copyOf(blockedEffects);
    }

    public Optional<SoundSpec> sound(String id) {
        String text = sounds.getOrDefault(id, "");
        return text.isBlank() ? Optional.empty() : Optional.of(SoundSpec.parse(text));
    }

    public record Hologram(double height, String background) {

        public static final String DEFAULT_BACKGROUND = "#80101826";
        public static final Hologram DEFAULT = new Hologram(2.0, DEFAULT_BACKGROUND);

        public Hologram {
            height = Math.clamp(height, 0.0, 10.0);
            background = background == null || background.isBlank() ? DEFAULT_BACKGROUND : background.strip();
        }
    }

    public record Item(String id, boolean enabled, int slot, String material) {
    }
}
