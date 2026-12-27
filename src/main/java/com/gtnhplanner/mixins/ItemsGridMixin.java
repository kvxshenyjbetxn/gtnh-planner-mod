package com.gtnhplanner.mixins;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhplanner.ui.SecondWindow;

import codechicken.nei.ItemsGrid;

/** NEI's cached framebuffer belongs to the main window. Draw the hosted grid directly. */
@Mixin(value = ItemsGrid.class, remap = false)
public abstract class ItemsGridMixin {

    @Inject(method = "getGridRenderingCacheMode", at = @At("HEAD"), cancellable = true, remap = false)
    private void gtnhplanner$hostedGrid(CallbackInfoReturnable<Integer> cir) {
        if (SecondWindow.hosted(Minecraft.getMinecraft().currentScreen)) cir.setReturnValue(0);
    }
}
