package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.*;
import java.util.function.Supplier;

@SuppressWarnings("null")
public class CityChunksResponsePacket {
    private final UUID currentCityId;
    private final Map<UUID, Set<Long>> allCityChunks;

    public CityChunksResponsePacket(UUID currentCityId, Map<UUID, Set<Long>> allCityChunks) {
        this.currentCityId = currentCityId;
        this.allCityChunks = allCityChunks;
    }

    public CityChunksResponsePacket(FriendlyByteBuf buf) {
        this.currentCityId = buf.readUUID();
        int cityCount = buf.readInt();
        this.allCityChunks = new HashMap<>(cityCount);
        for (int i = 0; i < cityCount; i++) {
            UUID cityId = buf.readUUID();
            int chunkCount = buf.readInt();
            Set<Long> chunks = new HashSet<>(chunkCount);
            for (int j = 0; j < chunkCount; j++) {
                chunks.add(buf.readLong());
            }
            this.allCityChunks.put(cityId, chunks);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(this.currentCityId);
        buf.writeInt(this.allCityChunks.size());
        for (Map.Entry<UUID, Set<Long>> entry : this.allCityChunks.entrySet()) {
            buf.writeUUID(entry.getKey());
            buf.writeInt(entry.getValue().size());
            for (long chunkLong : entry.getValue()) {
                buf.writeLong(chunkLong);
            }
        }
    }

    public static CityChunksResponsePacket decode(FriendlyByteBuf buf) {
        return new CityChunksResponsePacket(buf);
    }

    public static void handle(CityChunksResponsePacket message, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCityChunksResponse(message.currentCityId, message.allCityChunks)
        ));
        ctx.get().setPacketHandled(true);
    }
}
