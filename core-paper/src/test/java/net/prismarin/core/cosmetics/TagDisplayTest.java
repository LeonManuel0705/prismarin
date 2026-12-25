// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.cosmetics.Cosmetic;
import net.prismarin.api.cosmetics.CosmeticHat;
import net.prismarin.api.cosmetics.CosmeticTag;
import net.prismarin.core.display.DisplayParts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TagDisplayTest {

    private final UUID wearer = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final Set<UUID> nicked = new HashSet<>();
    private final List<Locale> rendered = new ArrayList<>();
    private final Cosmetic explorer = Cosmetic.tag("explorer-tag", "Explorer", CosmeticTag.of(Map.of(
            "en", "<dark_gray>[</dark_gray><gray>Explorer</gray><dark_gray>]</dark_gray>",
            "de", "<dark_gray>[</dark_gray><gray>Entdecker</gray><dark_gray>]</dark_gray>")));
    private TagDisplay display;

    @BeforeEach
    void setUp() {
        display = new TagDisplay(nicked::contains, (tag, language) -> {
            rendered.add(language);
            return MiniMessage.miniMessage().deserialize(tag.text().template(language));
        });
        display.wear(wearer, explorer);
    }

    @Test
    void aNickedPlayerKeepsHisTagOnlyForViewersWhoSeeThroughTheNick() {
        assertEquals("[Explorer]", shown(friend));
        assertEquals("[Explorer]", shown(null));

        nicked.add(wearer);

        assertEquals("", shown(friend));
        assertEquals("", shown(null));
        assertEquals("[Explorer]", shown(wearer));
        assertEquals("[Explorer]", shown(staff));
        assertTrue(TagDisplay.visible(friend, wearer, false, () -> false));
        assertFalse(TagDisplay.visible(friend, wearer, true, () -> false));
        assertTrue(TagDisplay.visible(wearer, wearer, true, () -> false));
        assertFalse(TagDisplay.visible(null, wearer, true, () -> true));
    }

    @Test
    void thePermissionIsOnlyCheckedForNickedWearers() {
        AtomicInteger asked = new AtomicInteger();

        display.shown(wearer, friend, () -> asked.incrementAndGet() > 0, () -> Locale.ENGLISH);
        nicked.add(wearer);
        display.shown(wearer, wearer, () -> asked.incrementAndGet() > 0, () -> Locale.ENGLISH);

        assertEquals(0, asked.get());
        assertTrue(display.shown(wearer, staff, () -> asked.incrementAndGet() > 0, () -> Locale.ENGLISH)
                .isPresent());
        assertEquals(1, asked.get());
    }

    @Test
    void theTagStandsWhereThePositionSaysNextToTheRank() {
        Component rank = Component.text("Admin", NamedTextColor.RED);
        Component name = Component.text("Leon");
        Map<TagPosition, String> expected = Map.of(
                TagPosition.BEFORE_RANK, "[Explorer] Admin Leon",
                TagPosition.AFTER_RANK, "Admin [Explorer] Leon",
                TagPosition.AFTER_NAME, "Admin Leon [Explorer]");

        for (TagPosition position : TagPosition.values()) {
            display.configure(new CosmeticSettings.Tags(position, true, true));
            Component tag = display.render(explorer, Locale.ENGLISH);

            String chat = plain(line(rank, name, at -> display.chat(at, wearer, friend, () -> false,
                    () -> Locale.ENGLISH)));
            String tablist = plain(line(rank, name, at -> display.tablist(at, wearer, friend, () -> false,
                    () -> Locale.ENGLISH)));
            String preview = plain(position.prefix(rank, tag).append(name)
                    .append(position.suffix(Component.empty(), tag)));

            assertEquals(expected.get(position), chat, position.id());
            assertEquals(expected.get(position), tablist, position.id());
            assertEquals(expected.get(position), preview, position.id());
        }
    }

    @Test
    void theTagFollowsTheRankSuffixBehindTheName() {
        display.configure(new CosmeticSettings.Tags(TagPosition.AFTER_NAME, true, true));
        Component suffix = DisplayParts.suffix(List.of(Component.text("AFK"), display.chat(TagPosition.AFTER_NAME,
                wearer, friend, () -> false, () -> Locale.GERMAN)));

        assertEquals(" AFK [Entdecker]", plain(suffix));
    }

    @Test
    void switchesKeepTheTagOutOfChatOrTheTabList() {
        display.configure(new CosmeticSettings.Tags(TagPosition.AFTER_NAME, false, true));

        assertEquals(Component.empty(), chat(TagPosition.AFTER_NAME));
        assertEquals("[Explorer]", plain(tablist(TagPosition.AFTER_NAME)));
        assertEquals(Component.empty(), tablist(TagPosition.BEFORE_RANK));
        assertEquals("[Explorer]", shown(friend));

        display.configure(new CosmeticSettings.Tags(TagPosition.BEFORE_RANK, true, false));

        assertEquals(Component.empty(), tablist(TagPosition.BEFORE_RANK));
        assertEquals("[Explorer]", plain(chat(TagPosition.BEFORE_RANK)));
        assertEquals(Component.empty(), chat(TagPosition.AFTER_NAME));
    }

    @Test
    void eachLanguageIsRenderedOnceUntilTheSettingsChange() {
        for (int round = 0; round < 3; round++) {
            assertEquals("[Entdecker]", plain(display.shown(wearer, friend, () -> false, () -> Locale.GERMAN)
                    .orElseThrow()));
            assertEquals("[Explorer]", plain(display.shown(wearer, friend, () -> false, () -> Locale.ENGLISH)
                    .orElseThrow()));
        }

        assertEquals(List.of(Locale.GERMAN, Locale.ENGLISH), rendered);
        display.configure(CosmeticSettings.Tags.DEFAULT);
        display.render(explorer, Locale.GERMAN);
        assertEquals(3, rendered.size());
    }

    @Test
    void onlyRealChangesCountAndOnlyTagsAreWorn() {
        Cosmetic pro = Cosmetic.tag("pro-tag", "Pro", CosmeticTag.of("[Pro]"));

        assertFalse(display.wear(wearer, explorer));
        assertTrue(display.wear(wearer, pro));
        assertEquals(Optional.of(pro), display.worn(wearer));
        assertTrue(display.wear(wearer, null));
        assertFalse(display.wear(wearer, null));
        assertEquals(Optional.empty(), display.worn(wearer));
        assertFalse(display.wear(friend, Cosmetic.hat("crown", "Crown", CosmeticHat.item("golden_helmet"))));
        assertEquals(Optional.empty(), display.worn(friend));
        assertEquals(Optional.empty(), display.worn(null));
        assertEquals(Component.empty(), display.render(Cosmetic.hat("crown", "Crown",
                CosmeticHat.item("golden_helmet")), Locale.ENGLISH));
    }

    @Test
    void playersWhoLeftShowNoTag() {
        display.wear(friend, explorer);
        display.forget(wearer);

        assertEquals(Optional.empty(), display.shown(wearer, friend, () -> true, () -> Locale.ENGLISH));
        assertTrue(display.shown(friend, wearer, () -> false, () -> Locale.ENGLISH).isPresent());

        display.clear();

        assertEquals(Optional.empty(), display.shown(friend, wearer, () -> true, () -> Locale.ENGLISH));
        assertEquals(Optional.empty(), display.shown(null, wearer, () -> true, () -> Locale.ENGLISH));
    }

    private String shown(UUID viewer) {
        return display.shown(wearer, viewer, () -> staff.equals(viewer), () -> Locale.ENGLISH)
                .map(TagDisplayTest::plain).orElse("");
    }

    private Component chat(TagPosition at) {
        return display.chat(at, wearer, friend, () -> false, () -> Locale.ENGLISH);
    }

    private Component tablist(TagPosition at) {
        return display.tablist(at, wearer, friend, () -> false, () -> Locale.ENGLISH);
    }

    private static Component line(Component rank, Component name, Function<TagPosition, Component> part) {
        Component prefix = DisplayParts.prefix(List.of(part.apply(TagPosition.BEFORE_RANK)), rank,
                List.of(part.apply(TagPosition.AFTER_RANK)));
        Component suffix = DisplayParts.suffix(List.of(Component.empty(), part.apply(TagPosition.AFTER_NAME)));
        return prefix.append(name).append(suffix);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
