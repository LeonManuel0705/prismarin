package net.prismarin.core.compat;

public record LabelClaim(String label, String plugin, String command, String fallback, Outcome outcome) {

    public enum Outcome {
        LEFT,
        KEPT,
        TAKEN_BACK,
        NOT_KEPT
    }

    public boolean kept() {
        return outcome == Outcome.KEPT || outcome == Outcome.TAKEN_BACK;
    }

    public LabelClaim with(Outcome outcome, String plugin) {
        return new LabelClaim(label, plugin, command, fallback, outcome);
    }
}
