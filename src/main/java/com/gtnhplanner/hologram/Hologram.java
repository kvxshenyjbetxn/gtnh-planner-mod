package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.data.flowchart.Tasks;

/**
 * A panel on a real block (docs/design/holograms.md): a link to a plan's card, or the player's own title and recipes.
 * Mutable; the {@link HologramStore} keeps one per block and must be told ({@link HologramStore#changed()}) of any
 * edit.
 */
public final class Hologram {

    public static final int MAX_PER_WORLD = 4096, MAX_PER_CHUNK = 64;
    /** Blocks above the block's floor where the panel's anchor sits. */
    public static final float ANCHOR_Y = 1.85f;
    public static final float MAX_OFFSET = 32f;
    public static final int MAX_TITLE = 64, MAX_RECIPES = 8, MAX_RECIPE_NAME = 32, SLOTS = 16;

    /** One recipe of a custom hologram: a name and up to 16 input and 16 output icons (size 1; null is empty). */
    public static final class Recipe {

        public String name = "";
        public ItemStack[] inputs = new ItemStack[SLOTS];
        public ItemStack[] outputs = new ItemStack[SLOTS];
    }

    public int dim, x, y, z;
    public String blockName = "";
    public int blockMeta;
    public float offsetX, offsetY, offsetZ;
    /**
     * The block face (2 north, 3 south, 4 west, 5 east) the hologram was placed on: its offsets are measured from the
     * point in front of that face ({@link HologramPlacement}). -1 for none: offsets from the block's own anchor.
     */
    public int face = -1;
    /** The card this shows, or null for a custom hologram. */
    @Nullable
    public Tasks.Link link;
    public String title = "";
    public final List<Recipe> recipes = new ArrayList<>();
    /** A custom hologram's tier name ("LV", "EV"...), "" for none. */
    public String tier = "";
    /** A custom hologram's machine count, 0 for none. */
    public int count;
    /** Whether lines to matching holograms are drawn from and to this one. */
    public boolean showLinks = true;
    /** The panel's own colour as 0xRRGGBB, -1 for the standard look. */
    public int color = -1;
    /** How solid the panel's background and frame are, in percent (10 to 100). */
    public int opacity = 100;
    /** The linked card as last seen; null until known. */
    @Nullable
    public Summary summary;

    public Hologram() {}

    public Hologram(final int dim, final int x, final int y, final int z) {
        this.dim = dim;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public boolean isLinked() {
        return link != null;
    }

    /** Offsets and texts brought within their limits. */
    public void clamp() {
        if (color < -1) color = -1;
        color = color < 0 ? -1 : color & 0xFFFFFF;
        opacity = HologramColors.clampOpacity(opacity);
        offsetX = clampOffset(offsetX);
        offsetY = clampOffset(offsetY);
        offsetZ = clampOffset(offsetZ);
        if (face < 2 || face > 5) face = -1;
        if (title == null) title = "";
        if (title.length() > MAX_TITLE) title = title.substring(0, MAX_TITLE);
        while (recipes.size() > MAX_RECIPES) recipes.remove(recipes.size() - 1);
        for (final Recipe r : recipes) {
            if (r.name == null) r.name = "";
            if (r.name.length() > MAX_RECIPE_NAME) r.name = r.name.substring(0, MAX_RECIPE_NAME);
        }
    }

    public static float clampOffset(final float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, v));
    }

    /** Takes the colour and opacity new holograms start with (the gear's), passed in so this stays headless. */
    public Hologram withDefaults(final int defaultColor, final int defaultOpacity) {
        color = defaultColor < 0 ? -1 : defaultColor & 0xFFFFFF;
        opacity = HologramColors.clampOpacity(defaultOpacity);
        return this;
    }

    /** A key for the block, for map lookups. */
    public long key() {
        return key(dim, x, y, z);
    }

    /** x and z 26 bits each, y 8 bits, dimension the rest (hashed in; collisions need dimensions 2^30 apart). */
    public static long key(final int dim, final int x, final int y, final int z) {
        return ((long) (x & 0x3FFFFFF)) | ((long) (z & 0x3FFFFFF) << 26)
            | ((long) (y & 0xFF) << 52)
            | ((long) (dim & 0xF) << 60);
    }

    /** The chunk the block is in, as a key. */
    public static long chunkKey(final int dim, final int x, final int z) {
        return ((long) (x >> 4) & 0xFFFFFFFL) | (((long) (z >> 4) & 0xFFFFFFFL) << 28) | ((long) (dim & 0xFF) << 56);
    }
}
