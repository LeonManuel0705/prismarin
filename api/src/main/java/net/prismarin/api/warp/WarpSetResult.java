package net.prismarin.api.warp;

public enum WarpSetResult {
    CREATED,
    REPLACED,
    CANCELLED;

    public boolean success() {
        return this != CANCELLED;
    }
}
