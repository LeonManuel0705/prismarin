// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.proxy.ProxyServer;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.brand.Branding;
import net.prismarin.api.locale.LocaleService;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.shared.config.CoreConfig;
import net.prismarin.shared.locale.BrandingTags;
import net.prismarin.shared.locale.YamlLocaleService;
import net.prismarin.shared.server.YamlServerDirectory;
import net.prismarin.shared.storage.DocumentStore;
import net.prismarin.velocity.config.ProxyConfigCodec;
import net.prismarin.velocity.config.ProxyConfigStore;
import net.prismarin.velocity.locale.PlayerLocaleRegistry;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.maintenance.MaintenanceCodec.Document;
import net.prismarin.velocity.server.LobbyBalancer;
import net.prismarin.velocity.server.ProxyServerDirectory;
import org.slf4j.Logger;

public final class MaintenanceStandIn {

    private MaintenanceStandIn() {
        throw new AssertionError();
    }

    public static void guard(Object plugin, ProxyServer proxy, CoreConfig config, DocumentStore documents,
                             Path dataDirectory, Logger logger) {
        guard(plugin, proxy, config, documents, dataDirectory, Clock.systemUTC(), logger);
    }

    static void guard(Object plugin, ProxyServer proxy, CoreConfig config, DocumentStore documents,
                      Path dataDirectory, Clock clock, Logger logger) {
        MaintenanceBackup backup = new MaintenanceBackup(dataDirectory, logger);
        MaintenanceScope scope = config == null ? backup.scope() : MaintenanceScope.of(config);
        Path proxyFile = dataDirectory.resolve("proxy.yml");
        Optional<Document> stored = documents == null ? Optional.empty() : readable(() -> Optional.of(
                MaintenanceCodec.read(documents.find(MaintenanceStore.COLLECTION, MaintenanceStore.DOCUMENT)
                        .orElse(null))), Optional::empty);
        MaintenanceBook saved = stored.or(backup::read).map(Document::book).orElse(MaintenanceBook.EMPTY);
        MaintenanceBook last = MaintenanceMigration.provisional(saved,
                () -> ProxyConfigCodec.legacySwitch(proxyFile), scope, clock);
        String wayOut = stored.isPresent() ? "Fix the error and restart the proxy, then /maintenance off ends it"
                : MaintenanceBackup.wayOut(last != saved);
        MaintenanceBook known = last.within(scope).withoutExpired(clock.millis());
        if (known.closing().isEmpty()) {
            return;
        }
        Optional<ServerDirectory> servers = readable(
                () -> Optional.of(new YamlServerDirectory(dataDirectory.resolve("servers.yml"))), Optional::empty);
        Predicate<MaintenanceTarget> possible = target -> servers.isPresent() || target.isNetwork()
                || target.isServer();
        MaintenanceBook enforced = known.only(possible);
        MaintenanceBook lost = known.only(possible.negate());
        if (!enforced.closing().isEmpty()) {
            ProxyConfigStore proxyConfig = readable(() -> new ProxyConfigStore(proxyFile),
                    () -> new ProxyConfigStore(proxyFile, ProxyConfigCodec.defaults()));
            register(plugin, proxy, config, () -> enforced.withoutExpired(clock.millis()),
                    servers.orElseGet(NoServers::new), proxyConfig, dataDirectory, clock);
        }
        String open = lost.closing().isEmpty() ? "" : " Open, because servers.yml cannot be read: "
                + MaintenanceStore.closed(lost) + ".";
        logger.error("PRISMARIN did not start. The last known maintenance is still enforced and keeps closed: {}.{}"
                + " {}. The cause is the error below", MaintenanceStore.closed(enforced), open, wayOut);
    }

    private static void register(Object plugin, ProxyServer proxy, CoreConfig config, Supplier<MaintenanceBook> book,
                                 ServerDirectory servers, ProxyConfigStore proxyConfig, Path dataDirectory,
                                 Clock clock) {
        ServerDirectory directory = new ProxyServerDirectory(proxy, servers, proxyConfig.config().lobbyServer());
        LobbyBalancer lobbies = new LobbyBalancer(proxy, directory, proxyConfig, false);
        MaintenanceAccess access = new MaintenanceAccess(book, directory);
        access.steer(lobbies);
        String language = config == null ? "en" : config.defaultLocale();
        Branding branding = config == null ? Branding.DEFAULT : config.branding();
        ProxyMessages messages = new ProxyMessages(readable(() -> new YamlLocaleService(dataDirectory, language,
                BrandingTags.formatter(branding)), PlainText::new), Locale.forLanguageTag(language),
                new PlayerLocaleRegistry());
        MaintenanceSettings settings = readable(
                () -> MaintenanceSettings.load(dataDirectory.resolve(MaintenanceSettings.FILE_NAME)),
                MaintenanceSettings::defaults);
        MaintenanceTexts texts = new MaintenanceTexts(messages, () -> settings, clock);
        proxy.getEventManager().register(plugin, new MaintenanceGuard(access, texts, lobbies, player -> { }));
    }

    private static <T> T readable(Supplier<? extends T> loaded, Supplier<? extends T> fallback) {
        try {
            return loaded.get();
        } catch (RuntimeException e) {
            return fallback.get();
        }
    }

    private static final class NoServers implements ServerDirectory {

        @Override
        public List<NetworkServer> servers() {
            return List.of();
        }

        @Override
        public Optional<NetworkServer> byName(String name) {
            return Optional.empty();
        }
    }

    private static final class PlainText implements LocaleService {

        @Override
        public Component render(String key, Locale locale, TagResolver... resolvers) {
            return Component.text((key.equals("maintenance.kick") ? "The network" : "This server")
                    + " is under maintenance. Please check back shortly.");
        }

        @Override
        public String raw(String key, Locale locale) {
            return MaintenanceTexts.DETAILS;
        }

        @Override
        public Component format(String text, TagResolver... resolvers) {
            return Component.text(text);
        }
    }
}
