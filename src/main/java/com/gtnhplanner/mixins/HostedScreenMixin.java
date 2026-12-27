package com.gtnhplanner.mixins;

import net.minecraft.client.gui.GuiScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhplanner.ui.SecondWindow;

/** Draw the queued NEI label before Offscreen switches back to Minecraft's framebuffer. */
@Pseudo
@Mixin(targets = "com.sbancuz.offscreen.window.HostedScreen", remap = false)
public abstract class HostedScreenMixin {

    @Shadow
    public abstract GuiScreen getGuiScreen();

    @Inject(method = "dispose", at = @At("HEAD"), require = 0)
    private void gtnhplanner$releaseBoard(CallbackInfo ci) {
        SecondWindow.disposed(getGuiScreen());
    }

    @Inject(method = "draw", at = @At("RETURN"), require = 0)
    private void gtnhplanner$drawTooltip(CallbackInfo ci) {
        SecondWindow.drawHostedTooltip();
    }
}
