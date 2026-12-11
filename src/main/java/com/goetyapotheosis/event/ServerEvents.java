package com.goetyapotheosis.event;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.ritual.AscensionRitualManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 服务端事件。
 * - static 方法（@Mod.EventBusSubscriber 要求）
 * - HIGHEST + receiveCanceled：避免被其它 mod 先 cancel 后收不到
 */
@Mod.EventBusSubscriber(modid = GoetyApotheosis.MODID)
public final class ServerEvents {

    private ServerEvents() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onLivingDeath(LivingDeathEvent event) {
        try {
            GoetyApotheosis.LOGGER.info("[apotheosis] onLivingDeath entered entity={} canceled={}",
                    event.getEntity().getType().toShortString(), event.isCanceled());
            AscensionRitualManager.onLivingDeathDuringRitual(event);
            AscensionRitualManager.onPlayerDeath(event);
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] onLivingDeath handler error", t);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        try {
            AscensionRitualManager.onPlayerRespawn(event);
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] onRespawn error", t);
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        try {
            AscensionRitualManager.onPlayerCloneDeath(event);
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] onClone error", t);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        try {
            AscensionRitualManager.onServerTick(event);
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.error("[apotheosis] onServerTick error", t);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        AscensionRitualManager.onLivingHurt(event);
    }

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        AscensionRitualManager.onLivingDamage(event);
    }

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        AscensionRitualManager.onAttack(event);
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        AscensionRitualManager.onUseItem(event);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        AscensionRitualManager.onEntityInteract(event);
    }

    @SubscribeEvent
    public static void onEntityInteractBlock(PlayerInteractEvent.RightClickBlock event) {
        if (AscensionRitualManager.isRitualActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTeleport(EntityTeleportEvent event) {
        AscensionRitualManager.onTeleport(event);
    }
}
