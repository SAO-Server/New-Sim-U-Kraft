package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.*;
import java.util.Objects;
import java.util.function.Supplier;

public class SyncAllCityChunksPacket {
    private final UUID currentCityId;
    private final Map<UUID, Set<Long>> allCityChunks;

    public SyncAllCityChunksPacket(UUID currentCityId, Map<UUID, Set<Long>> allCityChunks) {
        this.currentCityId = currentCityId;
        this.allCityChunks = allCityChunks;
    }

    public SyncAllCityChunksPacket(FriendlyByteBuf buf) {
        this.currentCityId = buf.readUUID();
        int cityCount = buf.readInt();
        this.allCityChunks = new HashMap<>(cityCount);
        for (int i = 0; i < cityCount; i++) {
            UUID cityId = Objects.requireNonNull(buf.readUUID());
            int chunkCount = buf.readInt();
            Set<Long> chunks = new HashSet<>(chunkCount);
            for (int j = 0; j < chunkCount; j++) {
                chunks.add(buf.readLong());
            }
            allCityChunks.put(cityId, chunks);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(currentCityId != null ? currentCityId : new UUID(0, 0));
        buf.writeInt(allCityChunks.size());
        for (Map.Entry<UUID, Set<Long>> entry : allCityChunks.entrySet()) {
            buf.writeUUID(Objects.requireNonNull(entry.getKey()));
            buf.writeInt(entry.getValue().size());
            for (long chunk : entry.getValue()) {
                buf.writeLong(chunk);
            }
        }
    }

    public static SyncAllCityChunksPacket decode(FriendlyByteBuf buf) {
        return new SyncAllCityChunksPacket(buf);
    }

    public static void handle(SyncAllCityChunksPacket message, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncAllCityChunks(message.currentCityId, message.allCityChunks)
        ));
        ctx.get().setPacketHandled(true);
    }
}
