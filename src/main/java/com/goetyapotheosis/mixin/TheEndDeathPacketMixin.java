package com.goetyapotheosis.mixin;

import com.goetyapotheosis.GoetyApotheosis;
import com.mega.revelationfix.common.network.c2s.TheEndDeathPacket;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * TheEndDeathPacket 是服务端 odamaneFinalDeath 自动 sendToAll 的「请打开死亡界面」包，
 * handle 只负责弹 TheEndDeathScreen，不是玩家点击。
 * 这里只打日志；真正拥抱永恒走 TheEndDeathScreenMixin → C2SEmbraceEternity。
 */
@Pseudo
@Mixin(targets = "com.mega.revelationfix.common.network.c2s.TheEndDeathPacket", remap = false)
public class TheEndDeathPacketMixin {

    @Inject(method = "handle", at = @At("HEAD"), remap = false)
    private static void apotheosis$onHandle(TheEndDeathPacket packet, Supplier<NetworkEvent.Context> ctx, CallbackInfo ci) {
        try {
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] TheEndDeathPacket.handle (auto death-screen, NOT a click) user={}",
                    packet.getUser());
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] death packet log error", t);
        }
    }
}
