package com.gtnhplanner.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhplanner.ui.SecondWindow;

/** Both windows remember their last pointer, but Chromatic Tooltips shares one pending label and page. */
@Pseudo
@Mixin(targets = "com.slprime.chromatictooltips.TooltipHandler", remap = false)
public abstract class ChromaticTooltipMixin {

    @Inject(
        method = { "drawHoveringText(Lcom/slprime/chromatictooltips/api/TooltipRequest;)V", "drawLastTooltip()V" },
        at = @At("HEAD"),
        cancellable = true,
        require = 0)
    private static void gtnhplanner$ignoreInactivePointer(CallbackInfo ci) {
        if (SecondWindow.inactivePointer()) ci.cancel();
    }
}
