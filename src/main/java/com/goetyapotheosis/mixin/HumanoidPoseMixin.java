package com.goetyapotheosis.mixin;

import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 仪式全程姿态，由 Blender 设计稿驱动（research/ascension_pose_design.blend + ascension_pose_params.json）。
 * 单条曲线 p = elapsed/duration 覆盖全程，与服务端 20/60/20 垂直时间线对齐：
 *   0~0.20 缓升展臂 → 0.20~0.90 悬浮保持 → 0.90~1.0 收势回落。
 * 叠加 8s / 12.5s 慢周期呼吸微动；结尾收近自然站姿，仪式结束切回原版姿态无跳变。
 * body 轴点在颈部，后仰时按 Δ=W−R·W 平移上半身做腰部补偿，避免腰腹与髋部割裂。
 * priority=-10000：在 player-animation-lib 之后，RETURN 最后执行。
 * 同步 sleeve/hat/jacket。
 */
@Mixin(value = PlayerModel.class, priority = -10000)
public abstract class HumanoidPoseMixin {

    /** 锚点表 {p0, v0, p1, v1, ...}，p ∈ [0,1]，与 Blender 设计稿逐值一致；时间线 20/60/20 */
    private static final float[] ARM_X = {
            0F, -0.10F, 0.20F, -0.30F, 0.90F, -0.30F, 1F, -0.06F};
    private static final float[] ARM_RZ = {
            0F, 0.12F, 0.20F, 1.35F, 0.90F, 1.35F, 1F, 0.35F};
    private static final float[] ARM_LZ = {
            0F, -0.12F, 0.20F, -1.35F, 0.90F, -1.35F, 1F, -0.35F};
    private static final float[] BODY_X = {
            0F, 0F, 0.20F, -0.28F, 0.90F, -0.28F, 1F, -0.03F};
    private static final float[] HEAD_X = {
            0F, 0F, 0.20F, -0.18F, 0.90F, -0.18F, 1F, -0.06F};
    private static final float[] LEG_X = {
            0F, 0F, 0.20F, 0.18F, 0.90F, 0.18F, 1F, 0.02F};
    private static final float[] LEG_Z = {
            0F, 0.02F, 0.20F, 0.08F, 1F, 0.03F};

    /** 本 mixin 是否改写过部件轴点；结束时需要还原，避免污染其它动画 mod */
    private static boolean bodyPivotShifted;
    /** 启动时记录的原始轴点（body/head/hat/jacket/双臂/双袖 × xyz），兼容 slim 模型等差异 */
    private static float[] storedPivots;

    @Inject(method = "setupAnim", at = @At("RETURN"))
    private void apotheosis$ritualPose(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                       float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!ClientRitualState.active) {
            restoreBodyPivot();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != entity) {
            return;
        }

        PlayerModel<?> model = (PlayerModel<?>) (Object) this;

        int elapsed = ClientRitualState.elapsed;
        int duration = Math.max(1, ClientRitualState.duration);
        float p = Mth.clamp(elapsed / (float) duration, 0.0F, 1.0F);
        float t = elapsed / 20.0F;
        float sway = Mth.sin(t * ((float) Math.PI * 2.0F / 8.0F));
        float sway2 = Mth.sin(t * ((float) Math.PI * 2.0F / 12.5F) + 1.2F);

        float armX = anchor(p, ARM_X) + 0.02F * sway2;
        float bodyX = anchor(p, BODY_X) + 0.02F * sway;
        float headX = anchor(p, HEAD_X) + 0.03F * sway2;
        float legX = anchor(p, LEG_X) + 0.02F * sway2;
        float legZ = anchor(p, LEG_Z);

        // 1.20.1 头/手臂/衣服层均为根级独立部件：绕腰旋转的平移补偿需逐部件施加
        // d = 部件轴点到腰(模型y=12)的距离：躯干/头/帽/衣 12，手臂/袖 10
        float comp12Y = 12.0F * (1.0F - Mth.cos(bodyX));
        float comp12Z = -12.0F * Mth.sin(bodyX);
        float comp10Y = 10.0F * (1.0F - Mth.cos(bodyX));
        float comp10Z = -10.0F * Mth.sin(bodyX);
        if (!bodyPivotShifted) {
            storePivots(model);
        }
        bodyPivotShifted = true;
        // storedPivots 布局: [0]body [3]head [6]hat [9]jacket [12]rightArm [15]leftArm [18]rSleeve [21]lSleeve
        // 补偿是增量：在原始轴点上叠加，绝不能覆盖（右臂原始 x=±5 写成 0 会导致双臂从胸口中心展开交叉）
        float boX0 = storedPivots[0], boY0 = storedPivots[1], boZ0 = storedPivots[2];
        float heX0 = storedPivots[3], heY0 = storedPivots[4], heZ0 = storedPivots[5];
        float raX0 = storedPivots[12], raY0 = storedPivots[13], raZ0 = storedPivots[14];
        float laX0 = storedPivots[15], laY0 = storedPivots[16], laZ0 = storedPivots[17];

        model.rightArm.xRot = armX;
        model.leftArm.xRot = armX;
        model.rightArm.zRot = anchor(p, ARM_RZ) + 0.035F * sway;
        model.leftArm.zRot = anchor(p, ARM_LZ) - 0.035F * sway;
        model.rightArm.yRot = 0.0F;
        model.leftArm.yRot = 0.0F;
        model.rightArm.x = raX0;
        model.rightArm.y = raY0 + comp10Y;
        model.rightArm.z = raZ0 + comp10Z;
        model.leftArm.x = laX0;
        model.leftArm.y = laY0 + comp10Y;
        model.leftArm.z = laZ0 + comp10Z;

        model.rightLeg.xRot = legX;
        model.leftLeg.xRot = legX;
        model.rightLeg.zRot = legZ;
        model.leftLeg.zRot = -legZ;
        model.rightLeg.yRot = 0.0F;
        model.leftLeg.yRot = 0.0F;

        model.body.xRot = bodyX;
        model.body.yRot = 0.0F;
        model.body.zRot = 0.0F;
        model.body.x = boX0;
        model.body.y = boY0 + comp12Y;
        model.body.z = boZ0 + comp12Z;

        model.head.xRot = headX;
        model.head.yRot = 0.06F * sway;
        model.head.zRot = 0.0F;
        model.head.x = heX0;
        model.head.y = heY0 + comp12Y;
        model.head.z = heZ0 + comp12Z;

        copyAll(model.head, model.hat);
        copyAll(model.body, model.jacket);
        copyAll(model.rightArm, model.rightSleeve);
        copyAll(model.leftArm, model.leftSleeve);

        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
    }

    private void restoreBodyPivot() {
        if (!bodyPivotShifted || storedPivots == null) {
            return;
        }
        bodyPivotShifted = false;
        PlayerModel<?> self = (PlayerModel<?>) (Object) this;
        ModelPart[] parts = {self.body, self.head, self.hat, self.jacket,
                self.rightArm, self.leftArm, self.rightSleeve, self.leftSleeve};
        for (int i = 0; i < parts.length; i++) {
            parts[i].x = storedPivots[i * 3];
            parts[i].y = storedPivots[i * 3 + 1];
            parts[i].z = storedPivots[i * 3 + 2];
        }
        storedPivots = null;
    }

    private void storePivots(PlayerModel<?> model) {
        storedPivots = new float[]{
                model.body.x, model.body.y, model.body.z,
                model.head.x, model.head.y, model.head.z,
                model.hat.x, model.hat.y, model.hat.z,
                model.jacket.x, model.jacket.y, model.jacket.z,
                model.rightArm.x, model.rightArm.y, model.rightArm.z,
                model.leftArm.x, model.leftArm.y, model.leftArm.z,
                model.rightSleeve.x, model.rightSleeve.y, model.rightSleeve.z,
                model.leftSleeve.x, model.leftSleeve.y, model.leftSleeve.z,
        };
    }

    /** 衣服外层是根级部件：同步旋转与轴点平移，保证贴住本体 */
    private static void copyAll(ModelPart from, ModelPart to) {
        if (from == null || to == null) {
            return;
        }
        to.xRot = from.xRot;
        to.yRot = from.yRot;
        to.zRot = from.zRot;
        to.x = from.x;
        to.y = from.y;
        to.z = from.z;
    }

    /** 分段 smoothstep 插值，与 Blender 预览曲线一致 */
    private static float anchor(float p, float[] pts) {
        if (p <= pts[0]) {
            return pts[1];
        }
        for (int i = 2; i + 1 < pts.length; i += 2) {
            if (p <= pts[i]) {
                float k = (p - pts[i - 2]) / Math.max(1.0e-4F, pts[i] - pts[i - 2]);
                k = Mth.clamp(k, 0.0F, 1.0F);
                k = k * k * (3.0F - 2.0F * k);
                return Mth.lerp(k, pts[i - 1], pts[i + 1]);
            }
        }
        return pts[pts.length - 1];
    }

    private static void copy(ModelPart from, ModelPart to) {
        if (from == null || to == null) {
            return;
        }
        to.xRot = from.xRot;
        to.yRot = from.yRot;
        to.zRot = from.zRot;
    }
}
