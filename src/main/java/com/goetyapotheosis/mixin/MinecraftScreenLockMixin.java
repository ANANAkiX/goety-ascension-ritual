package com.goetyapotheosis.mixin;

import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 仪式中阻止打开任何 Screen（含 ESC 菜单、背包）。
 * Minecraft#setScreen 在 1.20.1 返回 void。
 */
@Mixin(Minecraft.class)
public class MinecraftScreenLockMixin {

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void apotheosis$blockScreens(net.minecraft.client.gui.screens.Screen screen, CallbackInfo ci) {
        if (ClientRitualState.isCinematicOwner() && screen != null) {
            ci.cancel();
        }
    }
}
