package net.prismarin.core.mention;

public record MentionSpan(int start, int end) {

    public MentionSpan {
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("a span needs 0 <= start < end, got " + start + " to " + end);
        }
    }

    public int length() {
        return end - start;
    }

    public boolean overlaps(MentionSpan other) {
        return start < other.end && other.start < end;
    }
}
