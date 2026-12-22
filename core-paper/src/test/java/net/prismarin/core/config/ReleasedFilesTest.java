package net.prismarin.core.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.prismarin.core.CoreModules;
import net.prismarin.core.compat.CompatibilitySettings;
import net.prismarin.core.cosmetics.CosmeticSettings;
import net.prismarin.core.essentials.EssentialsSettings;
import net.prismarin.core.joinme.BackendJoinMeSettings;
import net.prismarin.core.nick.NickSettings;
import net.prismarin.core.reward.DailyRewardSettings;
import net.prismarin.core.staff.StaffModeSettings;
import net.prismarin.core.stats.StatsSettings;
import net.prismarin.shared.chatfilter.ChatFilterSettings;
import net.prismarin.shared.config.ConfigLoader;
import net.prismarin.shared.config.PlatformSettings;
import net.prismarin.shared.config.ReleasedFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ReleasedFilesTest {

    private static final Map<String, Consumer<Path>> LOADERS = Map.of(
            "config.yml", ReleasedFilesTest::loadConfig,
            "chat-filter.yml", file -> ChatFilterSettings.load(file, false),
            "cosmetics.yml", file -> CosmeticSettings.load(file, List.of("coins", "gems"), true),
            "daily-rewards.yml", DailyRewardSettings::load,
            "joinme.yml", BackendJoinMeSettings::load,
            "nick.yml", NickSettings::load,
            "stats.yml", StatsSettings::load);

    private static final Map<String, String> REMOVED_KEYS = Map.of("config.yml", "auto-detect");

    @TempDir
    Path folder;

    static Set<String> files() {
        return LOADERS.keySet();
    }

    @Test
    void yamlFilesAreSavedOnlyThroughYamlFiles() throws IOException {
        ReleasedFile.assertOnlyYamlFilesSaves();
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
            config.yml; mapping; without case.
            nick.yml; weight; Tab list sort weight. -1: the weight of the group, else 0.
            """)
    void commentsOfOlderReleasesLeave(String name, String key, String comment) throws IOException {
        ReleasedFile.assertRetired(folder.resolve(name), LOADERS.get(name), key, comment);
    }

    private static void loadConfig(Path file) {
        ConfigLoader.load(file, CoreModules.ALL);
        CompatibilitySettings.load(file, plugin -> false);
        MenuSettings.load(file);
        GameStateSettings.load(file);
        VanishSettings.load(file);
        RankDisplaySettings.load(file);
        PlatformSettings.load(file);
        StaffModeSettings.load(file);
        EssentialsSettings.load(file);
        CoreConfigComments.apply(file);
    }
}
