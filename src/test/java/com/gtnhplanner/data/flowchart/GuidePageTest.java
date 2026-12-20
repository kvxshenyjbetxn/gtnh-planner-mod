package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.harness.GtnhFlowLoader;
import com.gtnhplanner.harness.TestIngredients;

class GuidePageTest {

    @Test
    void nestedMachineSourceBufferAndPrivacy() {
        GtnhFlowLoader.ensureDefaultMachineProfile();
        Graph g = new Graph("Test");
        BoardGroup group = new BoardGroup();
        group.setName("Main [line] \"iron\"\n</Mermaid>");
        g.boardGroups.put(group.getId(), group);
        MachineGroup pool = new MachineGroup();
        pool.setHeader("Pool");
        g.groups.put(pool.getId(), pool);
        Node a = new Node(new UUID(0, 1), 0, 0), b = new Node(new UUID(0, 2), 0, 0);
        for (Node n : List.of(a, b)) {
            n.machineName = "Machine";
            n.group = group.getId();
            n.inputs.add(TestIngredients.port("Tin", 1));
            n.outputs.add(TestIngredients.port("Tin", 1));
            pool.addSection(n.id);
            g.addNode(n);
        }
        PinRule.set(a, PinRule.EXACT, 4);
        b.targetOutputRates.put(0, 7.25);
        a.worldLinks.add(new int[] { 0, 10, 22, 33 });
        a.elsewhere.put("private", List.of(new int[] { 0, 10, 22, 33 }));
        Drawer buffer = new Drawer(Drawer.Kind.BUFFER, "Tin");
        buffer.addPort(new Drawer.Link(a.id, 0), false);
        buffer.addPort(new Drawer.Link(b.id, 0), true);
        g.addDrawer(buffer);
        Drawer source = new Drawer(Drawer.Kind.SOURCE, "Tin");
        source.addPort(new Drawer.Link(a.id, 0), true);
        g.addDrawer(source);
        TaskEdits.add(g, "t", "Build", Tasks.Status.DOING, List.of(), null, "2026-10-15T09:00:00.000Z");
        TaskEdits.addThing(
            g,
            "p",
            "t",
            Tasks.PICTURE,
            "Shot",
            null,
            null,
            new Tasks.Picture("secret", 100, 90, "then", "file.png"));
        String doc = GuidePage.markdown(g);
        assertTrue(doc.startsWith("<Mermaid>\n---\nlayout: elk\ncopyValue: "));
        assertTrue(doc.contains("\n---\nflowchart LR\n"));
        assertTrue(doc.contains("Main (line) ’iron’<br/>&lt;/Mermaid&gt;"));
        assertTrue(doc.contains("subgraph " + GuidePage.id(pool.getId())));
        assertTrue(doc.contains(GuidePage.id(source.getId()) + " -->|Tin| " + GuidePage.id(a.id)));
        assertTrue(doc.contains(GuidePage.id(a.id) + " -->|Tin| " + GuidePage.id(buffer.getId())));
        assertTrue(doc.contains(GuidePage.id(buffer.getId()) + " -->|Tin| " + GuidePage.id(b.id)));
        assertTrue(doc.endsWith("</Mermaid>\n"));
        String code = doc.split("copyValue: ")[1].split("\n")[0];
        Graph copy = Serializer.decode(code);
        assertTrue(copy.nodes.get(a.id).worldLinks.isEmpty());
        assertTrue(copy.nodes.get(a.id).elsewhere.isEmpty());
        assertTrue(
            TaskEdits.firstPicture(copy, "t")
                .picture()
                .thumb()
                .isEmpty());
        assertEquals(4, copy.nodes.get(a.id).machineConfig.getMachineCount());
        assertEquals(7.25, copy.nodes.get(b.id).targetOutputRates.get(0));
        assertEquals(
            2,
            copy.drawers.get(buffer.getId())
                .held()
                .size());
    }
}
