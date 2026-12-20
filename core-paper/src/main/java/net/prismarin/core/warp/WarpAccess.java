package net.prismarin.core.warp;

public enum WarpAccess {
    OPEN,
    BLOCKED,
    LOCKED,
    HIDDEN;

    public static WarpAccess of(boolean permitted, boolean showLocked, boolean allowedHere) {
        if (!permitted) {
            return showLocked ? LOCKED : HIDDEN;
        }
        return allowedHere ? OPEN : BLOCKED;
    }

    public boolean listed() {
        return this != HIDDEN;
    }

    public boolean usable() {
        return this == OPEN;
    }
}
