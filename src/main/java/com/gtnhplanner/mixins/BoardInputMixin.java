package com.gtnhplanner.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.cleanroommc.modularui.api.event.KeyboardInputEvent;
import com.cleanroommc.modularui.api.event.MouseInputEvent;
import com.cleanroommc.modularui.screen.ClientScreenHandler;
import com.gtnhplanner.ui.SecondWindow;

/** A hosted NEI page can leave ModularUI pointing at the main screen. Leave that event to NEI. */
@Mixin(value = ClientScreenHandler.class, remap = false)
public abstract class BoardInputMixin {

    @Inject(
        method = { "onGuiInputHigh", "onGuiInputLow(Lcom/cleanroommc/modularui/api/event/KeyboardInputEvent$Pre;)V" },
        at = @At("HEAD"),
        cancellable = true,
        require = 2,
        remap = false)
    private void gtnhplanner$recipeKey(KeyboardInputEvent.Pre event, CallbackInfo ci) {
        if (SecondWindow.onRecipePage(event.gui)) ci.cancel();
    }

    @Inject(
        method = "onGuiInputLow(Lcom/cleanroommc/modularui/api/event/MouseInputEvent$Pre;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false)
    private void gtnhplanner$recipeMouse(MouseInputEvent.Pre event, CallbackInfo ci) {
        if (SecondWindow.onRecipePage(event.gui)) ci.cancel();
    }
}
