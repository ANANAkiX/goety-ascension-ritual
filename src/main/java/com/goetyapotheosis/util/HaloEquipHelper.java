package com.goetyapotheosis.util;

import com.goetyapotheosis.GoetyApotheosis;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * 终末之环写入 Curios head 槽；失败则回退背包。
 * 物品 ID：goety_revelation:halo_of_the_end（终末之环 / Halo of The-End）。
 * CuriosApi#getCuriosInventory 返回 LazyOptional，用 map + orElse(Optional.empty()) 解包。
 */
public final class HaloEquipHelper {
    public static final ResourceLocation HALO_OF_THE_END = new ResourceLocation("goety_revelation", "halo_of_the_end");
    public static final String HEAD_SLOT = "head";

    private HaloEquipHelper() {
    }

    @Nullable
    public static Item resolveHaloItem() {
        Item item = ForgeRegistries.ITEMS.getValue(HALO_OF_THE_END);
        if (item != null && item != Items.AIR) {
            return item;
        }
        GoetyApotheosis.LOGGER.warn("halo_of_the_end not found in registry");
        return null;
    }

    public static boolean hasHaloEquipped(Player player) {
        Item halo = resolveHaloItem();
        if (halo == null) {
            return false;
        }
        Optional<SlotResult> found = CuriosApi.getCuriosInventory(player)
                .map(inv -> inv.findFirstCurio(stack -> stack.is(halo)))
                .orElse(Optional.empty());
        return found.isPresent();
    }

    public static boolean equipHalo(ServerPlayer player) {
        Item haloItem = resolveHaloItem();
        if (haloItem == null) {
            return false;
        }
        if (hasHaloEquipped(player)) {
            return true;
        }
        ItemStack stack = new ItemStack(haloItem);
        boolean equipped = false;

        try {
            Optional<ICurioStacksHandler> handler = CuriosApi.getCuriosInventory(player)
                    .map(inv -> inv.getStacksHandler(HEAD_SLOT))
                    .orElse(Optional.empty());
            if (handler.isPresent()) {
                ICurioStacksHandler h = handler.get();
                var stacks = h.getStacks();
                for (int i = 0; i < h.getSlots(); i++) {
                    if (stacks.getStackInSlot(i).isEmpty()) {
                        stacks.setStackInSlot(i, stack.copy());
                        equipped = true;
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.warn("Curios equip failed: {}", t.toString());
            equipped = false;
        }

        if (!equipped) {
            if (!player.getInventory().add(stack.copy())) {
                player.drop(stack.copy(), false);
            }
            GoetyApotheosis.LOGGER.info("Halo placed into inventory (curios unavailable/full)");
        } else {
            GoetyApotheosis.LOGGER.info("Halo of The-End equipped into curios head");
        }
        return true;
    }
}
