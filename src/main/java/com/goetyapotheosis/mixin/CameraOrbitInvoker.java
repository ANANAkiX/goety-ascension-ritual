package com.goetyapotheosis.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 允许外部在 Camera.setup 之后改写位置/朝向 */
@Mixin(Camera.class)
public interface CameraOrbitInvoker {
    @Invoker("setPosition")
    void apotheosis$setPosition(double x, double y, double z);

    @Invoker("setRotation")
    void apotheosis$setRotation(float yRot, float xRot);
}
