// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.CommandSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.shared.text.DurationText;
import net.prismarin.shared.text.LegacyColors;
import net.prismarin.velocity.locale.ProxyMessages;
import net.prismarin.velocity.motd.MotdValues;

final class MaintenanceTexts {

    static final String DETAILS = "%details%";

    // A gradient colours every character by itself, and a client refuses a status answer above 32,767 characters.
    private static final int MAX_LISTED_REASON = 100;
    private static final String CUT = "...";

    private final ProxyMessages messages;
    private final Supplier<MaintenanceSettings> settings;
    private final Clock clock;

    MaintenanceTexts(ProxyMessages messages, Supplier<MaintenanceSettings> settings, Clock clock) {
        this.messages = messages;
        this.settings = settings;
        this.clock = clock;
    }

    ProxyMessages messages() {
        return messages;
    }

    void send(CommandSource viewer, String key, TagResolver... values) {
        messages.send(viewer, key, values);
    }

    Component render(CommandSource viewer, String key, TagResolver... values) {
        return messages.render(viewer, key, values);
    }

    TagResolver target(CommandSource viewer, MaintenanceTarget target) {
        return target(viewer, "target", target);
    }

    TagResolver target(CommandSource viewer, String placeholder, MaintenanceTarget target) {
        return switch (target.kind()) {
            case NETWORK -> Placeholder.component(placeholder, render(viewer, "maintenance.name-network"));
            case SERVER -> Placeholder.unparsed(placeholder, target.name());
            case GROUP -> group(viewer, placeholder, target.name());
        };
    }

    TagResolver group(CommandSource viewer, String placeholder, String name) {
        return Placeholder.component(placeholder, render(viewer, "maintenance.name-group",
                Placeholder.unparsed("name", name)));
    }

    TagResolver left(CommandSource viewer, String placeholder, long until) {
        return length(viewer, placeholder, until - clock.millis());
    }

    TagResolver length(CommandSource viewer, String placeholder, long millis) {
        return Placeholder.unparsed(placeholder, DurationText.format(DurationText.rounded(millis),
                units(messages.localeOf(viewer))));
    }

    TagResolver until(CommandSource viewer, String placeholder, long at) {
        return afterIn(viewer, placeholder, at - clock.millis());
    }

    TagResolver afterIn(CommandSource viewer, String placeholder, long millis) {
        return Placeholder.unparsed(placeholder, DurationText.formatAfterIn(DurationText.rounded(millis),
                units(messages.localeOf(viewer))));
    }

    private Function<String, String> units(Locale locale) {
        return key -> messages.locale().raw("maintenance.time." + key, locale);
    }

    TagResolver moment(CommandSource viewer, String placeholder, long at) {
        return Placeholder.unparsed(placeholder, moment(messages.localeOf(viewer), at));
    }

    private String moment(Locale locale, long at) {
        ZonedDateTime time = Instant.ofEpochMilli(at).atZone(settings.get().zone());
        ZonedDateTime today = clock.instant().atZone(settings.get().zone());
        boolean sameDay = time.toLocalDate().equals(today.toLocalDate());
        String key = sameDay ? "maintenance.time.clock" : "maintenance.time.date";
        return format(time, messages.locale().raw(key, locale), sameDay, locale);
    }

    private static String format(ZonedDateTime time, String pattern, boolean sameDay, Locale locale) {
        try {
            return DateTimeFormatter.ofPattern(pattern, locale).format(time);
        } catch (RuntimeException e) {
            return DateTimeFormatter.ofPattern(sameDay ? "HH:mm" : "yyyy-MM-dd HH:mm", Locale.ROOT).format(time);
        }
    }

    MotdValues motd(MaintenanceEntry entry) {
        Locale locale = messages.fallback();
        boolean ends = entry.ends() && entry.endAt() > clock.millis();
        long left = DurationText.roundedToMinutes(entry.endAt() - clock.millis());
        return new MotdValues(ends ? moment(locale, entry.endAt()) : "",
                ends ? DurationText.formatAfterIn(left, units(locale)) : "", listed(reason(entry)));
    }

    private static String listed(String reason) {
        return reason.codePointCount(0, reason.length()) <= MAX_LISTED_REASON ? reason
                : reason.substring(0, reason.offsetByCodePoints(0, MAX_LISTED_REASON - CUT.length())) + CUT;
    }

    static String reason(MaintenanceEntry entry) {
        return LegacyColors.strip(entry.reason()).strip();
    }

    Component kick(CommandSource viewer, MaintenanceEntry entry) {
        String key = entry.target().isNetwork() ? "maintenance.kick" : "maintenance.kick-target";
        return detailed(viewer, key, entry, true, target(viewer, entry.target()));
    }

    Component kick(CommandSource viewer, MaintenanceEntry entry, Component serverReason) {
        Component text = kick(viewer, entry);
        return serverReason == null ? text : text.append(Component.newline()).append(Component.newline())
                .append(render(viewer, "maintenance.detail-kick", Placeholder.component("reason", serverReason)));
    }

    Component refusal(CommandSource viewer, MaintenanceEntry entry, String server) {
        return refusal(viewer, entry, Placeholder.unparsed("server", server));
    }

    Component refusal(CommandSource viewer, MaintenanceEntry entry, TagResolver server) {
        return entry.planned() ? detailed(viewer, "maintenance.server-closing", entry, false, server,
                until(viewer, "left", entry.startAt()))
                : detailed(viewer, "maintenance.server-blocked", entry, false, server);
    }

    Component detailed(CommandSource viewer, String key, MaintenanceEntry entry, boolean spaced,
                       TagResolver... values) {
        Component details = details(viewer, entry, spaced);
        List<TagResolver> resolvers = new ArrayList<>(List.of(values));
        resolvers.add(Placeholder.component("details", details));
        Component text = render(viewer, key, resolvers.toArray(TagResolver[]::new));
        String raw = messages.locale().raw(key, messages.localeOf(viewer));
        return raw != null && raw.contains(DETAILS) ? text : text.append(details);
    }

    private Component details(CommandSource viewer, MaintenanceEntry entry, boolean spaced) {
        List<Component> lines = new ArrayList<>();
        String reason = reason(entry);
        if (!reason.isEmpty()) {
            lines.add(render(viewer, "maintenance.detail-reason", Placeholder.unparsed("reason", reason)));
        }
        if (entry.ends() && entry.endAt() > clock.millis()) {
            lines.add(render(viewer, "maintenance.detail-end", moment(viewer, "end", entry.endAt()),
                    left(viewer, "left", entry.endAt())));
        }
        Component details = Component.empty();
        for (Component line : lines) {
            details = details.append(Component.newline()).append(line);
        }
        return spaced && !lines.isEmpty() ? Component.newline().append(details) : details;
    }
}
