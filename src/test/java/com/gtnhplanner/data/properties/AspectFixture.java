package com.gtnhplanner.data.properties;

import java.util.BitSet;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.aspectrecipeindex.ModItems;
import com.gtnewhorizons.aspectrecipeindex.common.items.ItemAspect;

/** ARI's normal display name needs a player. The isolated Forge registry has none. */
public final class AspectFixture {

    private AspectFixture() {}

    public static void register() {
        if (Item.itemRegistry.getObject("aspectrecipeindex:aspect") != null) return;
        ModItems.itemAspect = new ItemAspect() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return ItemAspect.getAspect(stack)
                    .getName();
            }
        };
        // With no active mod container Forge would prefix every name with minecraft.
        try {
            final var add = Item.itemRegistry.getClass()
                .getDeclaredMethod("add", int.class, String.class, Object.class, BitSet.class);
            add.setAccessible(true);
            add.invoke(Item.itemRegistry, 10000, "aspectrecipeindex:aspect", ModItems.itemAspect, new BitSet());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
