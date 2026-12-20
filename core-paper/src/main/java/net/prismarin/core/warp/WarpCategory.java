package net.prismarin.core.warp;

import java.util.Locale;
import java.util.Objects;
import net.prismarin.api.admin.NoticeText;

public record WarpCategory(String id, NoticeText name, String icon) {

    public WarpCategory {
        id = Objects.requireNonNull(id, "id").strip().toLowerCase(Locale.ROOT);
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(icon, "icon");
    }

    public String name(Locale locale) {
        return name.template(locale);
    }
}
