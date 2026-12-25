// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.scoreboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.prismarin.api.brand.Branding;

public final class AnimatedTitle {

    private static final int DEFAULT_FRAME_COUNT = 12;

    private final List<Component> frames;
    private final AtomicInteger cursor = new AtomicInteger();

    public AnimatedTitle(List<Component> frames) {
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("frames must not be empty");
        }
        this.frames = List.copyOf(frames);
    }

    public static AnimatedTitle brand(MiniMessage miniMessage, Branding branding) {
        return brandGradient(miniMessage, branding, branding.name(), DEFAULT_FRAME_COUNT);
    }

    public static AnimatedTitle brandGradient(MiniMessage miniMessage, Branding branding, String text,
                                             int frameCount) {
        if (frameCount < 1) {
            throw new IllegalArgumentException("frameCount must be at least 1");
        }
        List<Component> frames = new ArrayList<>(frameCount);
        for (int i = 0; i < frameCount; i++) {
            double phase = (double) i / frameCount;
            String frame = "<gradient:" + branding.primaryColor() + ":" + branding.accentColor() + ":"
                    + String.format(Locale.ROOT, "%.4f", phase)
                    + "><b>" + text + "</b></gradient>";
            frames.add(miniMessage.deserialize(frame));
        }
        return new AnimatedTitle(frames);
    }

    public Component next() {
        return frames.get(Math.floorMod(cursor.getAndIncrement(), frames.size()));
    }

    public Component frame(int index) {
        return frames.get(Math.floorMod(index, frames.size()));
    }

    public int frameCount() {
        return frames.size();
    }
}
