package com.gtnhplanner.hologram;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Tasks;
import com.gtnhplanner.data.flowchart.balancer.Severity;
import com.gtnhplanner.ui.BoardSession;
import com.gtnhplanner.ui.Planner;
import com.gtnhplanner.ui.theme.Hyb;
import com.gtnhplanner.ui.world.PlanSnapshot;
import com.gtnhplanner.ui.world.WorldView;

import cpw.mods.fml.common.registry.GameData;

/**
 * Sneak + J on a block (docs/design/holograms.md): finds the block, then opens the planner in pick mode (a banner, a
 * click on a card makes or relinks the block's hologram), or the editor for a custom one. Modelled on
 * {@code LinkTarget}; ticked from its tick handler.
 */
public final class HologramCardPick {

    /** Furthest block a press reaches, in blocks from the eye. */
    public static final double REACH = 6.0;

    /** The block being given a hologram, what it is, and the hologram it has now (or null). */
    public record Target(int dim, int x, int y, int z, String blockName, int meta, @Nullable ItemStack item,
        @Nullable Hologram existing, int face) {

        /** A hologram of this block, the one it has or a new one (nothing kept until it is put). */
        public Hologram hologram() {
            if (existing != null) return existing;
            final Hologram h = new Hologram(dim, x, y, z).withDefaults(
                com.gtnhplanner.ui.PlannerSettings.hologramDefaultColor(),
                com.gtnhplanner.ui.PlannerSettings.hologramDefaultOpacity());
            h.face = face;
            h.blockName = blockName;
            h.blockMeta = meta;
            return h;
        }

        boolean existingLinked() {
            return existing != null && existing.isLinked();
        }
    }

    @Nullable
    private static Target target;
    private static boolean closing;

    private HologramCardPick() {}

    public static boolean active() {
        return target != null;
    }

    @Nullable
    public static Target target() {
        return target;
    }

    /** Whether the banner offers Remove hologram. */
    public static boolean canRemove() {
        return target != null && target.existingLinked();
    }

    // region from the world

    /** The block under the crosshair, within reach, as a target; null when there is none to give a hologram. */
    @Nullable
    public static Target lookedAt() {
        final Minecraft mc = Minecraft.getMinecraft();
        final EntityLivingBase eye = mc.renderViewEntity;
        final MovingObjectPosition hit = mc.objectMouseOver;
        final World world = mc.theWorld;
        if (world == null || eye == null || hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK)
            return null;
        if (hit.hitVec != null && hit.hitVec.distanceTo(eye.getPosition(1f)) > REACH) return null;
        final int x = hit.blockX, y = hit.blockY, z = hit.blockZ;
        if (!world.blockExists(x, y, z) || world.isAirBlock(x, y, z)) return null;
        final Block block = world.getBlock(x, y, z);
        final String name = GameData.getBlockRegistry()
            .getNameForObject(block);
        if (name == null || name.isEmpty()) return null;
        final int meta = world.getBlockMetadata(x, y, z);
        final int dim = world.provider.dimensionId;
        final Item item = Item.getItemFromBlock(block);
        return new Target(
            dim,
            x,
            y,
            z,
            name,
            meta,
            item == null ? null : new ItemStack(item, 1, meta),
            HologramStore.get()
                .at(dim, x, y, z),
            HologramPlacement.horizontalFace(hit.sideHit, eye.posX - x - 0.5, eye.posZ - z - 0.5));
    }

    /** Sneak + J: what the block under the crosshair needs (docs: making and editing). */
    public static void beginForCrosshair() {
        final Target t = lookedAt();
        if (t == null) return;
        final Hologram existing = t.existing();
        if (existing != null) {
            HologramEditor.open(existing, null, hasPlans());
            return;
        }
        if (!hasPlans()) {
            HologramEditor.open(t.hologram(), null, false);
            return;
        }
        begin(t);
    }

    /** Pick mode on this block: the planner opens, on the hologram's own card when it has one. */
    public static void begin(final Target t) {
        target = t;
        closing = false;
        final com.gtnhplanner.ui.BoardScreen board = Planner.open();
        if (t.existingLinked() && board != null) board.session()
            .openLink(t.existing().link);
    }

    public static boolean hasPlans() {
        return !Plan.getInstance()
            .getGraphs()
            .isEmpty();
    }

    // endregion

    public static void cancel() {
        target = null;
    }

    /** A click on a card in pick mode: the block's hologram is made, or taken to this card. */
    public static void choose(final BoardSession session, final Node card) {
        final Target t = target;
        if (t == null) return;
        final Hologram h = t.hologram();
        final Tasks.Link was = h.link;
        final Summary oldSummary = h.summary;
        h.link = session.linkOf(card.id);
        h.blockName = t.blockName();
        h.blockMeta = t.meta();
        h.title = "";
        h.recipes.clear();
        final PlanSnapshot snap = PlanSnapshot.latest();
        final PlanSnapshot.Card shown = snap == null || snap.graph() != session.graph() ? null : snap.cardOf(card.id);
        h.summary = shown == null ? null : Summary.of(shown);
        if (!HologramStore.get()
            .put(h)) {
            h.link = was;
            h.summary = oldSummary;
            session.flash(Severity.WARN, "Too many holograms here");
            com.gtnhplanner.ui.sound.Sfx.DENY.play();
            return;
        }
        WorldView.say(
            "Hologram on " + (t.item() == null ? "the block"
                : t.item()
                    .getDisplayName()));
        Hyb.click();
        cancel();
        closing = true;
    }

    /** The banner's Custom hologram: the editor on this block, a linked one turned custom (its title from the card). */
    public static void customHologram() {
        final Target t = target;
        if (t == null) return;
        cancel();
        final Hologram h = t.hologram();
        final String title = h.isLinked() && h.summary != null ? h.summary.name() : null;
        HologramEditor.open(h, title, hasPlans());
    }

    /** The banner's Remove hologram. */
    public static void removeHologram() {
        final Target t = target;
        if (t == null || t.existing() == null) return;
        HologramStore.get()
            .remove(t.existing());
        WorldView.say("Hologram removed");
        Hyb.click();
        cancel();
        closing = true;
    }

    /**
     * From the planner's client tick: back to the world after a pick, and out of pick mode once the planner is gone.
     */
    public static void tick() {
        final Minecraft mc = Minecraft.getMinecraft();
        if (closing) {
            closing = false;
            if (Planner.isPlanner(mc.currentScreen)) mc.displayGuiScreen(null);
        }
        if (target != null && mc.currentScreen == null) cancel();
    }
}
