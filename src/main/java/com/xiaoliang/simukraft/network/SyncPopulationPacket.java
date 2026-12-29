package com.xiaoliang.simukraft.network;

import com.xiaoliang.simukraft.client.network.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SyncPopulationPacket {
    private final int population;

    public SyncPopulationPacket(int population) {
        this.population = population;
    }

    public SyncPopulationPacket(FriendlyByteBuf buf) {
        this.population = buf.readInt();
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(population);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleSyncPopulation(population)
        ));
        ctx.get().setPacketHandled(true);
    }
}