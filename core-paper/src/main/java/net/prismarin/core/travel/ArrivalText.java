package net.prismarin.core.travel;

import net.prismarin.api.teleport.TeleportKind;

public record ArrivalText(String display, String owner) {

    public static final ArrivalText PLAIN = new ArrivalText("", "");

    public ArrivalText {
        display = display == null ? "" : display.strip();
        owner = owner == null ? "" : owner.strip();
    }

    public static ArrivalText shown(String display) {
        return new ArrivalText(display, "");
    }

    public static ArrivalText ownedBy(String owner) {
        return new ArrivalText("", owner);
    }

    public String key(TeleportKind kind) {
        String key = "teleport.arrived." + kind.id();
        return kind == TeleportKind.HOME && !owner.isEmpty() ? key + "-other" : key;
    }
}
