package net.prismarin.velocity.maintenance;

import com.velocitypowered.api.command.CommandSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.prismarin.api.admin.MaintenanceTarget;
import net.prismarin.velocity.admin.DurationText;
import net.prismarin.velocity.admin.DurationText.Unit;
import net.prismarin.velocity.locale.ProxyMessages;

final class MaintenanceTexts {

    static final String DETAILS = "%details%";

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
        Locale locale = messages.localeOf(viewer);
        return Placeholder.unparsed(placeholder, DurationText.format(roundedUp(millis),
                key -> messages.locale().raw("maintenance.time." + key, locale)));
    }

    private static long roundedUp(long millis) {
        Unit[] units = Unit.values();
        long shown = Unit.SECOND.millis();
        for (int index = units.length - 2; index >= 0; index--) {
            if (millis >= units[index].millis()) {
                shown = units[index + 1].millis();
            }
        }
        return Math.ceilDiv(millis, shown) * shown;
    }

    TagResolver moment(CommandSource viewer, String placeholder, long at) {
        ZonedDateTime time = Instant.ofEpochMilli(at).atZone(settings.get().zone());
        ZonedDateTime today = clock.instant().atZone(settings.get().zone());
        boolean sameDay = time.toLocalDate().equals(today.toLocalDate());
        Locale locale = messages.localeOf(viewer);
        String key = sameDay ? "maintenance.time.clock" : "maintenance.time.date";
        return Placeholder.unparsed(placeholder, format(time, messages.locale().raw(key, locale), sameDay, locale));
    }

    private static String format(ZonedDateTime time, String pattern, boolean sameDay, Locale locale) {
        try {
            return DateTimeFormatter.ofPattern(pattern, locale).format(time);
        } catch (RuntimeException e) {
            return DateTimeFormatter.ofPattern(sameDay ? "HH:mm" : "yyyy-MM-dd HH:mm", Locale.ROOT).format(time);
        }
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
        return detailed(viewer, "maintenance.server-blocked", entry, false, Placeholder.unparsed("server", server));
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
        if (!entry.reason().isEmpty()) {
            lines.add(render(viewer, "maintenance.detail-reason", Placeholder.unparsed("reason", entry.reason())));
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
