package com.goetyapotheosis.mixin;

import com.goetyapotheosis.client.ClientRitualState;
import com.goetyapotheosis.config.ApotheosisConfig;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 环绕镜头：注入 setup / tick 的 TAIL。
 * priority 必须低于 EndingLibrary CameraMixin 的 -1000（数值更小=更晚应用=同点位更后执行），
 * 否则会被 EL 在 TAIL 再盖回第三人称跟拍。
 */
@Mixin(value = Camera.class, priority = -2000)
public abstract class CameraMixin {

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    private Entity entity;

    private boolean apotheosis$loggedOrbit;

    @Inject(method = "setup", at = @At("TAIL"))
    private void apotheosis$orbitSetup(BlockGetter level, Entity entity, boolean detached, boolean inverse, float partialTick, CallbackInfo ci) {
        apotheosis$applyOrbit(entity, partialTick);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void apotheosis$orbitTick(CallbackInfo ci) {
        Entity entity = this.entity;
        if (entity != null) {
            apotheosis$applyOrbit(entity, 0.0F);
        }
    }

    private void apotheosis$applyOrbit(Entity entity, float partialTick) {
        if (!ClientRitualState.isCinematicOwner() || !ApotheosisConfig.ENABLE_CAMERA_CINEMATIC.get()) {
            return;
        }
        if (!(entity instanceof Player player)) {
            return;
        }

        double altarX = ClientRitualState.altarPos.getX() + 0.5;
        double altarY = ClientRitualState.altarPos.getY();
        double altarZ = ClientRitualState.altarPos.getZ() + 0.5;

        double period = Math.max(20, ApotheosisConfig.ORBIT_PERIOD_TICKS.get());
        double t = (ClientRitualState.elapsed + partialTick) / period;
        double angle = t * Math.PI * 2.0;

        double radius = ClientRitualState.currentOrbitRadius();
        double camY = ClientRitualState.currentOrbitHeight(altarY);

        double approach = ClientRitualState.approachProgress();
        double cx = altarX + (player.getX() - altarX) * approach * 0.85;
        double cz = altarZ + (player.getZ() - altarZ) * approach * 0.85;
        double cy = camY + ((player.getY() + 1.2) - camY) * approach * 0.5;

        double camX = cx + Math.cos(angle) * radius;
        double camZ = cz + Math.sin(angle) * radius;

        this.setPosition(camX, cy, camZ);

        double dx = player.getX() - camX;
        double dy = (player.getY() + 1.0) - cy;
        double dz = player.getZ() - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));
        this.setRotation(yaw, pitch);

        if (!apotheosis$loggedOrbit) {
            apotheosis$loggedOrbit = true;
            com.goetyapotheosis.GoetyApotheosis.LOGGER.info(
                    "[apotheosis] orbit camera applied first frame at ({}, {}, {}) angle={}",
                    camX, camY, camZ, angle);
        }
    }
}
