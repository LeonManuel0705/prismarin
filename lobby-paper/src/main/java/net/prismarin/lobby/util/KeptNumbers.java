package net.prismarin.lobby.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.Scalars;

public final class KeptNumbers {

    private final List<String> warnings;
    private final Map<List<String>, Object> kept = new LinkedHashMap<>();

    public KeptNumbers(List<String> warnings) {
        this.warnings = warnings;
    }

    public int whole(ConfigurationNode node, int fallback) {
        Integer value = written(node) ? Scalars.INTEGER.tryDeserialize(node.rawScalar()) : null;
        if (value == null) {
            keep(node, "whole number", "using " + fallback);
            return fallback;
        }
        return value;
    }

    public long whole(ConfigurationNode node, long fallback) {
        Long value = written(node) ? Scalars.LONG.tryDeserialize(node.rawScalar()) : null;
        if (value == null) {
            keep(node, "whole number", "using " + fallback);
            return fallback;
        }
        return value;
    }

    public double decimal(ConfigurationNode node, double fallback) {
        return decimal(node, fallback, "using " + fallback);
    }

    public double decimal(ConfigurationNode node, double fallback, String instead) {
        Double value = written(node) ? Scalars.DOUBLE.tryDeserialize(node.rawScalar()) : null;
        if (value == null || !Double.isFinite(value)) {
            keep(node, "number", instead);
            return fallback;
        }
        return value;
    }

    public synchronized void forget(Object... path) {
        List<String> prefix = names(List.of(path));
        kept.keySet().removeIf(key -> key.size() >= prefix.size() && key.subList(0, prefix.size()).equals(prefix));
    }

    public synchronized void writeBack(ConfigurationNode root) {
        for (Map.Entry<List<String>, Object> entry : kept.entrySet()) {
            root.node(entry.getKey().toArray()).raw(entry.getValue());
        }
    }

    private synchronized void keep(ConfigurationNode node, String kind, String instead) {
        if (!written(node)) {
            return;
        }
        List<String> path = names(node.path());
        Object raw = node.raw();
        kept.put(path, raw);
        warnings.add(String.join(".", path) + ": '" + raw + "' is no " + kind + ", " + instead);
    }

    private static boolean written(ConfigurationNode node) {
        return !node.virtual() && node.raw() != null;
    }

    private static List<String> names(Iterable<?> path) {
        List<String> names = new ArrayList<>();
        path.forEach(key -> names.add(String.valueOf(key)));
        return List.copyOf(names);
    }
}
