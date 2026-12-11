package com.goetyapotheosis.ritual;

import com.goetyapotheosis.GoetyApotheosis;
import com.goetyapotheosis.config.ApotheosisConfig;
import com.goetyapotheosis.entity.AscensionHaloEntity;
import com.goetyapotheosis.network.NetworkHandler;
import com.goetyapotheosis.network.S2CStartAscension;
import com.goetyapotheosis.network.S2CEndAscension;
import com.goetyapotheosis.util.HaloEquipHelper;
import com.goetyapotheosis.util.RitualLocator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 服务端状态机：死亡标记 → 重生接管 → 每 tick 插值/冻结 → 结束发环。
 * 服务端计时为唯一权威；SavedData 防崩服丢状态。
 * Goety API 经 RitualLocator 反射调用，编译不依赖 Goety jar。
 */
public final class AscensionRitualManager {
    private AscensionRitualManager() {
    }

    // ---------- 触发 ----------

    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        String dim = player.level().dimension().location().toString();
        GoetyApotheosis.LOGGER.info(
                "[apotheosis] LivingDeath for {} dim={} pos={} y={} canceled={}",
                player.getGameProfile().getName(), dim,
                player.blockPosition(),
                String.format("%.1f", player.getY()),
                event.isCanceled());
        markPendingAscension(player, "LivingDeathEvent");
    }

    /**
     * 从 PlayerEvent.Clone(isDeath) 触发——LivingDeathEvent 可能被整合包拦截不发。
     * 此时原实体已死，用 original 记录死亡位置。
     */
    public static void onPlayerCloneDeath(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) {
            return;
        }
        ServerPlayer player = (ServerPlayer) event.getEntity();
        ServerPlayer original = (ServerPlayer) event.getOriginal();
        GoetyApotheosis.LOGGER.info(
                "[apotheosis] Clone DEATH for {} dim={} origPos={}",
                player.getGameProfile().getName(),
                player.level().dimension().location(),
                original.blockPosition());
        // 用重生后玩家 + 原死亡坐标标记
        markPendingAscensionAt(player, original.blockPosition(), "Clone.isDeath");
    }

    /** LivingDeathEvent 路径：死亡位置 = 玩家当前位置 */
    public static void markPendingAscension(ServerPlayer player, String source) {
        markPendingAscensionAt(player, player.blockPosition(), source);
    }

    public static void markPendingAscensionAt(ServerPlayer player, BlockPos deathPos, String source) {
        String dim = player.level().dimension().location().getPath();
        if (!"the_end".equals(dim)) {
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] skip (not the_end) source={} dim={}",
                    source, player.level().dimension().location());
            return;
        }

        int range = RitualLocator.rangeOrDefault(ApotheosisConfig.RITUAL_RANGE.get());
        String fail = RitualLocator.debugConditions(player, range);
        if (fail != null) {
            // debugConditions 用玩家当前位置；死亡时可能已被传送，再用 deathPos 扫一次
            if (player.level() instanceof ServerLevel level) {
                Object altar = RitualLocator.findAltarEntity(level, deathPos, range);
                if (altar == null) {
                    GoetyApotheosis.LOGGER.info(
                            "[apotheosis] skip source={} no altar near deathPos={} range={} fail={}",
                            source, deathPos, range, fail);
                    return;
                }
                markWithAltar(player, level, altar, source);
                return;
            }
            GoetyApotheosis.LOGGER.info("[apotheosis] skip source={} fail={}", source, fail);
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Object altar = RitualLocator.findAltarEntity(level, deathPos, range);
        if (altar == null) {
            GoetyApotheosis.LOGGER.warn("[apotheosis] source={} conditions passed but altar null at {}",
                    source, deathPos);
            return;
        }
        markWithAltar(player, level, altar, source);
    }

    private static void markWithAltar(ServerPlayer player, ServerLevel level, Object altar, String source) {
        BlockPos altarPos = RitualLocator.altarPosOf(altar);
        if (altarPos == null) {
            return;
        }
        AscensionSavedData data = AscensionSavedData.get(level);
        AscensionSavedData.PendingEntry entry = data.getOrCreate(player.getUUID());
        entry.pending = true;
        entry.running = false;
        entry.elapsed = 0;
        entry.duration = ApotheosisConfig.DURATION_TICKS.get();
        entry.deathGameTime = level.getGameTime(); // 合成计时起点
        entry.altarX = altarPos.getX() + 0.5;
        entry.altarY = altarPos.getY();
        entry.altarZ = altarPos.getZ() + 0.5;
        entry.anchorX = player.getX();
        entry.anchorY = player.getY();
        entry.anchorZ = player.getZ();
        data.put(player.getUUID(), entry);
        EmbraceFlags.clear(); // 每次死亡需重新点拥抱永恒
        GoetyApotheosis.LOGGER.info("Marked pendingAscension via {} for {} at {} (y={})",
                source, player.getGameProfile().getName(), altarPos, player.getY());
    }

    /** 玩家点击「拥抱永恒」按钮（C2SEmbraceEternity）后调用：立刻尝试开仪式 */
    public static void onEmbraceEternity(ServerPlayer player) {
        EmbraceFlags.setEmbracedFor(player);
        GoetyApotheosis.LOGGER.info(
                "[apotheosis] Embrace Eternity flag set for {}",
                player.getGameProfile().getName());
        // 按钮可能在死亡取消/已复活之后才点：立刻尝试开仪式
        AscensionSavedData data = AscensionSavedData.get(player.serverLevel());
        AscensionSavedData.PendingEntry entry = data.get(player.getUUID());
        if (entry != null && entry.pending && !entry.running && player.isAlive()) {
            tryStart(player, data, entry, "embrace-button");
        }
    }

    /**
     * 重生后（restoreFrom）：若已点拥抱永恒且 pending，立刻开仪式。
     * 普通「回到重生点」不会开仪式。
     */
    public static void onAfterRespawn(ServerPlayer player) {
        AscensionSavedData data = AscensionSavedData.get(player.serverLevel());
        AscensionSavedData.PendingEntry entry = data.get(player.getUUID());
        GoetyApotheosis.LOGGER.info(
                "[apotheosis] afterRespawn {} pending={} running={} embrace={}",
                player.getGameProfile().getName(),
                entry != null && entry.pending,
                entry != null && entry.running,
                EmbraceFlags.isEmbracedFor(player));
        if (entry == null || !entry.pending || entry.running) {
            return;
        }
        if (!EmbraceFlags.isEmbracedFor(player)) {
            return;
        }
        tryStart(player, data, entry, "restoreFrom");
    }

    private static void tryStart(ServerPlayer player, AscensionSavedData data, AscensionSavedData.PendingEntry entry, String source) {
        if (player.isCreative() || player.isSpectator()) {
            finishWithoutCinematic(player, data, entry);
            EmbraceFlags.clear();
            return;
        }
        beginRitual(player, data, entry);
        EmbraceFlags.clear();
        GoetyApotheosis.LOGGER.info("Ascension ritual started via {}", source);
    }

    /**
     * 玩家重生事件（可能被吞；若触发则同样要求已拥抱永恒）。
     */
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        onAfterRespawn(player);
    }

    private static void beginRitual(ServerPlayer player, AscensionSavedData data, AscensionSavedData.PendingEntry entry) {
        entry.pending = false;
        entry.running = true;
        entry.elapsed = 0;
        entry.duration = Math.max(20, ApotheosisConfig.DURATION_TICKS.get());
        // 时间对齐：诡厄合成（死亡 + 配方时长）先结束，1 秒后动画结束
        if (entry.deathGameTime > 0) {
            Object altarBE = RitualLocator.findAltarEntity(
                    player.serverLevel(), BlockPos.containing(entry.altarX, entry.altarY, entry.altarZ), 4);
            int craftDuration = RitualLocator.getRitualDuration(altarBE);
            if (craftDuration > 0) {
                // getDuration() 单位为秒（终末配方 = 100s = 2000 tick），小于 600 一律按秒换算
                if (craftDuration < 600) {
                    craftDuration *= 20;
                }
                long now = player.serverLevel().getGameTime();
                int aligned = (int) (entry.deathGameTime + craftDuration + ANIM_END_DELAY_AFTER_CRAFT - now);
                entry.duration = Math.max(60, aligned);
                GoetyApotheosis.LOGGER.info(
                        "[apotheosis] ritual duration aligned to {} ticks (craft {}s = {} ticks, ends at death+{}, anim ends 1s later)",
                        entry.duration, craftDuration / 20, craftDuration, entry.deathGameTime + craftDuration);
            }
        }
        data.put(player.getUUID(), entry);

        Vec3 spawn = new Vec3(entry.altarX, entry.altarY + ApotheosisConfig.RISE_START_OFFSET.get(), entry.altarZ);
        player.teleportTo(spawn.x, spawn.y, spawn.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        freezeServerSide(player);
        // 记录起升高度：从祭坛上方锚点开始上升，而不是死亡高度
        entry.anchorY = spawn.y;
        entry.anchorX = spawn.x;
        entry.anchorZ = spawn.z;
        data.put(player.getUUID(), entry);

        // Goety 仪式产物会插到祭坛：立刻清掉，终末之环只给角色
        if (player.level() instanceof ServerLevel level0) {
            stripHaloFromAltar(level0, entry);
        }

        BlockPos altarBlock = BlockPos.containing(entry.altarX, entry.altarY, entry.altarZ);
        BlockPos spawnBlock = BlockPos.containing(spawn);

        NetworkHandler.CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CStartAscension(altarBlock, spawnBlock, entry.duration, true)
        );

        ServerLevel level = player.serverLevel();
        for (ServerPlayer other : level.players()) {
            if (other == player) {
                continue;
            }
            if (other.distanceToSqr(player) > 64 * 64) {
                continue;
            }
            NetworkHandler.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> other),
                    new S2CStartAscension(altarBlock, spawnBlock, entry.duration, false)
            );
        }

        // 斜上方 12 格浮空终末之环（视线高度附近）
        spawnFloatingHalo(level, player, entry);
        data.put(player.getUUID(), entry);

        GoetyApotheosis.LOGGER.info("Ascension ritual started for {}", player.getGameProfile().getName());
    }

    /**
     * 浮空展示物。
     * 神秘碎片是同一物品 goety_revelation:mystery_fragment，用 NBT fragment=0..3 换四种模型。
     */
    private static final String[] FLOAT_ITEMS = {
            "goety_revelation:ascension_halo",
            "goety_revelation:dimensional_will",
            "goety_revelation:the_needle",
            "goety_revelation:mystery_fragment",
            "goety_revelation:mystery_fragment",
            "goety_revelation:mystery_fragment",
            "goety_revelation:mystery_fragment",
    };
    /** 对应 NBT fragment；-1 = 不写 */
    private static final int[] FLOAT_FRAGMENT_NBT = {-1, -1, -1, 0, 1, 2, 3};
    /** 基准每 tick 环绕增量；结束时约为初始 2 倍 */
    private static final double FLOAT_ORBIT_SPEED = 0.055;
    /** 悬浮物相位：0~0.20 平面环绕，0.20~0.70 倾斜到随机球面，0.70~0.80 缩小汇聚头顶，0.80~0.90 保持，
     *  0.90~0.95 七物向中间靠拢聚合，0.95~0.99 单个终末之环悬停，最后 1% 冲入玩家 */
    private static final double PHASE_TILT_START = 0.20;
    private static final double PHASE_TILT_END = 0.70;
    private static final double PHASE_CONVERGE_END = 0.80;
    private static final double PHASE_MERGE_START = 0.90;
    private static final double PHASE_MERGE_DONE = 0.95;
    private static final double PHASE_CHARGE_START = 0.99;
    /** 球面环绕半径（平面环绕收拢终点） */
    private static final double SPHERE_RADIUS = 2.2;
    /** 头顶环绕半径与高度区间（相对玩家头顶） */
    private static final double OVERHEAD_RADIUS = 0.9;
    /** 终末之环冲击：最后 1%（20 tick），沿可见轨迹冲入胸口 */
    private static final int STRIKE_TICKS = 20;
    /** 收缩后的模型缩放比例 */
    private static final float SHRUNK_SCALE = 0.45F;
    /** 动画结束点相对合成完成时刻的延迟 */
    private static final int ANIM_END_DELAY_AFTER_CRAFT = 20;
    private static final Vector3f UP = new Vector3f(0.0F, 1.0F, 0.0F);

    /**
     * 在玩家周围同高处生成一组浮空仪式物：
     * 晋升之环 + 维度意志 + 恶蝗蛰针 + 四枚神秘碎片，绕玩家旋转并逐渐靠拢。
     */
    private static void spawnFloatingHalo(ServerLevel level, ServerPlayer player, AscensionSavedData.PendingEntry entry) {
        removeFloatingHalo(level, entry);

        // 每个悬浮物生成一条随机球面轨道轴 + 一个头顶汇聚高度
        RandomSource rand = level.random;
        int n = FLOAT_ITEMS.length;
        double[] axes = new double[n * 3];
        double[] headY = new double[n];
        for (int i = 0; i < n; i++) {
            double x;
            double y;
            double z;
            double len;
            do {
                x = rand.nextDouble() * 2 - 1;
                y = rand.nextDouble() * 2 - 1;
                z = rand.nextDouble() * 2 - 1;
                len = x * x + y * y + z * z;
            } while (len > 1.0 || len < 1.0e-4 || Math.abs(y) > 0.92);
            len = Math.sqrt(len);
            axes[i * 3] = x / len;
            axes[i * 3 + 1] = y / len;
            axes[i * 3 + 2] = z / len;
            double h = ApotheosisConfig.OVERHEAD_HEIGHT_ABOVE_HEAD.get();
            headY[i] = h + (rand.nextDouble() * 2 - 1);
        }
        entry.floatAxes = toFloats(axes);
        entry.floatHeadY = toFloats(headY);

        entry.haloAngle = level.random.nextDouble() * Math.PI * 2.0;
        int[] ids = new int[n];
        boolean any = false;
        double startR = ApotheosisConfig.FLOAT_ORBIT_DISTANCE.get();

        for (int i = 0; i < n; i++) {
            ResourceLocation id = ResourceLocation.tryParse(FLOAT_ITEMS[i]);
            if (id == null) {
                ids[i] = -1;
                continue;
            }
            net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                GoetyApotheosis.LOGGER.warn("Float item missing from registry: {}", FLOAT_ITEMS[i]);
                ids[i] = -1;
                continue;
            }
            double phase = entry.haloAngle + (Math.PI * 2.0 * i) / n;
            double r = startR;
            double hx = player.getX() + Math.cos(phase) * r;
            double hy = player.getY() + 1.2;
            double hz = player.getZ() + Math.sin(phase) * r;

            AscensionHaloEntity ent = new AscensionHaloEntity(GoetyApotheosis.ASCENSION_HALO.get(), level);
            ent.setPos(hx, hy, hz);
            ent.setRenderScale(1.0F);
            ItemStack stack = new ItemStack(item);
            if (i < FLOAT_FRAGMENT_NBT.length && FLOAT_FRAGMENT_NBT[i] >= 0) {
                stack.getOrCreateTag().putInt("fragment", FLOAT_FRAGMENT_NBT[i]);
            }
            ent.setDisplayItem(stack);
            if (!level.addFreshEntity(ent)) {
                GoetyApotheosis.LOGGER.warn("Failed to spawn float entity {}", FLOAT_ITEMS[i]);
                ids[i] = -1;
                continue;
            }
            ids[i] = ent.getId();
            any = true;
        }

        entry.floatIds = ids;
        if (any) {
            placeHaloLight(level, entry, player.blockPosition().above(2));
            GoetyApotheosis.LOGGER.info(
                    "Floating ritual items spawned around player ({} items) angle={}",
                    n, entry.haloAngle);
        }
    }

    private static void placeHaloLight(ServerLevel level, AscensionSavedData.PendingEntry entry, BlockPos pos) {
        // 清除旧光源
        if (entry.lightX != Integer.MIN_VALUE) {
            BlockPos old = new BlockPos(entry.lightX, entry.lightY, entry.lightZ);
            if (!old.equals(pos)) {
                BlockState oldState = level.getBlockState(old);
                if (oldState.is(Blocks.LIGHT)) {
                    level.removeBlock(old, false);
                }
            }
        }
        BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
        if (!level.getBlockState(pos).is(Blocks.LIGHT)) {
            level.setBlock(pos, light, 2);
        }
        entry.lightX = pos.getX();
        entry.lightY = pos.getY();
        entry.lightZ = pos.getZ();
    }

    private static void removeFloatingHalo(ServerLevel level, AscensionSavedData.PendingEntry entry) {
        if (entry.floatIds != null) {
            for (int id : entry.floatIds) {
                if (id >= 0) {
                    Entity e = level.getEntity(id);
                    if (e != null) {
                        e.discard();
                    }
                }
            }
            entry.floatIds = new int[0];
        }
        if (entry.lightX != Integer.MIN_VALUE) {
            BlockPos old = new BlockPos(entry.lightX, entry.lightY, entry.lightZ);
            BlockState st = level.getBlockState(old);
            if (st.is(Blocks.LIGHT)) {
                level.removeBlock(old, false);
            }
            entry.lightX = Integer.MIN_VALUE;
            entry.lightY = Integer.MIN_VALUE;
            entry.lightZ = Integer.MIN_VALUE;
        }
    }

    /**
     * 悬浮物相位驱动（无跳变）：
     * 0~0.20 平面环绕（半径收拢）；0.20~0.70 平滑倾斜到各自随机球面轨道；0.70~0.80 缩小并汇聚到头顶继续环绕；
     * 冲击（tickRitual 触发 haloCharged）后转为终末之环冲入玩家。
     */
    private static void updateFloatingHalo(ServerLevel level, ServerPlayer player, AscensionSavedData.PendingEntry entry) {
        int n = entry.floatIds == null ? 0 : Math.min(entry.floatIds.length, FLOAT_ITEMS.length);
        if (n == 0) {
            spawnFloatingHalo(level, player, entry);
            return;
        }
        int duration = Math.max(1, entry.duration);
        float p = Mth.clamp(entry.elapsed / (float) duration, 0.0F, 1.0F);
        double speedMult = ApotheosisConfig.FLOAT_SPEED_MULT.get();
        entry.haloAngle += FLOAT_ORBIT_SPEED * (1.0 + (speedMult - 1.0) * p);
        boolean charged = entry.haloCharged;
        int chargeTick = charged ? Math.max(0, entry.elapsed - entry.chargeStart) : 0;
        float[] scaleOut = new float[1];
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        double headTopY = py + player.getBbHeight();
        double mergeY = headTopY + ApotheosisConfig.OVERHEAD_HEIGHT_ABOVE_HEAD.get();

        for (int i = 0; i < n; i++) {
            int id = entry.floatIds[i];
            if (id < 0) {
                continue;
            }
            double phase = entry.haloAngle + (Math.PI * 2.0 * i) / n;
            Vector3f pos = floatPosition(entry, i, phase, p, player, charged, chargeTick, scaleOut);
            if (!(level.getEntity(id) instanceof AscensionHaloEntity ent)) {
                continue;
            }
            ent.setPos(pos.x, pos.y, pos.z);
            ent.setRenderScale(scaleOut[0]);
            ent.hurtMarked = true;

            if (i == 0) {
                placeHaloLight(level, entry, ent.blockPosition());
            }

            // 从该物品射出「模型碎片」直指玩家胸口（冲击期停止）
            if (!charged && entry.elapsed % 2 == 0 && p < PHASE_MERGE_START) {
                ItemStack display = ent.getDisplayItem();
                if (!display.isEmpty()) {
                    ItemParticleOption itemP = new ItemParticleOption(ParticleTypes.ITEM, display.copy());
                    double dx = player.getX() - pos.x;
                    double dy = (player.getY() + 1.35) - (pos.y + 0.25);
                    double dz = player.getZ() - pos.z;
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz) + 1.0E-4;
                    double sp = 0.22;
                    level.sendParticles(itemP, pos.x, pos.y + 0.25, pos.z, 3,
                            dx / len * sp, dy / len * sp + 0.01, dz / len * sp, 0.0);
                    level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y + 0.3, pos.z, 1,
                            dx / len * (sp * 0.5), dy / len * (sp * 0.5), dz / len * (sp * 0.5), 0.0);
                }
            }
            // P1 聚合光丝：非主体向聚合点拉出轨迹
            if (!charged && p >= PHASE_MERGE_START && p < PHASE_MERGE_DONE && i != 0 && entry.elapsed % 2 == 0) {
                for (int j = 1; j <= 2; j++) {
                    double tt = j / 3.0;
                    level.sendParticles(ParticleTypes.END_ROD,
                            pos.x + (px - pos.x) * tt,
                            pos.y + (mergeY - pos.y) * tt,
                            pos.z + (pz - pos.z) * tt,
                            1, 0.0, 0.0, 0.0, 0.0);
                }
            }
            // P2 单环悬停光环
            if (!charged && p >= PHASE_MERGE_DONE && i == 0) {
                level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y, pos.z, 2, 0.25, 0.25, 0.25, 0.0);
            }
            // E 冲锋轨迹：从聚合点到当前位置补满光点（可见运动轨迹）
            if (charged && i == 0) {
                double kk = Math.min(1.0, chargeTick / (double) STRIKE_TICKS);
                double chestY = py + 1.1;
                for (int j = 0; j <= 6; j++) {
                    double tt = kk * j / 6.0;
                    double yy = mergeY + (chestY - mergeY) * tt * tt;
                    level.sendParticles(ParticleTypes.END_ROD, pos.x, yy, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
                }
                level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y, pos.z, 2, 0.06, 0.06, 0.06, 0.0);
            }
        }

        // 环绕轨迹光点（冲击期停止）
        if (!charged && entry.elapsed % 6 == 0) {
            for (int i = 0; i < n; i++) {
                double phase = entry.haloAngle + (Math.PI * 2.0 * i) / n;
                Vector3f pos = floatPosition(entry, i, phase, p, player, false, 0, scaleOut);
                level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y + 0.35, pos.z, 2, 0.15, 0.15, 0.15, 0.0);
            }
        }
    }

    /** 按当前相位计算第 i 个悬浮物的位置与缩放 */
    private static Vector3f floatPosition(AscensionSavedData.PendingEntry entry, int i, double phase,
                                          float p, ServerPlayer player, boolean charged, int chargeTick, float[] scaleOut) {
        double startR = ApotheosisConfig.FLOAT_ORBIT_DISTANCE.get();
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        double cx = px;
        double cy = py + 1.2;
        double cz = pz;
        double chestY = py + 1.1;
        double headTopY = py + player.getBbHeight();
        double mergeY = headTopY + ApotheosisConfig.OVERHEAD_HEIGHT_ABOVE_HEAD.get();
        double hx;
        double hy;
        double hz;
        float scale = 1.0F;
        if (charged) {
            // E 冲击：从聚合点垂直冲入胸口
            double k = Math.min(1.0, chargeTick / (double) STRIKE_TICKS);
            k = k * k;
            hx = px;
            hy = mergeY + (chestY - mergeY) * k;
            hz = pz;
            scale = 1.0F - (float) k;
        } else if (p < PHASE_TILT_START) {
            double k = easeInOutCubic(p / PHASE_TILT_START);
            double r = startR + (SPHERE_RADIUS - startR) * k;
            hx = cx + Math.cos(phase) * r;
            hy = cy;
            hz = cz + Math.sin(phase) * r;
        } else if (p < PHASE_TILT_END) {
            double s = easeInOutCubic((p - PHASE_TILT_START) / (PHASE_TILT_END - PHASE_TILT_START));
            Vector3f v = sphereOrbit(entry, i, phase, SPHERE_RADIUS, cx, cy, cz, (float) s);
            hx = v.x;
            hy = v.y;
            hz = v.z;
        } else if (p < PHASE_MERGE_START) {
            // C+D：70~80% 汇聚头顶，80~90% 保持环绕
            double s = p < PHASE_CONVERGE_END
                    ? easeInOutCubic((p - PHASE_TILT_END) / (PHASE_CONVERGE_END - PHASE_TILT_END))
                    : 1.0;
            Vector3f b = sphereOrbit(entry, i, phase, SPHERE_RADIUS, cx, cy, cz, 1.0F);
            double ox = px + Math.cos(phase) * OVERHEAD_RADIUS;
            double oy = headTopY + headHeightOf(entry, i);
            double oz = pz + Math.sin(phase) * OVERHEAD_RADIUS;
            hx = b.x + (ox - b.x) * s;
            hy = b.y + (oy - b.y) * s;
            hz = b.z + (oz - b.z) * s;
            scale = 1.0F - (1.0F - SHRUNK_SCALE) * (float) s;
        } else if (p < PHASE_MERGE_DONE) {
            // P1：向聚合点完全靠拢，非主体缩小融入主体
            double s = easeInOutCubic((p - PHASE_MERGE_START) / (PHASE_MERGE_DONE - PHASE_MERGE_START));
            double ox = px + Math.cos(phase) * OVERHEAD_RADIUS;
            double oy = headTopY + headHeightOf(entry, i);
            double oz = pz + Math.sin(phase) * OVERHEAD_RADIUS;
            hx = ox + (px - ox) * s;
            hy = oy + (mergeY - oy) * s;
            hz = oz + (pz - oz) * s;
            scale = i == 0 ? SHRUNK_SCALE : SHRUNK_SCALE * (1.0F - (float) s);
        } else {
            // P2：聚合成完整尺寸的单个终末之环，悬停至 99%
            double s = Math.min(1.0, (p - PHASE_MERGE_DONE) / (PHASE_CHARGE_START - PHASE_MERGE_DONE));
            hx = px;
            hy = mergeY;
            hz = pz;
            scale = i == 0 ? (float) (SHRUNK_SCALE + (1.0F - SHRUNK_SCALE) * s) : 0.0F;
        }
        scaleOut[0] = scale;
        return new Vector3f((float) hx, (float) hy, (float) hz);
    }

    /** 平面环绕点绕随机轴旋转：s=0 水平面，s=1 该物品的随机球面轨道；半径不变，平滑过渡 */
    private static Vector3f sphereOrbit(AscensionSavedData.PendingEntry entry, int i, double phase,
                                        double r, double cx, double cy, double cz, float s) {
        Vector3f v = new Vector3f((float) (Math.cos(phase) * r), 0.0F, (float) (Math.sin(phase) * r));
        if (s > 0.0F && entry.floatAxes != null && entry.floatAxes.length >= (i + 1) * 3) {
            Vector3f axis = new Vector3f(entry.floatAxes[i * 3], entry.floatAxes[i * 3 + 1], entry.floatAxes[i * 3 + 2]);
            Quaternionf target = new Quaternionf().rotationTo(UP, axis);
            Quaternionf q = new Quaternionf().slerp(target, s);
            q.transform(v);
        }
        return v.add((float) cx, (float) cy, (float) cz);
    }

    private static double headHeightOf(AscensionSavedData.PendingEntry entry, int i) {
        return entry.floatHeadY != null && entry.floatHeadY.length > i ? entry.floatHeadY[i] : ApotheosisConfig.OVERHEAD_HEIGHT_ABOVE_HEAD.get();
    }

    private static float[] toFloats(double[] values) {
        float[] out = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (float) values[i];
        }
        return out;
    }

    /** 结束：晋升之环化作光束射入实体，其余展示物一起收束 */
    private static void fireHaloBeam(ServerLevel level, ServerPlayer player, AscensionSavedData.PendingEntry entry) {
        Vec3 from = null;
        if (entry.floatIds != null && entry.floatIds.length > 0 && entry.floatIds[0] >= 0) {
            Entity e = level.getEntity(entry.floatIds[0]);
            if (e != null) {
                from = e.position().add(0, 0.3, 0);
            }
        }
        if (from == null) {
            double r = 1.6;
            from = new Vec3(
                    player.getX() + Math.cos(entry.haloAngle) * r,
                    player.getY() + 1.5,
                    player.getZ() + Math.sin(entry.haloAngle) * r);
        }
        Vec3 to = player.position().add(0, player.getBbHeight() * 0.75, 0);

        int steps = 28;
        for (int i = 0; i <= steps; i++) {
            double k = i / (double) steps;
            double x = from.x + (to.x - from.x) * k;
            double y = from.y + (to.y - from.y) * k;
            double z = from.z + (to.z - from.z) * k;
            level.sendParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.02, 0.02, 0.02, 0.0);
            level.sendParticles(ParticleTypes.GLOW, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
            if (i % 4 == 0) {
                level.sendParticles(
                        new net.minecraft.core.particles.DustParticleOptions(
                                new org.joml.Vector3f(1.0F, 0.95F, 0.7F), 1.4F),
                        x, y, z, 2, 0.05, 0.05, 0.05, 0.0);
            }
        }
        // 其余浮空物：向角色胸口收束的短光丝
        if (entry.floatIds != null && player.level() instanceof ServerLevel sl) {
            for (int id : entry.floatIds) {
                if (id < 0) {
                    continue;
                }
                Entity e = sl.getEntity(id);
                if (e == null) {
                    continue;
                }
                for (int i = 1; i <= 5; i++) {
                    double k = i / 6.0;
                    sl.sendParticles(ParticleTypes.END_ROD,
                            e.getX() + (to.x - e.getX()) * k,
                            e.getY() + (to.y - e.getY()) * k,
                            e.getZ() + (to.z - e.getZ()) * k,
                            1, 0.0, 0.0, 0.0, 0.0);
                }
            }
        }
        level.sendParticles(ParticleTypes.END_ROD, to.x, to.y, to.z, 30, 0.4, 0.5, 0.4, 0.05);
        level.sendParticles(ParticleTypes.GLOW, to.x, to.y, to.z, 20, 0.3, 0.4, 0.3, 0.0);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.6F);
        level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.2F);

        removeFloatingHalo(level, entry);
    }

    private static void finishWithoutCinematic(ServerPlayer player, AscensionSavedData data, AscensionSavedData.PendingEntry entry) {
        if (player.level() instanceof ServerLevel level0) {
            fireHaloBeam(level0, player, entry);
            stripHaloFromAltar(level0, entry);
            registerAltarCleanup(level0, BlockPos.containing(entry.altarX, entry.altarY, entry.altarZ), entry.duration + ALTAR_CLEANUP_HORIZON_MARGIN);
        }
        HaloEquipHelper.equipHalo(player);
        playEquipFx(player);
        String msg = ApotheosisConfig.END_MESSAGE.get();
        player.displayClientMessage(Component.literal(msg), true);
        NetworkHandler.CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CEndAscension(msg)
        );
        data.remove(player.getUUID());
    }

    // ---------- 仪式结束后的祭坛监控（持久化，跨重启有效） ----------
    /**
     * 拥抱 +2000 tick（仪式结束后数秒）合成完成会把终末之环插进祭坛：
     * 窗口期内每 10 tick 将槽位设为空（合成物为空），祭坛空闲 30 秒或到硬上限即结束。
     */
    private static final int ALTAR_CLEANUP_HORIZON_MARGIN = 600;
    private static final int ALTAR_CLEANUP_IDLE_LIMIT = 60;
    private static int cleanupIdleChecks;

    public static void registerAltarCleanup(ServerLevel level, BlockPos pos, int horizonTicks) {
        AscensionSavedData data = AscensionSavedData.get(level.getServer().overworld());
        data.cleanupDim = level.dimension().location().toString();
        data.cleanupX = pos.getX();
        data.cleanupY = pos.getY();
        data.cleanupZ = pos.getZ();
        data.cleanupDeadline = level.getServer().overworld().getGameTime() + horizonTicks;
        data.cleanupActive = true;
        cleanupIdleChecks = 0;
        data.setDirty();
    }

    public static void tickAltarCleanups(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        AscensionSavedData data = AscensionSavedData.get(overworld);
        if (!data.cleanupActive) {
            return;
        }
        ServerLevel level = server.getLevel("minecraft:the_nether".equals(data.cleanupDim) ? Level.NETHER
                : "minecraft:the_end".equals(data.cleanupDim) ? Level.END : Level.OVERWORLD);
        if (level == null) {
            return;
        }
        BlockPos pos = new BlockPos(data.cleanupX, data.cleanupY, data.cleanupZ);
        long now = overworld.getGameTime();
        if (now >= data.cleanupDeadline) {
            stripHaloAt(level, pos);
            data.cleanupActive = false;
            data.setDirty();
            GoetyApotheosis.LOGGER.info("[apotheosis] altar cleanup window ended at {}", pos);
            return;
        }
        if (now % 10 != 0) {
            return;
        }
        int removed = stripHaloAt(level, pos);
        if (removed > 0) {
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] post-ritual cleanup removed {} halo item(s) at {}",
                    removed, pos);
        }
        Object be = RitualLocator.findAltarEntity(level, pos, 2);
        int progress = RitualLocator.getCraftingProgress(be);
        if (progress <= 0 || be == null) {
            cleanupIdleChecks++;
        } else {
            cleanupIdleChecks = 0;
        }
        if (cleanupIdleChecks >= ALTAR_CLEANUP_IDLE_LIMIT) {
            stripHaloAt(level, pos);
            data.cleanupActive = false;
            data.setDirty();
            GoetyApotheosis.LOGGER.info("[apotheosis] altar idle, cleanup finished early at {}", pos);
        }
    }

    private static void stripHaloFromAltar(ServerLevel level, AscensionSavedData.PendingEntry entry) {
        stripHaloAt(level, BlockPos.containing(entry.altarX, entry.altarY, entry.altarZ));
    }

    /** 剥除指定祭坛槽位与附近地面上的终末之环，返回移除数量 */
    private static int stripHaloAt(ServerLevel level, BlockPos pos) {
        var halo = HaloEquipHelper.resolveHaloItem();
        if (halo == null) {
            return 0;
        }
        int[] removed = {0};
        // 祭坛方块实体槽位
        for (int dy = 0; dy <= 2; dy++) {
            BlockEntity be = level.getBlockEntity(pos.below(dy));
            if (be == null) {
                be = level.getBlockEntity(pos.above(dy));
            }
            if (be == null) {
                continue;
            }
            final BlockEntity target = be;
            be.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(cap -> {
                if (!(cap instanceof net.minecraftforge.items.IItemHandlerModifiable handler)) {
                    return;
                }
                for (int i = 0; i < handler.getSlots(); i++) {
                    ItemStack stack = handler.getStackInSlot(i);
                    if (!stack.isEmpty() && stack.is(halo)) {
                        handler.setStackInSlot(i, ItemStack.EMPTY);
                        removed[0]++;
                        GoetyApotheosis.LOGGER.info(
                                "Removed halo_of_the_end from altar slot {} at {}",
                                i, target.getBlockPos());
                    }
                }
            });
        }
        // 地面掉落物
        AABB box = new AABB(pos).inflate(3.0, 4.0, 3.0);
        for (var entity : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
            if (entity.getItem().is(halo)) {
                entity.discard();
                removed[0]++;
                GoetyApotheosis.LOGGER.info("Removed dropped halo_of_the_end at {}", entity.blockPosition());
            }
        }
        return removed[0];
    }

    /** 发环时同步授予 Revelation「终末神明」成就 */
    private static void grantEndAdvancement(ServerPlayer player) {
        try {
            ResourceLocation id = new ResourceLocation("goety_revelation", "end");
            net.minecraft.advancements.Advancement target = null;
            for (var adv : player.server.getAdvancements().getAllAdvancements()) {
                if (id.equals(adv.getId())) {
                    target = adv;
                    break;
                }
            }
            if (target == null) {
                GoetyApotheosis.LOGGER.warn("Advancement goety_revelation:end not found");
                return;
            }
            var progress = player.getAdvancements().getOrStartProgress(target);
            for (String crit : progress.getRemainingCriteria()) {
                player.getAdvancements().award(target, crit);
            }
            GoetyApotheosis.LOGGER.info("Granted goety_revelation:end to {}", player.getGameProfile().getName());
        } catch (Throwable t) {
            GoetyApotheosis.LOGGER.warn("Grant end advancement failed: {}", t.toString());
        }
    }

    private static void playEquipFx(ServerPlayer player) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_GENERIC, SoundSource.PLAYERS, 1.0F, 1.0F);
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
                    player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.5, 1.0, 0.5, 0.2);
        }
    }

    // ---------- 每 tick ----------

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        tickAltarCleanups(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            AscensionSavedData data = AscensionSavedData.get(player.serverLevel());
            AscensionSavedData.PendingEntry entry = data.get(player.getUUID());
            if (entry == null) {
                continue;
            }
            // 仅在真实点击「拥抱永恒」+ pending + 已复活时开仪式（handle 自动包不算点击）
            if (entry.pending && !entry.running && player.isAlive() && EmbraceFlags.isEmbracedFor(player)) {
                GoetyApotheosis.LOGGER.info(
                        "[apotheosis] tick-start embrace+pending for {} at {}",
                        player.getGameProfile().getName(), player.blockPosition());
                tryStart(player, data, entry, "tick");
                continue;
            }
            if (!entry.running) {
                continue;
            }
            tickRitual(player, data, entry);
        }
    }

    private static void tickRitual(ServerPlayer player, AscensionSavedData data, AscensionSavedData.PendingEntry entry) {
        ServerLevel level = player.serverLevel();
        int duration = Math.max(20, entry.duration);
        int t = entry.elapsed;

        // 断线恢复：elapsed 持久化；若已超时则直接结束（快进）
        if (t >= duration) {
            completeRitual(player, data, entry);
            return;
        }

        double startY = entry.altarY + ApotheosisConfig.RISE_START_OFFSET.get();
        // 悬浮高度以祭坛中心为锚：中心 + hoverHeightAboveCenter（默认 3）
        double hoverY = entry.altarY + 0.5 + ApotheosisConfig.HOVER_HEIGHT_ABOVE_CENTER.get();
        // 水平始终在祭坛中心
        double x = entry.altarX;
        double z = entry.altarZ;

        // 20% 缓升 / 60% 悬浮 / 20% 缓降；悬浮期多层正弦浮动 + 水平微漂
        float prog = t / (float) duration;
        double y;
        double driftX;
        double driftZ;
        double bob = Math.sin(t * 0.05) * 0.22 + Math.sin(t * 0.11 + 1.3) * 0.08;
        if (prog < 0.20F) {
            double k = easeInOutCubic(prog / 0.20F);
            y = startY + (hoverY - startY) * k;
            driftX = Math.sin(t * 0.12) * 0.10 * (1.0 - k);
            driftZ = Math.cos(t * 0.10) * 0.10 * (1.0 - k);
        } else if (prog < 0.80F) {
            y = hoverY + bob;
            double orbitBob = t * 0.02;
            driftX = Math.cos(orbitBob) * 0.12;
            driftZ = Math.sin(orbitBob) * 0.12;
        } else {
            double k = easeInOutCubic((prog - 0.80F) / 0.20F);
            double bobFade = Math.max(0.0, 1.0 - (prog - 0.80F) / 0.06);
            y = hoverY + bob * bobFade - (hoverY - startY) * k;
            driftX = Math.cos(t * 0.07) * 0.08 * (1.0 - k);
            driftZ = Math.sin(t * 0.08) * 0.08 * (1.0 - k);
        }

        x += driftX;
        z += driftZ;

        player.setPos(x, y, z);
        freezeServerSide(player);
        player.hurtMarked = true;
        player.teleportTo(x, y, z);

        // 全程缓慢自转 + 轻微俯仰呼吸
        float yaw = (float) (t * 0.02);
        float pitch = -8.0F + Mth.sin(t * 0.045F) * 6.0F;
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.yBodyRot = yaw;
        player.yBodyRotO = yaw;
        player.yHeadRot = yaw;
        player.yHeadRotO = yaw;
        player.hurtMarked = true;

        // 关键时刻音效（去掉 FLASH，避免角色周围闪白）
        if (t == 0 || t == 600 || t == duration - 1) {
            level.playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.4F);
            level.sendParticles(ParticleTypes.END_ROD, x, y + 1.2, z, 12, 0.3, 0.4, 0.3, 0.02);
        }

        // 原有：祭坛中心粒子 → 角色胸口（不改逻辑）
        if (ApotheosisConfig.ENABLE_PARTICLES.get() && t % 2 == 0) {
            spawnAltarItemParticles(level, entry, player, t);
        }
        // 新增：基座四角 → 角色（与上一组错开节奏/粒子类型）
        if (ApotheosisConfig.ENABLE_PARTICLES.get() && t % 4 == 0) {
            spawnPedestalStreamParticles(level, entry, player, t);
        }

        // P 聚合事件：95% 七物归一为完整尺寸的终末之环（爆点特效 + 音效）
        if (!entry.merged && prog >= PHASE_MERGE_DONE) {
            entry.merged = true;
            Item haloItem = HaloEquipHelper.resolveHaloItem();
            if (haloItem != null) {
                ItemStack haloStack = new ItemStack(haloItem);
                for (int idx = 0; idx < entry.floatIds.length; idx++) {
                    int id = entry.floatIds[idx];
                    if (id < 0) {
                        continue;
                    }
                    if (level.getEntity(id) instanceof AscensionHaloEntity ent) {
                        if (idx == 0) {
                            ent.setDisplayItem(haloStack);
                        } else {
                            level.sendParticles(ParticleTypes.END_ROD,
                                    ent.getX(), ent.getY(), ent.getZ(), 6, 0.12, 0.12, 0.12, 0.02);
                            ent.discard();
                        }
                    }
                }
            }
            Vec3 merge = new Vec3(player.getX(),
                    player.getY() + player.getBbHeight() + ApotheosisConfig.OVERHEAD_HEIGHT_ABOVE_HEAD.get(), player.getZ());
            level.sendParticles(ParticleTypes.END_ROD, merge.x, merge.y, merge.z, 40, 0.3, 0.3, 0.3, 0.06);
            level.sendParticles(ParticleTypes.GLOW, merge.x, merge.y, merge.z, 25, 0.25, 0.25, 0.25, 0.02);
            GoetyApotheosis.LOGGER.info("[apotheosis] float items merged into the End Halo");
        }

        // 浮空终末之环跟随 + 光源
        updateFloatingHalo(level, player, entry);

        // 动画收尾：结束前 20 tick，七个悬浮物转为终末之环快速冲入玩家（冲入身体时触发图腾音效）
        if (!entry.haloCharged && t >= entry.duration - STRIKE_TICKS) {
            entry.haloCharged = true;
            entry.chargeStart = t;
            Item haloItem = HaloEquipHelper.resolveHaloItem();
            if (haloItem != null) {
                ItemStack haloStack = new ItemStack(haloItem);
                for (int id : entry.floatIds) {
                    if (id >= 0 && level.getEntity(id) instanceof AscensionHaloEntity ent) {
                        ent.setDisplayItem(haloStack);
                    }
                }
            }
            level.playSound(null, player.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8F, 1.4F);
            GoetyApotheosis.LOGGER.info(
                    "[apotheosis] Halo strike initiated for {}", player.getGameProfile().getName());
        }
        if (entry.haloCharged && t - entry.chargeStart >= STRIKE_TICKS) {
            removeFloatingHalo(level, entry);
            completeRitual(player, data, entry);
            return;
        }

        // 仪式期间 Goety 可能已把终末之环插上祭坛：持续清掉（含掉落物）
        if (t % 10 == 0) {
            stripHaloFromAltar(level, entry);
        }

        if (ApotheosisConfig.ENABLE_AMBIENT_SOUND.get() && t % 80 == 0) {
            playDrone(level, player.blockPosition());
        }

        entry.elapsed++;
        data.markDirtyPublic();

        if (entry.elapsed >= duration) {
            completeRitual(player, data, entry);
        }
    }

    /** 祭坛四周基座点粒子飞向角色（原有） */
    private static void spawnAltarItemParticles(ServerLevel level, AscensionSavedData.PendingEntry entry, ServerPlayer player, int t) {
        double chestX = player.getX();
        double chestY = player.getY() + 1.1;
        double chestZ = player.getZ();
        for (int i = 0; i < 4; i++) {
            double ang = Math.toRadians(45 + i * 90);
            double px = entry.altarX + Math.cos(ang) * 1.6;
            double pz = entry.altarZ + Math.sin(ang) * 1.6;
            double py = entry.altarY + 1.0;
            double vx = (chestX - px) * 0.18;
            double vy = (chestY - py) * 0.18;
            double vz = (chestZ - pz) * 0.18;
            level.sendParticles(ParticleTypes.END_ROD, px, py, pz, 2, vx, vy, vz, 0.0);
            level.sendParticles(ParticleTypes.CRIT, px, py, pz, 1, vx, vy, vz, 0.0);
        }
    }

    /**
     * 新增：祭坛基座（更外圈四角）→ 角色。
     * 与原有中心环粒子错开：半径更大、粒子类型不同、每 4 tick 一组。
     */
    private static void spawnPedestalStreamParticles(ServerLevel level, AscensionSavedData.PendingEntry entry, ServerPlayer player, int t) {
        double chestX = player.getX();
        double chestY = player.getY() + 1.15;
        double chestZ = player.getZ();
        double pedestalRadius = 3.2;
        for (int i = 0; i < 4; i++) {
            // 与 45° 基座对齐，再错开半拍
            double ang = Math.toRadians(45 + i * 90 + (t % 8) * 2.0);
            double px = entry.altarX + Math.cos(ang) * pedestalRadius;
            double pz = entry.altarZ + Math.sin(ang) * pedestalRadius;
            double py = entry.altarY + 1.05;
            // 速度指向角色（略带上抛，像被吸过去）
            double vx = (chestX - px) * 0.14;
            double vy = (chestY - py) * 0.14 + 0.03;
            double vz = (chestZ - pz) * 0.14;

            level.sendParticles(ParticleTypes.PORTAL, px, py, pz, 3, vx, vy, vz, 0.05);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 1, vx, vy + 0.02, vz, 0.0);
            if (t % 8 == 0) {
                level.sendParticles(ParticleTypes.ENCHANT, px, py + 0.2, pz, 2, vx * 0.5, 0.05, vz * 0.5, 0.0);
            }
            if (t % 12 == i * 3) {
                level.sendParticles(
                        new net.minecraft.core.particles.DustParticleOptions(
                                new org.joml.Vector3f(0.75F, 0.45F, 1.0F), 1.1F),
                        px, py, pz, 2, vx, vy, vz, 0.0);
            }
        }
        // 到达胸口时的轻微光点（非 FLASH）
        if (t % 10 == 0) {
            level.sendParticles(ParticleTypes.GLOW, chestX, chestY, chestZ, 4, 0.15, 0.2, 0.15, 0.0);
        }
    }

    private static void playDrone(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.45F, 0.7F);
    }

    private static void freezeServerSide(ServerPlayer player) {
        player.setInvulnerable(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.fallDistance = 0.0F;
        player.setNoGravity(true);
        player.setBoundingBox(new AABB(
                player.getX(), player.getY(), player.getZ(),
                player.getX(), player.getY(), player.getZ()
        ));
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.getAbilities().mayfly = false;
    }

    public static void completeRitual(ServerPlayer player, AscensionSavedData data, AscensionSavedData.PendingEntry entry) {
        ServerLevel level = player.serverLevel();
        // 光环保 → 光束射入实体，同时结束
        fireHaloBeam(level, player, entry);
        // 冲击发环时玩家落回祭坛顶面（冲击完成瞬间归位）
        player.teleportTo(entry.altarX, entry.altarY + ApotheosisConfig.RISE_START_OFFSET.get(), entry.altarZ);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;

        // 先清祭坛产物，再只给角色佩戴
        stripHaloFromAltar(level, entry);
        // 拥抱归零后的合成会在仪式结束后完成并再次插入终末之环：登记持续剥除窗口（持久化）
        registerAltarCleanup(level, BlockPos.containing(entry.altarX, entry.altarY, entry.altarZ), entry.duration + ALTAR_CLEANUP_HORIZON_MARGIN);
        HaloEquipHelper.equipHalo(player);
        grantEndAdvancement(player);
        // 装备后再清一次（防止 finish 竞态又插上）
        stripHaloFromAltar(level, entry);
        playEquipFx(player);
        restorePlayer(player);

        String msg = ApotheosisConfig.END_MESSAGE.get();
        player.displayClientMessage(Component.literal(msg), false);
        NetworkHandler.CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CEndAscension(msg)
        );
        for (ServerPlayer other : level.players()) {
            if (other == player) {
                continue;
            }
            if (other.distanceToSqr(player) > 64 * 64) {
                continue;
            }
            NetworkHandler.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> other),
                    new S2CEndAscension("")
            );
        }
        data.remove(player.getUUID());
        GoetyApotheosis.LOGGER.info("Ascension ritual finished for {}", player.getGameProfile().getName());
    }

    public static void restorePlayer(ServerPlayer player) {
        player.setInvulnerable(false);
        player.setNoGravity(false);
        player.hurtMarked = true;
        player.fallDistance = 0.0F;
        player.setBoundingBox(player.getDimensions(Pose.STANDING).makeBoundingBox(player.position()));
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = player.getAbilities().instabuild;
            player.onUpdateAbilities();
        }
    }

    // ---------- 拦截 ----------

    public static void onLivingHurt(LivingHurtEvent event) {
        if (isRitualActive(event.getEntity())) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        }
    }

    public static void onLivingDamage(LivingDamageEvent event) {
        if (isRitualActive(event.getEntity())) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        }
    }

    public static void onLivingDeathDuringRitual(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isRitualActive(player)) {
            event.setCanceled(true);
            player.setHealth(player.getMaxHealth());
        }
    }

    public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (isRitualActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static void onAttack(LivingAttackEvent event) {
        Entity source = event.getSource().getEntity();
        if (source != null && isRitualActive(source)) {
            event.setCanceled(true);
        }
        if (isRitualActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (isRitualActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static void onTeleport(EntityTeleportEvent event) {
        if (isRitualActive(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    public static boolean isRitualActive(Entity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        AscensionSavedData data = AscensionSavedData.get(player.serverLevel());
        AscensionSavedData.PendingEntry entry = data.get(player.getUUID());
        return entry != null && entry.running;
    }

    public static double easeInOutCubic(double t) {
        t = Mth.clamp(t, 0.0, 1.0);
        return t < 0.5
                ? 4.0 * t * t * t
                : 1.0 - Math.pow(-2.0 * t + 2.0, 3.0) / 2.0;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
