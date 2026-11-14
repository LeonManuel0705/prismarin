package net.prismarin.api.cosmetics;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import net.prismarin.api.admin.NoticeText;

public record CosmeticTag(NoticeText text) implements CosmeticLook {

    private static final Pattern LINE_BREAK = Pattern.compile("[\\r\\n]|<(newline|br)/?>", Pattern.CASE_INSENSITIVE);

    public CosmeticTag {
        Objects.requireNonNull(text, "text");
        for (String template : text.templates().values()) {
            if (LINE_BREAK.matcher(template).find()) {
                throw new IllegalArgumentException("a tag stays on one line");
            }
        }
    }

    public static CosmeticTag of(String text) {
        return new CosmeticTag(NoticeText.of(text));
    }

    public static CosmeticTag of(Map<String, String> texts) {
        return new CosmeticTag(NoticeText.of(texts));
    }
}
