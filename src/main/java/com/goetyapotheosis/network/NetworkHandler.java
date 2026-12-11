package com.goetyapotheosis.network;

import com.goetyapotheosis.GoetyApotheosis;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 网络通道：S2CStartAscension / S2CEndAscension / C2SEmbraceEternity。
 */
public final class NetworkHandler {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GoetyApotheosis.MODID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );

    private NetworkHandler() {
    }

    public static void register() {
        int id = 0;
        CHANNEL.registerMessage(id++, S2CStartAscension.class,
                S2CStartAscension::encode, S2CStartAscension::decode, S2CStartAscension::handle);
        CHANNEL.registerMessage(id++, S2CEndAscension.class,
                S2CEndAscension::encode, S2CEndAscension::decode, S2CEndAscension::handle);
        CHANNEL.registerMessage(id++, C2SEmbraceEternity.class,
                C2SEmbraceEternity::encode, C2SEmbraceEternity::decode, C2SEmbraceEternity::handle);
    }
}
