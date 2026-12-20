package net.prismarin.api.home;

public enum HomeSetResult {
    CREATED,
    REPLACED,
    LIMIT_REACHED,
    CANCELLED;

    public boolean success() {
        return this == CREATED || this == REPLACED;
    }
}
