// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.prismarin.shared.chatfilter.ChatFilterSettings;
import net.prismarin.shared.config.ConfigComments;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.PlatformSettings;
import net.prismarin.shared.config.ReleasedFile;
import net.prismarin.velocity.ProxyModules;
import net.prismarin.velocity.admin.AdminSettings;
import net.prismarin.velocity.admin.AltSettings;
import net.prismarin.velocity.admin.PunishmentSettings;
import net.prismarin.velocity.compat.CompatibilitySettings;
import net.prismarin.velocity.joinme.JoinMeSettings;
import net.prismarin.velocity.queue.QueueSettings;
import net.prismarin.velocity.social.SocialSettings;
import net.prismarin.velocity.vote.VoteSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ReleasedFilesTest {

    private static final Map<String, Consumer<Path>> LOADERS = Map.of(
            "config.yml", ReleasedFilesTest::loadConfig,
            "proxy.yml", ReleasedFilesTest::loadProxy,
            "admin.yml", AdminSettings::load,
            "alts.yml", AltSettings::load,
            "chat-filter.yml", file -> ChatFilterSettings.load(file, true),
            "joinme.yml", JoinMeSettings::load,
            "punishments.yml", PunishmentSettings::load,
            "queue.yml", QueueSettings::load,
            "social.yml", SocialSettings::load,
            "votes.yml", VoteSettings::load);

    private static final Map<String, String> REMOVED_KEYS = Map.of("proxy.yml", "enabled");

    @TempDir
    Path folder;

    static Set<String> files() {
        return LOADERS.keySet();
    }

    @Test
    void yamlFilesAreWrittenOnlyThroughYamlFiles() throws IOException {
        ReleasedFile.assertOnlyYamlFilesWrites();
    }

    @ParameterizedTest
    @MethodSource("files")
    void noOldCommentStaysInAFileOf112(String name) throws IOException {
        new ReleasedFile(folder, name, LOADERS.get(name)).assertNoOldCommentStays();
    }

    @ParameterizedTest
    @MethodSource("files")
    void theNotesOfTheOwnerStayInAFileOf112(String name) throws IOException {
        new ReleasedFile(folder, name, LOADERS.get(name))
                .assertNotesStay(REMOVED_KEYS.getOrDefault(name, "none"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', textBlock = """
            admin.yml; reasons; \
            fr: "Triche" to support another language. The first name is used when a language is missing.
            alts.yml; retention; Older entries are removed on start and once a day.
            punishments.yml; templates; \
            name: one name per language tag, the first one is used when a language is missing.
            punishments.yml; templates; permission: optional extra permission needed to use the template.
            social.yml; messages; PRISMARIN friends, parties and private messages on the proxy.
            social.yml; messages; \
            Switch whole parts off in config.yml under modules: friends, party and private-messages.
            social.yml; staff-spy; \
            true lets players with prismarin.msg.spy read private and party messages after /socialspy.
            """)
    void commentsOfOlderReleasesLeave(String name, String key, String comment) throws IOException {
        ReleasedFile.assertRetired(folder.resolve(name), LOADERS.get(name), key, comment);
    }

    private static void loadConfig(Path file) {
        ConfigLoader.load(file, ProxyModules.ALL);
        PlatformSettings.load(file);
        CompatibilitySettings.load(file, ProxyModules.ALL, plugin -> false, module -> true);
        ConfigComments.apply(file, Map.of("modules.votes", List.of(
                "Vote rewards through NuVotifier and /vote, see votes.yml. Backends hand the rewards out.")));
    }

    private static void loadProxy(Path file) {
        ProxyConfigCodec.load(file);
        ProxyConfigCodec.dropLegacySwitch(file);
    }
}
