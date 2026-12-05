package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Files;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnhplanner.data.flowchart.Tasks;

class HologramStoreTest {

    @Test
    void nbtRoundTrip() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(-1, 10, 70, -20);
        h.blockName = "x:y";
        h.blockMeta = 4;
        h.offsetX = 99f;
        h.title = "T";
        final Hologram.Recipe r = new Hologram.Recipe();
        r.name = "R";
        r.inputs[2] = items.stack("a:b");
        r.outputs[15] = items.stack("c:d");
        h.recipes.add(r);
        h.clamp();
        assertEquals(32f, h.offsetX);
        final Hologram back = HologramNbt.read(HologramNbt.write(h, items), items);
        assertEquals(-1, back.dim);
        assertEquals(-20, back.z);
        assertEquals("x:y", back.blockName);
        assertEquals(32f, back.offsetX);
        assertFalse(back.isLinked());
        assertEquals("a:b", items.name(back.recipes.get(0).inputs[2]));
        assertEquals("c:d", items.name(back.recipes.get(0).outputs[15]));
        assertNull(back.recipes.get(0).inputs[0]);
    }

    @Test
    void faceRoundTripsAndIsWrittenOnlyWhenSet() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 1, 2, 3);
        assertFalse(
            HologramNbt.write(h, items)
                .hasKey("Face"));
        assertEquals(-1, HologramNbt.read(HologramNbt.write(h, items), items).face);
        h.face = 4;
        assertEquals(4, HologramNbt.read(HologramNbt.write(h, items), items).face);
        h.face = 9;
        h.clamp();
        assertEquals(-1, h.face);
    }

    @Test
    void replacingKeepsLinkedAndTheLookOfCustom(@TempDir final File dir) {
        final FakeItems items = new FakeItems();
        final HologramStore s = new HologramStore(() -> new File(dir, "h.dat"), items);
        final Hologram linked = new Hologram(0, 1, 1, 1);
        linked.link = new Tasks.Link("p", "n");
        final Hologram custom = new Hologram(0, 2, 1, 1);
        custom.title = "old";
        custom.color = 0x112233;
        s.put(linked);
        s.put(custom);
        final Hologram a = new Hologram(0, 1, 1, 1), b = new Hologram(0, 2, 1, 1), c = new Hologram(0, 3, 1, 1);
        b.title = "new";
        final int[] r = s.addOrReplaceCustom(java.util.List.of(a, b, c));
        assertEquals(1, r[0]);
        assertEquals(1, r[1]);
        assertTrue(
            s.at(0, 1, 1, 1)
                .isLinked());
        assertEquals("new", s.at(0, 2, 1, 1).title);
        assertEquals(0x112233, s.at(0, 2, 1, 1).color);
    }

    @Test
    void colourAndOpacityRoundTripAndOldSavesKeepTheStandardLook() {
        final FakeItems items = new FakeItems();
        final Hologram plain = new Hologram(0, 1, 2, 3);
        final NBTTagCompound tag = HologramNbt.write(plain, items);
        assertFalse(tag.hasKey("Color"));
        assertFalse(tag.hasKey("Opacity"));
        final Hologram old = HologramNbt.read(tag, items);
        assertEquals(-1, old.color);
        assertEquals(100, old.opacity);
        final Hologram h = new Hologram(0, 1, 2, 3).withDefaults(0xB02E26, 35);
        final Hologram back = HologramNbt.read(HologramNbt.write(h, items), items);
        assertEquals(0xB02E26, back.color);
        assertEquals(35, back.opacity);
        h.opacity = 3;
        h.clamp();
        assertEquals(10, h.opacity);
        assertEquals(-1, new Hologram().withDefaults(-1, 100).color);
    }

    @Test
    void linkAndSummaryRoundTrip() {
        final FakeItems items = new FakeItems();
        final Hologram h = new Hologram(0, 1, 2, 3);
        h.link = new Tasks.Link("plan-1", "node-1");
        h.summary = new Summary(
            "Mixer",
            items.stack("m"),
            "HV",
            items.stack("o"),
            "\u00d73",
            java.util.List.of(new Summary.Rate(items.stack("i"), null, "Iron", 1.5)),
            java.util.List.of(new Summary.Rate(null, "water", "Water", 20)),
            2,
            0,
            30,
            0,
            0xFFF06262,
            true);
        final Hologram back = HologramNbt.read(HologramNbt.write(h, items), items);
        assertEquals("plan-1", back.link.plan());
        assertEquals("node-1", back.link.node());
        assertEquals("Mixer", back.summary.name());
        assertEquals("HV", back.summary.tier());
        assertEquals("m", items.name(back.summary.machine()));
        assertEquals("o", items.name(back.summary.mainOutput()));
        assertEquals(
            "water",
            back.summary.outputs()
                .get(0)
                .fluid());
        assertEquals(
            1.5,
            back.summary.inputs()
                .get(0)
                .perSecond());
        assertEquals(2, back.summary.moreInputs());
        assertEquals(0xFFF06262, back.summary.tone());
        assertTrue(back.summary.gone());
    }

    @Test
    void putAtRemoveAndLimits(@TempDir final File dir) {
        final File f = new File(dir, "holograms.dat");
        final HologramStore s = new HologramStore(() -> f, new FakeItems());
        final Hologram a = new Hologram(0, 5, 64, 5);
        a.title = "a";
        assertTrue(s.put(a));
        final int v = s.version();
        final Hologram a2 = new Hologram(0, 5, 64, 5);
        a2.title = "a2";
        assertTrue(s.put(a2));
        assertEquals(1, s.size());
        assertEquals("a2", s.at(0, 5, 64, 5).title);
        assertNull(s.at(1, 5, 64, 5));
        assertTrue(s.version() > v);
        assertEquals(
            1,
            s.inDim(0)
                .size());
        s.remove(a2);
        assertNull(s.at(0, 5, 64, 5));
        assertTrue(f.isFile());

        // 64 a chunk
        for (int i = 0; i < 64; i++) assertTrue(s.put(new Hologram(0, i % 16, 1 + i / 16, 0)), "n=" + i);
        assertFalse(s.put(new Hologram(0, 3, 100, 3)));
        assertTrue(s.put(new Hologram(0, 32, 1, 0)));
        // replacing in a full chunk is fine
        assertTrue(s.put(new Hologram(0, 0, 1, 0)));
    }

    @Test
    void linkedToFindsByPlan(@TempDir final File dir) {
        final HologramStore s = new HologramStore(() -> new File(dir, "h.dat"), new FakeItems());
        final Hologram a = new Hologram(0, 1, 1, 1);
        a.link = new Tasks.Link("p", "n");
        s.put(a);
        s.put(new Hologram(0, 2, 1, 1));
        assertEquals(
            1,
            s.linkedTo("p")
                .size());
        assertTrue(
            s.linkedTo("q")
                .isEmpty());
    }

    @Test
    void savedAndReloaded_corruptMainFallsBackToBak(@TempDir final File dir) throws Exception {
        final File f = new File(dir, "holograms.dat");
        final FakeItems items = new FakeItems();
        final HologramStore s = new HologramStore(() -> f, items);
        final Hologram a = new Hologram(0, 1, 1, 1);
        a.title = "one";
        s.put(a);
        final Hologram b = new Hologram(0, 2, 1, 1);
        b.title = "two";
        s.put(b); // the second save keeps the first file as the .bak
        assertTrue(new File(dir, "holograms.dat.bak").isFile());

        final HologramStore fresh = new HologramStore(() -> f, items);
        assertEquals("two", fresh.at(0, 2, 1, 1).title);

        Files.write(f.toPath(), new byte[] { 1, 2, 3, 4 });
        final HologramStore broken = new HologramStore(() -> f, items);
        broken.load();
        assertNotNull(broken.at(0, 1, 1, 1));
        assertNull(broken.at(0, 2, 1, 1));

        Files.delete(f.toPath());
        final HologramStore missing = new HologramStore(() -> f, items);
        assertNotNull(missing.at(0, 1, 1, 1));
    }

    @Test
    void unreadableLocationDoesNotThrow(@TempDir final File dir) throws Exception {
        final File blocker = new File(dir, "file");
        Files.write(blocker.toPath(), new byte[] { 1 });
        final HologramStore s = new HologramStore(() -> new File(blocker, "holograms.dat"), new FakeItems());
        assertTrue(s.put(new Hologram(0, 1, 1, 1)));
    }

    @Test
    void emptyTagIsNotAHologram() {
        assertNull(HologramNbt.read(new NBTTagCompound(), new FakeItems()));
    }
}
