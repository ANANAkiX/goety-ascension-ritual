package com.goetyapotheosis.network;

import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：结束登神仪式，恢复镜头/HUD/输入并显示结束文案。
 */
public class S2CEndAscension {
    public final String message;

    public S2CEndAscension(String message) {
        this.message = message;
    }

    public static void encode(S2CEndAscension msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.message == null ? "" : msg.message, 256);
    }

    public static S2CEndAscension decode(FriendlyByteBuf buf) {
        return new S2CEndAscension(buf.readUtf(256));
    }

    public static void handle(S2CEndAscension msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientRitualState.end(msg.message)));
        ctx.get().setPacketHandled(true);
    }
}
