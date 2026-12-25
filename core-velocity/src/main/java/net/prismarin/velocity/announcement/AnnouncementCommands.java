// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.announcement;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.admin.AuditService;
import net.prismarin.api.announcement.Announcement;
import net.prismarin.api.announcement.AnnouncementResult;
import net.prismarin.api.announcement.AnnouncementTrigger;
import net.prismarin.shared.text.DurationText;
import net.prismarin.shared.text.Numbers;
import net.prismarin.velocity.admin.AdminContext;
import net.prismarin.velocity.locale.ProxyMessages;
import org.slf4j.Logger;

public final class AnnouncementCommands {

    static final String TOGGLE = "toggle";
    static final String HELP = "help";
    static final List<String> ACTIONS = List.of(TOGGLE, "list", "send", "reload", HELP);
    static final Set<String> STAFF_ACTIONS = Set.of("list", "send", "reload");

    private static final String KEY = "announcements.";
    private static final String AUDIT_ACTION = "announcement";

    private AnnouncementCommands() {
        throw new AssertionError();
    }

    public static SimpleCommand command(ProxyAnnouncementService service, ProxyMessages messages, AuditService audit,
                                        Executor executor, Logger logger) {
        return new SimpleCommand() {
            @Override
            public void execute(Invocation invocation) {
                CommandSource source = invocation.source();
                String[] args = invocation.arguments();
                String label = "/" + invocation.alias();
                List<String> visible = visible(service.settings().toggle(), source);
                if (!usable(visible)) {
                    messages.send(source, "general.no-permission");
                    return;
                }
                if (args.length == 0) {
                    status(service, messages, source, label, visible);
                    help(messages, source, label, visible);
                    return;
                }
                String action = args[0].toLowerCase(Locale.ROOT);
                if (!visible.contains(action)) {
                    help(messages, source, label, visible);
                    return;
                }
                switch (action) {
                    case TOGGLE -> toggle(service, messages, (Player) source, label, logger);
                    case "list" -> list(service, messages, source, label);
                    case "send" -> send(service, messages, audit, source, args, label, logger);
                    case "reload" -> reload(service, messages, source, executor, logger);
                    default -> help(messages, source, label, visible);
                }
            }

            @Override
            public List<String> suggest(Invocation invocation) {
                CommandSource source = invocation.source();
                String[] args = invocation.arguments();
                List<String> visible = visible(service.settings().toggle(), source);
                if (args.length <= 1) {
                    return filter(visible, args.length == 0 ? "" : args[0]);
                }
                if (args.length == 2 && args[0].equalsIgnoreCase("send") && visible.contains("send")) {
                    return filter(service.announcements().stream().map(Announcement::id).toList(), args[1]);
                }
                return List.of();
            }

            @Override
            public boolean hasPermission(Invocation invocation) {
                return usable(visible(service.settings().toggle(), invocation.source()));
            }
        };
    }

    public static String permission(String action) {
        return AnnouncementSettings.PERMISSION_PREFIX + action;
    }

    static boolean allowed(AnnouncementSettings.Toggle toggle, CommandSource source, String action) {
        if (TOGGLE.equals(action)) {
            return source instanceof Player && toggle.allows(source::hasPermission);
        }
        if (STAFF_ACTIONS.contains(action)) {
            return source.hasPermission(permission(action));
        }
        return HELP.equals(action);
    }

    static List<String> visible(AnnouncementSettings.Toggle toggle, CommandSource source) {
        List<String> visible = new ArrayList<>();
        for (String action : ACTIONS) {
            if (allowed(toggle, source, action)) {
                visible.add(action);
            }
        }
        return List.copyOf(visible);
    }

    static boolean usable(List<String> visible) {
        return visible.stream().anyMatch(action -> !HELP.equals(action));
    }

    record Target(String kind, String name) {

        static final String GROUP = "group";
        static final String SERVER = "server";
    }

    static List<Target> targets(Announcement announcement) {
        List<Target> targets = new ArrayList<>();
        announcement.groups().forEach(group -> targets.add(new Target(Target.GROUP, group)));
        announcement.servers().forEach(server -> targets.add(new Target(Target.SERVER, server)));
        return List.copyOf(targets);
    }

    static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).sorted().toList();
    }

    private static void status(ProxyAnnouncementService service, ProxyMessages messages, CommandSource source,
                               String label, List<String> visible) {
        if (source instanceof Player player && visible.contains(TOGGLE)) {
            messages.send(player, service.preferences().hides(player.getUniqueId()) ? KEY + "status-hidden"
                    : KEY + "status-shown", Placeholder.unparsed("command", label));
        }
    }

    private static void help(ProxyMessages messages, CommandSource source, String label, List<String> actions) {
        messages.send(source, KEY + "help-header");
        for (String action : actions) {
            messages.send(source, KEY + "help." + action, Placeholder.unparsed("command", label));
        }
    }

    private static void toggle(ProxyAnnouncementService service, ProxyMessages messages, Player player, String label,
                               Logger logger) {
        boolean hide = !service.preferences().hides(player.getUniqueId());
        TagResolver command = Placeholder.unparsed("command", label);
        service.setHidden(player.getUniqueId(), hide).whenComplete((changed, error) -> {
            messages.send(player, hide ? KEY + "hidden" : KEY + "shown", command);
            if (error != null) {
                logger.warn("Could not store whether {} hides announcements", player.getUsername(), error);
                messages.send(player, KEY + "not-saved");
            }
        });
    }

    private static void list(ProxyAnnouncementService service, ProxyMessages messages, CommandSource source,
                             String label) {
        List<Announcement> all = service.announcements();
        if (all.isEmpty()) {
            messages.send(source, KEY + "list-empty");
            return;
        }
        AnnouncementSettings settings = service.settings();
        Locale locale = messages.localeOf(source);
        long enabled = all.stream().filter(Announcement::enabled).count();
        messages.send(source, KEY + "list-header", Placeholder.unparsed("count", Numbers.format(all.size(), locale)),
                Placeholder.unparsed("enabled", Numbers.format(enabled, locale)),
                Placeholder.unparsed("interval", DurationText.format(settings.intervalSeconds() * 1_000L,
                        key -> messages.locale().raw("punishment.time." + key, locale))),
                Placeholder.component("order", messages.render(source, KEY + "order." + settings.order().id())));
        JoinConfiguration separator = JoinConfiguration.separator(messages.render(source, KEY + "separator"));
        for (Announcement announcement : all) {
            List<Component> targets = targets(announcement).stream()
                    .map(target -> messages.render(source, KEY + "target." + target.kind(),
                            Placeholder.unparsed("name", target.name())))
                    .toList();
            Component line = messages.render(source, announcement.enabled() ? KEY + "list-entry" : KEY + "list-entry-off",
                    Placeholder.unparsed("id", announcement.id()),
                    Placeholder.component("display", messages.render(source,
                            KEY + "display." + announcement.display().id())),
                    Placeholder.component("targets", targets.isEmpty() ? messages.render(source, KEY + "everywhere")
                            : Component.join(separator, targets)),
                    Placeholder.component("languages", Component.join(separator,
                            announcement.languages().stream().map(Component::text).toList())));
            if (service.fromPlugin(announcement.id())) {
                line = line.append(messages.render(source, KEY + "list-plugin"));
            }
            String command = label + " send " + announcement.id();
            source.sendMessage(line.hoverEvent(HoverEvent.showText(messages.render(source, KEY + "list-hover",
                            Placeholder.component("text", service.preview(source, announcement)),
                            Placeholder.unparsed("command", command))))
                    .clickEvent(ClickEvent.suggestCommand(command)));
        }
    }

    private static void send(ProxyAnnouncementService service, ProxyMessages messages, AuditService audit,
                             CommandSource source, String[] args, String label, Logger logger) {
        if (args.length != 2) {
            messages.send(source, KEY + "usage-send", Placeholder.unparsed("command", label));
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        TagResolver shown = Placeholder.unparsed("id", id);
        AnnouncementResult result = service.sendNow(id, AnnouncementTrigger.COMMAND);
        switch (result.status()) {
            case SENT -> {
                messages.send(source, KEY + "sent", shown, Placeholder.unparsed("count",
                        Numbers.format(result.receivers(), messages.localeOf(source))));
                audit.record(AdminContext.actor(source), AUDIT_ACTION, id, String.valueOf(result.receivers()))
                        .exceptionally(error -> {
                            logger.debug("Could not write the audit entry for announcement {}", id, error);
                            return null;
                        });
            }
            case NO_RECEIVERS -> messages.send(source, KEY + "no-receivers", shown);
            case CANCELLED -> messages.send(source, KEY + "cancelled", shown);
            case UNKNOWN -> messages.send(source, KEY + "unknown", shown);
        }
    }

    private static void reload(ProxyAnnouncementService service, ProxyMessages messages, CommandSource source,
                               Executor executor, Logger logger) {
        CompletableFuture.supplyAsync(service::reload, executor).whenComplete((settings, error) -> {
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null
                        ? error.getCause() : error;
                logger.warn("Could not reload {}", AnnouncementSettings.FILE_NAME, cause);
                messages.send(source, KEY + "reload-failed", Placeholder.unparsed("reason",
                        cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()));
                return;
            }
            Locale locale = messages.localeOf(source);
            List<Announcement> all = service.announcements();
            messages.send(source, KEY + "reloaded", Placeholder.unparsed("count", Numbers.format(all.size(), locale)),
                    Placeholder.unparsed("enabled", Numbers.format(all.stream().filter(Announcement::enabled).count(),
                            locale)));
            if (!settings.problems().isEmpty()) {
                messages.send(source, KEY + "reload-problems", Placeholder.unparsed("count",
                        Numbers.format(settings.problems().size(), locale)));
            }
        });
    }
}
