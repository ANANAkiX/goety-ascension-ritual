package com.goetyapotheosis.mixin;

import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 仪式中隐藏 Gui 渲染（HUD）。
 */
@Mixin(Gui.class)
public abstract class GuiMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void apotheosis$hideHud(net.minecraft.client.gui.GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        if (ClientRitualState.isCinematicOwner()) {
            ci.cancel();
        }
    }
}
