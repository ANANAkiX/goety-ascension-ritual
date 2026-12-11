package com.goetyapotheosis.client;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.config.ApotheosisConfig;
import com.goetyapotheosis.network.S2CStartAscension;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;

/**
 * 客户端仪式状态：环绕镜头、黑幕、输入锁、结束文案。
 */
@OnlyIn(Dist.CLIENT)
public final class ClientRitualState {
    public static boolean active;
    public static boolean cinematic;
    public static int elapsed;
    public static int duration = 1200;
    public static BlockPos altarPos = BlockPos.ZERO;
    public static BlockPos spawnPos = BlockPos.ZERO;
    public static float blackAlpha;
    public static boolean showEndMessage;
    public static long endMessageUntil;
    public static String endMessage = "";
    /** 结束后短暂锁定第一人称，避免切回瞬间乱飘 */
    public static int firstPersonHold;
    /** 环绕相机是否已成功写入过（日志只打一次） */
    public static boolean orbitLogged;

    private ClientRitualState() {
    }

    public static void start(S2CStartAscension msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        active = true;
        cinematic = msg.cinematicOwner && ApotheosisConfig.ENABLE_CAMERA_CINEMATIC.get();
        elapsed = 0;
        duration = Math.max(20, msg.durationTicks);
        altarPos = msg.altarPos;
        spawnPos = msg.spawnPos;
        blackAlpha = 0.0F;
        showEndMessage = false;
        firstPersonHold = 0;
        orbitLogged = false;
        if (cinematic) {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }
        GoetyApotheosis.LOGGER.info(
                "[apotheosis] Client ritual start cinematic={} duration={} altar={}",
                cinematic, duration, altarPos);
    }

    public static void end(String message) {
        active = false;
        boolean wasCinematic = cinematic;
        cinematic = false;
        blackAlpha = 0.0F;
        elapsed = 0;
        Minecraft mc = Minecraft.getInstance();
        if (wasCinematic && mc.options != null) {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            firstPersonHold = 40;
        }
        if (message != null && !message.isEmpty()) {
            endMessage = message;
            showEndMessage = true;
            endMessageUntil = System.currentTimeMillis() + 5000L;
        }
    }

    /** 仪式中清空按键状态（应在 ClientTick START 调用，先于 LocalPlayer 处理输入） */
    public static void lockKeys() {
        Minecraft mc = Minecraft.getInstance();
        if (!isCinematicOwner() || !ApotheosisConfig.ENABLE_INPUT_LOCK.get()) {
            return;
        }
        var options = mc.options;
        options.keyUp.setDown(false);
        options.keyDown.setDown(false);
        options.keyLeft.setDown(false);
        options.keyRight.setDown(false);
        options.keyJump.setDown(false);
        options.keyShift.setDown(false);
        options.keySprint.setDown(false);
        options.keyAttack.setDown(false);
        options.keyUse.setDown(false);
        options.keyPickItem.setDown(false);
        for (var key : options.keyHotbarSlots) {
            key.setDown(false);
        }
        if (mc.player != null) {
            // 不锁实体 pitch/yaw：服务端已固定朝向，姿态由 HumanoidPoseMixin 处理。
            // 这里只避免鼠标把头甩飞——保持水平视线即可。
            mc.player.xRotO = 0.0F;
            mc.player.setXRot(0.0F);
        }
        if (mc.screen != null) {
            mc.setScreen(null);
        }
        if (options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK) {
            options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }
    }

    public static void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!active) {
            if (firstPersonHold > 0) {
                firstPersonHold--;
                if (mc.options != null) {
                    mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                }
            }
            if (showEndMessage && System.currentTimeMillis() > endMessageUntil) {
                showEndMessage = false;
            }
            return;
        }
        elapsed++;
        // 黑幕：仅首尾淡入淡出，中段保持低透明度
        int fade = 40;
        if (ApotheosisConfig.ENABLE_BLACK_OVERLAY.get()) {
            float maxDark = 0.35F;
            if (elapsed < fade) {
                blackAlpha = maxDark * (elapsed / (float) fade);
            } else if (elapsed > duration - fade) {
                blackAlpha = maxDark * Math.max(0.0F, (duration - elapsed) / (float) fade);
            } else {
                blackAlpha = maxDark;
            }
        } else {
            blackAlpha = 0.0F;
        }

        // END 相再锁一次（START 已锁过）
        lockKeys();

        if (ApotheosisConfig.ENABLE_PARTICLES.get() && mc.level != null && mc.player != null) {
            AscensionParticles.spawnClientParticles(mc, altarPos, elapsed, duration);
        }
    }

    /** 环绕进度 0..1，末段收拢 */
    public static float approachProgress() {
        int approach = ApotheosisConfig.APPROACH_TICKS.get();
        if (elapsed <= duration - approach) {
            return 0.0F;
        }
        float t = (elapsed - (duration - approach)) / (float) approach;
        return Math.min(1.0F, Math.max(0.0F, t));
    }

    /** 当前环绕半径 */
    public static double currentOrbitRadius() {
        double base = ApotheosisConfig.ORBIT_RADIUS.get();
        double approach = approachProgress();
        return base + (1.2 - base) * approach;
    }

    /** 当前相机高度相对祭坛顶（略抬高，便于把斜上方光环收入画面） */
    public static double currentOrbitHeight(double altarY) {
        double start = altarY + 6.5;
        double end = altarY + 2.2;
        double approach = approachProgress();
        return start + (end - start) * approach;
    }

    public static boolean isCinematicOwner() {
        return active && cinematic;
    }

    @Nullable
    public static Player localPlayer() {
        return Minecraft.getInstance().player;
    }
}
