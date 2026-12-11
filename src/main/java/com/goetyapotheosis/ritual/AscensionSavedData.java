package com.goetyapotheosis.ritual;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 维度级 SavedData：pendingAscension 与进行中仪式，防崩服丢状态。
 */
public class AscensionSavedData extends SavedData {
    public static final String DATA_NAME = "apotheosis_ascension";

    public static final class PendingEntry {
        public boolean pending;
        public int elapsed;
        public double altarX, altarY, altarZ;
        public double anchorX, anchorY, anchorZ;
        public int duration = 1200;
        public boolean running;
        /** 死亡（合成起点）时的主世界 gameTime，用于动画终点与合成完成对齐 */
        public long deathGameTime;
        /** 终末之环冲击是否已触发 */
        public boolean haloCharged;
        /** 悬浮物是否已聚合成单个终末之环 */
        public boolean merged;
        /** 冲击触发时的 elapsed */
        public int chargeStart;
        /** 每个悬浮物的随机球面轨道轴（xyz 依次） */
        public float[] floatAxes = new float[0];
        /** 每个悬浮物汇聚后的头顶高度（相对玩家脚底，4.5~6.5） */
        public float[] floatHeadY = new float[0];
        /** 浮空展示物实体 id 列表（晋升之环/维度意志/蛰针/碎片…） */
        public int[] floatIds = new int[0];
        /** 共享环绕角（弧度） */
        public double haloAngle;
        /** 上一 tick 光源方块位置，便于移动时清除 */
        public int lightX = Integer.MIN_VALUE;
        public int lightY = Integer.MIN_VALUE;
        public int lightZ = Integer.MIN_VALUE;

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("pending", pending);
            tag.putInt("elapsed", elapsed);
            tag.putDouble("altarX", altarX);
            tag.putDouble("altarY", altarY);
            tag.putDouble("altarZ", altarZ);
            tag.putDouble("anchorX", anchorX);
            tag.putDouble("anchorY", anchorY);
            tag.putDouble("anchorZ", anchorZ);
            tag.putInt("duration", duration);
            tag.putBoolean("running", running);
            tag.putLong("deathGameTime", deathGameTime);
            tag.putBoolean("haloCharged", haloCharged);
            tag.putBoolean("merged", merged);
            tag.putInt("chargeStart", chargeStart);
            tag.putIntArray("floatAxes", toScaledInts(floatAxes, 8192));
            tag.putIntArray("floatHeadY", toScaledInts(floatHeadY, 100));
            tag.putIntArray("floatIds", floatIds);
            tag.putDouble("haloAngle", haloAngle);
            return tag;
        }

        public static PendingEntry load(CompoundTag tag) {
            PendingEntry e = new PendingEntry();
            e.pending = tag.getBoolean("pending");
            e.elapsed = tag.getInt("elapsed");
            e.altarX = tag.getDouble("altarX");
            e.altarY = tag.getDouble("altarY");
            e.altarZ = tag.getDouble("altarZ");
            e.anchorX = tag.getDouble("anchorX");
            e.anchorY = tag.getDouble("anchorY");
            e.anchorZ = tag.getDouble("anchorZ");
            e.duration = tag.contains("duration") ? tag.getInt("duration") : 1200;
            e.running = tag.getBoolean("running");
            e.deathGameTime = tag.contains("deathGameTime") ? tag.getLong("deathGameTime") : 0L;
            e.haloCharged = tag.getBoolean("haloCharged");
            e.merged = tag.getBoolean("merged");
            e.chargeStart = tag.getInt("chargeStart");
            e.floatAxes = fromScaledInts(tag.getIntArray("floatAxes"), 8192.0);
            e.floatHeadY = fromScaledInts(tag.getIntArray("floatHeadY"), 100.0);
            e.floatIds = tag.contains("floatIds") ? tag.getIntArray("floatIds") : new int[0];
            e.haloAngle = tag.contains("haloAngle") ? tag.getDouble("haloAngle") : 0.0;
            return e;
        }
    }

    private final Map<UUID, PendingEntry> players = new HashMap<>();

    /** 仪式结束后祭坛监控（持久化，跨重启有效） */
    public boolean cleanupActive;
    public String cleanupDim = "";
    public int cleanupX, cleanupY, cleanupZ;
    public long cleanupDeadline;

    public static AscensionSavedData get(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return server.overworld().getDataStorage()
                .computeIfAbsent(AscensionSavedData::load, AscensionSavedData::new, DATA_NAME);
    }

    public static AscensionSavedData load(CompoundTag tag) {
        AscensionSavedData data = new AscensionSavedData();
        CompoundTag list = tag.getCompound("players");
        for (String key : list.getAllKeys()) {
            data.players.put(UUID.fromString(key), PendingEntry.load(list.getCompound(key)));
        }
        data.cleanupActive = tag.getBoolean("cleanupActive");
        data.cleanupDim = tag.getString("cleanupDim");
        data.cleanupX = tag.getInt("cleanupX");
        data.cleanupY = tag.getInt("cleanupY");
        data.cleanupZ = tag.getInt("cleanupZ");
        data.cleanupDeadline = tag.getLong("cleanupDeadline");
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag list = new CompoundTag();
        players.forEach((id, entry) -> list.put(id.toString(), entry.save()));
        tag.put("players", list);
        tag.putBoolean("cleanupActive", cleanupActive);
        tag.putString("cleanupDim", cleanupDim);
        tag.putInt("cleanupX", cleanupX);
        tag.putInt("cleanupY", cleanupY);
        tag.putInt("cleanupZ", cleanupZ);
        tag.putLong("cleanupDeadline", cleanupDeadline);
        return tag;
    }

    @Nullable
    public PendingEntry get(UUID id) {
        return players.get(id);
    }

    public PendingEntry getOrCreate(UUID id) {
        return players.computeIfAbsent(id, k -> new PendingEntry());
    }

    public void put(UUID id, PendingEntry entry) {
        players.put(id, entry);
        setDirty();
    }

    public void remove(UUID id) {
        if (players.remove(id) != null) {
            setDirty();
        }
    }

    public void markDirtyPublic() {
        setDirty();
    }

    private static int[] toScaledInts(float[] values, int scale) {
        int[] out = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = Math.round(values[i] * scale);
        }
        return out;
    }

    private static float[] fromScaledInts(int[] values, double scale) {
        float[] out = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (float) (values[i] / scale);
        }
        return out;
    }

    public Map<UUID, PendingEntry> all() {
        return players;
    }
}
