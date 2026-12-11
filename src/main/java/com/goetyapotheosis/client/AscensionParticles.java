package com.goetyapotheosis.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;

/**
 * 祭坛法阵环 → 角色胸口的聚拢粒子（客户端）。
 * 不在此处刷 FLASH（避免角色周围大面积闪白）。
 */
public final class AscensionParticles {
    private AscensionParticles() {
    }

    public static void spawnClientParticles(Minecraft mc, BlockPos altarPos, int elapsed, int duration) {
        if (mc.level == null || mc.player == null) {
            return;
        }
        Vec3 chest = new Vec3(mc.player.getX(), mc.player.getY() + 1.2, mc.player.getZ());
        int ringCount = 8;
        for (int i = 0; i < ringCount; i++) {
            double angle = (elapsed * 0.15) + (Math.PI * 2 * i / ringCount);
            double radius = 2.5 + Math.sin(elapsed * 0.05 + i) * 0.3;
            double px = altarPos.getX() + 0.5 + Math.cos(angle) * radius;
            double pz = altarPos.getZ() + 0.5 + Math.sin(angle) * radius;
            double py = altarPos.getY() + 1.0 + Math.sin(elapsed * 0.08 + i) * 0.4;

            // 向胸口 lerp（保留原有效果）
            double progress = ((elapsed + i * 3) % 40) / 40.0;
            double x = lerp(px, chest.x, progress);
            double y = lerp(py, chest.y, progress);
            double z = lerp(pz, chest.z, progress);

            mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, 0.02, 0.0);
            mc.level.addParticle(ParticleTypes.CRIT, x, y, z, 0.0, 0.01, 0.0);
            if (progress > 0.85) {
                // 到达胸口：只用柔和粒子，去掉 FLASH
                mc.level.addParticle(ParticleTypes.CRIT, chest.x, chest.y, chest.z, 0.0, 0.05, 0.0);
                mc.level.addParticle(ParticleTypes.END_ROD, chest.x, chest.y, chest.z, 0.0, 0.02, 0.0);
                mc.level.addParticle(ParticleTypes.GLOW, chest.x, chest.y, chest.z, 0.0, 0.02, 0.0);
            }
        }

        // 周围粒子（围观者也可见的基础表现）
        if (elapsed % 20 == 0) {
            mc.level.addParticle(ParticleTypes.END_ROD,
                    altarPos.getX() + 0.5, altarPos.getY() + 2.0, altarPos.getZ() + 0.5,
                    0.0, 0.1, 0.0);
        }
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
