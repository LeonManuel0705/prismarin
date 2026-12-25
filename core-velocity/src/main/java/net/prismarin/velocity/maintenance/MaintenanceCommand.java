// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.api.server.NetworkServer;
import net.prismarin.api.server.ServerDirectory;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.compat.CommandRoutes;
import net.prismarin.velocity.maintenance.MaintenancePlan.Result;
import org.slf4j.Logger;

final class MaintenanceCommand implements SimpleCommand {

    static final String PERMISSION = "prismarin.admin.maintenance";
    static final long CONFIRM_MILLIS = 60_000L;

    private record Question(String token, List<String> words, long expiresAt) {
    }

    private final ProxyMaintenance maintenance;
    private final MaintenanceTexts texts;
    private final MaintenanceReplies replies;
    private final Supplier<MaintenanceSettings> settings;
    private final ServerDirectory directory;
    private final ProxyServer proxy;
    private final CommandRoutes routes;
    private final Clock clock;
    private final Logger logger;
    private final Map<UUID, Question> questions = new ConcurrentHashMap<>();

    MaintenanceCommand(ProxyMaintenance maintenance, MaintenanceTexts texts, MaintenanceReplies replies,
                       Supplier<MaintenanceSettings> settings, ServerDirectory directory, ProxyServer proxy,
                       CommandRoutes routes, Clock clock, Logger logger) {
        this.maintenance = maintenance;
        this.texts = texts;
        this.replies = replies;
        this.settings = settings;
        this.directory = directory;
        this.proxy = proxy;
        this.routes = routes;
        this.clock = clock;
        this.logger = logger;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        if (!source.hasPermission(PERMISSION)) {
            texts.send(source, "general.no-permission");
            return;
        }
        run(source, invocation.arguments(), false);
    }

    private void run(CommandSource source, String[] words, boolean confirmed) {
        String name = AdminContext.actor(source);
        MaintenanceActor actor = MaintenanceActor.of(source);
        switch (arguments().parse(words, clock.millis())) {
            case MaintenanceRequest.Open open -> open(source, open, words, confirmed);
            case MaintenanceRequest.Extend extend -> answer(source,
                    maintenance.extend(extend.target(), extend.by(), actor),
                    result -> replies.extended(source, extend.target(), result));
            case MaintenanceRequest.Off off -> answer(source, maintenance.off(off.target(), actor),
                    result -> replies.ended(source, off.target(), result));
            case MaintenanceRequest.Cancel cancel -> answer(source, maintenance.cancel(cancel.target(), actor),
                    result -> replies.cancelled(source, cancel.target(), result));
            case MaintenanceRequest.Grant grant -> answer(source,
                    maintenance.grant(grant.player(), account(grant.player()), grant.target(), name),
                    result -> replies.granted(source, grant, result));
            case MaintenanceRequest.Revoke revoke -> answer(source,
                    maintenance.revoke(revoke.player(), account(revoke.player()), revoke.target(), name),
                    result -> replies.revoked(source, revoke, result));
            case MaintenanceRequest.Confirm confirm -> confirm(source, confirm.token());
            case MaintenanceRequest.Status status -> replies.status(source, maintenance.book());
            case MaintenanceRequest.Listing listing -> replies.access(source, maintenance.book());
            case MaintenanceRequest.Help help -> texts.send(source, "maintenance.help");
            case MaintenanceRequest.Problem problem -> replies.problem(source, problem);
        }
    }

    private Optional<UUID> account(String name) {
        return proxy.getPlayer(name).map(Player::getUniqueId);
    }

    private void open(CommandSource source, MaintenanceRequest.Open open, String[] words, boolean confirmed) {
        MaintenanceTarget target = open.order().target();
        MaintenanceBook book = maintenance.book();
        boolean free = book.entry(target).isEmpty() && book.closing(target).isEmpty();
        if (source instanceof Player player && free && !open.timed() && !open.confirmed() && !confirmed) {
            ask(player, open.order(), words);
            return;
        }
        answer(source, maintenance.open(open.order(), MaintenanceActor.of(source)),
                result -> replies.opened(source, target, result));
    }

    private void ask(Player player, MaintenanceOrder order, String[] words) {
        long now = clock.millis();
        questions.values().removeIf(question -> question.expiresAt() <= now);
        String token = UUID.randomUUID().toString().substring(0, 8);
        questions.put(player.getUniqueId(), new Question(token, List.of(words), now + CONFIRM_MILLIS));
        Component confirm = routes.click(texts.render(player, "maintenance.ask-confirm"), player,
                "/maintenance confirm " + token);
        Component timer = routes.suggest(texts.render(player, "maintenance.ask-timer"), player,
                MaintenanceArguments.timerCommand(words));
        texts.send(player, "maintenance.ask", texts.target(player, order.target()),
                Placeholder.unparsed("seconds", String.valueOf(settings.get().graceSeconds())),
                Placeholder.component("confirm", confirm), Placeholder.component("timer", timer));
        replies.ownAccess(player, MaintenancePlan.entry(order, player.getUsername(), now));
    }

    private void confirm(CommandSource source, String token) {
        Question question = source instanceof Player player ? questions.get(player.getUniqueId()) : null;
        if (question == null || question.expiresAt() <= clock.millis()
                || !token.isEmpty() && !token.equalsIgnoreCase(question.token())) {
            texts.send(source, "maintenance.ask-expired");
            return;
        }
        if (questions.remove(((Player) source).getUniqueId(), question)) {
            run(source, question.words().toArray(String[]::new), true);
        }
    }

    private void answer(CommandSource source, CompletableFuture<Result> change, Consumer<Result> reply) {
        change.thenAccept(reply).exceptionally(error -> {
            logger.warn("A maintenance command of {} failed", AdminContext.actor(source), error);
            texts.send(source, "maintenance.failed");
            return null;
        });
    }

    private MaintenanceArguments arguments() {
        MaintenanceBook book = maintenance.book();
        List<String> servers = new ArrayList<>(proxy.getAllServers().stream()
                .map(RegisteredServer::getServerInfo).map(ServerInfo::getName).toList());
        List<String> groups = new ArrayList<>();
        for (NetworkServer server : directory.servers()) {
            servers.add(server.name());
            groups.add(server.group());
        }
        List<MaintenanceTarget> known = new ArrayList<>(book.entries().keySet());
        known.addAll(book.blocks().keySet());
        for (MaintenanceTarget target : known) {
            if (!target.isNetwork()) {
                (target.isServer() ? servers : groups).add(target.name());
            }
        }
        return new MaintenanceArguments(settings.get(), MaintenanceNames.of(servers, groups,
                book.access().stream().map(MaintenanceGrant::name).toList()), maintenance.scope());
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        return invocation.source().hasPermission(PERMISSION) ? arguments().suggest(invocation.arguments())
                : List.of();
    }
}
