package com.goetyapotheosis.mixin;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.network.C2SEmbraceEternity;
import com.goetyapotheosis.network.NetworkHandler;
import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 「拥抱永恒」按钮真正按下时发 C2S。
 * TheEndDeathScreen 按钮 OnPress → m_279760_(Button)：只关界面，不发包。
 * 目标类在 RevelationFix 内，@Pseudo + remap=false。
 */
@Pseudo
@Mixin(targets = "com.mega.revelationfix.client.screen.TheEndDeathScreen", remap = false)
public class TheEndDeathScreenMixin {

    @Inject(method = "m_279760_", at = @At("HEAD"), remap = false)
    private void apotheosis$onEmbracePressed(Button button, CallbackInfo ci) {
        try {
            GoetyApotheosis.LOGGER.info("[apotheosis] Embrace button pressed on TheEndDeathScreen");
            NetworkHandler.CHANNEL.sendToServer(new C2SEmbraceEternity());
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] embrace button mixin error", t);
        }
    }
}
