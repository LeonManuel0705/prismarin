package net.prismarin.velocity.discord;

import java.util.List;

record DiscordEmbed(PerEvent<String> title, PerEvent<String> description, PerEvent<Integer> color,
                    List<Field> fields, PerEvent<String> footer, String image, String thumbnail) {

    record Field(String name, String value, boolean inline) {
    }

    DiscordEmbed {
        fields = List.copyOf(fields);
    }
}
