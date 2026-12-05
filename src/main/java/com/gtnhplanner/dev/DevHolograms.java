package com.gtnhplanner.dev;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

import com.gtnhplanner.hologram.Hologram;
import com.gtnhplanner.hologram.HologramStore;
import com.gtnhplanner.ui.world.HologramOverlay;

/**
 * The dev harness's {@code call holograms}: look at what is in the world, make or remove one on the block looked at.
 */
final class DevHolograms {

    private DevHolograms() {}

    static Map<String, Object> handle(final Map<String, String> q) {
        final Minecraft mc = Minecraft.getMinecraft();
        final Map<String, Object> out = new LinkedHashMap<>();
        if (mc.theWorld == null || mc.thePlayer == null) {
            out.put("error", "no world");
            return out;
        }
        final int dim = mc.theWorld.provider.dimensionId;
        final HologramStore store = HologramStore.get();
        final MovingObjectPosition over = mc.objectMouseOver;
        final boolean onBlock = over != null && over.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK;
        if ("custom".equals(q.get("add"))) {
            if (!onBlock) {
                out.put("error", "look at a block");
                return out;
            }
            final Hologram h = new Hologram(dim, over.blockX, over.blockY, over.blockZ).withDefaults(
                com.gtnhplanner.ui.PlannerSettings.hologramDefaultColor(),
                com.gtnhplanner.ui.PlannerSettings.hologramDefaultOpacity());
            final Block b = mc.theWorld.getBlock(h.x, h.y, h.z);
            final Object name = Block.blockRegistry.getNameForObject(b);
            h.blockName = name == null ? "" : name.toString();
            h.blockMeta = mc.theWorld.getBlockMetadata(h.x, h.y, h.z);
            h.title = q.getOrDefault("title", "Test");
            final Hologram.Recipe r = new Hologram.Recipe();
            for (int i = 0; i < 9; i++) {
                final ItemStack s = mc.thePlayer.inventory.mainInventory[i];
                if (s != null) {
                    final ItemStack c = s.copy();
                    c.stackSize = 1;
                    if ("1".equals(q.get("in"))) r.inputs[0] = c;
                    else r.outputs[0] = c;
                    break;
                }
            }
            h.recipes.add(r);
            h.tier = q.getOrDefault("tier", "");
            h.count = Integer.parseInt(q.getOrDefault("count", "0"));
            out.put("added", store.put(h));
        }
        if ("1".equals(q.get("remove")) && onBlock) {
            final Hologram h = store.at(dim, over.blockX, over.blockY, over.blockZ);
            if (h != null) store.remove(h);
            out.put("removed", h != null);
        }
        final List<Map<String, Object>> list = new ArrayList<>();
        for (final Hologram h : store.inDim(dim)) {
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("pos", h.x + "," + h.y + "," + h.z);
            m.put("kind", h.isLinked() ? "linked" : "custom");
            m.put("name", h.isLinked() ? h.summary == null ? "?" : h.summary.name() : h.title);
            list.add(m);
        }
        out.put("holograms", list);
        final Hologram open = HologramOverlay.lookedAt();
        out.put("open", open == null ? null : open.x + "," + open.y + "," + open.z);
        return out;
    }
}
