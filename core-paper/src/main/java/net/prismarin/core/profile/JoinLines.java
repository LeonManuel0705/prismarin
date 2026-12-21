package net.prismarin.core.profile;

public final class JoinLines {

    private JoinLines() {
        throw new AssertionError();
    }

    public static boolean announce(boolean hidden, boolean removedByOthers) {
        return !hidden && !removedByOthers;
    }
}
