package net.prismarin.lobby.jumppad;

import java.util.Locale;
import java.util.Objects;

public record JumpPadCombination(String id, boolean enabled, String plate, String block, JumpPadStyle style) {

    public JumpPadCombination {
        Objects.requireNonNull(id, "id");
        plate = normalize(plate);
        block = normalize(block);
        style = Objects.requireNonNullElse(style, JumpPadStyle.DEFAULT);
    }

    public JumpPadMath.Launch launch(float yaw) {
        return JumpPadMath.launch(yaw, style.power(), style.height());
    }

    private static String normalize(String material) {
        String value = Objects.requireNonNullElse(material, "").strip().toUpperCase(Locale.ROOT);
        return value.startsWith("MINECRAFT:") ? value.substring("MINECRAFT:".length()) : value;
    }
}
