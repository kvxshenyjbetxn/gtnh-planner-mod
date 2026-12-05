package com.gtnhplanner.hologram;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.gtnhplanner.GtnhPlanner;

/**
 * Brings in the labels the Factory Holograms mod saved for a world (docs/design/holograms.md): each becomes a custom
 * hologram on its block. Reads only; never writes in that mod's folder.
 */
public final class FhImport {

    private FhImport() {}

    static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private static final int SIDE = 16, PER_RECIPE = 32;
    private static final Pattern DIM_FILE = Pattern.compile("DIM(-?\\d+)\\.dat(\\.bak)?");

    /**
     * What an import did: holograms made, labels skipped (a hologram was there already), whether any file was found.
     */
    public record Result(int imported, int skipped, boolean found, int replaced) {

        public Result(final int imported, final int skipped, final boolean found) {
            this(imported, skipped, found, 0);
        }
    }

    // region keys and folders

    /**
     * The folder name for a world: SHA-256, lowercase hex, of {@code "singleplayer\0" + trim(folder)} or
     * {@code "server\0" + normalised(trim(address))}; null for a blank identity.
     */
    @Nullable
    public static String worldKey(final boolean singleplayer, @Nullable final String identity) {
        if (identity == null || identity.trim()
            .isEmpty()) return null;
        final String id = identity.trim();
        if (singleplayer) return hash("singleplayer\u0000" + id);
        return hash("server\u0000" + server(id));
    }

    /** A server address lowercased, its default port and a v6 address's brackets taken off. */
    static String server(final String trimmed) {
        String n = trimmed.toLowerCase(Locale.ROOT);
        if (n.startsWith("[")) {
            final int end = n.indexOf(']');
            if (end > 1) {
                final String suffix = n.substring(end + 1);
                if (suffix.isEmpty() || ":25565".equals(suffix)) n = n.substring(1, end);
            }
        } else if (n.indexOf(':') == n.lastIndexOf(':') && n.endsWith(":25565")) {
            n = n.substring(0, n.length() - 6);
        }
        return n;
    }

    private static String hash(final String s) {
        try {
            final byte[] d = MessageDigest.getInstance("SHA-256")
                .digest(s.getBytes(StandardCharsets.UTF_8));
            final StringBuilder b = new StringBuilder();
            for (final byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16))
                .append(Character.forDigit(x & 15, 16));
            return b.toString();
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Where Factory Holograms keeps a world's labels; null for a blank identity. */
    @Nullable
    public static File folder(final File mcDataDir, final boolean singleplayer, @Nullable final String identity) {
        final String key = worldKey(singleplayer, identity);
        if (key == null) return null;
        return new File(
            new File(new File(mcDataDir, "factoryholograms"), singleplayer ? "singleplayer" : "servers"),
            key);
    }

    // endregion

    // region decoding

    /**
     * The holograms in a file ({@code DIM<n>.dat}, the dimension from its name); null when it is missing or will not
     * decode.
     */
    @Nullable
    public static List<Hologram> readFile(final File f) {
        return readFile(f, HologramNbt.GAME);
    }

    @Nullable
    public static List<Hologram> readFile(final File f, final HologramNbt.Items items) {
        if (!f.isFile()) return null;
        final Matcher m = DIM_FILE.matcher(f.getName());
        if (!m.matches()) return null;
        try {
            if (Files.size(f.toPath()) > MAX_FILE_BYTES) throw new IOException("File over 16 MiB");
            byte[] bytes;
            try (InputStream in = Files.newInputStream(f.toPath())) {
                bytes = bounded(in);
            }
            if (bytes.length >= 2 && (bytes[0] & 255) == 0x1f && (bytes[1] & 255) == 0x8b) {
                try (InputStream gz = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                    bytes = bounded(gz);
                }
            }
            final NBTTagCompound root = CompressedStreamTools.func_152456_a(
                new DataInputStream(new ByteArrayInputStream(bytes)),
                new NBTSizeTracker(MAX_FILE_BYTES));
            return readTag(root, Integer.parseInt(m.group(1)), items);
        } catch (final IOException | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not read Factory Holograms' file {}", f, e);
            return null;
        }
    }

    private static byte[] bounded(final InputStream in) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (n > MAX_FILE_BYTES - out.size()) throw new IOException("NBT over 16 MiB");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    public static List<Hologram> readTag(final NBTTagCompound root, final int dim) {
        return readTag(root, dim, HologramNbt.GAME);
    }

    /**
     * The labels of a root tag ({@code Labels}, or under {@code data}) as holograms; throws on a Format it does not
     * know.
     */
    public static List<Hologram> readTag(NBTTagCompound root, final int dim, final HologramNbt.Items items) {
        checkFormat(root);
        if (!root.hasKey("Labels") && root.hasKey("data", 10)) root = root.getCompoundTag("data");
        checkFormat(root);
        final List<Hologram> out = new ArrayList<>();
        if (!root.hasKey("Labels", 9)) return out;
        final NBTTagList labels = root.getTagList("Labels", 10);
        for (int i = 0; i < Math.min(Hologram.MAX_PER_WORLD, labels.tagCount()); i++) {
            final Hologram h = label(labels.getCompoundTagAt(i), dim, items);
            if (h != null) out.add(h);
        }
        return out;
    }

    private static void checkFormat(final NBTTagCompound root) {
        if (root.hasKey("Format") && (!root.hasKey("Format", 3) || root.getInteger("Format") != 1))
            throw new IllegalArgumentException("Unsupported Format");
    }

    @Nullable
    private static Hologram label(final NBTTagCompound t, final int dim, final HologramNbt.Items items) {
        if (!t.hasKey("x", 3) || !t.hasKey("y", 3) || !t.hasKey("z", 3)) return null;
        final int y = t.getInteger("y");
        if (y < 0 || y > 255) return null;
        final Hologram h = new Hologram(dim, t.getInteger("x"), y, t.getInteger("z"));
        final boolean legacy = t.getInteger("LabelFormat") < 2;
        h.title = HologramNbt.bound(t.getString("Title"), Hologram.MAX_TITLE);
        h.blockName = HologramNbt.bound(t.getString("Block"), HologramNbt.MAX_NAME);
        h.blockMeta = t.getInteger("Meta");
        // Factory Holograms draws a label at its block's anchor plus (X, Y, Z + 1) from the stored offsets (a legacy
        // label stored Z with that 1 in it already); its editor shows them from the face's front point.
        final float rawX = t.getFloat("OffsetX"), rawY = t.getFloat("OffsetY");
        final float rawZ = t.getFloat("OffsetZ") - (legacy ? 1f : 0f);
        int face = 3;
        if (t.hasKey("PlacementFace", 3)) {
            final int f = t.getInteger("PlacementFace");
            if (f >= 2 && f <= 5) face = f;
        } else if (!legacy) {
            // As that mod does: an untouched front preset saved with Y 0 gets its face back.
            for (int f = 2; f <= 5; f++) {
                final float[] base = HologramPlacement.front(f);
                if (rawX == base[0] && rawY == 0f && rawZ == base[2] - 1f) {
                    face = f;
                    break;
                }
            }
        }
        final float[] front = HologramPlacement.front(face);
        h.face = face;
        h.offsetX = Hologram.clampOffset(rawX - front[0]);
        h.offsetY = Hologram.clampOffset(rawY - front[1]);
        h.offsetZ = Hologram.clampOffset(rawZ + 1f - front[2]);

        final ItemStack[] icons = new ItemStack[Hologram.MAX_RECIPES * PER_RECIPE];
        final NBTTagList list = t.getTagList("Icons", 10);
        int highest = -1;
        for (int i = 0; i < Math.min(icons.length, list.tagCount()); i++) {
            final NBTTagCompound e = list.getCompoundTagAt(i);
            int slot = e.getByte("Slot") & 255;
            if (legacy) {
                if (slot >= 6) continue;
                slot = slot < 3 ? slot : SIDE + slot - 3;
            }
            if (slot >= icons.length) continue;
            final ItemStack s = items.read(e);
            if (s == null) continue;
            icons[slot] = s;
            highest = Math.max(highest, slot);
        }
        final String[] names = new String[Hologram.MAX_RECIPES];
        int highestNamed = -1;
        if (t.hasKey("RecipeNames", 9)) {
            final NBTTagList nl = t.getTagList("RecipeNames", 8);
            for (int r = 0; r < Math.min(Hologram.MAX_RECIPES, nl.tagCount()); r++) {
                names[r] = HologramNbt.bound(nl.getStringTagAt(r), Hologram.MAX_RECIPE_NAME);
                if (!names[r].isEmpty()) highestNamed = r;
            }
        }
        if (h.title.isEmpty() && highest < 0) return null;
        final int stored = t.hasKey("Recipes", 3) ? t.getInteger("Recipes") : 1;
        final int recipes = Math.max(
            1,
            Math.min(
                Hologram.MAX_RECIPES,
                Math.max(Math.max(stored, highestNamed + 1), highest < 0 ? 1 : highest / PER_RECIPE + 1)));
        for (int r = 0; r < recipes; r++) {
            final Hologram.Recipe rec = new Hologram.Recipe();
            rec.name = names[r] == null ? "" : names[r];
            for (int k = 0; k < SIDE; k++) {
                rec.inputs[k] = icons[r * PER_RECIPE + k];
                rec.outputs[k] = icons[r * PER_RECIPE + SIDE + k];
            }
            h.recipes.add(rec);
        }
        return h;
    }

    // endregion

    // region import

    public static Result importInto(final HologramStore store, final File mcDataDir, final boolean singleplayer,
        @Nullable final String identity) {
        return importInto(store, mcDataDir, singleplayer, identity, HologramNbt.GAME);
    }

    public static Result importInto(final HologramStore store, final File mcDataDir, final boolean singleplayer,
        @Nullable final String identity, final HologramNbt.Items items) {
        return importInto(store, mcDataDir, singleplayer, identity, items, -1, 100);
    }

    /** Factory Holograms' labels carry no colour, so each import takes the colour and opacity given (the gear's). */
    public static Result importInto(final HologramStore store, final File mcDataDir, final boolean singleplayer,
        @Nullable final String identity, final HologramNbt.Items items, final int color, final int opacity) {
        return importInto(store, mcDataDir, singleplayer, identity, items, color, opacity, false);
    }

    /** With {@code replace}, a custom hologram already on a block Factory Holograms has a label for is replaced. */
    public static Result importInto(final HologramStore store, final File mcDataDir, final boolean singleplayer,
        @Nullable final String identity, final HologramNbt.Items items, final int color, final int opacity,
        final boolean replace) {
        final File dir = folder(mcDataDir, singleplayer, identity);
        final File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return new Result(0, 0, false);
        final TreeSet<Integer> dims = new TreeSet<>();
        for (final File f : files) {
            final Matcher m = DIM_FILE.matcher(f.getName());
            if (m.matches() && f.isFile()) dims.add(Integer.parseInt(m.group(1)));
        }
        if (dims.isEmpty()) return new Result(0, 0, false);
        final List<Hologram> all = new ArrayList<>();
        for (final int dim : dims) {
            List<Hologram> read = readFile(new File(dir, "DIM" + dim + ".dat"), items);
            if (read == null) read = readFile(new File(dir, "DIM" + dim + ".dat.bak"), items);
            if (read != null) all.addAll(read);
        }
        for (final Hologram h : all) h.withDefaults(color, opacity);
        if (replace) {
            final int[] r = store.addOrReplaceCustom(all);
            return new Result(r[0], all.size() - r[0] - r[1], true, r[1]);
        }
        final int imported = store.addAbsent(all);
        return new Result(imported, all.size() - imported, true);
    }

    /** Imports this world's labels: the integrated server's folder name in single player, else the server's address. */
    public static Result importCurrentWorld() {
        return importCurrentWorld(false);
    }

    /** As {@link #importCurrentWorld()}; with {@code replace}, custom holograms on those blocks are replaced. */
    public static Result importCurrentWorld(final boolean replace) {
        final Minecraft mc = Minecraft.getMinecraft();
        final boolean single = mc.isSingleplayer();
        final String identity;
        if (single) {
            if (mc.getIntegratedServer() == null) return new Result(0, 0, false);
            identity = mc.getIntegratedServer()
                .getFolderName();
        } else {
            final ServerData server = mc.func_147104_D();
            if (server == null) return new Result(0, 0, false);
            identity = server.serverIP;
        }
        return importInto(
            HologramStore.get(),
            mc.mcDataDir,
            single,
            identity,
            HologramNbt.GAME,
            com.gtnhplanner.ui.PlannerSettings.hologramDefaultColor(),
            com.gtnhplanner.ui.PlannerSettings.hologramDefaultOpacity(),
            replace);
    }

    // endregion
}
