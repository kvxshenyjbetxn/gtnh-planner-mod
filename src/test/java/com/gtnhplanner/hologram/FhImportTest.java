package com.gtnhplanner.hologram;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FhImportTest {

    private static String sha(final String s) throws Exception {
        final byte[] d = MessageDigest.getInstance("SHA-256")
            .digest(s.getBytes(StandardCharsets.UTF_8));
        final StringBuilder b = new StringBuilder();
        for (final byte x : d) b.append(String.format("%02x", x));
        return b.toString();
    }

    @Test
    void worldKeys() throws Exception {
        assertEquals(sha("singleplayer\u0000My World"), FhImport.worldKey(true, "  My World "));
        assertEquals(sha("server\u0000example.com"), FhImport.worldKey(false, "Example.com:25565"));
        assertEquals(sha("server\u0000::1"), FhImport.worldKey(false, "[::1]:25565"));
        assertEquals(sha("server\u0000::1"), FhImport.worldKey(false, "[::1]"));
        assertEquals(sha("server\u0000a::b:25565"), FhImport.worldKey(false, "a::b:25565"));
        assertEquals(sha("server\u0000host:25566"), FhImport.worldKey(false, "host:25566"));
        assertNull(FhImport.worldKey(true, "   "));
        assertNull(FhImport.worldKey(false, null));
    }

    @Test
    void folderPath() throws Exception {
        final File f = FhImport.folder(new File("mc"), false, "host");
        assertEquals(new File(new File(new File("mc", "factoryholograms"), "servers"), sha("server\u0000host")), f);
    }

    private static NBTTagCompound icon(final int slot, final String name) {
        final NBTTagCompound e = new NBTTagCompound();
        e.setString("RegistryName", name);
        e.setByte("Slot", (byte) slot);
        return e;
    }

    private static NBTTagCompound label(final int x, final String title, final int format,
        final NBTTagCompound... icons) {
        final NBTTagCompound t = new NBTTagCompound();
        t.setInteger("x", x);
        t.setInteger("y", 64);
        t.setInteger("z", 7);
        t.setString("Block", "gregtech:gt.blockmachines");
        t.setInteger("Meta", 3);
        t.setString("Title", title);
        t.setInteger("LabelFormat", format);
        t.setFloat("OffsetX", 0.5f);
        t.setFloat("OffsetY", 1f);
        t.setFloat("OffsetZ", format < 2 ? 2f : 1f);
        final NBTTagList list = new NBTTagList();
        for (final NBTTagCompound i : icons) list.appendTag(i);
        t.setTag("Icons", list);
        return t;
    }

    private static NBTTagCompound root(final NBTTagCompound... labels) {
        final NBTTagCompound r = new NBTTagCompound();
        r.setInteger("Format", 1);
        final NBTTagList l = new NBTTagList();
        for (final NBTTagCompound t : labels) l.appendTag(t);
        r.setTag("Labels", l);
        return r;
    }

    @Test
    void decodesRecipesAndNames() {
        final NBTTagCompound t = label(
            1,
            "Smelter",
            3,
            icon(0, "a:in"),
            icon(16, "a:out"),
            icon(32 + 1, "a:in2"),
            icon(32 + 17, "missing:out2"));
        t.setInteger("Recipes", 2);
        final NBTTagList names = new NBTTagList();
        names.appendTag(new net.minecraft.nbt.NBTTagString("Iron"));
        names.appendTag(new net.minecraft.nbt.NBTTagString("Copper"));
        t.setTag("RecipeNames", names);
        final FakeItems items = new FakeItems();
        final List<Hologram> out = FhImport.readTag(root(t), -1, items);
        assertEquals(1, out.size());
        final Hologram h = out.get(0);
        assertEquals(-1, h.dim);
        assertEquals("Smelter", h.title);
        assertEquals("gregtech:gt.blockmachines", h.blockName);
        assertEquals(3, h.blockMeta);
        assertEquals(0.5f, h.offsetX);
        assertEquals(1f, h.offsetZ);
        assertEquals(2, h.recipes.size());
        assertEquals("Iron", h.recipes.get(0).name);
        assertEquals("a:in", items.name(h.recipes.get(0).inputs[0]));
        assertEquals("a:out", items.name(h.recipes.get(0).outputs[0]));
        assertEquals("a:in2", items.name(h.recipes.get(1).inputs[1]));
        assertNull(h.recipes.get(1).outputs[1]);
        assertEquals("Copper", h.recipes.get(1).name);
    }

    @Test
    void importedLabelsSitWhereTheOtherModDrewThem() {
        // Raw offsets (0.5, 1, 1), no face stored: face 3. The other mod's centre is block + (0.5, 1.85, 1.5) + raw.
        final Hologram a = FhImport.readTag(root(label(1, "T", 3, icon(0, "a:x"))), 0, new FakeItems())
            .get(0);
        assertEquals(3, a.face);
        assertArrayEquals(
            new double[] { 1.5 + 0.5, 64 + 1.85 + 1, 7 + 0.5 + 1 + 1 },
            HologramPlacement.anchor(a),
            1e-5);
        // A stored face is kept and the same place results.
        final NBTTagCompound t = label(1, "T", 3, icon(0, "a:x"));
        t.setInteger("PlacementFace", 5);
        final Hologram b = FhImport.readTag(root(t), 0, new FakeItems())
            .get(0);
        assertEquals(5, b.face);
        for (int i = 0; i < 3; i++) assertEquals(HologramPlacement.anchor(a)[i], HologramPlacement.anchor(b)[i], 1e-5);
        // A legacy label (Z stored with the 1 in it) lands at stored Z.
        final Hologram c = FhImport.readTag(root(label(1, "T", 1, icon(0, "a:x"))), 0, new FakeItems())
            .get(0);
        assertEquals(7 + 0.5 + 2, HologramPlacement.anchor(c)[2], 1e-5);
        // An untouched front preset with Y 0 gets its face back: face 4 is raw (-1, 0, -1).
        final NBTTagCompound p = label(1, "T", 3, icon(0, "a:x"));
        p.setFloat("OffsetX", -1f);
        p.setFloat("OffsetY", 0f);
        p.setFloat("OffsetZ", -1f);
        final Hologram d = FhImport.readTag(root(p), 0, new FakeItems())
            .get(0);
        assertEquals(4, d.face);
        assertEquals(0f, d.offsetX);
        assertEquals(0.5f, d.offsetY);
        assertEquals(0f, d.offsetZ);
    }

    @Test
    void legacyLabel() {
        final FakeItems items = new FakeItems();
        final List<Hologram> out = FhImport
            .readTag(root(label(2, "", 1, icon(0, "a:x"), icon(3, "a:y"), icon(6, "a:dropped"))), 0, items);
        final Hologram h = out.get(0);
        assertEquals(1f, h.offsetZ);
        assertEquals("a:x", items.name(h.recipes.get(0).inputs[0]));
        assertEquals("a:y", items.name(h.recipes.get(0).outputs[0]));
        assertEquals(1, h.recipes.size());
    }

    @Test
    void emptyLabelsAreSkipped() {
        assertTrue(
            FhImport.readTag(root(label(1, "", 3)), 0, new FakeItems())
                .isEmpty());
        assertTrue(
            FhImport.readTag(root(label(1, "", 3, icon(0, "missing:q"))), 0, new FakeItems())
                .isEmpty());
    }

    @Test
    void wrappedAndBadFormat() {
        final NBTTagCompound wrap = new NBTTagCompound();
        wrap.setTag("data", root(label(1, "T", 3)));
        assertEquals(
            1,
            FhImport.readTag(wrap, 0, new FakeItems())
                .size());
        final NBTTagCompound bad = root(label(1, "T", 3));
        bad.setInteger("Format", 2);
        assertThrows(IllegalArgumentException.class, () -> FhImport.readTag(bad, 0, new FakeItems()));
    }

    @Test
    void rawAndGzipFiles(@TempDir final File dir) throws Exception {
        final NBTTagCompound r = root(label(5, "Raw", 3));
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        CompressedStreamTools.write(r, new DataOutputStream(raw));
        final File a = new File(dir, "DIM0.dat");
        Files.write(a.toPath(), raw.toByteArray());
        final File b = new File(dir, "DIM-1.dat");
        try (GZIPOutputStream gz = new GZIPOutputStream(Files.newOutputStream(b.toPath()))) {
            gz.write(raw.toByteArray());
        }
        assertEquals(
            "Raw",
            FhImport.readFile(a, new FakeItems())
                .get(0).title);
        final List<Hologram> nether = FhImport.readFile(b, new FakeItems());
        assertEquals(-1, nether.get(0).dim);
        Files.write(new File(dir, "DIM7.dat").toPath(), new byte[] { 1, 2, 3 });
        assertNull(FhImport.readFile(new File(dir, "DIM7.dat"), new FakeItems()));
        assertNull(FhImport.readFile(new File(dir, "DIM8.dat"), new FakeItems()));
    }

    @Test
    void importsOnlyAbsentBlocksAndFallsBackToBak(@TempDir final File dir) throws Exception {
        final File folder = FhImport.folder(dir, true, "World1");
        folder.mkdirs();
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        CompressedStreamTools.write(root(label(1, "A", 3), label(2, "B", 3)), new DataOutputStream(raw));
        // main file is garbage; the .bak is good
        Files.write(new File(folder, "DIM0.dat").toPath(), new byte[] { 9, 9 });
        Files.write(new File(folder, "DIM0.dat.bak").toPath(), raw.toByteArray());
        final File save = new File(dir, "out/holograms.dat");
        final FakeItems items = new FakeItems();
        final HologramStore store = new HologramStore(() -> save, items);
        final Hologram mine = new Hologram(0, 1, 64, 7);
        mine.title = "mine";
        assertTrue(store.put(mine));
        final FhImport.Result r = FhImport.importInto(store, dir, true, "World1", items);
        assertTrue(r.found());
        assertEquals(1, r.imported());
        assertEquals(1, r.skipped());
        assertEquals("mine", store.at(0, 1, 64, 7).title);
        assertEquals("B", store.at(0, 2, 64, 7).title);
        assertFalse(
            FhImport.importInto(store, dir, true, "Nope", items)
                .found());
    }
}
