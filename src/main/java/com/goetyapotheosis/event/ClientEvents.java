package com.goetyapotheosis.event;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.client.ClientRitualState;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端事件：tick、输入锁定（含鼠标左右键、交互键映射）、HUD/黑幕。
 */
@Mod.EventBusSubscriber(modid = GoetyApotheosis.MODID, value = Dist.CLIENT)
public final class ClientEvents {

    private ClientEvents() {
    }

    public static void onClientSetup() {
        net.minecraft.client.renderer.entity.EntityRenderers.register(
                GoetyApotheosis.ASCENSION_HALO.get(),
                com.goetyapotheosis.client.render.AscensionHaloRenderer::new);
        GoetyApotheosis.LOGGER.info("Ascension halo renderer registered for {}",
                GoetyApotheosis.ASCENSION_HALO.getId());
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            // 先于 LocalPlayer 处理输入：清键 + 关界面 + 锁朝向
            ClientRitualState.lockKeys();
            return;
        }
        if (event.phase == TickEvent.Phase.END) {
            ClientRitualState.clientTick();
        }
    }

    /** 鼠标左/右键：仪式中取消（MouseButton.Pre 可 cancel） */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (ClientRitualState.isCinematicOwner()) {
            event.setCanceled(true);
        }
    }

    /**
     * 潜行/疾跑/跳跃等 KeyMapping 触发：可 cancel。
     * InputEvent.Key 不可 cancel，潜行状态靠这里 + clientTick 强制清。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onKeyMappingTriggered(InputEvent.InteractionKeyMappingTriggered event) {
        if (ClientRitualState.isCinematicOwner()) {
            event.setCanceled(true);
        }
    }

    /** 滚轮：可 cancel */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (ClientRitualState.isCinematicOwner()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (ClientRitualState.isCinematicOwner()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Pre event) {
        if (!ClientRitualState.isCinematicOwner()) {
            return;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderOverlayPost(RenderGuiOverlayEvent.Post event) {
        if (!ClientRitualState.active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null) {
            return;
        }
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        if (ClientRitualState.blackAlpha > 0.0F) {
            int alpha = (int) (ClientRitualState.blackAlpha * 255.0F);
            event.getGuiGraphics().fill(0, 0, width, height, alpha << 24);
        }

        if (ClientRitualState.showEndMessage && !ClientRitualState.endMessage.isEmpty()) {
            var font = mc.font;
            var text = net.minecraft.network.chat.Component.literal(ClientRitualState.endMessage);
            int w = font.width(text);
            int x = (width - w) / 2;
            int y = height / 2 - 4;
            event.getGuiGraphics().fill(x - 8, y - 6, x + w + 8, y + font.lineHeight + 6, 0x80000000);
            event.getGuiGraphics().drawString(font, text, x, y, 0xFFD700, true);
        }
    }
}
