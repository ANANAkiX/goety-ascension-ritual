package com.goetyapotheosis.network;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.ritual.AscensionRitualManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：玩家真正点击「拥抱永恒」按钮后发给服务端。
 * 不要再把 TheEndDeathPacket.handle 当成点击——那只是服务端自动弹出死亡界面。
 */
public class C2SEmbraceEternity {

    public static void encode(C2SEmbraceEternity msg, FriendlyByteBuf buf) {
        // no payload
    }

    public static C2SEmbraceEternity decode(FriendlyByteBuf buf) {
        return new C2SEmbraceEternity();
    }

    public static void handle(C2SEmbraceEternity msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player == null) {
                return;
            }
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] C2S embrace from {} (button click)",
                    player.getGameProfile().getName());
            AscensionRitualManager.onEmbraceEternity(player);
        });
        context.setPacketHandled(true);
    }
}
