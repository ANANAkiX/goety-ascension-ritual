package com.goetyapotheosis.util;

import com.goetyapotheosis.GoetyApotheosis;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 通过反射定位 Dark Altar 并判断献祭/终末仪式状态。
 * 失败原因通过 {@link #debugConditions} 输出，便于日志排查。
 */
public final class RitualLocator {
    private static Boolean goetyPresent;
    private static Method mGetRecipe;
    private static Method mGetCraftType;
    private static Method mRequiresSacrifice;
    private static Method mGetEntityToSacrifice;
    private static Field fSacrificeProvided;
    private static Field fCurrentTime;
    private static Method mGetDuration;
    private static Class<?> darkAltarClass;
    private static Class<?> recipeClass;

    private RitualLocator() {
    }

    private static boolean initGoety() {
        if (goetyPresent != null) {
            return goetyPresent;
        }
        try {
            darkAltarClass = Class.forName("com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity");
            recipeClass = Class.forName("com.Polarice3.Goety.common.crafting.RitualRecipe");
            mGetRecipe = darkAltarClass.getMethod("getCurrentRitualRecipe");
            mGetCraftType = recipeClass.getMethod("getCraftType");
            mRequiresSacrifice = recipeClass.getMethod("requiresSacrifice");
            mGetEntityToSacrifice = recipeClass.getMethod("getEntityToSacrifice");
            try {
                fSacrificeProvided = darkAltarClass.getField("sacrificeProvided");
            } catch (NoSuchFieldException e) {
                fSacrificeProvided = darkAltarClass.getDeclaredField("sacrificeProvided");
                fSacrificeProvided.setAccessible(true);
            }
            try {
                fCurrentTime = darkAltarClass.getField("currentTime");
            } catch (NoSuchFieldException e) {
                fCurrentTime = darkAltarClass.getDeclaredField("currentTime");
                fCurrentTime.setAccessible(true);
            }
            try {
                mGetDuration = recipeClass.getMethod("getDuration");
            } catch (Throwable e) {
                mGetDuration = null;
            }
            goetyPresent = true;
            GoetyApotheosis.LOGGER.info("Goety DarkAltar reflection OK");
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.warn("Goety API reflection init failed: {}", t.toString());
            goetyPresent = false;
        }
        return goetyPresent;
    }

    public static int rangeOrDefault(int configRange) {
        if (configRange > 0) {
            return configRange;
        }
        int goetyRange = 8;
        try {
            Class<?> cfg = Class.forName("com.Polarice3.Goety.config.MainConfig");
            Field f = cfg.getField("RitualRange");
            Object val = f.get(null);
            Method get = val.getClass().getMethod("get");
            Object v = get.invoke(val);
            if (v instanceof Integer i) {
                goetyRange = i;
            }
        } catch (Throwable ignored) {
        }
        // 默认比 Goety 更大一档，避免玩家死在祭坛边缘搜不到
        return Math.max(goetyRange, 16);
    }

    public static boolean isDarkAltarBlock(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        return id != null && "goety".equals(id.getNamespace()) && id.getPath().startsWith("dark_altar");
    }

    public static List<BlockPos> findDarkAltars(ServerLevel level, BlockPos center, int range) {
        List<BlockPos> result = new ArrayList<>();
        int r = Math.max(1, range);
        int ySpan = Math.max(r, 32);
        for (BlockPos pos : BlockPos.betweenClosed(
                new BlockPos(center.getX() - r, center.getY() - ySpan, center.getZ() - r),
                new BlockPos(center.getX() + r, center.getY() + ySpan, center.getZ() + r))) {
            if (isDarkAltarBlock(level.getBlockState(pos).getBlock())) {
                result.add(pos.immutable());
            }
        }
        return result;
    }

    @Nullable
    public static Object findAltarEntity(ServerLevel level, BlockPos center, int range) {
        if (!initGoety()) {
            return null;
        }
        Object best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : findDarkAltars(level, center, range)) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && darkAltarClass.isInstance(be)) {
                double d = pos.distSqr(center);
                if (d < bestDist) {
                    bestDist = d;
                    best = be;
                }
            }
        }
        return best;
    }

    @Nullable
    public static BlockPos altarPosOf(Object altar) {
        if (altar instanceof BlockEntity be) {
            return be.getBlockPos();
        }
        return null;
    }

    @Nullable
    public static Object currentRecipe(Object altar) {
        if (altar == null || mGetRecipe == null) {
            return null;
        }
        try {
            return mGetRecipe.invoke(altar);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isSacrificeProvided(Object altar) {
        try {
            return fSacrificeProvided.getBoolean(altar);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 祭坛合成进度（ticks）；未知时返回 -1 */
    public static int getCraftingProgress(Object altar) {
        if (altar == null || fCurrentTime == null) {
            return -1;
        }
        try {
            Object v = fCurrentTime.get(altar);
            if (v instanceof Number n) {
                return n.intValue();
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** 仪式配方总时长（ticks）；未知时返回 -1 */
    public static int getRitualDuration(Object altar) {
        if (altar == null || mGetRecipe == null || mGetDuration == null) {
            return -1;
        }
        try {
            Object recipe = mGetRecipe.invoke(altar);
            if (recipe == null) {
                return -1;
            }
            Object d = mGetDuration.invoke(recipe);
            if (d instanceof Number n) {
                return n.intValue();
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** 归零/设置祭坛合成进度（兼容 int/short/long/float/double 字段） */
    public static void setCraftingProgress(Object altar, int value) {
        if (altar == null || fCurrentTime == null) {
            return;
        }
        try {
            Class<?> type = fCurrentTime.getType();
            if (type == int.class) {
                fCurrentTime.setInt(altar, value);
            } else if (type == short.class) {
                fCurrentTime.setShort(altar, (short) value);
            } else if (type == long.class) {
                fCurrentTime.setLong(altar, value);
            } else if (type == float.class) {
                fCurrentTime.setFloat(altar, value);
            } else if (type == double.class) {
                fCurrentTime.setDouble(altar, value);
            }
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    public static String craftTypeOf(Object altar) {
        Object recipe = currentRecipe(altar);
        if (recipe == null) {
            return null;
        }
        try {
            return (String) mGetCraftType.invoke(recipe);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isEndCraftType(Object altar) {
        String craftType = craftTypeOf(altar);
        if (craftType == null) {
            return false;
        }
        return craftType.contains("the_end") || "end".equals(craftType) || craftType.contains("end");
    }

    public static boolean sacrificeReady(Object altar) {
        if (altar == null || !initGoety()) {
            return false;
        }
        if (isSacrificeProvided(altar)) {
            return true;
        }
        Object recipe = currentRecipe(altar);
        if (recipe == null) {
            return false;
        }
        try {
            boolean requires = (Boolean) mRequiresSacrifice.invoke(recipe);
            if (!requires) {
                return false;
            }
            Object tag = mGetEntityToSacrifice.invoke(recipe);
            if (tag == null) {
                return false;
            }
            Method location = tag.getClass().getMethod("location");
            ResourceLocation loc = (ResourceLocation) location.invoke(tag);
            return loc.getPath().contains("player") || "revelationfix".equals(loc.getNamespace());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 触发条件（放宽后）：
     * 1) 末地
     * 2) 附近有 Dark Altar
     * 3) 祭坛处于玩家献祭仪式，或 craftType 为 end/the_end，或 sacrificeProvided
     *
     * y&lt;10 不再硬性失败（末地祭坛常在 y&gt;10；原需求写 y&lt;10 与实际结构冲突）。
     */
    public static boolean meetsAscensionDeathConditions(Player player, int range) {
        return debugConditions(player, range) == null;
    }

    /** @return null = 满足条件；否则返回失败原因（用于日志） */
    @Nullable
    public static String debugConditions(Player player, int range) {
        if (player == null) {
            return "player=null";
        }
        if (player.level().dimension() != Level.END) {
            return "not_end_dim=" + player.level().dimension().location();
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return "not_server_level";
        }
        if (!initGoety()) {
            return "goety_reflection_failed";
        }
        BlockPos deathPos = player.blockPosition();
        Object altar = findAltarEntity(level, deathPos, range);
        if (altar == null) {
            int found = findDarkAltars(level, deathPos, range).size();
            return "no_altar range=" + range + " deathPos=" + deathPos + " rawDarkAltarHits=" + found;
        }
        BlockPos altarPos = altarPosOf(altar);
        String craft = craftTypeOf(altar);
        boolean recipeNull = currentRecipe(altar) == null;
        boolean sac = sacrificeReady(altar);
        boolean endType = isEndCraftType(altar);
        boolean provided = isSacrificeProvided(altar);

        boolean ok = sac || endType || provided || (!recipeNull && sacrificeReady(altar));
        // 有活跃配方且是玩家献祭 / 终末类型 / 已献祭 → 通过
        if (sac || endType || provided) {
            return null;
        }
        return "ritual_not_ready altar=" + altarPos
                + " craftType=" + craft
                + " recipeNull=" + recipeNull
                + " sacrificeReady=" + sac
                + " sacrificeProvided=" + provided
                + " endCraftType=" + endType
                + " playerY=" + String.format("%.1f", player.getY());
    }
}
