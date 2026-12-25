// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.shared.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CommandReportsTest {

    private final UUID player = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @Test
    void aQueryAndAReportCarryThePlayerAndTheLabels() {
        JsonObject query = JsonParser.parseString(CommandReports.query(player, List.of("msg", "F", "p")).toString())
                .getAsJsonObject();
        JsonObject report = CommandReports.report(player, Set.of("f"));

        assertEquals(CommandReports.QUERY, query.get("type").getAsString());
        assertEquals(player.toString(), query.get("uuid").getAsString());
        assertEquals(Set.of("msg", "f", "p"), CommandReports.labels(query.get("labels")));
        assertEquals(CommandReports.REPORT, report.get("type").getAsString());
        assertEquals(Set.of("f"), CommandReports.labels(report.get("labels")));
    }

    @Test
    void namespacedOddAndOverlongLabelsAreDropped() {
        JsonArray labels = new JsonArray();
        labels.add("minecraft:msg");
        labels.add("tell me");
        labels.add("x".repeat(33));
        labels.add(new JsonPrimitive(5));
        labels.add(new JsonObject());
        labels.add("Party");

        assertEquals(Set.of("party"), CommandReports.labels(labels));
        assertEquals(Set.of(), CommandReports.labels(new JsonPrimitive("msg")));
        assertEquals(Set.of(), CommandReports.labels((JsonArray) null));
    }

    @Test
    void aReportNeverHoldsMoreThanTheLimit() {
        List<String> many = new ArrayList<>();
        for (int index = 0; index < 500; index++) {
            many.add("label" + index);
        }
        JsonObject report = CommandReports.report(player, many);

        assertEquals(CommandReports.MAX_LABELS, report.getAsJsonArray("labels").size());
        assertTrue(CommandReports.labels(report.get("labels")).size() <= CommandReports.MAX_LABELS);
        assertTrue(NetworkCalls.fits(report));
    }
}
