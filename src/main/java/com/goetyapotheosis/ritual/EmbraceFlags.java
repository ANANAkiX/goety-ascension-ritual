package com.goetyapotheosis.ritual;

import com.goetyapotheosis.GoetyApotheosis;
import net.minecraft.server.level.ServerPlayer;

/**
 * 与 SavedData 分离的内存标记：是否已点「拥抱永恒」。
 * 仅由 C2SEmbraceEternity（真实按钮点击）设置；TheEndDeathPacket.handle 不得设置。
 */
public final class EmbraceFlags {
    private static volatile boolean embraced;
    private static volatile int pendingPlayerId = -1;

    private EmbraceFlags() {
    }

    public static void setEmbraced() {
        embraced = true;
    }

    public static void setEmbracedFor(ServerPlayer player) {
        embraced = true;
        pendingPlayerId = player.getId();
    }

    public static void clear() {
        embraced = false;
        pendingPlayerId = -1;
    }

    public static boolean isEmbraced() {
        return embraced;
    }

    /** 拥抱标记是否属于该玩家（多人防串） */
    public static boolean isEmbracedFor(ServerPlayer player) {
        if (!embraced) {
            return false;
        }
        return pendingPlayerId < 0 || pendingPlayerId == player.getId();
    }
}
