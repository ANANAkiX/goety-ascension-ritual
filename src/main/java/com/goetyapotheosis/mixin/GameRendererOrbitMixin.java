package com.goetyapotheosis.mixin;

import com.goetyapotheosis.client.ClientRitualState;
import com.goetyapotheosis.config.ApotheosisConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在 GameRenderer 调用 Camera.setup 之后立刻改写相机。
 * leawind 第三人称 / EndingLibrary 会在 setup 内或之后覆盖位置，
 * 只有在 setup AFTER 注入才能稳定抢到最终画面用的相机。
 * 注意：本环境 renderLevel 描述符为 (float, long, PoseStack)。
 */
@Mixin(GameRenderer.class)
public class GameRendererOrbitMixin {

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
                    shift = At.Shift.AFTER
            )
    )
    private void apotheosis$orbitAfterSetup(float partialTick, long nanoTime, PoseStack poseStack, CallbackInfo ci) {
        if (!ClientRitualState.isCinematicOwner() || !ApotheosisConfig.ENABLE_CAMERA_CINEMATIC.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        Entity entity = camera.getEntity();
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

        CameraOrbitInvoker invoker = (CameraOrbitInvoker) (Object) camera;
        invoker.apotheosis$setPosition(camX, cy, camZ);

        // 注视点：在玩家胸口与斜上方光环之间抬高，避免光环在画框外
        double haloY = player.getY() + 10.0;
        double lookX = player.getX();
        double lookY = player.getY() + 1.2 + (haloY - (player.getY() + 1.2)) * 0.40;
        double lookZ = player.getZ();

        double dx = lookX - camX;
        double dy = lookY - cy;
        double dz = lookZ - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));
        invoker.apotheosis$setRotation(yaw, pitch);

        if (!ClientRitualState.orbitLogged) {
            ClientRitualState.orbitLogged = true;
            com.goetyapotheosis.GoetyApotheosis.LOGGER.info(
                    "[apotheosis] GameRenderer orbit applied ({}, {}, {}) lookY={} angle={}",
                    camX, cy, camZ, lookY, angle);
        }
    }
}
