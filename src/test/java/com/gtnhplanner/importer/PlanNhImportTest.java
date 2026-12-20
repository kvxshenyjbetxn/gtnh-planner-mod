package com.gtnhplanner.importer;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.PinRule;
import com.gtnhplanner.data.flowchart.Serializer;
import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

class PlanNhImportTest {

    private static final String LINE = """
        {"schemaVersion":2,"name":"Tin line","nodes":[
        {"id":"00000000-0000-0000-0000-000000000001","x":1,"y":2,"machineName":"Press","recipeId":{"handlerName":"press"},
        "machineConfig":{"profileId":"minecraft","profileConfigs":{"minecraft":{"settings":{"tick_modifier":150,"steamRule":42},
        "inputChance":{"0":0.25},"outputChance":{"0":0.75}},"other":{"settings":{"tick_modifier":250}}},
        "copies":{"copies":4},"targetKind":"FIXED_COPIES"}}],
        "edges":[{"sourceNodeId":"00000000-0000-0000-0000-000000000001","targetNodeId":"00000000-0000-0000-0000-000000000002",
        "sourceOutputIndex":{"left":0,"right":0},"targetInputIndex":{"left":0,"right":0}}],
        "groups":[{"id":"00000000-0000-0000-0000-000000000003","x":10,"y":20,"header":"Outer","children":{
        "00000000-0000-0000-0000-000000000004":{"type":"group","id":"00000000-0000-0000-0000-000000000004",
        "x":100,"y":20,"header":"Inner","children":{"00000000-0000-0000-0000-000000000002":{
        "type":"node","id":"00000000-0000-0000-0000-000000000002","x":410,"y":50,"machineName":"Roller",
        "recipeId":{"handlerName":"roll"},"machineConfig":{"rates":{"rates":{"0":12.5}},"targetKind":"TARGET_RATE"}}}}}}],
        "notes":[],"drawers":[{"label":"Tin bin","rule":"weight","value":3}]}
        """;

    static String code(String json) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(out)) {
            gzip.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return Base64.getEncoder()
            .encodeToString(out.toByteArray());
    }

    private static PlanNhImport reader() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        return new PlanNhImport(raw -> {
            final Node n = new Node(UUID.randomUUID(), 0, 0);
            n.inputs.add(TestIngredients.port("tin", 1));
            n.outputs.add(TestIngredients.port("tin", 1));
            n.handlerRecipeIndex = raw.get("handlerName")
                .getAsString()
                .equals("press") ? 5 : 7;
            return n;
        });
    }

    @Test
    void codeAndLibraryHaveIdenticalSettingsGroupsAndNamedLosses() throws IOException {
        final String code = code(LINE);
        final var single = reader().convert(Serializer.decodeTree(code), false);
        final var library = reader().convert(
            Serializer.GSON.fromJson(
                "{\"graphs\":[\"" + code + "\",\"broken\",{\"name\":\"Second\",\"data\":\"" + code + "\"}]}",
                JsonObject.class),
            true);
        assertEquals(
            2,
            library.graphs()
                .size());
        assertEquals(
            "Second",
            library.graphs()
                .getLast()
                .getName());
        assertTrue(
            library.report()
                .toString()
                .contains("Slot 2"));
        assertTrue(
            library.report()
                .entries()
                .containsAll(
                    single.report()
                        .entries()));
        final String report = single.report()
            .toString();
        for (String part : new String[] { "Tin line", "Press", "steamRule", "42", "Tin bin", "weight" })
            assertTrue(report.contains(part), report);
        for (Graph g : new Graph[] { single.graphs()
            .getFirst(),
            library.graphs()
                .getFirst() }) {
            final var wire = g.edges.get(g.edges.firstKey());
            final Node press = g.nodes.get(wire.sourceNodeId), roller = g.nodes.get(wire.targetNodeId);
            assertEquals(5, press.handlerRecipeIndex);
            assertEquals(7, roller.handlerRecipeIndex);
            assertEquals(150, press.machineConfig.getInt("tick_modifier"));
            assertEquals(4, press.machineConfig.getMachineCount());
            assertEquals(PinRule.EXACT, PinRule.of(press));
            assertEquals(
                .25f,
                press.inputs.getFirst()
                    .getChance());
            assertEquals(
                .75f,
                press.outputs.getFirst()
                    .getChance());
            assertEquals(520, roller.x);
            assertEquals(130, roller.y);
            assertEquals(
                "Outer",
                g.boardGroups.get(
                    g.boardGroups.get(roller.group)
                        .getParent())
                    .getName());
            assertEquals(12.5, roller.targetOutputRates.get(0));
            final Graph back = Serializer.decode(Serializer.encode(g));
            assertEquals(press.outputChances, back.nodes.get(press.id).outputChances);
            assertEquals(roller.group, back.nodes.get(roller.id).group);
        }
    }

    @Test
    void oldEditsAndRatesAndUnknownVersions() {
        final JsonObject old = Serializer.GSON.fromJson(
            LINE.replace("\"schemaVersion\":2,", "")
                .replace("{\"rates\":{\"0\":12.5}}", "{\"0\":12.5}"),
            JsonObject.class);
        final JsonObject cfg = old.getAsJsonArray("nodes")
            .get(0)
            .getAsJsonObject()
            .getAsJsonObject("machineConfig");
        cfg.add(
            "inputChance",
            cfg.remove("profileConfigs")
                .getAsJsonObject()
                .getAsJsonObject("minecraft")
                .get("inputChance"));
        final Graph g = reader().convert(old, false)
            .graphs()
            .getFirst();
        assertEquals(0.25, g.nodes.get(g.nodes.firstKey()).inputChances.get(0));
        assertEquals(12.5, g.nodes.get(g.nodes.lastKey()).targetOutputRates.get(0));
        old.addProperty("schemaVersion", 3);
        assertThrows(FfImportException.class, () -> reader().convert(old, false));
        assertNull(PlanNhImport.read(Serializer.encodeShared(g), false));
        assertNull(PlanNhImport.read("H4sIBroken", false));
    }
}
