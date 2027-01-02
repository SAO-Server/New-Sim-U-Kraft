package com.xiaoliang.simukraft.client.gui;

import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 物流盒子客户端数据缓存 - 类似 BuildBoxData
 */
public class LogisticsBoxData {
    // 服务端盒子雇佣状态: 位置 -> NPC UUID
    private static final Map<BlockPos, UUID> serverBoxHiredNpcs = new ConcurrentHashMap<>();
    // 客户端盒子雇佣状态: 位置 -> NPC UUID
    private static final Map<BlockPos, UUID> clientBoxHiredNpcs = new ConcurrentHashMap<>();

    public static void setServerBoxHired(BlockPos pos, UUID npcUuid) {
        if (pos == null) {
            return;
        }
        if (npcUuid == null) {
            serverBoxHiredNpcs.remove(pos);
            return;
        }
        serverBoxHiredNpcs.put(pos, npcUuid);
    }

    public static void setClientBoxHired(BlockPos pos, UUID npcUuid) {
        if (pos == null) {
            return;
        }
        if (npcUuid == null) {
            clientBoxHiredNpcs.remove(pos);
            return;
        }
        clientBoxHiredNpcs.put(pos, npcUuid);
    }

    public static boolean hasServerBoxHired(BlockPos pos) {
        return pos != null && serverBoxHiredNpcs.containsKey(pos);
    }

    public static boolean hasClientBoxHired(BlockPos pos) {
        return pos != null && clientBoxHiredNpcs.containsKey(pos);
    }

    public static UUID getServerBoxHiredUuid(BlockPos pos) {
        return pos != null ? serverBoxHiredNpcs.get(pos) : null;
    }

    public static UUID getClientBoxHiredUuid(BlockPos pos) {
        return pos != null ? clientBoxHiredNpcs.get(pos) : null;
    }

    public static void clearServerBoxHired(BlockPos pos) {
        if (pos != null) {
            serverBoxHiredNpcs.remove(pos);
        }
    }

    public static void clearClientBoxHired(BlockPos pos) {
        if (pos != null) {
            clientBoxHiredNpcs.remove(pos);
        }
    }

    public static void clearServerAll() {
        serverBoxHiredNpcs.clear();
    }

    public static void clearClientAll() {
        clientBoxHiredNpcs.clear();
    }

    public static void clearAll() {
        serverBoxHiredNpcs.clear();
        clientBoxHiredNpcs.clear();
    }
}
