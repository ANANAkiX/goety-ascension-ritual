package com.goetyapotheosis.mixin;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.ritual.AscensionRitualManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 死亡入口：只标记 pending，不立刻开仪式（等「拥抱永恒」）。
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerDieMixin {

    @Inject(method = "die", at = @At("HEAD"))
    private void apotheosis$onDie(DamageSource source, CallbackInfo ci) {
        try {
            ServerPlayer self = (ServerPlayer) (Object) this;
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] ServerPlayer.die entered dim={} pos={} y={}",
                    self.level().dimension().location(),
                    self.blockPosition(),
                    String.format("%.1f", self.getY()));
            AscensionRitualManager.markPendingAscension(self, "ServerPlayer.die");
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] die mixin error", t);
        }
    }
}
