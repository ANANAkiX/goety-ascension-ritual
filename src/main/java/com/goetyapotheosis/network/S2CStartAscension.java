package com.goetyapotheosis.network;

import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：开始登神仪式（仪式主角 + 周围玩家粒子围观；仅主角接管镜头）。
 */
public class S2CStartAscension {
    public final BlockPos altarPos;
    public final BlockPos spawnPos;
    public final int durationTicks;
    public final boolean cinematicOwner;

    public S2CStartAscension(BlockPos altarPos, BlockPos spawnPos, int durationTicks, boolean cinematicOwner) {
        this.altarPos = altarPos;
        this.spawnPos = spawnPos;
        this.durationTicks = durationTicks;
        this.cinematicOwner = cinematicOwner;
    }

    public static void encode(S2CStartAscension msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.altarPos);
        buf.writeBlockPos(msg.spawnPos);
        buf.writeVarInt(msg.durationTicks);
        buf.writeBoolean(msg.cinematicOwner);
    }

    public static S2CStartAscension decode(FriendlyByteBuf buf) {
        return new S2CStartAscension(buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(S2CStartAscension msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientRitualState.start(msg)));
        ctx.get().setPacketHandled(true);
    }
}
