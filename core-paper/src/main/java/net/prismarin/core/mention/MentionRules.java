package net.prismarin.core.mention;

public record MentionRules(boolean requireAt, int minLength, int maxTargets, boolean everyoneEnabled,
                           String everyoneWord) {

    public MentionRules {
        minLength = Math.max(1, minLength);
        maxTargets = Math.max(1, maxTargets);
        everyoneWord = everyoneWord == null ? "" : everyoneWord.strip();
    }
}
