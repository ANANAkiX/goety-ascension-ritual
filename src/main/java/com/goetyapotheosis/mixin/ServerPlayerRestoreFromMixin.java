package com.goetyapotheosis.mixin;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.ritual.AscensionRitualManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 重生副本创建时：若已点过「拥抱永恒」且 pending，立刻开仪式。
 */
@Mixin(ServerPlayer.class)
public class ServerPlayerRestoreFromMixin {

    @Inject(method = "restoreFrom", at = @At("RETURN"))
    private void apotheosis$afterRestore(ServerPlayer oldPlayer, boolean keepEverything, CallbackInfo ci) {
        try {
            ServerPlayer self = (ServerPlayer) (Object) this;
            AscensionRitualManager.onAfterRespawn(self);
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] restoreFrom error", t);
        }
    }
}
