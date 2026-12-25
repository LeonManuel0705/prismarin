// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.core.cosmetics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.prismarin.api.cosmetics.Cosmetic;
import net.prismarin.api.cosmetics.CosmeticHat;
import net.prismarin.api.cosmetics.CosmeticParticles;
import net.prismarin.api.cosmetics.CosmeticPrice;
import net.prismarin.api.cosmetics.CosmeticRarity;
import net.prismarin.api.cosmetics.CosmeticSlot;
import net.prismarin.shared.cosmetics.CosmeticCategory;
import net.prismarin.shared.cosmetics.CosmeticShapes;
import net.prismarin.shared.cosmetics.HatSafety;
import net.prismarin.shared.cosmetics.HatTextures;
import net.prismarin.shared.text.LegacyColors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class CosmeticSettingsTest {

    private static final List<String> CURRENCIES = List.of("coins", "gems");
    private static final int FIRST_CATALOGUE = 25;
    private static final int SECOND_CATALOGUE = 56;
    private static final int TAGS = 19;

    @TempDir
    Path directory;

    private CosmeticSettings load(String yaml) throws IOException {
        Path file = directory.resolve(CosmeticSettings.FILE_NAME);
        Files.writeString(file, yaml, StandardCharsets.UTF_8);
        return CosmeticSettings.load(file, CURRENCIES, true);
    }

    private static Cosmetic find(CosmeticSettings settings, String id) {
        return settings.cosmetics().stream().filter(cosmetic -> cosmetic.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void theDefaultCatalogueCoversEveryCategory() throws IOException {
        Path file = directory.resolve(CosmeticSettings.FILE_NAME);

        CosmeticSettings settings = CosmeticSettings.load(file, CURRENCIES, true);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(FIRST_CATALOGUE + SECOND_CATALOGUE + TAGS, settings.cosmetics().size());
        assertEquals(CosmeticSettings.Triggers.DEFAULT, settings.triggers());
        assertEquals(CosmeticSettings.Tags.DEFAULT, settings.tags());
        assertEquals(List.of("lobby"), settings.activeGroups());
        assertFalse(settings.profileEntry());
        assertTrue(settings.equipAfterPurchase());
        assertEquals(5, settings.previewSeconds());
        assertEquals(CosmeticSettings.Performance.DEFAULT, settings.performance());
        assertEquals(List.of("common", "uncommon", "rare", "epic", "legendary"),
                settings.rarities().stream().map(CosmeticRarity::id).toList());
        assertEquals(CosmeticSlot.BUILT_IN, settings.categories().stream().map(CosmeticCategory::slot).toList());
        Map<CosmeticSlot, Long> perSlot = settings.cosmetics().stream()
                .collect(Collectors.groupingBy(Cosmetic::slot, Collectors.counting()));
        assertEquals(Set.copyOf(CosmeticSlot.BUILT_IN), perSlot.keySet());
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.contains("# Cosmetics: particle trails and auras"));
        assertTrue(written.contains("# One category per slot"));
        assertTrue(written.contains("# Tags are titles next to the name"));
        assertTrue(written.contains("catalogue-version: " + CosmeticSettings.CATALOGUE_VERSION));
        assertEquals(settings, CosmeticSettings.load(file, CURRENCIES, true));
        assertEquals(written, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void theDefaultsSellForCoinsAndGemsAndKeepSomeForRanks() {
        CosmeticSettings settings = CosmeticSettings.defaults();

        List<Cosmetic> permissionOnly = settings.cosmetics().stream().filter(Cosmetic::permissionOnly).toList();
        assertEquals(7, permissionOnly.size());
        assertTrue(permissionOnly.stream()
                .allMatch(cosmetic -> cosmetic.permission().startsWith("prismarin.cosmetics.")));
        Set<String> currencies = settings.cosmetics().stream().flatMap(cosmetic -> cosmetic.priceTag().stream())
                .map(CosmeticPrice::currency).collect(Collectors.toSet());
        assertEquals(Set.of("coins", "gems"), currencies);
        assertTrue(settings.cosmetics().stream().filter(cosmetic -> cosmetic.priceTag().map(CosmeticPrice::currency)
                .filter("gems"::equals).isPresent()).count() >= 5);
        for (Cosmetic cosmetic : settings.cosmetics()) {
            assertTrue(cosmetic.name().templates().containsKey("en"), cosmetic.id());
            assertTrue(cosmetic.name().templates().containsKey("de"), cosmetic.id());
            assertTrue(cosmetic.about().isPresent(), cosmetic.id());
            cosmetic.particles().ifPresent(look -> assertTrue(CosmeticShapes.BUILT_IN.contains(look.shape()),
                    cosmetic.id()));
            cosmetic.hat().filter(CosmeticHat::head).ifPresent(hat -> assertTrue(HatTextures.hash(hat.texture())
                    .isPresent(), cosmetic.id()));
        }
        CosmeticParticles wings = find(settings, "angel-wings").particles().orElseThrow();
        assertEquals(CosmeticShapes.WINGS, wings.shape());
        assertEquals(List.of(0xFDE68A, 0xFFFFFF), wings.colors());
        assertEquals("ui.toast.challenge_complete", find(settings, "golden-pillar").particles().orElseThrow()
                .sound());
        assertEquals(CosmeticHat.item("glass"), find(settings, "astronaut").look());
    }

    @Test
    void ownCosmeticsAndCategoriesAreRead() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                active-groups: [lobby, hub-2]
                preview-seconds: 99
                sub-commands:
                  hide: false
                lobby:
                  profile-entry: true
                performance:
                  interval-ticks: 0
                  max-particles: 400
                rarities:
                  basic:
                    name: Basic
                    color: "#123456"
                categories:
                  trail:
                    groups: ["*"]
                  hat:
                    enabled: false
                  pet:
                    icon: bone
                    order: 9
                cosmetics:
                  comet:
                    category: trail
                    rarity: basic
                    price: 70
                    currency: GEMS
                    effect:
                      particle: minecraft:END_ROD
                      colors: ["#FF0000", "&#00FF00"]
                      count: 3
                  puppy:
                    category: pet
                    rarity: basic
                    name:
                      en: Puppy
                      de: Welpe
                    effect:
                      particle: heart
                  cap:
                    category: hat
                    rarity: basic
                    item: leather_helmet
                    permission: shop.cap
                """);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(List.of("lobby", "hub-2"), settings.activeGroups());
        assertEquals(30, settings.previewSeconds());
        assertFalse(settings.hideCommand());
        assertTrue(settings.profileEntry());
        assertEquals(new CosmeticSettings.Performance(1, 400, CosmeticSettings.DEFAULT_VIEW_DISTANCE,
                CosmeticSettings.DEFAULT_MAX_EFFECTS, CosmeticSettings.DEFAULT_MAX_EFFECT_ENTITIES),
                settings.performance());
        assertEquals(3, settings.cosmetics().size());
        Cosmetic comet = find(settings, "comet");
        assertEquals(CosmeticPrice.of("gems", 70), comet.price());
        assertEquals("basic", comet.rarity());
        CosmeticParticles look = comet.particles().orElseThrow();
        assertEquals("end_rod", look.particle());
        assertEquals(CosmeticShapes.POINT, look.shape());
        assertEquals(List.of(0xFF0000, 0x00FF00), look.colors());
        assertEquals(3, look.count());
        assertEquals(CosmeticShapes.POINT, find(settings, "puppy").particles().orElseThrow().shape());
        assertEquals("Welpe", find(settings, "puppy").name().template(Locale.GERMAN));
        assertTrue(find(settings, "cap").permissionOnly());
        Map<CosmeticSlot, CosmeticCategory> categories = settings.categories().stream()
                .collect(Collectors.toMap(CosmeticCategory::slot, category -> category));
        assertEquals(List.of(CosmeticCategory.EVERYWHERE), categories.get(CosmeticSlot.TRAIL).groups());
        assertFalse(categories.get(CosmeticSlot.HAT).enabled());
        assertEquals("bone", categories.get(CosmeticSlot.of("pet")).icon());
        assertEquals(9, categories.get(CosmeticSlot.of("pet")).order());
        assertEquals(List.of(CosmeticCategory.EVERYWHERE), categories.get(CosmeticSlot.KILL_EFFECT).groups());
        assertEquals(List.of(), categories.get(CosmeticSlot.AURA).groups());
    }

    @Test
    void mistakesAreReportedAndTheRestStillLoads() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                rarities:
                  common:
                    color: purple
                categories:
                  Bad_Slot:
                    enabled: true
                cosmetics:
                  Bad_Id:
                    category: trail
                  no-category:
                    effect:
                      particle: flame
                  odd-rarity:
                    category: trail
                    rarity: mythic
                    effect:
                      particle: flame
                  tokens:
                    category: trail
                    price: 10
                    currency: tokens
                    effect:
                      particle: flame
                  negative:
                    category: aura
                    price: -5
                    effect:
                      particle: dust
                      colors: ["#GGGGGG", "#FFFFFF"]
                  no-particle:
                    category: aura
                  no-item:
                    category: hat
                  bad-texture:
                    category: hat
                    texture: "not a head"
                  good:
                    category: hat
                    item: carved_pumpkin
                """);

        List<String> problems = settings.problems();
        assertEquals(Set.of("negative", "odd-rarity", "tokens", "good"),
                settings.cosmetics().stream().map(Cosmetic::id).collect(Collectors.toSet()));
        assertTrue(contains(problems, "rarities.common.color"));
        assertTrue(contains(problems, "categories.Bad_Slot"));
        assertTrue(contains(problems, "cosmetics.Bad_Id"));
        assertTrue(contains(problems, "cosmetics.no-category.category"));
        assertTrue(contains(problems, "cosmetics.odd-rarity.rarity 'mythic'"));
        assertTrue(contains(problems, "cosmetics.tokens.currency 'tokens'"));
        assertTrue(contains(problems, "cosmetics.negative.price"));
        assertTrue(contains(problems, "cosmetics.negative.effect.colors: '#GGGGGG'"));
        assertTrue(contains(problems, "cosmetics.no-particle.effect.particle"));
        assertTrue(contains(problems, "cosmetics.no-item needs an item or a texture"));
        assertTrue(contains(problems, "cosmetics.bad-texture.texture"));
        assertEquals("common", find(settings, "odd-rarity").rarity());
        assertFalse(find(settings, "tokens").purchasable());
        assertEquals(List.of(0xFFFFFF), find(settings, "negative").particles().orElseThrow().colors());
    }

    @Test
    void withoutEconomyPricesAreKeptButNotChecked() throws IOException {
        Path file = directory.resolve(CosmeticSettings.FILE_NAME);
        Files.writeString(file, """
                catalogue-version: 3
                cosmetics:
                  tokens:
                    category: trail
                    price: 10
                    currency: tokens
                    effect:
                      particle: flame
                """, StandardCharsets.UTF_8);

        CosmeticSettings settings = CosmeticSettings.load(file, List.of(), false);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(CosmeticPrice.of("tokens", 10), find(settings, "tokens").price());
    }

    @Test
    void aBrokenFileFallsBackToTheDefaults() throws IOException {
        CosmeticSettings settings = load("cosmetics: [unclosed");

        assertEquals(1, settings.problems().size());
        assertEquals(CosmeticSettings.defaults().cosmetics(), settings.cosmetics());
    }

    @Test
    void anOlderFileGetsTheNewDefaultsOnceWithoutLosingChanges() throws IOException {
        Path file = directory.resolve(CosmeticSettings.FILE_NAME);
        Files.writeString(file, """
                cosmetics:
                  heart-burst:
                    category: kill-effect
                    rarity: legendary
                    price: 9
                    currency: gems
                    effect:
                      particle: heart
                  flame-arrows:
                    category: projectile-trail
                    name: Mine
                    effect:
                      particle: end_rod
                  own-hat:
                    category: hat
                    item: cake
                """, StandardCharsets.UTF_8);

        CosmeticSettings first = CosmeticSettings.load(file, CURRENCIES, true);

        assertTrue(first.problems().isEmpty(), first.problems().toString());
        Set<String> ids = first.cosmetics().stream().map(Cosmetic::id).collect(Collectors.toSet());
        assertTrue(ids.containsAll(Set.of("squid-launch", "fireworks-show", "dragon-head", "rain-cloud",
                "comet-arrows", "own-hat", "heart-burst", "gg-tag", "legend-tag")));
        assertFalse(ids.contains("flame-trail"));
        assertFalse(ids.contains("golden-pillar"));
        assertEquals(3 + SECOND_CATALOGUE - 1 + TAGS, first.cosmetics().size());
        assertEquals(CosmeticPrice.of("gems", 9), find(first, "heart-burst").price());
        assertEquals("legendary", find(first, "heart-burst").rarity());
        assertEquals("end_rod", find(first, "flame-arrows").particles().orElseThrow().particle());
        assertEquals("Mine", find(first, "flame-arrows").name().template(null));
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.contains("catalogue-version: " + CosmeticSettings.CATALOGUE_VERSION));
        assertTrue(written.contains("triggers:"));

        ConfigurationNode root = YamlConfigurationLoader.builder().path(file).build().load();
        root.node("cosmetics").removeChild("squid-launch");
        root.node("cosmetics").removeChild("dragon-head");
        YamlConfigurationLoader.builder().path(file).nodeStyle(NodeStyle.BLOCK).indent(2).build().save(root);

        CosmeticSettings second = CosmeticSettings.load(file, CURRENCIES, true);

        Set<String> again = second.cosmetics().stream().map(Cosmetic::id).collect(Collectors.toSet());
        assertFalse(again.contains("squid-launch"));
        assertFalse(again.contains("dragon-head"));
        assertEquals(first.cosmetics().size() - 2, second.cosmetics().size());
        String settled = Files.readString(file, StandardCharsets.UTF_8);
        CosmeticSettings.load(file, CURRENCIES, true);
        assertEquals(settled, Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void aNewerCatalogueVersionIsLeftAlone() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 7
                cosmetics:
                  only-one:
                    category: trail
                    effect:
                      particle: flame
                """);

        assertEquals(List.of("only-one"), settings.cosmetics().stream().map(Cosmetic::id).toList());
    }

    @Test
    void triggersAndEffectFieldsAreRead() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                performance:
                  max-effects: 0
                  max-effect-entities: 50
                triggers:
                  projectile-trail:
                    auto: false
                    projectiles: [ARROW, "minecraft:fishing_bobber"]
                    interval-ticks: 99
                    max-ticks: 5
                    max-tracked: 12
                  kill-effect:
                    auto: false
                    mob-kills: true
                cosmetics:
                  boom:
                    category: kill-effect
                    effect:
                      particle: block
                      kind: Squid
                      duration: 999
                      variant: minecraft:Redstone_Block
                """);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        CosmeticSettings.Triggers triggers = settings.triggers();
        assertFalse(triggers.projectileAuto());
        assertEquals(List.of("arrow", "fishing_bobber"), triggers.projectiles());
        assertTrue(triggers.tracks("fishing_bobber"));
        assertFalse(triggers.tracks("snowball"));
        assertEquals(10, triggers.trailInterval());
        assertEquals(20, triggers.trailTicks());
        assertEquals(12, triggers.trailTracked());
        assertFalse(triggers.killAuto());
        assertTrue(triggers.mobKills());
        assertFalse(triggers.auto(CosmeticSlot.KILL_EFFECT));
        assertFalse(triggers.auto(CosmeticSlot.WIN_EFFECT));
        assertEquals(1, settings.performance().maxEffects());
        assertEquals(50, settings.performance().maxEffectEntities());
        CosmeticParticles look = find(settings, "boom").particles().orElseThrow();
        assertEquals("squid", look.kind());
        assertEquals(CosmeticParticles.MAX_DURATION, look.duration());
        assertEquals("redstone_block", look.variant());
        assertEquals(CosmeticShapes.BURST, look.shape());
        assertTrue(CosmeticSettings.Triggers.DEFAULT.tracks("arrow"));
        assertFalse(CosmeticSettings.Triggers.DEFAULT.tracks("fishing_bobber"));
        assertTrue(CosmeticSettings.Triggers.DEFAULT.auto(CosmeticSlot.PROJECTILE_TRAIL));
    }

    @Test
    void hatsThatWouldChangeTheGameAreRefusedOrReplaced() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                cosmetics:
                  turtle:
                    category: hat
                    item: turtle_helmet
                  pumpkin:
                    category: hat
                    item: carved_pumpkin
                  zombie:
                    category: hat
                    item: zombie_head
                  crown:
                    category: hat
                    item: golden_helmet
                """);

        Set<String> ids = settings.cosmetics().stream().map(Cosmetic::id).collect(Collectors.toSet());
        assertEquals(Set.of("pumpkin", "zombie", "crown"), ids);
        assertEquals(CosmeticHat.item("jack_o_lantern"), find(settings, "pumpkin").look());
        assertEquals(CosmeticHat.item("golden_helmet"), find(settings, "crown").look());
        assertTrue(contains(settings.problems(), "cosmetics.turtle.item: turtle_helmet gives water breathing"));
        assertTrue(contains(settings.problems(), "cosmetics.pumpkin.item: carved_pumpkin blurs"));
        assertTrue(contains(settings.problems(), "cosmetics.zombie.item: zombie_head makes zombies"));
        assertEquals(3, settings.problems().size());
    }

    @Test
    void theNewDefaultsAreVariedAndSafe() {
        CosmeticSettings settings = CosmeticSettings.defaults();
        Map<CosmeticSlot, List<Cosmetic>> bySlot = settings.cosmetics().stream()
                .collect(Collectors.groupingBy(Cosmetic::slot));

        assertEquals(15, bySlot.get(CosmeticSlot.PROJECTILE_TRAIL).size());
        assertEquals(16, bySlot.get(CosmeticSlot.KILL_EFFECT).size());
        assertEquals(10, bySlot.get(CosmeticSlot.WIN_EFFECT).size());
        assertEquals(20, bySlot.get(CosmeticSlot.HAT).size());
        assertEquals(13, bySlot.get(CosmeticSlot.AURA).size());
        for (CosmeticSlot slot : List.of(CosmeticSlot.PROJECTILE_TRAIL, CosmeticSlot.KILL_EFFECT,
                CosmeticSlot.WIN_EFFECT, CosmeticSlot.HAT, CosmeticSlot.AURA)) {
            Set<String> rarities = bySlot.get(slot).stream().map(Cosmetic::rarity).collect(Collectors.toSet());
            assertTrue(rarities.size() >= 4, slot + " " + rarities);
        }
        Set<String> kinds = settings.cosmetics().stream().flatMap(cosmetic -> cosmetic.particles().stream())
                .map(CosmeticParticles::kind).collect(Collectors.toSet());
        assertEquals(Set.of("particles", "lightning", "lightning-storm", "squid", "fountain", "tombstone",
                "firework", "fireworks", "totem", "sheep"), kinds);
        for (Cosmetic cosmetic : settings.cosmetics()) {
            cosmetic.hat().ifPresent(hat -> assertTrue(HatSafety.check(hat.material()).reason().isEmpty(),
                    cosmetic.id()));
            cosmetic.particles().filter(look -> !look.kind().equals("particles"))
                    .ifPresent(look -> assertTrue(cosmetic.slot().effect(), cosmetic.id()));
            assertTrue(cosmetic.icon().isEmpty() || cosmetic.icon().matches("[a-z0-9_]+"), cosmetic.id());
            assertFalse(cosmetic.about().orElseThrow().templates().get("de").contains("\u2014"), cosmetic.id());
        }
        assertTrue(bySlot.get(CosmeticSlot.HAT).stream().anyMatch(Cosmetic::permissionOnly));
        assertTrue(bySlot.get(CosmeticSlot.HAT).stream().filter(cosmetic -> !cosmetic.purchasable()
                && !cosmetic.permissionOnly()).count() >= 2);
    }

    @Test
    void tagsAreReadWithTheirTextsLanguagesAndPosition() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                tags:
                  position: Before_Rank
                  chat: false
                cosmetics:
                  pro:
                    category: tag
                    price: 900
                    text: "&8[&#2DD4BFPro&8]"
                  explorer:
                    category: TAG
                    rarity: rare
                    name:
                      en: Explorer
                      de: Entdecker
                    text:
                      en: "<dark_gray>[</dark_gray><color:#22D3EE>Explorer</color><dark_gray>]</dark_gray>"
                      de: "<dark_gray>[</dark_gray><color:#22D3EE>Entdecker</color><dark_gray>]</dark_gray>"
                    effect:
                      particle: flame
                  staff:
                    category: tag
                    permission: shop.staff
                    text: "◆ Staff"
                """);

        assertTrue(settings.problems().isEmpty(), settings.problems().toString());
        assertEquals(new CosmeticSettings.Tags(TagPosition.BEFORE_RANK, false, true), settings.tags());
        Cosmetic pro = find(settings, "pro");
        assertEquals(CosmeticSlot.TAG, pro.slot());
        assertEquals("&8[&#2DD4BFPro&8]", pro.tag().orElseThrow().text().template(Locale.GERMAN));
        assertEquals(CosmeticPrice.of("coins", 900), pro.price());
        Cosmetic explorer = find(settings, "explorer");
        assertEquals(CosmeticSlot.TAG, explorer.slot());
        assertTrue(explorer.particles().isEmpty());
        assertEquals("[Entdecker]", plain(explorer.tag().orElseThrow().text().template(Locale.GERMAN)));
        assertEquals("[Explorer]", plain(explorer.tag().orElseThrow().text().template(Locale.ENGLISH)));
        assertEquals("[Explorer]", plain(explorer.tag().orElseThrow().text().template(Locale.ITALIAN)));
        assertTrue(find(settings, "staff").permissionOnly());
        assertTrue(settings.categories().stream().anyMatch(category -> category.slot().equals(CosmeticSlot.TAG)
                && category.enabled() && category.groups().equals(List.of(CosmeticCategory.EVERYWHERE))));
    }

    @Test
    void brokenTagsAreReportedAndSkipped() throws IOException {
        CosmeticSettings settings = load("""
                catalogue-version: 3
                tags:
                  position: behind
                cosmetics:
                  no-text:
                    category: tag
                    item: name_tag
                  blank:
                    category: tag
                    text: "   "
                  only-colours:
                    category: tag
                    text: "&8&l<red></red>"
                  bad-language:
                    category: tag
                    text:
                      Deutsch: "[Profi]"
                  empty-german:
                    category: tag
                    text:
                      en: "[Pro]"
                      de: "<gold></gold>"
                  two-lines:
                    category: tag
                    text: "[One]<newline>[Two]"
                  good:
                    category: tag
                    text: "[Good]"
                """);

        List<String> problems = settings.problems();
        assertEquals(List.of("good"), settings.cosmetics().stream().map(Cosmetic::id).toList());
        assertEquals(TagPosition.AFTER_NAME, settings.tags().position());
        assertTrue(contains(problems, "tags.position 'behind' is no position"), problems.toString());
        assertTrue(contains(problems, "cosmetics.no-text.text is missing"), problems.toString());
        assertTrue(contains(problems, "cosmetics.blank.text is missing"), problems.toString());
        assertTrue(contains(problems, "cosmetics.only-colours.text has colours but no visible text"),
                problems.toString());
        assertTrue(contains(problems, "cosmetics.bad-language.text: 'Deutsch' is no language tag"),
                problems.toString());
        assertTrue(contains(problems, "cosmetics.empty-german.text.de has colours but no visible text"),
                problems.toString());
        assertTrue(contains(problems, "cosmetics.two-lines.text: a tag stays on one line"), problems.toString());
        assertEquals(7, problems.size(), problems.toString());
    }

    @Test
    void aVersionTwoFileGetsTheTagsOnceAndNeverTwice() throws IOException {
        Path file = directory.resolve(CosmeticSettings.FILE_NAME);
        Files.writeString(file, """
                catalogue-version: 2
                categories:
                  tag:
                    enabled: false
                cosmetics:
                  gg-tag:
                    category: trail
                    effect:
                      particle: heart
                  flame-trail:
                    category: trail
                    price: 1
                    effect:
                      particle: flame
                """, StandardCharsets.UTF_8);

        CosmeticSettings first = CosmeticSettings.load(file, CURRENCIES, true);

        assertTrue(first.problems().isEmpty(), first.problems().toString());
        Set<String> tags = first.cosmetics().stream().filter(cosmetic -> cosmetic.slot().equals(CosmeticSlot.TAG))
                .map(Cosmetic::id).collect(Collectors.toSet());
        assertEquals(TAGS - 1, tags.size());
        assertFalse(tags.contains("gg-tag"));
        assertTrue(tags.containsAll(Set.of("explorer-tag", "legend-tag", "vip-tag", "team-tag")));
        assertEquals(2 + TAGS - 1, first.cosmetics().size());
        assertEquals(CosmeticSlot.TRAIL, find(first, "gg-tag").slot());
        assertEquals(CosmeticPrice.of("coins", 1), find(first, "flame-trail").price());
        assertFalse(first.categories().stream().filter(category -> category.slot().equals(CosmeticSlot.TAG))
                .findFirst().orElseThrow().enabled());
        assertEquals(CosmeticSettings.Tags.DEFAULT, first.tags());
        String written = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(written.contains("catalogue-version: 3"));
        assertTrue(written.contains("position: after-name"));

        ConfigurationNode root = YamlConfigurationLoader.builder().path(file).build().load();
        root.node("cosmetics").removeChild("legend-tag");
        root.node("cosmetics").removeChild("vip-tag");
        YamlConfigurationLoader.builder().path(file).nodeStyle(NodeStyle.BLOCK).indent(2).build().save(root);

        CosmeticSettings second = CosmeticSettings.load(file, CURRENCIES, true);

        Set<String> again = second.cosmetics().stream().map(Cosmetic::id).collect(Collectors.toSet());
        assertFalse(again.contains("legend-tag"));
        assertFalse(again.contains("vip-tag"));
        assertEquals(first.cosmetics().size() - 2, second.cosmetics().size());
        String settled = Files.readString(file, StandardCharsets.UTF_8);
        CosmeticSettings.load(file, CURRENCIES, true);
        assertEquals(settled, Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(1, settled.split("# Tags are titles next to the name", -1).length - 1);
        assertEquals(1, settled.split("catalogue-version:", -1).length - 1);
    }

    @Test
    void theDefaultTagsAreShortVariedAndInTheBrandColours() {
        CosmeticSettings settings = CosmeticSettings.defaults();
        List<Cosmetic> tags = settings.cosmetics().stream()
                .filter(cosmetic -> cosmetic.slot().equals(CosmeticSlot.TAG)).toList();

        assertEquals(TAGS, tags.size());
        assertEquals(Set.of("common", "uncommon", "rare", "epic", "legendary"),
                tags.stream().map(Cosmetic::rarity).collect(Collectors.toSet()));
        assertEquals(Set.of("prismarin.cosmetics.vip", "prismarin.cosmetics.team", "prismarin.cosmetics.creator"),
                tags.stream().filter(Cosmetic::permissionOnly).map(Cosmetic::permission)
                        .collect(Collectors.toSet()));
        assertEquals(15, tags.stream().filter(Cosmetic::purchasable).count());
        assertTrue(tags.stream().filter(Cosmetic::purchasable)
                .allMatch(cosmetic -> cosmetic.price().currency().equals(CosmeticSettings.DEFAULT_CURRENCY)));
        assertTrue(tags.stream().anyMatch(cosmetic -> !cosmetic.purchasable() && !cosmetic.permissionOnly()));
        Set<String> shown = new HashSet<>();
        for (Cosmetic tag : tags) {
            assertTrue(tag.id().endsWith("-tag"), tag.id());
            assertFalse(tag.icon().isEmpty(), tag.id());
            for (String template : tag.tag().orElseThrow().text().templates().values()) {
                String text = plain(template);
                assertTrue(text.startsWith("[") && text.endsWith("]"), tag.id() + " " + text);
                assertTrue(text.length() <= 18, tag.id() + " " + text);
                assertTrue(text.codePoints().allMatch(point -> point < 0x2000 || point == 0x25C6 || point == 0x25CF),
                        tag.id() + " " + text);
                assertTrue(template.contains("<dark_gray>[</dark_gray>"), tag.id());
                assertTrue(List.of("<gray>", "#2DD4BF", "#22D3EE", "#FBBF24").stream().anyMatch(template::contains),
                        tag.id());
                shown.add(text);
            }
        }
        assertTrue(shown.size() >= TAGS, shown.toString());
        assertEquals("[Entdecker]", plain(find(settings, "explorer-tag").tag().orElseThrow().text()
                .template(Locale.GERMAN)));
        assertEquals("[Explorer]", plain(find(settings, "explorer-tag").tag().orElseThrow().text()
                .template(Locale.ENGLISH)));
        assertEquals("[◆ Legende ◆]", plain(find(settings, "legend-tag").tag().orElseThrow().text()
                .template(Locale.GERMAN)));
        assertTrue(find(settings, "vip-tag").tag().orElseThrow().text().template(null).contains("#FBBF24"));
        assertEquals(10_000L, find(settings, "legend-tag").price().amount());
    }

    private static String plain(String template) {
        return PlainTextComponentSerializer.plainText().serialize(MiniMessage.miniMessage().deserialize(
                LegacyColors.toMiniMessage(template)));
    }

    private static boolean contains(List<String> problems, String start) {
        return problems.stream().anyMatch(problem -> problem.startsWith(start));
    }
}
