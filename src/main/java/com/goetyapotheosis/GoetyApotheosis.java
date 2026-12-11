package com.goetyapotheosis;

import com.goetyapotheosis.config.ApotheosisConfig;
import com.goetyapotheosis.entity.AscensionHaloEntity;
import com.goetyapotheosis.event.ClientEvents;
import com.goetyapotheosis.event.ServerEvents;
import com.goetyapotheosis.network.NetworkHandler;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 主类。事件仅通过 @Mod.EventBusSubscriber 注册一次，避免 tick 双倍。
 */
@Mod(GoetyApotheosis.MODID)
public class GoetyApotheosis {
    public static final String MODID = "goety_immersive_apotheosis";
    public static final Logger LOGGER = LogManager.getLogger(MODID);

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);

    public static final RegistryObject<EntityType<AscensionHaloEntity>> ASCENSION_HALO =
            ENTITY_TYPES.register("ascension_halo", () ->
                    EntityType.Builder.of(AscensionHaloEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(10)
                            .updateInterval(1)
                            .fireImmune()
                            .build("ascension_halo"));

    public GoetyApotheosis() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITY_TYPES.register(modBus);
        modBus.addListener(this::commonSetup);
        modBus.addListener(this::clientSetup);
        modBus.addListener(this::onAttributes);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ApotheosisConfig.SPEC);
        LOGGER.info("Goety Ascension Ritual constructed (events via EventBusSubscriber only)");
    }

    private void onAttributes(EntityAttributeCreationEvent event) {
        // 无 AI 实体，无需属性
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(NetworkHandler::register);
        LOGGER.info("Goety Ascension Ritual common setup complete");
    }

    private void clientSetup(final FMLClientSetupEvent event) {
        event.enqueueWork(ClientEvents::onClientSetup);
        LOGGER.info("Goety Ascension Ritual client setup complete");
    }
}
